package com.amlzq.csle.inspection.util

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.amlzq.csle.inspection.settings.CsleGlyphs
import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.openapi.components.service

class CsleConversionCacheTest : CsleBasePlatformTest() {
    fun testLruAndLengthLimits() {
        val results = TextResults(2)
        var calls = 0
        fun convert(text: String) = results.getOrCompute(text) { calls++; text }
        listOf("甲", "乙", "甲", "丙", "甲", "乙").forEach { convert(it) }
        assertEquals(4, calls)
        repeat(2) { convert("字".repeat(257)) }
        assertEquals(6, calls)
        repeat(2) { results.getOrCompute("长") { calls++; "字".repeat(257) } }
        assertEquals(8, calls)
    }

    fun testSettingsAndDictionaryReplaceCache() {
        val cache = project.service<CsleConversionCache>()
        val source = CsleGlyphs.SIMPLIFIED
        val target = CsleGlyphs.TAIWAN
        val first = cache.forSettings(source, target, "")
        assertSame(first, cache.forSettings(source, target, ""))
        assertNotSame(first, cache.forSettings(CsleGlyphs.HONGKONG, target, ""))
        val state = CsleSettings.effective(project)
        val previous = state.customDictionaries
        try {
            state.customDictionaries = mutableMapOf(target.name to "软件\t甲")
            assertEquals("甲", CsleUtils.getConvertedText("软件", project))
            state.customDictionaries[target.name] = "软件\t乙"
            assertEquals("乙", CsleUtils.getConvertedText("软件", project))
            state.customDictionaries.clear()
            assertEquals("軟體", CsleUtils.getConvertedText("软件", project))
            state.quickFix = CsleGlyphs.TRADITIONAL.label
            assertEquals("軟件", CsleUtils.getConvertedText("软件", project))
        } finally {
            state.customDictionaries = previous
        }
    }
}
