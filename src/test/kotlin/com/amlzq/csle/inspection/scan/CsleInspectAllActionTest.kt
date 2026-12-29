package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.ui.CheckboxTree
import com.intellij.ui.CheckedTreeNode
import com.intellij.util.ui.UIUtil
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class CsleInspectAllActionTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

    fun testActionRegisteredUnderToolsMenu() {
        val manager = ActionManager.getInstance()
        assertNotNull(manager.getAction("Csle.InspectAllFiles"))
        val group = manager.getAction("Csle.ToolsGroup")
        assertNotNull(group)
        assertEquals("Chinese Expression Inspection", group.templatePresentation.text)
        assertEquals("Inspect All Files", manager.getAction("Csle.InspectAllFiles").templatePresentation.text)
    }

    fun testPanelShowsStatus() {
        myFixture.addFileToProject("A.java", "public class A { String a = \"软件\"; }")
        val result = CsleProjectScanner(project).scan()
        val panel = CsleResultPanel(project)
        panel.showResult(result)
        assertTrue(panel.statusText, panel.statusText.contains("Found 1 occurrence(s) in 1 file(s)"))
        assertEquals(1, panel.checkedItems().size)
        assertEquals(1, panel.checkedCount)
        panel.checkAll(false)
        panel.checkAll(false)
        assertEquals(0, panel.checkedCount)
        assertTrue(panel.checkedItems().isEmpty())
        panel.checkAll(true)
        assertEquals(1, panel.checkedCount)
        panel.showResult(result)
        assertEquals(panel.checkedItems().size, panel.checkedCount)
    }

    fun testLargeGroupLoadsOnExpansionAndPreservesSelection() {
        myFixture.addFileToProject("a.json", """["软件"]""")
        val item = CsleProjectScanner(project).scan().items.single()
        val panel = CsleResultPanel(project)
        panel.showResult(ScanResult(List(501) { item }, 1, 0, emptyList()))
        val tree = UIUtil.findComponentOfType(panel, CheckboxTree::class.java)!!
        val group = tree.getPathForRow(0).lastPathComponent as CheckedTreeNode
        assertEquals(0, group.childCount)
        assertEquals(501, panel.checkedItems().size)
        tree.setNodeState(group, false)
        assertEquals(0, panel.checkedCount)
        assertTrue(panel.checkedItems().isEmpty())
        tree.expandRow(0)
        assertEquals(501, group.childCount)
        assertEquals(502, tree.rowCount)
        assertTrue(panel.checkedItems().isEmpty())
        tree.setNodeState(group.getChildAt(0) as CheckedTreeNode, true)
        assertEquals(1, panel.checkedCount)
        assertEquals(1, panel.checkedItems().size)
        panel.checkAll(true)
        assertEquals(501, panel.checkedCount)
    }

    fun testResultDirectoryHidesLocalPaths() {
        val base = "/Users/example/project"
        assertEquals("src/main", displayDirectory(base, "$base/src/main"))
        assertEquals("src", displayDirectory("C:/Users/example/project/", "C:/Users/example/project/src"))
        assertEquals("", displayDirectory(base, base))
        assertEquals("", displayDirectory(base, "${base}-other/src"))
        assertEquals("", displayDirectory(base, "$base/../private"))
        assertEquals("", displayDirectory(null, "$base/src"))
        assertEquals("", displayDirectory("/", "$base/src"))
        assertEquals("", displayDirectory(base, null))
    }
}
