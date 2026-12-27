package dev.alex.calliope
import org.tensorflow.lite.Delegate
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.nnapi.NnApiDelegateImpl
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

object TpuAudit {
    init { System.loadLibrary("calliope-tpu-audit") }
    external fun create(target: Long): Long
    external fun counts(handle: Long): IntArray
    external fun destroy(handle: Long)
}
private class AuditedDelegate(target: Long): Delegate {
    private var pointer=TpuAudit.create(target)
    override fun getNativeHandle()=pointer
    fun counts()=TpuAudit.counts(pointer)
    override fun close() { if(pointer!=0L) { TpuAudit.destroy(pointer);pointer=0 } }
}
class TpuGraph(file: File,threads: Int,chip: Boolean=false): AutoCloseable {
    // The public NnApiDelegate is lazy: Interpreter initializes it only when it
    // sees that exact delegate type. Our auditing wrapper hides that type.
    // This pinned LiteRT implementation constructs its native delegate eagerly,
    // so the wrapper can safely obtain the handle before Interpreter creation.
    private val device=if(chip) NnApiDelegateImpl(NnApiDelegate.Options().setAcceleratorName("google-edgetpu")
        .setUseNnapiCpu(false).setAllowFp16(false)
        .setCacheDir(File(file.parentFile,"nnapi-cache").apply { mkdirs() }.absolutePath)
        .setModelToken("matcha-vocoder-fp16-7d0b4d975eb1558d")
        .setExecutionPreference(NnApiDelegate.Options.EXECUTION_PREFERENCE_FAST_SINGLE_ANSWER)) else null
    private val audit=device?.let { AuditedDelegate(it.nativeHandle) }
    private val interpreter=try {
        Interpreter(file,Interpreter.Options().setNumThreads(threads).setUseXNNPACK(true).apply { audit?.let { addDelegate(it) } })
    } catch(e: Exception) { audit?.close();device?.close();throw e }
    private val inputs=Array(interpreter.inputTensorCount) { i -> ByteBuffer.allocateDirect(interpreter.getInputTensor(i).numBytes()).order(ByteOrder.nativeOrder()) }
    private val outputs=Array(interpreter.outputTensorCount) { i -> ByteBuffer.allocateDirect(interpreter.getOutputTensor(i).numBytes()).order(ByteOrder.nativeOrder()) }
    val delegatedPartitions get()=audit?.counts()?.get(0) ?: 0
    val delegatedOperators get()=audit?.counts()?.get(1) ?: 0
    init { interpreter.allocateTensors();if(chip && delegatedPartitions<=0) { close();error("The Pixel TPU delegate accepted no vocoder operations") } }
    fun run(vararg values: FloatArray): Array<FloatArray> {
        require(values.size==inputs.size)
        for(i in inputs.indices) { require(values[i].size*4==inputs[i].capacity());inputs[i].clear();inputs[i].asFloatBuffer().put(values[i]) }
        outputs.forEach { it.clear() }
        interpreter.runForMultipleInputsOutputs(inputs.map { it as Any }.toTypedArray(),outputs.withIndex().associate { it.index to it.value })
        return Array(outputs.size) { i -> outputs[i].rewind();FloatArray(outputs[i].capacity()/4).also { outputs[i].asFloatBuffer().get(it) } }
    }
    override fun close() { interpreter.close();audit?.close();device?.close() }
}
