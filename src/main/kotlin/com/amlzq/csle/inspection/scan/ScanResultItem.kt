package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.core.CsleFinding
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.vfs.VirtualFile

/**
 * 扫描结果中的一条命中。
 *
 * [descriptor] 内含对应语言的快速修复，批量接受时直接复用。
 */
class ScanResultItem internal constructor(
    val file: VirtualFile,
    val language: String,
    val lineNumber: Int,
    val startOffset: Int,
    internal val finding: CsleFinding,
    val descriptor: ProblemDescriptor,
) {
    val originalText get() = finding.originalText
    val convertedText get() = finding.convertedText
}

/**
 * 一次扫描的汇总。
 *
 * [skippedLanguages] 是在 Inspections 页被用户禁用、因此被跳过的语言。
 */
class ScanResult(
    val items: List<ScanResultItem>,
    val scannedFiles: Int,
    val skippedLargeFiles: Int,
    val skippedLanguages: List<String>,
    val reusedFiles: Int = 0,
) {
    /** 在扫描线程上准备展示顺序，保留原始 items 顺序供批量修复使用。 */
    internal val groups = items.groupBy {
        ProgressManager.checkCanceled()
        it.file
    }.entries.sortedBy { it.key.path }.map { (file, matches) ->
        ProgressManager.checkCanceled()
        file to matches.sortedBy { it.startOffset }
    }
}
