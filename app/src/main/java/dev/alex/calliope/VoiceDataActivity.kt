package dev.alex.calliope
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.speech.tts.TextToSpeech

class VoiceDataActivity: Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if(intent.action==TextToSpeech.Engine.ACTION_GET_SAMPLE_TEXT) {
            setResult(TextToSpeech.LANG_COUNTRY_AVAILABLE,Intent().putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT,"Hello. This voice lives right here, on your phone."))
        } else if(intent.action==TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA) {
            startActivity(Intent(this,SettingsActivity::class.java)); setResult(RESULT_OK)
        } else {
            setResult(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS,Intent()
                .putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES,arrayListOf("eng-USA","eng-GBR"))
                .putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES,arrayListOf()))
        }
        finish()
    }
}
