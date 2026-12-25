package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

/** 全项目扫描：在批量模式（非 on-the-fly）下也能产出与编辑器内一致的结果。 */
class CsleProjectScannerTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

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
            println("Mixed scan ${pass + 1}: ${result.scannedFiles} files in ${elapsedMs} ms")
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
