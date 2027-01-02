package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.core.CsleConverter
import com.amlzq.csle.inspection.settings.CsleSettings
import com.amlzq.csle.inspection.util.CsleBundle
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.smartReadAction
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 项目打开并完成索引后，按设置自动扫描一次；有结果时只弹通知，不展开 Tool Window。 */
class CsleAutoScanStartupActivity : ProjectActivity {

    override suspend fun execute(project: Project) {
        val app = ApplicationManager.getApplication()
        if (project.isDefault || project.isDisposed || app.isUnitTestMode || app.isHeadlessEnvironment) return
        val autoScan = CsleSettings.effective(project).autoScanOnOpen
        smartReadAction(project) { Unit }
        val ready = System.nanoTime()
        // 词典首次初始化不占用编辑器的 PSI 读锁，给项目窗口的恢复留出时间。
        delay(1_500)
        if (project.isDisposed) return
        withContext(Dispatchers.Default) {
            val settings = CsleSettings.effective(project)
            if (settings.checkLiteralExpression || settings.checkDocComments) {
                val source = CsleUtils.getInspectGlyphs(project)
                val target = CsleUtils.getQuickFixGlyphs(project)
                CsleConverter.convertBuiltIn("软件網路", source, target)
            }
        }
        if (!autoScan) return
        delay((5_000 - (System.nanoTime() - ready) / 1_000_000).coerceAtLeast(0))
        if (project.isDisposed) return
        DumbService.getInstance(project).runWhenSmart {
            // 等待索引期间开关可能被关闭、项目可能被关闭、用户可能已手动开始扫描
            if (!shouldAutoScan(
                    enabled = CsleSettings.effective(project).autoScanOnOpen,
                    isDefaultProject = project.isDefault,
                    isDisposed = project.isDisposed,
                    isTestOrHeadless = false,
                    isScanRunning = CsleScanRunner.isRunning(project),
                )
            ) return@runWhenSmart
            CsleScanRunner.start(project, onResult = { result, notice ->
                if (result.items.isNotEmpty()) {
                    CsleResultToolWindowFactory.show(project, result, notice, activate = false)
                    notifyFound(project, result)
                }
            })
        }
    }

    private fun notifyFound(project: Project, result: ScanResult) {
        val fileCount = result.groups.size
        NotificationGroupManager.getInstance()
            .getNotificationGroup(CsleNotifications.GROUP_ID)
            .createNotification(
                CsleBundle.message("scan.auto.notification", result.items.size, fileCount),
                NotificationType.INFORMATION,
            )
            .addAction(NotificationAction.createSimpleExpiring(CsleBundle.message("scan.auto.notification.view")) {
                CsleResultToolWindowFactory.open(project)
            })
            .notify(project)
    }

    companion object {
        /** 是否应该自动扫描；抽成纯函数便于单测。 */
        fun shouldAutoScan(
            enabled: Boolean,
            isDefaultProject: Boolean,
            isDisposed: Boolean,
            isTestOrHeadless: Boolean,
            isScanRunning: Boolean,
        ): Boolean = enabled && !isDefaultProject && !isDisposed && !isTestOrHeadless && !isScanRunning
    }
}
