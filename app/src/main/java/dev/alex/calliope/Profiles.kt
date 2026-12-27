package dev.alex.calliope

import android.content.Context
import org.json.JSONObject

data class Profile(val speaker: Int = 3, val rate: Float = 1f, val pitch: Float = 1f,
    val gain: Float = 1f, val pauseMs: Int = 160, val dictionary: String = "", val onsetMs: Int = 80, val fastStart: Boolean = true) {
    fun json() = JSONObject().put("speaker", speaker).put("rate", rate).put("pitch", pitch)
        .put("gain", gain).put("pauseMs", pauseMs).put("dictionary", dictionary).put("onsetMs",onsetMs).put("fastStart",fastStart)
    companion object {
        fun parse(o: JSONObject) = Profile(o.optInt("speaker", 3).coerceIn(0,27),
            safe(o.optDouble("rate",1.0),0.5f,2f), safe(o.optDouble("pitch",1.0),0.75f,1.3f),
            safe(o.optDouble("gain",1.0),0f,2f), o.optInt("pauseMs",160).coerceIn(0,1000),
            o.optString("dictionary", "").take(16000), o.optInt("onsetMs",80).coerceIn(0,300),o.optBoolean("fastStart",true))
        private fun safe(x: Double, lo: Float, hi: Float) = if(x.isFinite()) x.toFloat().coerceIn(lo,hi) else 1f
    }
}
class Profiles(context: Context) {
    private val prefs = context.getSharedPreferences("voices", Context.MODE_PRIVATE)
    fun current() = Profile.parse(JSONObject(prefs.getString("active", "{}")!!))
    fun save(p: Profile) { prefs.edit().putString("active",p.json().toString()).commit() }
    fun names() = (prefs.all.keys.filter { it.startsWith("preset:") }.map { it.removePrefix("preset:") }).sorted()
    fun store(name: String, p: Profile) { prefs.edit().putString("preset:"+name.take(80),p.json().toString()).commit() }
    fun load(name: String) = Profile.parse(JSONObject(prefs.getString("preset:$name", "{}")!!))
}
object Voices {
    val ids=listOf("af_alloy","af_aoede","af_bella","af_heart","af_jessica","af_kore","af_nicole","af_nova","af_river","af_sarah","af_sky","am_adam","am_echo","am_eric","am_fenrir","am_liam","am_michael","am_onyx","am_puck","am_santa","bf_alice","bf_emma","bf_isabella","bf_lily","bm_daniel","bm_fable","bm_george","bm_lewis")
    val names = listOf("Alloy","Aoede","Bella","Heart","Jessica","Kore","Nicole","Nova","River","Sarah","Sky", "Adam","Echo","Eric","Fenrir","Liam","Michael","Onyx","Puck","Santa", "Alice · UK","Emma · UK","Isabella · UK","Lily · UK","Daniel · UK","Fable · UK","George · UK","Lewis · UK")
    fun id(name: String?): Int? = name?.takeIf { it.startsWith("calliope-") }?.removePrefix("calliope-")?.toIntOrNull()?.takeIf { it in names.indices && name=="calliope-$it" }
}
