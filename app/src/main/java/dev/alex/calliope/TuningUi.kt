package dev.alex.calliope

import android.app.*
import android.os.*
import org.json.JSONObject

class TuningUi(private val activity: Activity, private val profile: ()->Profile, private val status: (String)->Unit) {
    private val settings=EngineSettings(activity)
    private val compute=ComputeClient(activity)
    private val handler=Handler(Looper.getMainLooper())
    @Volatile private var closed=false
    private val serial=java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var running=false
    @Volatile private var lastProgress=""
    fun isRunning()=running
    fun run(preferTpu: Boolean=false) {
        if(running || closed) return
        val ticket=serial.incrementAndGet()
        fun active()=running && !closed && serial.get()==ticket
        lastProgress="";running=true;status("Testing this phone locally… Pause reading while this runs.")
        val timeout=Runnable { if(active()) { serial.incrementAndGet();running=false;compute.abortProbe();status("Test timed out. Full precision CPU remains available.") } }
        handler.postDelayed(timeout,180000)
        val selectedProfile=profile()
        Thread({
            try {
                val result=compute.probe(selectedProfile,preferTpu) { progress ->
                    if(active()) { lastProgress=progress;settings.saveResult(progress) }
                    activity.runOnUiThread { if(active()) {
                        val report=JSONObject(progress)
                        status("${report.optString("phase","Testing")}… Current best: ${report.optString("recommended")}")
                    } }
                }
                if(active()) { settings.saveResult(result);settings.choose("auto") }
                activity.runOnUiThread { if(!closed && serial.get()==ticket && !activity.isFinishing && !activity.isDestroyed) status("Tuned. Selected: ${JSONObject(result).optString("recommended")}. Use Save & listen to compare.") }
            } catch(e: Exception) {
                if(active()) {
                    if(lastProgress.isNotEmpty()) {
                        val stopped=JSONObject(lastProgress).put("running",false).put("probeFailure",e.javaClass.simpleName)
                        settings.saveResult(stopped.toString());settings.choose("auto")
                    } else settings.choose("cpu")
                }
                activity.runOnUiThread { if(!closed && serial.get()==ticket && !activity.isFinishing && !activity.isDestroyed) status("The test stopped. Saved CPU results are available; an unverified accelerator was not enabled.") }
            } finally { if(serial.get()==ticket) running=false;handler.removeCallbacks(timeout) }
        },"Calliope-tuning").start()
    }
    fun chooseMode() {
        if(running) { status("Let optimization finish before changing processing mode.");return }
        val labels=arrayOf("Streaming Kokoro · GPU requested","Automatic · best measured","Original Kokoro voice · CPU","New Matcha LJ voice · CPU","New Matcha LJ voice · Pixel TPU, tested only")
        val modes=arrayOf("kokoro-stream","auto","cpu","matcha-cpu","matcha-tpu")
        AlertDialog.Builder(activity).setTitle("Processing mode").setSingleChoiceItems(labels,modes.indexOf(settings.backend())) { dialog,index ->
            val mode=modes[index]
            if(mode=="matcha-tpu" && !validated(mode)) {
                status("Run Advanced · Test Pixel TPU voice first. This path needs a successful measured execution test.")
            } else { settings.choose(mode);status("Selected: ${labels[index]}. Applies to the next speech request.") }
            dialog.dismiss()
        }.setNegativeButton("Close",null).show()
    }
    private fun validated(mode: String): Boolean {
        val report=settings.result()?.let(::JSONObject) ?: return false
        val candidates=report.optJSONArray("candidates") ?: return false
        return (0 until candidates.length()).any { candidates.getJSONObject(it).let { r -> r.optString("backend")==mode && r.optBoolean("eligible") } }
    }
    fun diagnostics(): JSONObject=JSONObject().put("format","calliope-compute-v1")
        .put("appVersion",activity.packageManager.getPackageInfo(activity.packageName,0).versionName).put("androidApi",Build.VERSION.SDK_INT).put("device",Build.MODEL)
        .put("selectedMode",settings.backend()).put("resolvedBackend",settings.resolveBackend())
        .put("benchmark",settings.result()?.let(::JSONObject) ?: JSONObject())
        .put("lastSpeech",settings.lastInfo()?.let(::JSONObject) ?: JSONObject())
    fun show() {
        val body=diagnostics().toString(2)
        AlertDialog.Builder(activity).setTitle("Compute status").setMessage(body).setPositiveButton("Close",null).show()
    }
    fun close() { val active=running;closed=true;serial.incrementAndGet();running=false;if(active) compute.abortProbe();compute.close();handler.removeCallbacksAndMessages(null) }
}
