package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.settings.CsleSettings
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.openapi.components.Service
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.LongAdder

/** 仅发布完整扫描的索引。弱引用不延长面板中描述符和 PSI 的生命周期。 */
@Service(Service.Level.PROJECT)
internal class CsleScanCache {
    private class Snapshot(val key: SettingsKey, val entries: Map<VirtualFile, Entry>)
    @Volatile private var previous: Snapshot? = null

    fun begin(project: Project): Round {
        val key = settingsKey(project)
        val snapshot = previous
        return Round(key, snapshot?.takeIf { it.key == key }?.entries.orEmpty(),
            when {
                snapshot == null -> "cold"
                snapshot.key != key -> "settings"
                else -> "new"
            })
    }

    fun publish(round: Round, project: Project) {
        if (round.key == settingsKey(project)) {
            previous = Snapshot(round.key, round.entries)
        } else {
            round.record("settingsChangedDuringScan")
        }
    }

    data class SettingsKey(
        val source: String,
        val target: String,
        val literals: Boolean,
        val comments: Boolean,
        val dictionary: String,
        val exclusions: List<Set<String>>,
    )

    private fun settingsKey(project: Project) = with(CsleSettings.effective(project)) {
        SettingsKey(
            resolvedInspect(), resolvedQuickFix(), checkLiteralExpression, checkDocComments,
            customDictionaryFor(CsleUtils.getQuickFixGlyphs(project)),
            listOf(
                excludedJava, excludedKotlin, excludedJs, excludedPhp, excludedPython, excludedDart,
                excludedHtml, excludedCss, excludedXml, excludedJson, excludedYaml, excludedProperties,
            ).map { it.toSet() },
        )
    }

    class Round(val key: SettingsKey, private val old: Map<VirtualFile, Entry>, private val missing: String) {
        val entries = HashMap<VirtualFile, Entry>()
        private var referenceCount = 0
        private val counts = ConcurrentHashMap<String, LongAdder>()
        val reused get() = counts["hit"]?.toInt() ?: 0
        val hasPrevious get() = old.isNotEmpty()

        fun record(reason: String) = counts.computeIfAbsent(reason) { LongAdder() }.increment()
        fun statistics() = counts.mapValues { it.value.toInt() }

        fun inspect(
            file: VirtualFile, psi: PsiFile, tools: Set<String>, inspect: () -> List<ScanResultItem>,
        ): List<ScanResultItem> {
            val entry = old[file]
            if (entry == null) record(missing)
            val hits = entry?.restore(file, psi, tools, this)
            if (hits != null) record("hit")
            val items = hits ?: inspect()
            // PSI 遍历和转换都在锁外；只对容量检查及写入加锁。
            val next = if (hits != null) entry else Entry(file, psi, tools, items)
            synchronized(entries) {
                if (entries.size < MAX_FILES && referenceCount + items.size <= MAX_REFERENCES) {
                    entries[file] = next
                    referenceCount += items.size
                } else record("capacity")
            }
            return items
        }
    }

    private companion object {
        const val MAX_FILES = 20_000
        const val MAX_REFERENCES = 50_000
    }

    class Entry(file: VirtualFile, psi: PsiFile, private val tools: Set<String>, items: List<ScanResultItem>) {
        private val url = file.url
        private val stamp = file.modificationStamp
        private val psiStamp = psi.modificationStamp
        private val base = psi.language.id
        private val languages = psi.viewProvider.languages.mapTo(mutableSetOf()) { it.id }
        private val references = items.map { WeakReference(it) }

        fun restore(file: VirtualFile, psi: PsiFile, active: Set<String>, round: Round): List<ScanResultItem>? {
            fun miss(reason: String): Nothing? {
                round.record(reason)
                return null
            }
            if (file.url != url) return miss("moved")
            if (tools != active || base != psi.language.id ||
                languages != psi.viewProvider.languages.mapTo(mutableSetOf()) { it.id }) return miss("language")
            if (file.modificationStamp != stamp) return miss("vfs")
            if (psi.modificationStamp != psiStamp) return miss("psi")
            return references.map {
                ProgressManager.checkCanceled()
                val item = it.get() ?: return miss("collected")
                val element = item.descriptor.psiElement ?: return miss("descriptor")
                if (!element.isValid || element.textRange.startOffset != item.startOffset ||
                    element.text != item.originalText) return miss("element")
                item
            }
        }
    }
}
