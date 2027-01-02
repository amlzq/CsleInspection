package com.amlzq.csle.inspection.settings

import com.amlzq.csle.inspection.util.CsleBundle
import kotlin.reflect.KMutableProperty1

/** 枚举名和属性名分别对应上次编辑的目标与已有的 XML 配置字段。 */
internal enum class ExcludedTarget(private val property: KMutableProperty1<CsleSettings, List<String>>) {
    CSS(CsleSettings::excludedCss),
    DART(CsleSettings::excludedDart),
    HTML(CsleSettings::excludedHtml),
    JAVA(CsleSettings::excludedJava),
    JSON(CsleSettings::excludedJson),
    JS_TS(CsleSettings::excludedJs),
    KOTLIN(CsleSettings::excludedKotlin),
    PHP(CsleSettings::excludedPhp),
    PROPERTIES(CsleSettings::excludedProperties),
    PYTHON(CsleSettings::excludedPython),
    XML(CsleSettings::excludedXml),
    YAML(CsleSettings::excludedYaml);

    val hintKey get() = "excluded.label.part2.${name.lowercase()}"

    fun read(state: CsleSettings): List<String> = property.get(state)

    fun write(state: CsleSettings, rules: List<String>) = property.set(state, rules.toList())

    override fun toString(): String = CsleBundle.message("target.language.${name.lowercase()}")
}
