package dev.alex.calliope

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.util.Locale

/** A small everyday surface; all detailed controls remain in expandable sections. */
class SettingsActivity : Activity() {
    private lateinit var profiles: Profiles
    private lateinit var tuning: TuningUi
    private lateinit var status: TextView
    private lateinit var voiceButton: Button
    private lateinit var dictionary: EditText
    private lateinit var sample: EditText
    private var speakerId = 3
    private var rate = 1f
    private var pitch = 1f
    private var gain = 1f
    private var pause = 160
    private var onset = 80
    private var fastStart = true
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingExport: String? = null
    private var previewId = 0
    private val expanded = mutableSetOf<String>()
    private val purple = Color.rgb(100, 65, 141)
    private val ink = Color.rgb(44, 31, 56)
    private val muted = Color.rgb(99, 82, 112)
    private val defaultSample = "Hello. This voice lives right here, on your phone. Let's make it sound like home."

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        profiles = Profiles(this)
        EngineSettings(this).useStreamingDefaultOnce()
        tuning = TuningUi(this, { current() }, { message -> status.text = message })
        state?.getStringArrayList("expanded")?.let { expanded.addAll(it) }
        pendingExport = state?.getString("export")
        draw(state?.getString("draft")?.let { Profile.parse(JSONObject(it)) } ?: profiles.current(), state?.getString("sample") ?: defaultSample)
        tts = TextToSpeech(this, { result -> runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            ready = result == TextToSpeech.SUCCESS
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                private fun update(id: String?, value: String) { runOnUiThread {
                    if (!isDestroyed && id == "preview-$previewId") status.text = value
                } }
                override fun onStart(id: String?) = update(id, "Speaking · on this device")
                override fun onDone(id: String?) = update(id, "Ready · offline")
                @Deprecated("Android callback") override fun onError(id: String?) = update(id, "Preview failed. See Performance & diagnostics for details.")
                override fun onError(id: String?, code: Int) = update(id, "Preview failed ($code). See Performance & diagnostics.")
            })
            if (!tuning.isRunning()) status.text = if (ready) "Ready · offline" else "Engine unavailable. Close and reopen Calliope to retry."
        } }, packageName)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun label(value: String, size: Float = 16f, secondary: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(if (secondary) muted else ink)
        setPadding(0, dp(6), 0, dp(6))
    }
    private fun button(parent: LinearLayout, value: String, action: () -> Unit): Button = Button(this).apply {
        text = value; isAllCaps = false; minHeight = dp(48); setTextColor(purple)
        setOnClickListener { action() }; parent.addView(this)
    }
    private fun card(parent: LinearLayout): LinearLayout = column().apply {
        setPadding(dp(16), dp(12), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(20).toFloat(); setStroke(dp(1), Color.rgb(232, 222, 241)) }
        parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    private fun heading(parent: LinearLayout, title: String) { parent.addView(label(title, 20f).apply { setTypeface(typeface, Typeface.BOLD); isAccessibilityHeading = true }) }
    private fun section(parent: LinearLayout, title: String, summary: String, body: (LinearLayout) -> Unit) {
        val shell = card(parent)
        val toggle = button(shell, title) {}
        val content = column()
        shell.addView(content)
        content.addView(label(summary, 14f, true)); body(content)
        fun refresh() {
            val open = title in expanded
            content.visibility = if (open) View.VISIBLE else View.GONE
            toggle.text = "$title  ${if (open) "−" else "+"}"
            toggle.contentDescription = "$title, ${if (open) "expanded" else "collapsed"}"
        }
        toggle.setOnClickListener { if (!expanded.add(title)) expanded.remove(title); refresh() }
        refresh()
    }
    private fun field(parent: LinearLayout, title: String, value: String, lines: Int, max: Int): EditText {
        val caption = label(title)
        parent.addView(caption)
        return EditText(this).apply {
            id = View.generateViewId(); caption.labelFor = id
            setText(value); minLines = lines; maxLines = max; gravity = Gravity.TOP
            textSize = 16f; setTextColor(ink)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
    }
    private fun draw(p: Profile, preview: String = if (::sample.isInitialized) sample.text.toString() else defaultSample) {
        speakerId = p.speaker; rate = p.rate; pitch = p.pitch; gain = p.gain
        pause = p.pauseMs; onset = p.onsetMs; fastStart = p.fastStart
        val root = column().apply { setBackgroundColor(Color.rgb(252, 247, 255)) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
        scroll.addView(page)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(label("Calliope", 32f).apply { setTypeface(typeface, Typeface.BOLD); isAccessibilityHeading = true })
        page.addView(label("A voice that lives here.", 17f, true))
        status = label(if (ready) "Ready · offline" else "Connecting to local voice…", 14f, true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        page.addView(status)
        val main = card(page)
        heading(main, "Your voice")
        voiceButton = button(main, Voices.names[speakerId] + " · Choose voice") { chooseVoice() }
        slider(main, "Speaking speed", .5f, 2f, rate) { rate = it }
        slider(main, "Pitch / timbre", .75f, 1.3f, pitch) { pitch = it }
        main.addView(label("Changes take effect when you save. Save & listen also applies them to compatible Android apps.", 14f, true))
        section(page, "Fine tuning", "Adjust volume, pauses and first-word protection.") { box ->
            slider(box, "Volume", 0f, 2f, gain) { gain = it }
            slider(box, "Extra sentence pause", 0f, 1000f, pause.toFloat(), "ms") { pause = it.toInt() }
            slider(box, "First-word cushion", 0f, 300f, onset.toFloat(), "ms") { onset = it.toInt() }
            box.addView(label("Keep the cushion at 80 ms unless an output device clips word beginnings. Android's speed and pitch controls combine with yours.", 14f, true))
            box.addView(Switch(this).apply {
                text = "Fast start & adaptive phrasing"; isChecked = fastStart; minHeight = dp(48)
                setOnCheckedChangeListener { _, checked -> fastStart = checked }
            })
        }
        section(page, "Pronunciation", "Whole words or phrases, one replacement per line. For example: Calliope=kuh LYE uh pee.") { box ->
            dictionary = field(box, "Pronunciation rules", p.dictionary, 3, 8)
            dictionary.filters = arrayOf(android.text.InputFilter.LengthFilter(16000))
        }
        section(page, "Preview text", "Use your own passage to compare voices and delivery.") { box ->
            sample = field(box, "Read this aloud", preview, 3, 8)
            sample.filters = arrayOf(android.text.InputFilter.LengthFilter(TextToSpeech.getMaxSpeechInputLength()))
        }
        section(page, "Voice profiles", "Save combinations of voice, delivery and pronunciation for later.") { box ->
            button(box, "Save named profile") { saveNamedProfile() }
            button(box, "Load profile") { loadProfile() }
            button(box, "Export profile") { export(current().json().put("format", "calliope-profile-v1"), "calliope-voice.json", 41) }
            button(box, "Import profile") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE), 42) }
            button(box, "Reset controls…") {
                AlertDialog.Builder(this).setTitle("Reset voice controls?").setMessage("Named profiles are kept. The default voice and delivery will be saved.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Reset") { _, _ -> profiles.save(Profile()); draw(Profile()); status.text = "Default controls saved." }.show()
            }
        }
        section(page, "Android integration", "Choose Calliope in Android's preferred text-to-speech engine settings.") { box ->
            button(box, "Open Android speech settings") {
                try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                catch (_: android.content.ActivityNotFoundException) { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)); status.text = "Search Android settings for text-to-speech." }
            }
        }
        section(page, "Performance & diagnostics", "Streaming Kokoro requests the GPU. Original CPU is available as a fallback.") { box ->
            button(box, "Processing mode") { tuning.chooseMode() }
            button(box, "Measure CPU performance") { save(); tts?.stop(); tuning.run() }
            button(box, "Experimental Pixel TPU test") { save(); tts?.stop(); tuning.run(true) }
            button(box, "View diagnostics") { tuning.show() }
            button(box, "Export diagnostics") { export(tuning.diagnostics(), "calliope-compute.json", 43) }
        }
        section(page, "About Calliope", "Local Voice 1.0 · 28 English voices · Fully offline") { box ->
            box.addView(label("No account, Internet permission, microphone or analytics. Models are bundled. The first launch prepares a private model copy.\n\nFrenetic Research. Uses Kokoro, MediaPipe, sherpa-onnx and LiteRT. Experimental Matcha has its own LJ voice.", 14f, true))
            button(box, "Licenses & source") {
                val body = assets.open("NOTICE.txt").bufferedReader().use { it.readText() }
                AlertDialog.Builder(this).setTitle("Open-source components").setMessage(body).setPositiveButton("Close", null).show()
            }
        }
        val footer = column().apply { setPadding(dp(12), dp(4), dp(12), dp(4)); setBackgroundColor(Color.rgb(247, 239, 254)) }
        val actions = LinearLayout(this)
        button(actions, "Save & listen") { listen() }.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        button(actions, "Stop") { previewId++; tts?.stop(); status.text = "Stopped" }.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        footer.addView(actions)
        button(footer, "Save settings") { save(); status.text = "Saved · ${Voices.names[speakerId]}" }
        root.addView(footer)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v, ins ->
            v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom); ins
        }
        root.requestApplyInsets()
    }
    private fun slider(parent: LinearLayout, title: String, lo: Float, hi: Float, value: Float, unit: String = "×", change: (Float) -> Unit) {
        val caption = label("")
        parent.addView(caption)
        fun update(v: Float) {
            caption.text = "$title: ${if (unit == "ms") v.toInt().toString() else String.format(Locale.US, "%.2f", v)}$unit"
            change(v)
        }
        parent.addView(SeekBar(this).apply {
            id = View.generateViewId(); caption.labelFor = id; contentDescription = title
            minHeight = dp(48); max = if (unit == "ms") hi.toInt() else 150
            progress = ((value - lo) / (hi - lo) * max).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, pos: Int, user: Boolean) { if (user) update(lo + (hi - lo) * pos / bar.max) }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })
        update(value)
    }
    private fun chooseVoice() {
        val body = column().apply { setPadding(dp(20), 0, dp(20), 0) }
        val search = EditText(this).apply { hint = "Search voices"; isSingleLine = true; contentDescription = "Search voices" }
        body.addView(search)
        val list = ListView(this).apply { choiceMode = ListView.CHOICE_MODE_SINGLE }
        body.addView(list, LinearLayout.LayoutParams(-1, dp((resources.configuration.screenHeightDp - 200).coerceIn(120, 300))))
        var ids = Voices.names.indices.toList()
        fun filter() {
            ids = Voices.names.indices.filter { Voices.names[it].contains(search.text.toString(), true) }
            list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_single_choice, ids.map { Voices.names[it] })
            val selected = ids.indexOf(speakerId)
            if (selected >= 0) list.setItemChecked(selected, true)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Choose your voice").setView(body).setNegativeButton("Close", null).create()
        list.setOnItemClickListener { _, _, pos, _ ->
            speakerId = ids[pos]; EngineSettings(this).choose("kokoro-stream"); voiceButton.text = Voices.names[speakerId] + " · Choose voice"
            status.text = "${Voices.names[speakerId]} selected · Save & listen to try it"
            dialog.dismiss()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filter()
            override fun afterTextChanged(s: Editable?) {}
        })
        filter(); dialog.show()
    }
    private fun current() = Profile(speakerId, rate, pitch, gain, pause, dictionary.text.toString(), onset, fastStart)
    private fun save() = profiles.save(current())
    private fun listen() {
        if (tuning.isRunning()) { status.text = "Wait for the performance test to finish."; return }
        if (!ready) { status.text = "Engine is still connecting. Try again shortly."; return }
        val text = sample.text.toString().ifBlank { defaultSample }
        save(); previewId++; tts?.stop()
        tts?.setLanguage(if (speakerId >= 20) Locale.UK else Locale.US)
        val custom = tts?.voices?.firstOrNull { it.name == "calliope-custom" }
        if (custom != null) tts?.voice = custom
        tts?.setSpeechRate(1f); tts?.setPitch(1f)
        status.text = "Preparing ${Voices.names[speakerId]}…"
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview-$previewId") != TextToSpeech.SUCCESS) status.text = "Could not start preview."
    }
    private fun saveNamedProfile() {
        val name = EditText(this).apply { hint = "Evening reading"; isSingleLine = true; filters = arrayOf(android.text.InputFilter.LengthFilter(80)) }
        AlertDialog.Builder(this).setTitle("Profile name").setView(name).setPositiveButton("Save") { _, _ ->
            val n = name.text.toString().trim()
            if (n.isNotEmpty()) { profiles.store(n, current()); save(); status.text = "Saved profile: $n" }
        }.setNegativeButton("Cancel", null).show()
    }
    private fun loadProfile() {
        val names = profiles.names()
        if (names.isEmpty()) { status.text = "Save a named profile first."; return }
        AlertDialog.Builder(this).setTitle("Load profile").setItems(names.toTypedArray()) { _, i ->
            val p = profiles.load(names[i]); profiles.save(p); draw(p); status.text = "Loaded ${names[i]}"
        }.show()
    }
    private fun export(value: JSONObject, filename: String, code: Int) {
        pendingExport = value.toString(2)
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, filename).addCategory(Intent.CATEGORY_OPENABLE), code)
    }
    override fun onSaveInstanceState(out: Bundle) {
        out.putString("draft", current().json().toString()); out.putString("sample", sample.text.toString())
        out.putString("export", pendingExport); out.putStringArrayList("expanded", ArrayList(expanded))
        super.onSaveInstanceState(out)
    }
    @Deprecated("Platform activity result") override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (result != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            when (code) {
                41, 43 -> {
                    val payload = checkNotNull(pendingExport) { "Export was interrupted. Please export again." }
                    contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(payload) }
                    pendingExport = null
                    status.text = if (code == 43) "Diagnostics exported." else "Profile exported."
                }
                42 -> {
                    val bytes = contentResolver.openInputStream(uri)!!.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (out.size() < 65537) { val n = input.read(buffer, 0, minOf(buffer.size, 65537 - out.size())); if (n < 0) break; out.write(buffer, 0, n) }
                        out.toByteArray()
                    }
                    require(bytes.size <= 65536) { "Profile exceeds 64 KB" }
                    val obj = JSONObject(String(bytes, Charsets.UTF_8))
                    require(obj.optString("format") == "calliope-profile-v1") { "Choose a Calliope profile export" }
                    val p = Profile.parse(obj); profiles.save(p); draw(p); status.text = "Profile imported."
                }
            }
        } catch (e: Exception) { status.text = "Could not finish ${if (code == 43) "diagnostics export" else "profile transfer"}: ${e.message}" }
    }
    override fun onDestroy() { tuning.close(); tts?.stop(); tts?.shutdown(); super.onDestroy() }
}
