package com.amlzq.csle.inspection.core

import com.amlzq.csle.inspection.settings.CsleGlyphs
import com.github.houbb.opencc4j.util.ZhConverterUtil
import com.github.houbb.opencc4j.util.ZhHkConverterUtil
import com.github.houbb.opencc4j.util.ZhTwConverterUtil

/** 内置字形转换策略，不读取项目或线程上下文。 */
internal object CsleConverter {
    // Opencc4j 保留“乾”以兼容乾隆、乾坤。只补充读作 gān 的明确词组。
    val simplifiedPhrases = mapOf(
        "乾杯" to "干杯", "乾燥" to "干燥", "乾淨" to "干净",
        "乾洗" to "干洗", "餅乾" to "饼干", "乾旱" to "干旱",
    )

    private fun normalizeSimplifiedPhrases(text: String): String {
        if ('乾' !in text) return text
        return simplifiedPhrases.entries.fold(text) { result, (key, value) -> result.replace(key, value) }
    }

    internal fun convertBuiltIn(text: String, source: CsleGlyphs, glyphs: CsleGlyphs): String {
        if (glyphs == CsleGlyphs.SIMPLIFIED) {
            return toSimple(source, normalizeSimplifiedPhrases(text))
        }
        return toTraditional(glyphs, if (isTraditionalPivot(source, glyphs)) toSimple(source, text) else text)
    }

    /**
     * 繁体之间互转（台湾、香港、繁体两两之间）：Opencc4j 只有“简→繁”“繁→简”，
     * 直接把繁体交给 toTraditional 基本不会变化，所以先按源字形转成简体，再转成目标繁体。
     */
    internal fun isTraditionalPivot(source: CsleGlyphs, target: CsleGlyphs): Boolean =
        source != CsleGlyphs.SIMPLIFIED && target != CsleGlyphs.SIMPLIFIED && source != target

    /** 按源字形转简体：台湾/香港用词（網路、軟體、滑鼠）只有地区词典才会转成大陆用词 */
    internal fun toSimple(source: CsleGlyphs, text: String): String = when (source) {
        CsleGlyphs.TAIWAN -> ZhTwConverterUtil.toSimple(text)
        CsleGlyphs.HONGKONG -> ZhHkConverterUtil.toSimple(text)
        CsleGlyphs.SIMPLIFIED, CsleGlyphs.TRADITIONAL -> ZhConverterUtil.toSimple(text)
    }

    private fun toTraditional(target: CsleGlyphs, text: String): String = when (target) {
        CsleGlyphs.TAIWAN -> ZhTwConverterUtil.toTraditional(text)
        CsleGlyphs.HONGKONG -> ZhHkConverterUtil.toTraditional(text)
        CsleGlyphs.SIMPLIFIED, CsleGlyphs.TRADITIONAL -> ZhConverterUtil.toTraditional(text)
    }
}
