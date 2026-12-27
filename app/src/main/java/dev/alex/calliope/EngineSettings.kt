package dev.alex.calliope

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import org.json.JSONObject

class EngineSettings(private val context: Context) {
    private val prefs=context.getSharedPreferences("compute",Context.MODE_PRIVATE)
    init {
        if(!prefs.getBoolean("cpuFlowUpdateApplied",false)) prefs.edit().putString("backend","cpu").putBoolean("cpuFlowUpdateApplied",true).commit()
    }
    fun useStreamingDefaultOnce() {
        if(!prefs.getBoolean("streamingUpdateApplied",false)) prefs.edit().putString("backend","kokoro-stream").putBoolean("streamingUpdateApplied",true).commit()
    }
    fun backend()=prefs.getString("backend","cpu")!!
    fun choose(value: String) { require(value in listOf("auto","kokoro-stream","cpu","matcha-cpu","matcha-tpu")); prefs.edit().putString("backend",value).commit() }
    fun result()=prefs.getString("benchmark",null)
    fun saveResult(json: String) { prefs.edit().putString("benchmark",json).commit() }
    fun lastInfo()=prefs.getString("lastInfo",null)
    fun recordInfo(json: String) {
        val next=JSONObject(json)
        val previous=prefs.getString("lastInfo",null)?.let(::JSONObject)
        val result=if(next.has("job") && previous?.optInt("job",-1)==next.optInt("job",-2)) previous else JSONObject()
        next.keys().forEach { key -> result.put(key,next.get(key)) }
        prefs.edit().putString("lastInfo",result.toString()).apply()
    }
    fun resolveBackend(): String {
        val choice=if(backend()=="auto") result()?.let { JSONObject(it).optString("recommended","cpu") } ?: "cpu" else backend()
        return if(choice in listOf("kokoro-stream","cpu","matcha-cpu","matcha-tpu")) choice else "cpu"
    }
    fun quarantine() { prefs.edit().putString("backend","cpu").putString("lastInfo","{\"status\":\"Compute process failed; switched to full precision CPU\"}").commit() }
    fun threads(backend: String): Int {
        val power=context.getSystemService(PowerManager::class.java)
        val hot=power.currentThermalStatus>=PowerManager.THERMAL_STATUS_MODERATE
        if(hot) prefs.edit().putLong("lastHot",SystemClock.elapsedRealtime()).apply()
        val age=SystemClock.elapsedRealtime()-prefs.getLong("lastHot",-1000000)
        val recentlyHot=age in 0..120000
        return if(power.isPowerSaveMode || hot || recentlyHot || backend=="matcha-tpu") 2 else 4
    }
}
