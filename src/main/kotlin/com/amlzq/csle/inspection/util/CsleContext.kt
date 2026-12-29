package com.amlzq.csle.inspection.util

import com.amlzq.csle.inspection.settings.CsleGlyphs
import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.openapi.project.Project

/**
 * 当前检查/修复所属的项目，用来决定读取项目级还是应用级设置。
 *
 * 检查在文件扫描或单次元素回调内同步完成，快速修复在创建时记录项目，所以用线程内的上下文即可，
 * 不必把 Project 传进每一处读取设置的地方。上下文之外（例如单元测试直接调用）读取应用级设置。
 */
object CsleContext {
    internal class Context(val project: Project?) {
        val settings = CsleSettings.effective(project)
        val source by lazy {
            CsleGlyphs.fromLabel(settings.resolvedInspect()) ?: CsleGlyphs.SIMPLIFIED
        }
        val conversion by lazy { CsleUtils.conversionFor(project) }
        val description by lazy {
            CsleBundle.message("problem.description", settings.resolvedInspect(), settings.resolvedQuickFix())
        }

        inline fun <T> runWith(block: () -> T): T {
            val previous = current.get()
            current.set(this)
            try {
                return block()
            } finally {
                current.set(previous)
            }
        }
    }

    private val current = ThreadLocal<Context?>()

    internal fun settingsFor(project: Project?): CsleSettings? =
        current.get()?.takeIf { it.project === project }?.settings

    internal fun forProject(project: Project?): Context? = current.get()?.takeIf { it.project === project }

    fun project(): Project? = current.get()?.project

    fun <T> with(project: Project?, block: () -> T): T =
        if (forProject(project) != null) block() else Context(project).runWith(block)
}
