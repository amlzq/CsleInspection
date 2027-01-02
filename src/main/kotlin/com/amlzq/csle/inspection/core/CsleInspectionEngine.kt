package com.amlzq.csle.inspection.core

internal data class CsleFinding(val originalText: String, val convertedText: String) {
    companion object {
        fun changed(original: String, converted: String): CsleFinding? =
            if (original == converted) null else CsleFinding(original, converted)
    }
}

/** 筛选只决定是否需要转换，词典匹配和差异比较始终使用待写回的原文。 */
internal class CsleInspectionEngine(
    private val containsSource: (String) -> Boolean,
    private val convert: (String) -> String,
) {
    fun inspect(text: String): CsleFinding? {
        if (text.all { it.code < 128 } || !containsSource(text)) return null
        return CsleFinding.changed(text, convert(text))
    }
}
