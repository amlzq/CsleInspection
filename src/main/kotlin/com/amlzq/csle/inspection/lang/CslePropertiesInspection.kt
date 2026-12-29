package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.lang.properties.parsing.PropertiesTokenTypes
import com.intellij.lang.properties.psi.Property
import com.intellij.psi.PsiElement

class CslePropertiesInspection : CsleConfigValueInspection() {
    override fun valueOf(element: PsiElement): PsiElement? {
        if (element !is Property) return null
        return element.node.findChildByType(PropertiesTokenTypes.VALUE_CHARACTERS)?.psi
    }

    override fun inExcludedCallExpression(element: PsiElement): Boolean {
        val key = (element.parent as? Property)?.unescapedKey ?: return false
        return key in CsleSettings.effective().excludedProperties
    }
}
