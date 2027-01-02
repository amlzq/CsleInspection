package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.settings.ExcludedTarget
import com.amlzq.csle.inspection.util.CsleContext
import com.intellij.psi.PsiElement
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLScalar

class CsleYamlInspection : CsleConfigValueInspection() {
    override fun valueOf(element: PsiElement): PsiElement? {
        if (element !is YAMLScalar || element.tag != null || element.text.startsWith('&')) return null
        // 复杂键也可能包含标量，逐层确认位于值一侧。
        var child: PsiElement = element
        while (true) {
            val parent = child.parent ?: return element
            if (parent is YAMLKeyValue && parent.value != child) return null
            child = parent
        }
    }

    override fun inExcludedCallExpression(element: PsiElement): Boolean {
        val excluded = CsleContext.options(element.project).excluded(ExcludedTarget.YAML)
        if (excluded.isEmpty()) return false
        val keys = generateSequence(element.parent) { it.parent }
            .filterIsInstance<YAMLKeyValue>().map { it.keyText }.toList()
        if (keys.isEmpty()) return false
        return keys.first() in excluded || keys.asReversed().joinToString(".") in excluded
    }
}
