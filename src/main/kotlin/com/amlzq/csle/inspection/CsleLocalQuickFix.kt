package com.amlzq.csle.inspection

import com.amlzq.csle.inspection.util.CsleContext
import com.amlzq.csle.inspection.util.CsleUtils
import com.intellij.openapi.project.Project
import com.intellij.codeInspection.LocalQuickFix

/**
 * 快速修复基类。
 *
 * 统一使用设置中的转换目标（简体/繁体/香港繁体）转换文本，
 * 修复在写命令中执行，子类只需实现 [applyFix]。
 */
abstract class CsleLocalQuickFix : LocalQuickFix {

    /** 仅原文整段替换可按文件合并提交，涉及 PSI 工厂或转义的修复保留原逻辑。 */
    internal open val supportsRangeReplacement = false

    /** 创建修复时所属的项目，用来按项目方案或 IDE 方案取转换目标 */
    private val project: Project? = CsleContext.project()

    override fun getName(): String {
        // 菜单里显示的是动作（“转换为中文（台湾）”），而不是问题描述
        return CsleUtils.quickFixName(project)
    }

    override fun getFamilyName(): String {
        return name
    }

    override fun startInWriteAction(): Boolean {
        return false
    }

    fun getConvertedText(text: String): String {
        return CsleUtils.getConvertedText(text, project)
    }
}