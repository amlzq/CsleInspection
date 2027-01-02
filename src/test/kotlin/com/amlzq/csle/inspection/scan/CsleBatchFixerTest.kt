package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class CsleBatchFixerTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

    private val source = "public class A {\n" +
        "    String a = \"软件\";\n" +
        "    String b = \"软件\" + \"硬盘\";\n" +
        "}"

    fun testDictionaryPreviewAndWriteAgreeAcrossLanguages() {
        useUtf8Properties()
        val sources = mapOf(
            "A.java" to "class A { String s = \"软件\"; }",
            "a.kt" to "val s = \"软件\"",
            "a.js" to "const s = \"软件\";",
            "a.py" to "s = '软件'",
            "a.php" to "<?php echo '软件';",
            "a.dart" to "const s = '软件';",
            "a.css" to "p::before { content: \"软件\"; }",
            "a.html" to "<p>软件</p>",
            "a.xml" to "<title>软件</title>",
            "a.json" to """{"title":"软件"}""",
            "a.yaml" to "title: 软件",
            "a.properties" to "title=软件",
        )
        val files = sources.mapValues { (name, text) -> myFixture.addFileToProject(name, text) }
        val settings = CsleSettings.effective(project)
        val previous = settings.customDictionaries
        try {
            settings.customDictionaries = mutableMapOf("TAIWAN" to "软件\t程式")
            val scanner = CsleProjectScanner(project)
            val items = scanner.scan().items
            assertEquals(sources.keys.sorted(), items.map { it.file.name }.sorted())
            for (item in items) {
                assertEquals(item.file.name, item.originalText.replace("软件", "程式"), item.convertedText)
            }
            val result = CsleBatchFixer.apply(project, items)
            assertEquals(result.failed.map { it.file.name }.toString(), sources.size, result.fixed)
            for ((name, file) in files) {
                assertEquals(name, sources.getValue(name).replace("软件", "程式"), file.text)
            }
            assertTrue(scanner.scan().items.isEmpty())
        } finally {
            settings.customDictionaries = previous
        }
    }

    fun testAcceptAllConvertsEveryOccurrence() {
        val psi = myFixture.addFileToProject("A.java", source)
        val items = CsleProjectScanner(project).scan().items
        assertEquals(3, items.size)

        val result = CsleBatchFixer.apply(project, items)

        assertEquals(3, result.fixed)
        assertTrue(result.failed.isEmpty())
        val text = psi.viewProvider.document!!.text
        assertFalse(text, text.contains("软件"))
        assertTrue(text, text.contains("軟體") || text.contains("軟件"))
        assertTrue(CsleProjectScanner(project).scan().items.isEmpty())
    }

    fun testJsoncPreservesKeysCommentsAndExcludedValues() {
        CsleSettings.effective(project).excludedJson = listOf("网络", "软件.skip")
        val source = """
            {
              // 软件
              "软件": {"skip": "软件", "网络": "软件", "软件": ["软件"]},
              "skip": "网络"
            }
        """.trimIndent()
        val file = myFixture.addFileToProject("config.jsonc", source)
        val scanner = CsleProjectScanner(project)
        val items = scanner.scan().items
        assertEquals(2, items.size)
        assertEquals(2, CsleBatchFixer.apply(project, items).fixed)
        val expected = """
            {
              // 软件
              "软件": {"skip": "软件", "网络": "软件", "软件": ["軟體"]},
              "skip": "網路"
            }
        """.trimIndent()
        assertEquals(expected, file.text)
        assertTrue(scanner.scan().items.isEmpty())
    }

    fun testConfigValuesAcrossFiles() {
        useUtf8Properties()
        val yaml = myFixture.addFileToProject("app.yaml", "软件: [软件, '网络'] # 软件")
        val properties = myFixture.addFileToProject("app.properties", "软件=软件 {0}\\n\nkey=网络")
        val result = CsleBatchFixer.apply(project, CsleProjectScanner(project).scan().items)
        assertEquals(4, result.fixed)
        assertTrue(result.failed.isEmpty())
        assertEquals("软件: [軟體, '網路'] # 软件", yaml.text)
        assertEquals("软件=軟體 {0}\\n\nkey=網路", properties.text)
    }

    fun testOnlyGivenItemsAreConverted() {
        val psi = myFixture.addFileToProject("A.java", source)
        val items = CsleProjectScanner(project).scan().items
        val result = CsleBatchFixer.apply(project, items.take(1))

        assertEquals(1, result.fixed)
        assertEquals(2, CsleProjectScanner(project).scan().items.size)
        assertTrue(psi.viewProvider.document!!.text.contains("软件"))
    }

    fun testStaleItemIsReportedAsFailed() {
        val psi = myFixture.addFileToProject("A.java", source)
        val items = CsleProjectScanner(project).scan().items
        // 扫描之后文件被改动：第一条的文本已经变了
        val doc = psi.viewProvider.document!!
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            val offset = doc.text.indexOf("\"软件\"")
            doc.replaceString(offset, offset + 4, "\"别的\"")
            com.intellij.psi.PsiDocumentManager.getInstance(project).commitDocument(doc)
        }
        val result = CsleBatchFixer.apply(project, items)
        assertEquals(2, result.fixed)
        assertEquals(1, result.failed.size)
        assertTrue(doc.text.contains("别的"))
    }

    fun testChangedDictionaryInvalidatesSingleAndGroupedFixes() {
        val psi = myFixture.addFileToProject("A.java", source)
        val items = CsleProjectScanner(project).scan().items.filter { "软件" in it.originalText }
        assertEquals(2, items.size)
        val settings = CsleSettings.instance.state
        val previous = settings.customDictionaries
        try {
            settings.customDictionaries = mutableMapOf("TAIWAN" to "软件\t甲")
            for (selection in listOf(items.take(1), items)) {
                val result = CsleBatchFixer.apply(project, selection)
                assertEquals(0, result.fixed)
                assertEquals(selection.size, result.failed.size)
                assertEquals(source, psi.text)
            }
        } finally {
            settings.customDictionaries = previous
        }
    }

    fun testKotlinPreviewPreservesInterpolatedIdentifier() {
        val psi = myFixture.addFileToProject("A.kt", "fun f(软件: String) = \"软件\$软件\"")
        val item = CsleProjectScanner(project).scan().items.single()
        assertEquals("\"軟體\$软件\"", item.convertedText)
        assertEquals(1, CsleBatchFixer.apply(project, listOf(item)).fixed)
        assertEquals("fun f(软件: String) = " + item.convertedText, psi.text)
        assertTrue(CsleProjectScanner(project).scan().items.isEmpty())
    }

    fun testHtmlPreviewPreservesComment() {
        val psi = myFixture.addFileToProject("A.html", "<p>软件<!-- 软件 -->网络</p>")
        val items = CsleProjectScanner(project).scan().items
        assertTrue(items.isNotEmpty())
        assertFalse(items.any { "<!-- 軟體 -->" in it.convertedText })
        assertEquals(items.size, CsleBatchFixer.apply(project, items).fixed)
        assertEquals("<p>軟體<!-- 软件 -->網路</p>", psi.text)
    }

    fun testFixReturningWithoutWritingIsNotCounted() {
        myFixture.addFileToProject("A.java", source)
        val item = CsleProjectScanner(project).scan().items.first()
        var invoked = false
        val noOp = object : CsleLocalQuickFix() {
            override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
                invoked = true
            }
        }
        val descriptor = InspectionManager.getInstance(project).createProblemDescriptor(
            item.descriptor.psiElement!!, "test", true, arrayOf(noOp), ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
        )
        val pending = ScanResultItem(item.file, item.language, item.lineNumber, item.startOffset, item.finding, descriptor)
        val result = CsleBatchFixer.apply(project, listOf(pending))
        assertTrue(invoked)
        assertEquals(0, result.fixed)
        assertEquals(0, result.fixedFiles)
        assertEquals(listOf(pending), result.failed)
    }

    fun testSingleUndoRevertsWholeBatch() {
        val psi = myFixture.addFileToProject("A.java", source)
        myFixture.openFileInEditor(psi.virtualFile)
        val items = CsleProjectScanner(project).scan().items
        CsleBatchFixer.apply(project, items)
        val doc = psi.viewProvider.document!!
        assertFalse(doc.text.contains("软件"))

        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(psi.virtualFile)
        val undo = UndoManager.getInstance(project)
        assertTrue(undo.isUndoAvailable(editor))
        undo.undo(editor)
        assertEquals(source, doc.text)
    }
}
