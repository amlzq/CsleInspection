package com.amlzq.csle.inspection.util

import com.amlzq.csle.inspection.settings.CsleGlyphs
import com.intellij.openapi.components.Service

/** 只保留当前项目正在使用的转换配置。旧任务完成后仍只写入自己的缓存。 */
@Service(Service.Level.PROJECT)
internal class CsleConversionCache {
    private var current: Conversion? = null

    @Synchronized
    fun forSettings(source: CsleGlyphs, target: CsleGlyphs, dictionary: String): Conversion {
        current?.let {
            if (it.source == source && it.target == target && it.dictionary == dictionary) return it
        }
        return Conversion(source, target, dictionary).also { current = it }
    }

    class Conversion(val source: CsleGlyphs, val target: CsleGlyphs, val dictionary: String) {
        private val results = TextResults()
        private val converter by lazy { CsleCustomDictionary.compile(target, source, dictionary) }

        fun convert(text: String): String = results.getOrCompute(text) {
            converter?.invoke(text) ?: CsleUtils.convertBuiltIn(text, source, target)
        }
    }
}

/** 只在访问 LRU 时持锁，避免耗时转换阻塞其他文本的缓存命中。 */
internal class TextResults(private val capacity: Int = 2048) {
    private val entries = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > capacity
    }

    fun getOrCompute(text: String, compute: () -> String): String {
        if (text.length > MAX_LENGTH) return compute()
        synchronized(entries) { entries[text]?.let { return it } }
        val result = compute()
        if (result.length <= MAX_LENGTH) synchronized(entries) { entries[text] = result }
        return result
    }

    private companion object {
        const val MAX_LENGTH = 256
    }
}
