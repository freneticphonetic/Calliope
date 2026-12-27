package dev.alex.calliope

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import java.io.File
import org.json.JSONObject

class NeuralEngine(private val context: Context) {
    private var engine: SpeechModel? = null
    private var key=""
    fun get(useBritish: Boolean, backend: String="cpu", threads: Int=4): SpeechModel {
        require(backend in listOf("kokoro-stream","cpu","cpu-int8","xnnpack","nnapi","matcha-cpu","matcha-tpu"))
        val region=useBritish && !backend.startsWith("matcha-")
        val nextKey="$region:$backend:$threads"
        if(engine!=null && key!=nextKey) close()
        key=nextKey
        engine?.let { return it }
        if(backend=="kokoro-stream") return StreamingKokoroSpeech(context).also { engine=it }
        if(backend.startsWith("matcha-")) {
            val modelRoot=install("matcha", "matcha-v1")
            return MatchaSpeech(modelRoot,threads,backend=="matcha-tpu").also { engine=it }
        }
        val root = install("voice", "kokoro-v1")
        val p = root.absolutePath
        val model=if(backend=="cpu-int8") {
            val fast=File(context.noBackupFilesDir,"kokoro-fast-v1/model.int8.onnx")
            if(!fast.exists() || fast.length()!=114202993L) {
                fast.parentFile!!.mkdirs()
                val stage=File(fast.parentFile,"model.part")
                context.assets.open("fast/model.int8.onnx").use { input -> stage.outputStream().use { input.copyTo(it) } }
                check(stage.renameTo(fast)) { "Could not prepare fast model" }
            }
            fast.absolutePath
        } else "$p/model.onnx"
        return KokoroSpeech(OfflineTts(config=OfflineTtsConfig(model=OfflineTtsModelConfig(
            kokoro=OfflineTtsKokoroModelConfig(model=model,voices="$p/voices.bin",
                tokens="$p/tokens.txt",dataDir="$p/espeak-ng-data",dictDir="$p/dict",lexicon=if(useBritish) "$p/lexicon-gb-en.txt" else "$p/lexicon-us-en.txt"),
            numThreads=threads.coerceIn(1,4),provider=if(backend=="cpu-int8") "cpu" else backend,debug=false),maxNumSentences=1,silenceScale=1f))).also { engine=it }
    }
    private fun install(asset: String, directory: String): File {
        val metadata=context.assets.open("model-integrity.json").bufferedReader().use { JSONObject(it.readText()) }.getJSONObject(asset)
        val hashes=metadata.keys().asSequence().associateWith { metadata.getString(it) }
        val version="calliope-1.0:"+if(asset=="voice") "60703707" else "matcha-verified"
        return ModelInstallation.ensure(File(context.noBackupFilesDir,directory),version,hashes) { copy(asset,it) }
    }
    private fun copy(path: String, out: File) {
        val children = context.assets.list(path) ?: emptyArray()
        if(children.isEmpty()) context.assets.open(path).use { input -> out.outputStream().use { input.copyTo(it) } }
        else { out.mkdirs(); children.forEach { copy("$path/$it",File(out,it)) } }
    }
    fun close() { engine?.release(); engine=null }
}
