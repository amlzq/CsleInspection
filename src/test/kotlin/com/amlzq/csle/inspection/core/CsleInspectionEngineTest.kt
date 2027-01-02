package com.amlzq.csle.inspection.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CsleInspectionEngineTest {
    @Test
    fun skipsAsciiAndUnmatchedSource() {
        val engine = CsleInspectionEngine({ false }) { error("不应执行转换") }
        assertNull(engine.inspect("軟體"))
        assertNull(CsleInspectionEngine({ error("不应检查字形") }, { it }).inspect("abc"))
    }

    @Test
    fun preservesWordBoundariesAndIgnoresUnchangedText() {
        val engine = CsleInspectionEngine({ true }) { it.replace("软-ID-件", "甲") }
        assertEquals(CsleFinding("软-ID-件", "甲"), engine.inspect("软-ID-件"))
        assertNull(engine.inspect("软件"))
    }
}
