package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.CsleElementInspection
import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.settings.ExcludedTarget
import com.amlzq.csle.inspection.util.CsleContext
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.annotations.NotNull

/**
 * 汉字检查器：JSON 和 JSONC。
 *
 * 检查字符串值中的汉字；排除列表按字段名或字段路径配置。
 */
class CsleJsonInspection : CsleElementInspection() {

    override fun inExcludedCallExpression(element: PsiElement): Boolean {
        val excluded = CsleContext.options(element.project).excluded(ExcludedTarget.JSON)
        if (excluded.isEmpty()) return false

        val property = PsiTreeUtil.getParentOfType(element, JsonProperty::class.java, false) ?: return false
        val name = property.name
        if (excluded.contains(name)) return true

        val path = buildPropertyPath(property)
        return path.isNotEmpty() && excluded.contains(path)
    }

    private fun buildPropertyPath(property: JsonProperty): String {
        val parts = ArrayList<String>()
        var current: JsonProperty? = property
        while (current != null) {
            val name = current.name
            if (name.isNotBlank()) {
                parts.add(name)
            }
            current = PsiTreeUtil.getParentOfType(current.parent, JsonProperty::class.java, true)
        }
        if (parts.isEmpty()) return ""
        parts.reverse()
        return parts.joinToString(".")
    }

    override fun createVisitor(
        file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean, report: (ProblemDescriptor) -> Unit,
    ): PsiElementVisitor? {

        if (file !is JsonFile) return null

        val virtualFile: VirtualFile? = CsleUtils.getRealVirtualFile(file)
        if (virtualFile == null || !virtualFile.isInLocalFileSystem) return null

        val project: Project = file.project
        if (!ProjectRootManager.getInstance(project).fileIndex.isInContent(virtualFile)) return null

        if (!CsleContext.options(file.project).checkLiteralExpression) return null

        return object : PsiElementVisitor() {
            override fun visitElement(@NotNull element: PsiElement) {
                if (element !is JsonStringLiteral) return
                if ((element.parent as? JsonProperty)?.nameElement === element) return
                if (inExcludedCallExpression(element)) return

                if (!hasConvertibleChinese(element.text)) return

                report(
                    manager.createCsleDescriptor(
                        element,
                        CsleUtils.problemDescription(),
                        JsonStringLiteralQuickFix(),
                        ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                        isOnTheFly,
                    )
                )
            }
        }
    }
}

class JsonStringLiteralQuickFix : CsleLocalQuickFix() {
    override val supportsRangeReplacement = true

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement as? JsonStringLiteral ?: return
        val newText = getConvertedText(element.text)
        if (newText == element.text) return

        // 只替换值的文本范围，保留原有格式和注释。
        WriteCommandAction.runWriteCommandAction(project) {
            val document = PsiDocumentManager.getInstance(project).getDocument(element.containingFile)
                ?: return@runWriteCommandAction
            val range = element.textRange
            document.replaceString(range.startOffset, range.endOffset, newText)
            PsiDocumentManager.getInstance(project).commitDocument(document)
        }
    }
}
