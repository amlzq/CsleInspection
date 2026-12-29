package com.amlzq.csle.inspection.scan

import com.amlzq.csle.inspection.CsleBasePlatformTest
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

/** 模拟"全部接受"之后的重扫：后台扫描必须能完成并把结果交回 UI。 */
class CsleRescanFlowTest : CsleBasePlatformTest() {

    override fun getProjectDescriptor(): LightProjectDescriptor =
        LightJavaCodeInsightFixtureTestCase.JAVA_21

    private fun scanInBackground(notice: String?): Pair<ScanResult, String?>? {
        var got: Pair<ScanResult, String?>? = null
        CsleScanRunner.start(project, notice) { result, text -> got = result to text }
        val end = System.currentTimeMillis() + 20_000
        while (got == null && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(50)
        }
        return got
    }

    fun testLargeBackgroundScanPreservesOrderAndReuse() {
        repeat(300) { myFixture.addFileToProject("bulk/$it.json", """["软件", "网络"]""") }
        val first = scanInBackground(null)!!.first
        assertEquals(600, first.items.size)
        assertEquals(300, first.groups.size)
        val second = scanInBackground(null)!!.first
        assertEquals(300, second.reusedFiles)
        assertEquals(first.items, second.items)
    }

    fun testRescanAfterAcceptDeliversResult() {
        myFixture.addFileToProject("A.java", "public class A { String a = \"软件\"; }")

        val first = scanInBackground(null)
        assertNotNull("first scan delivered", first)
        assertEquals(1, first!!.first.items.size)

        CsleBatchFixer.apply(project, CsleProjectScanner(project).scan().items)

        val second = scanInBackground("NOTICE")
        assertNotNull("rescan after accept delivered", second)
        assertEquals("NOTICE", second!!.second)
        assertTrue(second.first.items.isEmpty())
    }

    /** 测试环境下任务同步执行：结束后"运行中"标记必须清除，才能再次启动。 */
    fun testRunningFlagClearedAfterScan() {
        myFixture.addFileToProject("A.java", "public class A { String a = \"软件\"; }")
        assertNotNull(scanInBackground(null))
        assertFalse(CsleScanRunner.isRunning(project))
        assertTrue(CsleScanRunner.start(project) { _, _ -> })
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
        assertFalse(CsleScanRunner.isRunning(project))
    }
}
