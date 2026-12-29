package com.amlzq.csle.inspection

import com.amlzq.csle.inspection.util.CsleContext
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiRecursiveElementVisitor

/** 编辑器由平台分派待检查元素；独立扫描才递归遍历整份文件。 */
abstract class CsleElementInspection : CsleLocalInspectionTool() {
    protected abstract fun createVisitor(
        file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean, report: (ProblemDescriptor) -> Unit,
    ): PsiElementVisitor?

    final override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
        val context = CsleContext.Context(holder.project)
        val visitor = context.runWith {
            createVisitor(holder.file, holder.manager, isOnTheFly, holder::registerProblem)
        } ?: return PsiElementVisitor.EMPTY_VISITOR
        return object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                context.runWith { visitor.visitElement(element) }
            }
        }
    }

    final override fun doCheckFile(
        file: PsiFile,
        manager: InspectionManager,
        isOnTheFly: Boolean
    ): Array<ProblemDescriptor>? {
        val problems = mutableListOf<ProblemDescriptor>()
        val visitor = createVisitor(file, manager, isOnTheFly, problems::add) ?: return null
        visitSubtree(file, visitor)
        return problems.toTypedArray()
    }

    protected fun visitSubtree(root: PsiElement, visitor: PsiElementVisitor) {
        root.accept(object : PsiRecursiveElementVisitor() {
            override fun visitElement(element: PsiElement) {
                super.visitElement(element)
                visitor.visitElement(element)
            }
        })
    }
}
