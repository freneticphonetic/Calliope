package dev.alex.calliope

import java.io.File
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.nnapi.NnApiDelegateImpl

/** Same production graph class, exercised by app_process without the UI framework. */
object HeadlessDelegateCheck {
    @JvmStatic fun main(args: Array<String>) {
        try {
            NnApiDelegateImpl(NnApiDelegate.Options().setUseNnapiCpu(true)).use { device ->
                check(device.nativeHandle!=0L)
                val audit=TpuAudit.create(device.nativeHandle)
                try { check(TpuAudit.counts(audit)[0]==0) } finally { TpuAudit.destroy(audit) }
            }
            println("PASS eager delegate handle and native audit creation")
            TpuGraph(File(args[0]),1).use { graph ->
                val out=graph.run(floatArrayOf(1f,2f),floatArrayOf(3f,4f))[0]
                check(out.contentEquals(floatArrayOf(4f,6f)));check(graph.delegatedOperators==0)
            }
            println("PASS real Android CPU interpreter: [1,2] + [3,4] = [4,6]")
            try {
                TpuGraph(File(args[0]),1,true).use { throw AssertionError("Emulator reported a Pixel TPU") }
            } catch(e: Exception) {
                check(!e.toString().contains("before interpreter has been constructed"))
                check(e.toString().let { it.contains("delegate",true) || it.contains("TPU",true) })
                println("PASS absent Pixel driver rejected after native delegate creation: $e")
            }
            println("OK (3 headless Android checks)")
        } catch(e: Throwable) { e.printStackTrace();kotlin.system.exitProcess(1) }
    }
}
