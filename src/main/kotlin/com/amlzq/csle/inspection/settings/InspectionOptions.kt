package com.amlzq.csle.inspection.settings

import com.intellij.openapi.project.Project

/** 一次检查的只读快照，同时作为扫描缓存键。排除规则的顺序和非活动词典不影响结果。 */
internal data class InspectionOptions(
    val inspect: String,
    val quickFix: String,
    val checkLiteralExpression: Boolean,
    val checkDocComments: Boolean,
    val dictionary: String,
    private val exclusions: Map<ExcludedTarget, Set<String>>,
) {
    val source = CsleGlyphs.fromLabel(inspect) ?: CsleGlyphs.SIMPLIFIED
    val target = CsleGlyphs.fromLabel(quickFix) ?: CsleGlyphs.SIMPLIFIED

    fun excluded(language: ExcludedTarget) = exclusions.getValue(language)

    companion object {
        fun capture(project: Project?): InspectionOptions = with(CsleSettings.effective(project)) {
            val targetLabel = resolvedQuickFix()
            InspectionOptions(
                resolvedInspect(), targetLabel, checkLiteralExpression, checkDocComments,
                customDictionaryFor(CsleGlyphs.fromLabel(targetLabel) ?: CsleGlyphs.SIMPLIFIED),
                ExcludedTarget.entries.associateWith { it.read(this).toSet() },
            )
        }
    }
}
