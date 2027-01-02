package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleLocalInspectionTool
import com.amlzq.csle.inspection.CsleLocalQuickFix
import com.amlzq.csle.inspection.util.CsleContext
import com.intellij.codeInsight.daemon.HighlightDisplayKey
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionEP
import com.intellij.lang.Language
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.ThrowableComputable
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.profile.codeInspection.InspectionProjectProfileManager
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * 全项目扫描：对项目内容根下的每个文件，运行已注册的汉字检查器，收集命中。
 *
 * 不重复实现检查逻辑，排除列表、文档注释开关、简繁共用字过滤等全部沿用检查器本身。
 * 应在后台线程调用；每个文件单独占用一次读锁，扫描过程中不会长时间阻塞写操作。
 */
class CsleProjectScanner(private val project: Project) {

    /** 超过该大小的文件不扫描（字节）。 */
    private val maxFileSize = 1024 * 1024

    private class ToolEntry(val ep: LocalInspectionEP, val language: Language) {
        val id = language.id + "/" + ep.implementationClass
        val tool by lazy { ep.instantiateTool() as? CsleLocalInspectionTool }
    }

    fun scan(indicator: ProgressIndicator? = null): ScanResult {
        indicator?.checkCanceled()
        val skippedLanguages = linkedSetOf<String>()
        val tools = collectTools(skippedLanguages)
        val cache = project.service<CsleScanCache>()
        // 工作线程共享同一份配置；只在同步读操作期间绑定上下文。
        val inspection = CsleContext.Context(project)
        val round = cache.begin(inspection.options)

        indicator?.isIndeterminate = false
        val files = ArrayList<VirtualFile>()
        readAction {
            ProjectFileIndex.getInstance(project).iterateContent { file ->
                ProgressManager.checkCanceled()
                if (!file.isDirectory && file.isInLocalFileSystem) files.add(file)
                true
            }
        }

        val manager = InspectionManager.getInstance(project)
        val results = arrayOfNulls<List<ScanResultItem>>(files.size)
        val next = AtomicInteger()
        val skippedLarge = AtomicInteger()
        var lastUpdate = System.nanoTime() - UPDATE_INTERVAL_NS

        fun worker(reportProgress: Boolean, context: CoroutineContext = EmptyCoroutineContext) {
            while (true) {
                context.ensureActive()
                val index = next.getAndIncrement()
                if (index >= files.size) break
                val file = files[index]
                ProgressManager.checkCanceled()
                indicator?.checkCanceled()
                if (reportProgress && indicator != null) {
                    val now = System.nanoTime()
                    if (now - lastUpdate >= UPDATE_INTERVAL_NS) {
                        lastUpdate = now
                        indicator.text2 = file.name
                        indicator.fraction = index.toDouble() / files.size
                    }
                }
                if (file.length > maxFileSize) {
                    skippedLarge.incrementAndGet()
                    continue
                }
                results[index] = readAction { inspection.runWith { scanFile(file, tools, manager, round) } }
            }
        }

        // 仅大项目冷扫描使用两个工作任务。每次只读一个文件，按原顺序合并结果。
        val app = ApplicationManager.getApplication()
        val parallel = files.size >= 256 && !round.hasPrevious && !app.isDispatchThread &&
            !app.isReadAccessAllowed && Runtime.getRuntime().availableProcessors() >= 4
        if (parallel) {
            // 同步后台任务退出前等待子任务结束，异常或取消时不发布部分结果。
            runBlocking {
                val other = async(Dispatchers.Default) { worker(false, coroutineContext) }
                worker(true, coroutineContext)
                other.await()
            }
        } else {
            worker(true)
        }
        val items = ArrayList<ScanResultItem>()
        var scanned = 0
        for (found in results) {
            if (found == null) continue
            scanned++
            items.addAll(found)
        }
        val result = ScanResult(items, scanned, skippedLarge.get(), skippedLanguages.toList(), round.reused)
        ProgressManager.checkCanceled()
        indicator?.checkCanceled()
        cache.publish(round, project)
        LOG.info("scan parallel=$parallel cache=${round.statistics()}")
        indicator?.fraction = 1.0
        return result
    }

    /**
     * 在读操作里执行 [block]。
     *
     * 等价于已废弃的 `ReadAction.compute`，后台线程和 EDT 上都能调用
     * （`ReadAction.computeCancellable` 不允许在 EDT 上调用，测试里会直接在 EDT 上扫描）。
     */
    private fun <T> readAction(block: () -> T): T =
        ApplicationManager.getApplication().runReadAction(ThrowableComputable<T, RuntimeException> { block() })

    private fun collectTools(skippedLanguages: MutableSet<String>): List<ToolEntry> {
        val profile = InspectionProjectProfileManager.getInstance(project).currentProfile
        val result = ArrayList<ToolEntry>()
        for (ep in LocalInspectionEP.LOCAL_INSPECTION.extensionList) {
            val className = ep.implementationClass ?: continue
            if (!className.startsWith(PACKAGE)) continue
            val language = ep.language?.let { Language.findLanguageByID(it) } ?: continue

            val key = ep.shortName?.let { HighlightDisplayKey.find(it) }
            if (key != null && !profile.isToolEnabled(key)) {
                skippedLanguages.add(language.displayName)
                continue
            }
            result.add(ToolEntry(ep, language))
        }
        return result
    }

    private fun scanFile(
        file: VirtualFile, tools: List<ToolEntry>, manager: InspectionManager, round: CsleScanCache.Round,
    ): List<ScanResultItem>? {
        if (!file.isValid || file.fileType.isBinary || tools.isEmpty()) return null
        // 以视图提供者的全部语言为准，避免扩展名过滤遗漏模板或嵌入语言。
        val provider = PsiManager.getInstance(project).findViewProvider(file) ?: return null
        val languages = provider.languages
        val matching = tools.filter { entry -> languages.any { it.isKindOf(entry.language) } }
        if (matching.isEmpty()) return null
        val psiFile = provider.getPsi(provider.baseLanguage) ?: return null
        val cached = FileDocumentManager.getInstance().getCachedDocument(file)
        if (cached != null && !PsiDocumentManager.getInstance(project).isCommitted(cached)) {
            round.record("uncommitted")
            return inspectFile(file, psiFile, matching, manager)
        }
        return round.inspect(file, psiFile, matching.mapTo(mutableSetOf()) { it.id }) { inspectFile(file, psiFile, matching, manager) }
    }

    private fun inspectFile(
        file: VirtualFile, psiFile: PsiFile, matching: List<ToolEntry>, manager: InspectionManager,
    ): List<ScanResultItem> {
        val document by lazy(LazyThreadSafetyMode.NONE) {
            PsiDocumentManager.getInstance(project).getDocument(psiFile)
        }
        val found = ArrayList<ScanResultItem>()

        for (entry in matching) {
            ProgressManager.checkCanceled()
            val problems = entry.tool?.checkFile(psiFile, manager, true) ?: continue
            for (descriptor in problems) {
                ProgressManager.checkCanceled()
                val element = descriptor.psiElement ?: continue
                // 同一标记元素可有多个高亮范围，但修复会一次写回整个元素。
                if (found.lastOrNull()?.descriptor?.psiElement === element) continue
                val fix = descriptor.fixes?.filterIsInstance<CsleLocalQuickFix>()?.firstOrNull() ?: continue
                val finding = fix.finding(element) ?: continue
                val start = element.textRange.startOffset
                found.add(
                    ScanResultItem(
                        file = file,
                        language = entry.language.displayName,
                        lineNumber = document?.getLineNumber(start)?.plus(1) ?: 0,
                        startOffset = start,
                        finding = finding,
                        descriptor = descriptor,
                    )
                )
            }
        }
        return found
    }

    private companion object {
        val LOG = com.intellij.openapi.diagnostic.Logger.getInstance(CsleProjectScanner::class.java)
        const val UPDATE_INTERVAL_NS = 100_000_000L
        const val PACKAGE = "com.amlzq.csle.inspection."
    }
}
