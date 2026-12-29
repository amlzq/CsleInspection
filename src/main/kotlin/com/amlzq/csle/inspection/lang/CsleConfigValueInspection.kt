package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.CsleElementInspection
import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.settings.CsleSettings
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiElementVisitor

/** 配置文件只检查值，使用原始文本保留引号、缩进和转义。 */
abstract class CsleConfigValueInspection : CsleElementInspection() {
    protected abstract fun valueOf(element: PsiElement): PsiElement?

    override fun createVisitor(
        file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean, report: (ProblemDescriptor) -> Unit,
    ): PsiElementVisitor? {
        if (!CsleSettings.effective().checkLiteralExpression) return null
        val virtualFile = CsleUtils.getRealVirtualFile(file) ?: return null
        if (!virtualFile.isInLocalFileSystem ||
            !ProjectRootManager.getInstance(file.project).fileIndex.isInContent(virtualFile)) return null

        return object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val value = valueOf(element) ?: return
                val text = value.text
                if (!containsChinese(text) || inExcludedCallExpression(value) || getConvertedText(text) == text) return
                report(manager.createCsleDescriptor(
                    value, CsleUtils.problemDescription(), ConfigValueFix(),
                    ProblemHighlightType.LIKE_UNKNOWN_SYMBOL, isOnTheFly,
                ))
            }
        }
    }
}

private class ConfigValueFix : CsleLocalQuickFix() {
    override val supportsRangeReplacement = true

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement ?: return
        val converted = getConvertedText(element.text)
        if (converted == element.text) return
        WriteCommandAction.runWriteCommandAction(project) {
            val manager = PsiDocumentManager.getInstance(project)
            val document = manager.getDocument(element.containingFile) ?: return@runWriteCommandAction
            val range = element.textRange
            document.replaceString(range.startOffset, range.endOffset, converted)
            manager.commitDocument(document)
        }
    }
}
