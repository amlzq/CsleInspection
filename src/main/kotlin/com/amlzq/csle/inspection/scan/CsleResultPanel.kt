package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.util.CsleBundle
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.CheckboxTree
import com.intellij.ui.CheckboxTreeBase.CheckPolicy
import com.intellij.ui.CheckedTreeNode
import com.intellij.ui.JBColor
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.tree.TreeUtil
import java.awt.BorderLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeWillExpandListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

private val whitespace = Regex("\\s+")

/**
 * 扫描结果面板：顶部是工具栏、汇总和 Accept All 按钮，下面是 文件 → 命中 的勾选树。
 * 双击或回车跳转到源码位置；Accept All 只转换已勾选的条目。
 */
class CsleResultPanel(private val project: Project) : JPanel(BorderLayout()) {

    private class FileNode(val file: VirtualFile, val count: Int, val directory: String)

    private val statusLabel = JBLabel(CsleBundle.message("scan.hint")).apply {
        border = JBUI.Borders.empty(4, 8)
    }
    private val acceptButton = JButton().apply {
        addActionListener { acceptAll() }
    }
    internal var checkedCount = 0
        private set

    /** 文件节点联动勾选时同样经过叶节点的 setter，只统计实际发生的变化。 */
    private inner class ItemNode(item: ScanResultItem, checked: Boolean) : CheckedTreeNode(item) {
        init { super.setChecked(checked) }


        override fun setChecked(checked: Boolean) {
            if (isChecked == checked) return
            super.setChecked(checked)
            checkedCount += if (checked) 1 else -1
        }
    }

    /** 未展开时由文件节点统一保存选择状态，展开时才创建叶节点。 */
    private inner class Group(file: VirtualFile, val items: List<ScanResultItem>) :
        CheckedTreeNode(FileNode(file, items.size, displayDirectory(project.basePath, file.parent?.path))) {
        override fun isLeaf() = false

        override fun setChecked(checked: Boolean) {
            if (childCount == 0 && isChecked != checked) {
                checkedCount += if (checked) items.size else -items.size
            }
            super.setChecked(checked)
        }

        fun load() {
            if (childCount == 0) items.forEach { add(ItemNode(it, isChecked)) }
        }
    }

    private val root = CheckedTreeNode()
    private val checkPolicy = CheckPolicy(
        checkChildrenWithCheckedParent = true,
        uncheckChildrenWithUncheckedParent = true,
        checkParentWithCheckedChild = false,
        uncheckParentWithUncheckedChild = true,
    )
    private val tree = CheckboxTree(Renderer(), root, checkPolicy).apply {
        isRootVisible = false
        showsRootHandles = true
        addTreeWillExpandListener(object : TreeWillExpandListener {
            override fun treeWillExpand(event: TreeExpansionEvent) {
                val group = event.path.lastPathComponent as? Group ?: return
                if (group.childCount != 0) return
                group.load()
                (model as DefaultTreeModel).nodesWereInserted(group, IntArray(group.childCount) { it })
            }

            override fun treeWillCollapse(event: TreeExpansionEvent) = Unit
        })
        addCheckboxTreeListener(object : com.intellij.ui.CheckboxTreeListener {
            override fun nodeStateChanged(node: CheckedTreeNode) = updateAcceptButton()
        })
    }

    /** 当前汇总文字，主要给测试用。 */
    val statusText: String get() = statusLabel.text

    init {
        val toolbar = ActionManager.getInstance().createActionToolbar(
            "CsleResultToolbar", DefaultActionGroup(RescanAction(), SelectAllAction(true), SelectAllAction(false)), true
        )
        toolbar.targetComponent = this

        val top = JPanel(BorderLayout())
        top.add(toolbar.component, BorderLayout.WEST)
        top.add(statusLabel, BorderLayout.CENTER)
        top.add(acceptButton, BorderLayout.EAST)
        add(top, BorderLayout.NORTH)
        add(ScrollPaneFactory.createScrollPane(tree), BorderLayout.CENTER)

        tree.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) navigateToSelection()
            }
        })
        tree.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ENTER) navigateToSelection()
            }
        })
        updateAcceptButton()
    }

    fun showResult(result: ScanResult, notice: String? = null) {
        root.removeAllChildren()
        result.groups.forEach { (file, items) ->
            val fileNode = Group(file, items)
            if (result.items.size <= 500) fileNode.load()
            root.add(fileNode)
        }
        checkedCount = result.items.size
        (tree.model as DefaultTreeModel).reload()
        if (result.items.size <= 500) TreeUtil.expandAll(tree)

        val parts = ArrayList<String>()
        notice?.let { parts.add(it) }
        parts.add(
            if (result.items.isEmpty()) CsleBundle.message("scan.empty", result.scannedFiles)
            else CsleBundle.message("scan.status", result.items.size, root.childCount, result.scannedFiles)
        )
        if (result.skippedLanguages.isNotEmpty()) {
            parts.add(CsleBundle.message("scan.skipped.languages", result.skippedLanguages.joinToString(", ")))
        }
        if (result.skippedLargeFiles > 0) {
            parts.add(CsleBundle.message("scan.skipped.large", result.skippedLargeFiles))
        }
        statusLabel.text = parts.joinToString(" ")
        updateAcceptButton()
    }

    /** 已勾选的命中条目。 */
    fun checkedItems(): List<ScanResultItem> {
        val result = ArrayList<ScanResultItem>()
        for (i in 0 until root.childCount) {
            val fileNode = root.getChildAt(i) as Group
            if (fileNode.childCount == 0 && fileNode.isChecked) result.addAll(fileNode.items)
            for (j in 0 until fileNode.childCount) {
                val node = fileNode.getChildAt(j) as CheckedTreeNode
                val item = node.userObject as? ScanResultItem ?: continue
                if (node.isChecked) result.add(item)
            }
        }
        return result
    }

    fun checkAll(checked: Boolean) {
        for (i in 0 until root.childCount) {
            val fileNode = root.getChildAt(i) as CheckedTreeNode
            fileNode.isChecked = checked
            for (j in 0 until fileNode.childCount) (fileNode.getChildAt(j) as CheckedTreeNode).isChecked = checked
        }
        tree.repaint()
        updateAcceptButton()
    }

    private fun updateAcceptButton() {
        val count = checkedCount
        acceptButton.text = CsleBundle.message("accept.button", count)
        acceptButton.isEnabled = count > 0
    }

    private fun acceptAll() {
        val items = checkedItems()
        if (items.isEmpty()) return

        val fileCount = items.map { it.file }.distinct().size
        val answer = Messages.showYesNoDialog(
            project,
            CsleBundle.message("accept.confirm.message", items.size, fileCount, CsleUtils.getQuickFix(project)),
            CsleBundle.message("accept.confirm.title"),
            Messages.getQuestionIcon()
        )
        if (answer != Messages.YES) return

        val result = CsleBatchFixer.apply(project, items)
        val notice = CsleBundle.message("accept.done", result.fixed, result.fixedFiles) +
            if (result.failed.isNotEmpty()) " " + CsleBundle.message("accept.failed", result.failed.size) else ""
        // 先把结果说明显示出来；重扫完成后会带着同一段说明刷新列表
        statusLabel.text = notice
        // 重新扫描：成功的不再出现，失败的仍留在列表里
        CsleScanRunner.start(project, notice)
    }

    private fun navigateToSelection() {
        when (val obj = (tree.lastSelectedPathComponent as? DefaultMutableTreeNode)?.userObject) {
            is ScanResultItem -> OpenFileDescriptor(project, obj.file, obj.startOffset).navigate(true)
            is FileNode -> OpenFileDescriptor(project, obj.file).navigate(true)
        }
    }

    private inner class RescanAction : AnAction(
        CsleBundle.message("action.rescan"), null, AllIcons.Actions.Refresh
    ), DumbAware {
        override fun actionPerformed(e: AnActionEvent) {
            if (!CsleScanRunner.start(project)) CsleNotifications.scanAlreadyRunning(project)
        }
    }

    private inner class SelectAllAction(private val checked: Boolean) : AnAction(
        CsleBundle.message(if (checked) "action.select.all" else "action.select.none"),
        null,
        if (checked) AllIcons.Actions.Selectall else AllIcons.Actions.Unselectall
    ), DumbAware {
        override fun actionPerformed(e: AnActionEvent) = checkAll(checked)
    }

    private class Renderer : CheckboxTree.CheckboxTreeCellRenderer() {
        override fun customizeRenderer(
            tree: JTree, value: Any, selected: Boolean, expanded: Boolean,
            leaf: Boolean, row: Int, hasFocus: Boolean
        ) {
            when (val obj = (value as? DefaultMutableTreeNode)?.userObject) {
                is FileNode -> {
                    textRenderer.icon = obj.file.fileType.icon
                    textRenderer.append(obj.file.name)
                    if (obj.directory.isNotEmpty()) {
                        textRenderer.append("  ${obj.directory}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    }
                    textRenderer.append(
                        "  " + CsleBundle.message("scan.file.count", obj.count), SimpleTextAttributes.GRAYED_ATTRIBUTES
                    )
                }

                is ScanResultItem -> {
                    textRenderer.icon = AllIcons.General.Warning
                    textRenderer.append("${obj.lineNumber}: ", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    textRenderer.append(oneLine(obj.originalText))
                    textRenderer.append("  →  ", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    textRenderer.append(
                        oneLine(obj.convertedText),
                        SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, JBColor.GREEN.darker())
                    )
                }
            }
        }

        private fun oneLine(text: String): String {
            val flat = text.replace(whitespace, " ").trim()
            return if (flat.length > MAX_TEXT) flat.take(MAX_TEXT) + "…" else flat
        }
    }

    private companion object {
        const val MAX_TEXT = 80
    }
}

/** VFS 路径统一使用斜杠。项目外的文件只显示文件名，避免暴露本机目录。 */
internal fun displayDirectory(basePath: String?, parentPath: String?): String {
    if (basePath.isNullOrBlank() || parentPath == null) return ""
    val base = basePath.trimEnd('/')
    if (base.isEmpty() || base.endsWith(':') || !parentPath.startsWith("$base/")) return ""
    val relative = parentPath.substring(base.length + 1)
    return relative.takeUnless { it.startsWith('/') || ".." in it.split('/') }.orEmpty()
}
