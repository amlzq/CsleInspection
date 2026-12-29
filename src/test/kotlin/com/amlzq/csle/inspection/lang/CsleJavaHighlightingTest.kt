package com.amlzq.csle.inspection.lang

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.amlzq.csle.inspection.settings.CsleSettings
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

/**
 * Java 端到端高亮测试。
 *
 * 轻量测试工程默认未挂载 JDK，无法解析 String 等类型，
 * 因此使用带模拟 JDK 的工程描述符。
 */
class CsleJavaHighlightingTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

    fun testVisitorChecksOnlyDispatchedLiteral() {
        val file = myFixture.configureByText("A.java", """class A { String a = "软件", b = "网络"; }""")
        val holder = ProblemsHolder(InspectionManager.getInstance(project), file, true)
        val visitor = CsleJavaInspection().buildVisitor(holder, true)
        file.accept(visitor)
        assertFalse(holder.hasResults())
        val literal = PsiTreeUtil.findChildOfType(file, PsiLiteralExpression::class.java)!!
        literal.accept(visitor)
        assertEquals(literal, holder.results.single().psiElement)
    }

    fun testLiteralExpression() {
        myFixture.enableInspections(CsleJavaInspection::class.java)
        myFixture.configureByText(
            "A.java",
            "public class A {\n" +
                "    public static final String SOFTWARE = <warning descr=\"Simplified Chinese characters found per the inspection settings; convert to Chinese (Taiwan)\">\"软件\"</warning>;\n" +
                "    public static final String SHARED = \"中文\";\n" +
                "}"
        )
        myFixture.checkHighlighting()
    }

    fun testExcludedMethod() {
        CsleSettings.instance.state.excludedJava = listOf("println")
        myFixture.enableInspections(CsleJavaInspection::class.java)
        myFixture.configureByText(
            "A.java",
            "public class A {\n" +
                "    public void log() {\n" +
                "        System.out.println(\"软件\");\n" +
                "    }\n" +
                "}"
        )
        myFixture.checkHighlighting()
    }

    fun testDocComment() {
        CsleSettings.instance.state.checkDocComments = true
        myFixture.enableInspections(CsleJavaInspection::class.java)
        myFixture.configureByText(
            "A.java",
            "public class A {\n" +
                "    <warning descr=\"Simplified Chinese characters found per the inspection settings; convert to Chinese (Taiwan)\">/** 软件 */</warning>\n" +
                "    public void m() {}\n" +
                "}"
        )
        myFixture.checkHighlighting()
    }
}
