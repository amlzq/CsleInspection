package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.amlzq.csle.inspection.settings.CsleSettings
import com.amlzq.csle.inspection.settings.InspectionOptions
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.util.ProgressIndicatorBase
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

/** 全项目扫描：在批量模式（非 on-the-fly）下也能产出与编辑器内一致的结果。 */
class CsleProjectScannerTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

    fun testUnsupportedFilesAndDisplayOrder() {
        myFixture.addFileToProject("notes.txt", "软件")
        myFixture.addFileToProject("Z.json", """["软件", "网络"]""")
        myFixture.addFileToProject("A.json", """["软件"]""")
        val result = CsleProjectScanner(project).scan()
        assertEquals(2, result.scannedFiles)
        assertEquals(listOf("A.json", "Z.json"), result.groups.map { it.first.name })
        val matches = result.groups.last().second
        assertEquals(2, matches.size)
        assertTrue(matches.first().startOffset < matches.last().startOffset)
    }

    fun testCancelledScanDoesNotReportCompletion() {
        val indicator = ProgressIndicatorBase()
        indicator.cancel()
        try {
            CsleProjectScanner(project).scan(indicator)
            fail("扫描应被取消")
        } catch (_: ProcessCanceledException) {
            assertTrue(indicator.fraction < 1.0)
        }
    }

    fun testScanFinishesProgressEvenWhenLastFileIsSkipped() {
        myFixture.addFileToProject("Large.java", "a".repeat(1024 * 1024 + 1))
        val indicator = ProgressIndicatorBase()
        val result = CsleProjectScanner(project).scan(indicator)
        assertTrue(result.skippedLargeFiles > 0)
        assertEquals(1.0, indicator.fraction, 0.0)
    }

    fun testScanFindsLiteralsAndSkipsShared() {
        myFixture.addFileToProject(
            "A.java",
            "public class A {\n" +
                "    String a = \"软件\";\n" +
                "    String b = \"中文\";\n" +
                "}"
        )
        val result = CsleProjectScanner(project).scan()
        assertEquals(1, result.items.size)
        val item = result.items.single()
        assertEquals("\"软件\"", item.originalText)
        assertEquals(2, item.lineNumber)
    }

    fun testSettingsChangedAfterScanStartsOnlyAffectNextRound() {
        myFixture.addFileToProject("a.json", """{"title":"软件"}""")
        myFixture.addFileToProject("b.json", """{"title":"网络"}""")
        val settings = CsleSettings.effective(project)
        val scanner = CsleProjectScanner(project)
        // 扫描器建立缓存键后开始上报进度，此时模拟用户修改规则。
        val indicator = object : ProgressIndicator by ProgressIndicatorBase() {
            override fun setIndeterminate(indeterminate: Boolean) {
                if (!indeterminate) settings.excludedJson = listOf("title")
            }
        }
        assertEquals(2, scanner.scan(indicator).items.size)
        assertTrue(scanner.scan().items.isEmpty())
    }

    fun testScanRespectsExcludedMethod() {
        CsleSettings.instance.state.excludedJava = listOf("println")
        myFixture.addFileToProject(
            "B.java",
            "public class B {\n" +
                "    void log() { System.out.println(\"软件\"); }\n" +
                "}"
        )
        assertTrue(CsleProjectScanner(project).scan().items.isEmpty())
    }

    fun testRescanInvalidatesEditedFilesAndExclusions() {
        val edited = myFixture.addFileToProject("a.json", """{"title":"ok"}""")
        myFixture.addFileToProject("b.json", """{"title":"软件"}""")
        val scanner = CsleProjectScanner(project)
        val first = scanner.scan()
        val second = scanner.scan()
        assertEquals(2, second.reusedFiles)
        assertSame(first.items.single(), second.items.single())
        val document = edited.viewProvider.document!!
        WriteCommandAction.runWriteCommandAction(project) {
            document.setText("""{"title":"网络"}""")
            PsiDocumentManager.getInstance(project).commitDocument(document)
        }
        val third = scanner.scan()
        assertEquals(1, third.reusedFiles)
        assertEquals(2, third.items.size)
        CsleSettings.effective(project).excludedJson = listOf("title")
        val fourth = scanner.scan()
        assertEquals(0, fourth.reusedFiles)
        assertTrue(fourth.items.isEmpty())
    }

    fun testCacheInvalidatedByDictionaryAndGlyphChanges() {
        myFixture.addFileToProject("a.json", """["软件"]""")
        val scanner = CsleProjectScanner(project)
        val settings = CsleSettings.effective(project)
        val old = settings.customDictionaries
        try {
            val first = scanner.scan()
            settings.customDictionaries = mutableMapOf("TAIWAN" to "软件\t甲")
            val second = scanner.scan()
            assertEquals(0, second.reusedFiles)
            assertEquals("\"甲\"", second.items.single().convertedText)
            assertNotSame(first.items.single(), second.items.single())
            settings.quickFix = com.amlzq.csle.inspection.settings.CsleGlyphs.TRADITIONAL.label
            val third = scanner.scan()
            assertEquals(0, third.reusedFiles)
            assertEquals("\"軟件\"", third.items.single().convertedText)
        } finally {
            settings.customDictionaries = old
        }
    }

    fun testUnrelatedDictionaryAndExclusionOrderDoNotInvalidateResults() {
        val state = CsleSettings.effective(project)
        val previous = state.customDictionaries
        try {
            state.excludedJson = listOf("url", "id")
            myFixture.addFileToProject("a.json", """{"title":"软件"}""")
            val scanner = CsleProjectScanner(project)
            val first = scanner.scan()
            state.customDictionaries = mutableMapOf("HONGKONG" to "软件\t甲")
            state.excludedJson = listOf("id", "url", "id")
            val second = scanner.scan()
            assertEquals(1, second.reusedFiles)
            assertSame(first.items.single(), second.items.single())
        } finally {
            state.customDictionaries = previous
        }
    }

    fun testToolOrderAndFileLocalInvalidation() {
        val a = myFixture.addFileToProject("a.json", "[]")
        val b = myFixture.addFileToProject("b.json", "[]")
        val cache = CsleScanCache()
        val first = cache.begin(InspectionOptions.capture(project))
        for (psi in listOf(a, b)) {
            first.inspect(psi.virtualFile, psi, setOf("one", "two")) { emptyList() }
        }
        cache.publish(first, project)
        val second = cache.begin(InspectionOptions.capture(project))
        second.inspect(a.virtualFile, a, setOf("two", "one")) { error("工具顺序不应影响缓存") }
        second.inspect(b.virtualFile, b, setOf("one")) { emptyList() }
        assertEquals(mapOf("language" to 1, "hit" to 1), second.statistics())
    }

    fun testMixedProjectScan() {
        useUtf8Properties()
        val count = 1000
        for (i in 0 until count) {
            // 还原测试项目编码时平台会一次性重新加载全部 Properties 文件。
            val (extension, text) = when (i % 20) {
                in 0..5 -> "yaml" to "title: 软件"
                6 -> "properties" to "title=软件"
                in 7..12 -> "json" to """{"title":"软件"}"""
                else -> "xml" to "<title>软件</title>"
            }
            myFixture.addFileToProject("sample/$i.$extension", text)
        }
        myFixture.addFileToProject("large.yaml", "title: 软件\n#" + "x".repeat(1024 * 1024))
        repeat(2) { pass ->
            val start = System.nanoTime()
            val result = CsleProjectScanner(project).scan()
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            println("Mixed scan ${pass + 1}: ${result.scannedFiles} files in ${elapsedMs} ms, reused ${result.reusedFiles}")
            assertEquals(count, result.items.size)
            assertEquals(count, result.items.map { it.file }.toSet().size)
            assertEquals(1, result.skippedLargeFiles)
        }
    }

    fun testConfigValues() {
        useUtf8Properties()
        myFixture.addFileToProject("a.yml", "title: 软件\nignore: 软件")
        myFixture.addFileToProject("a.properties", "title=网络\nignore=软件")
        CsleSettings.instance.state.excludedYaml = listOf("ignore")
        CsleSettings.instance.state.excludedProperties = listOf("ignore")
        val items = CsleProjectScanner(project).scan().items
        assertEquals(2, items.size)
        assertEquals(setOf("軟體", "網路"), items.map { it.convertedText }.toSet())
    }
}
