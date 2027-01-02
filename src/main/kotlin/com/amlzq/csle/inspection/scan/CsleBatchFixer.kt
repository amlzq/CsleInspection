package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.util.CsleBundle
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.CommandProcessor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.ReadonlyStatusHandler
import com.intellij.psi.PsiDocumentManager

/** 批量转换的结果：[fixed] 处已转换，[failed] 是未能转换的条目（元素失效、文件只读等）。 */
class BatchFixResult(val fixed: Int, val fixedFiles: Int, val failed: List<ScanResultItem>)

/**
 * 批量接受：复用每条结果自带的快速修复，把一批转换合并为一次 Undo。
 *
 * 每个文件内按偏移量从后往前处理，避免前面的替换改变后面元素的位置。
 * 快速修复自身带有 WriteCommandAction，嵌套在外层命令里时并入同一个撤销步骤。
 * 必须在 EDT 调用。
 */
object CsleBatchFixer {

    fun apply(project: Project, items: List<ScanResultItem>): BatchFixResult {
        ApplicationManager.getApplication().assertIsDispatchThread()

        val failed = ArrayList<ScanResultItem>()
        val byFile = items.groupBy { it.file }

        val status = ReadonlyStatusHandler.getInstance(project).ensureFilesWritable(byFile.keys)
        val readonly = status.readonlyFiles.toSet()

        var fixed = 0
        val fixedFiles = HashSet<Any>()
        CommandProcessor.getInstance().executeCommand(project, {
            for ((file, fileItems) in byFile) {
                if (file in readonly) {
                    failed.addAll(fileItems)
                    continue
                }
                val sorted = fileItems.sortedByDescending { it.startOffset }
                if (sorted.size > 1 && replaceRanges(project, sorted)) {
                    fixed += sorted.size
                    fixedFiles.add(file)
                    continue
                }
                for (item in sorted) {
                    if (applyOne(project, item)) {
                        fixed++
                        fixedFiles.add(file)
                    } else {
                        failed.add(item)
                    }
                }
            }
        }, CsleBundle.message("batch.command.name"), null)

        return BatchFixResult(fixed, fixedFiles.size, failed)
    }

    /** 所有范围在写入前一次性校验；重叠、过期或混合类型退回逐项修复。 */
    private fun replaceRanges(project: Project, items: List<ScanResultItem>): Boolean {
        val file = items.first().file
        if (!file.isValid) return false
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
        val manager = PsiDocumentManager.getInstance(project)
        if (!manager.isCommitted(document) || !document.isWritable) return false
        var limit = document.textLength
        for (item in items) {
            val descriptor = item.descriptor
            val fix = descriptor.fixes?.filterIsInstance<CsleLocalQuickFix>()?.firstOrNull() ?: return false
            if (!fix.supportsRangeReplacement) return false
            val element = descriptor.psiElement ?: return false
            if (!element.isValid || element.containingFile.virtualFile != file) return false
            val range = element.textRange
            if (range.startOffset != item.startOffset || range.endOffset > limit ||
                range.length != item.originalText.length || element.text != item.originalText ||
                document.getText(range) != item.originalText || document.getRangeGuard(
                    range.startOffset,
                    range.endOffset
                ) != null ||
                fix.finding(element) != item.finding
            ) return false
            limit = range.startOffset
        }
        ApplicationManager.getApplication().runWriteAction {
            try {
                for (item in items) {
                    document.replaceString(
                        item.startOffset,
                        item.startOffset + item.originalText.length,
                        item.convertedText
                    )
                }
            } finally {
                manager.commitDocument(document)
            }
        }
        return true
    }

    private fun applyOne(project: Project, item: ScanResultItem): Boolean {
        val descriptor = item.descriptor
        val element = descriptor.psiElement ?: return false
        if (!element.isValid || element.containingFile.virtualFile != item.file ||
            element.text != item.originalText) return false
        val document = FileDocumentManager.getInstance().getDocument(item.file) ?: return false
        if (!document.isWritable || !PsiDocumentManager.getInstance(project).isCommitted(document)) return false
        val range = element.textRange
        if (document.getRangeGuard(range.startOffset, range.endOffset) != null) return false
        val fix = descriptor.fixes?.filterIsInstance<CsleLocalQuickFix>()?.firstOrNull() ?: return false
        return try {
            // 配置或词典在扫描后可能已更改；不能写入用户未预览的内容。
            if (fix.finding(element) != item.finding) return false
            val before = document.modificationStamp
            fix.applyFix(project, descriptor)
            document.modificationStamp != before
        } catch (e: ProcessCanceledException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }
}
