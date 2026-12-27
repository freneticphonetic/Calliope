package dev.alex.calliope

import android.app.Instrumentation
import android.app.Activity
import android.os.Bundle
import java.io.File
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.nnapi.NnApiDelegateImpl

/** Run on an emulator; these check Android JNI/lifecycle, not Pixel TPU support. */
@Suppress("DEPRECATION")
class DelegateLifecycleTest: Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments);start() }
    override fun onStart() {
        val cases=listOf("eagerHandle" to ::testEagerDelegateHasNativeHandleBeforeInterpreter,
            "cpuInterpreter" to ::testCpuGraphRunsRealAndroidInterpreter,
            "absentPixelDriver" to ::testAbsentPixelDriverReachesDelegatePreparation)
        for((index,case) in cases.withIndex()) {
            val status=Bundle().apply { putString("class",javaClass.name);putString("test",case.first);putInt("numtests",cases.size);putInt("current",index+1) }
            sendStatus(1,status)
            try { case.second();sendStatus(0,status.apply { putString("stream",".") }) }
            catch(e: Throwable) {
                sendStatus(-2,status.apply { putString("stack",e.stackTraceToString()) })
                finish(Activity.RESULT_CANCELED,Bundle().apply { putString("stream",e.stackTraceToString()) });return
            }
        }
        finish(Activity.RESULT_OK,Bundle().apply { putString("stream","OK (3 tests)\n") })
    }
    private fun assertTrue(message: String,value: Boolean) { check(value) { message } }
    private fun assertFalse(message: String,value: Boolean)=assertTrue(message,!value)
    private fun assertEquals(expected: Any,actual: Any) { check(expected==actual) { "Expected $expected, got $actual" } }
    private fun fail(message: String): Nothing=throw AssertionError(message)
    private fun model(): File = File(targetContext.cacheDir,"delegate-add.tflite").apply {
        context.assets.open("add.tflite").use { input -> outputStream().use { input.copyTo(it) } }
    }
    fun testEagerDelegateHasNativeHandleBeforeInterpreter() {
        NnApiDelegateImpl(NnApiDelegate.Options().setUseNnapiCpu(true)).use { device ->
            assertTrue("Eager NNAPI construction must yield a native handle",device.nativeHandle!=0L)
            val audit=TpuAudit.create(device.nativeHandle)
            try { assertEquals(0,TpuAudit.counts(audit)[0]) } finally { TpuAudit.destroy(audit) }
        }
    }
    fun testCpuGraphRunsRealAndroidInterpreter() {
        TpuGraph(model(),1).use { graph ->
            val out=graph.run(floatArrayOf(1f,2f),floatArrayOf(3f,4f))[0]
            assertEquals(4f,out[0]);assertEquals(6f,out[1]);assertEquals(0,graph.delegatedOperators)
        }
    }
    fun testAbsentPixelDriverReachesDelegatePreparation() {
        assertTrue("This rejection test requires an emulator",android.os.Build.HARDWARE.let { it.contains("ranchu") || it.contains("goldfish") })
        try {
            TpuGraph(model(),1,true).use { fail("An emulator must not be reported as a Pixel TPU") }
        } catch(e: Exception) {
            assertFalse("Regression: tried to read lazy delegate handle",e.toString().contains("before interpreter has been constructed"))
            assertTrue("Expected a delegate/TPU failure",e.toString().let { it.contains("delegate",true) || it.contains("TPU",true) })
        }
    }
}
