package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.CsleElementInspection
import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.settings.ExcludedTarget
import com.amlzq.csle.inspection.util.CsleContext
import com.amlzq.csle.inspection.util.CsleUtils
import com.amlzq.csle.inspection.util.debugPrintln
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiElementVisitor
import org.jetbrains.annotations.NotNull
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.psi.*

/**
 * 汉字检查器：Kotlin。
 *
 * 字符串字面量始终参与检查；KDoc 文档注释是否参与检查由设置中的
 * "Doc comments" 开关控制。排除列表按函数名配置（如 println）。
 */
class CsleKotlinInspection : CsleElementInspection() {

    /**
     * 检查字符表达式是否在用户设置的排除方法中，比如：println
     */
    override fun inExcludedCallExpression(element: PsiElement): Boolean {
        var parent = element.parent
        while (parent != null) {
            val current = parent
            parent = current.parent
            if (current is KtCallExpression) {
                val text = current.calleeExpression?.text ?: continue
                debugPrintln("text=$text isSpecialCallExpression")
                for (functionName in CsleContext.options(element.project).excluded(ExcludedTarget.KOTLIN)) {
                    if (functionName == text || text.contains(".$functionName")) {
                        debugPrintln("$text is on the exclusion list.")
                        return true
                    }
                }
            }
        }
        return false
    }

    override fun createVisitor(
        file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean, report: (ProblemDescriptor) -> Unit,
    ): PsiElementVisitor? {

        if (file !is KtFile) return null

        val virtualFile: VirtualFile? = CsleUtils.getRealVirtualFile(file)
        if (virtualFile == null || !virtualFile.isInLocalFileSystem) return null

        val project: Project = file.getProject()
        if (!ProjectRootManager.getInstance(project).fileIndex.isInContent(virtualFile)) return null

        val settings = CsleContext.options(file.project)
        return object : PsiElementVisitor() {
            override fun visitElement(@NotNull element: PsiElement) {
                if (settings.checkDocComments && element is KDoc) {
                    if (!hasConvertibleChinese(element.text)) return

                    report(
                        manager.createCsleDescriptor(
                            element,
                            CsleUtils.problemDescription(),
                            KotlinDocCommentQuickFix(),
                            ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                            isOnTheFly,
                        )
                    )
                    return
                }

                if (!settings.checkLiteralExpression) return

                // 检查是否是 Kotlin 字符串字面量表达式
                if (element !is KtStringTemplateExpression) return

                // 是否在特殊方法中
                if (inExcludedCallExpression(element)) {
                    return
                }

                if (element.entries.none { it is KtLiteralStringTemplateEntry && hasConvertibleChinese(it.text) }) return

                report(
                    manager.createCsleDescriptor(
                        element,
                        CsleUtils.problemDescription(),
                        KotlinLiteralExpressionQuickFix(),
                        ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                        isOnTheFly,
                    )
                )
            }
        }
    }
}

class KotlinLiteralExpressionQuickFix : CsleLocalQuickFix() {
    internal override fun preview(element: PsiElement): String {
        if (element !is KtStringTemplateExpression) return element.text
        // 只替换文字片段，保留插值、转义、引号及未完成的模板。
        val result = StringBuilder(element.text)
        for (entry in element.entries.reversed()) {
            if (entry !is KtLiteralStringTemplateEntry) continue
            val start = entry.startOffsetInParent
            result.replace(start, start + entry.textLength, getConvertedText(entry.text))
        }
        return result.toString()
    }

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement as? KtStringTemplateExpression ?: return
        val replacement = preview(element)
        if (replacement == element.text) return
        WriteCommandAction.runWriteCommandAction(project) {
            element.replace(KtPsiFactory(project).createExpression(replacement))
        }
    }
}

class KotlinDocCommentQuickFix : CsleLocalQuickFix() {
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        // 使用 WriteCommandAction 确保写操作发生在正确的上下文中
        WriteCommandAction.runWriteCommandAction(project) {
            val element = descriptor.psiElement
            if (element is KDoc) {
                val text = element.text
                val newText = getConvertedText(text)
                // 如果转换前后相同，则不做任何修改
                if (text == newText) return@runWriteCommandAction

                // 使用 KtPsiFactory 创建新的注释节点并替换旧节点
                val newComment = KtPsiFactory(project).createComment(newText)
                element.replace(newComment)
            }
        }
    }
}
