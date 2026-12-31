// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.Manifest
import org.example.dictation.models.TranslationLanguages
import org.example.dictation.models.TranslationCatalog
import org.example.dictation.core.Tone
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import org.example.dictation.Localization
import org.example.dictation.R
import org.example.dictation.Selection
import org.example.dictation.Settings
import org.example.dictation.SileroVad
import org.example.dictation.models.PackCatalog
import org.example.dictation.models.PackInstaller
import org.example.dictation.models.LanguageName
import java.io.File

/**
 * Watches for a keyboard or a focused text field, and runs dictations. Works with any keyboard.
 * Field contents and transcripts are never logged.
 */
class DictationService : AccessibilityService(), BubbleController.Listener, Panel.Actions {
    private val handler = Handler(Looper.getMainLooper())
    private val debounce = Debounce()
    private val evaluate = Runnable {
        debounce.fired()
        update()
    }
    private var state: KeyboardState = KeyboardState.Hidden
    private var transitChecks = 0
    private var fieldChecks = 0
    private val recheckField = Runnable { update() }
    private val passwords = PasswordMemory()
    private val dismissal = Dismissal()
    private lateinit var settings: Settings
    private var bubble: BubbleController? = null
    private var speech: SpeechEngine? = null
    private var recorder: Recorder? = null
    private var panel: Panel? = null
    private var translator: TranslationEngine? = null
    private var translation: TranslationEngine.Job? = null
    private var previewText = ""
    /** Live text of the stretches before the last language switch. */
    private var earlierText = ""
    private var segments: Segments<Model>? = null
    /** Raised on cancel, so that a result already on its way is dropped. */
    private var job = 0
    private var copyOnly = false
    private var phase = Phase.IDLE
        set(value) {
            field = value
            panel?.phase = value
        }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            cancelRecording()
            closePanel()
            bubble?.hide()
            state = KeyboardState.Hidden
            speech?.releaseNow() // nothing will be dictated for a while
            translator?.release()
        }
    }

    // Held as a field: preferences keep only a weak reference to their listeners.
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        bubble?.refresh()
        schedule()
    }

    private fun text(id: Int) = Localization.wrap(this).getString(id)

    override fun onServiceConnected() {
        settings = Settings(this)
        bubble = BubbleController(this, ::text, this)
        speech = SpeechEngine { SileroVad.extract(this) }
        translator = TranslationEngine(PackInstaller(File(noBackupFilesDir, "translation")))
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOff, filter)
        }
        getSharedPreferences("settings", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(settingsChanged)
        schedule()
    }

    /** Android 13+: told when the keyboard connects to a field, including one in a web page. */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) = schedule()

        override fun onFinishInput() = schedule()
    }

    // The event is only a signal to look again. Its contents are never read.
    override fun onAccessibilityEvent(event: AccessibilityEvent) = schedule()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rebuilt, so that the new theme and screen size apply. A running dictation keeps its
        // button: the microphone is never on without one.
        if (phase == Phase.IDLE) {
            closePanel()
            bubble?.hide()
            state = KeyboardState.Hidden
        } else {
            bubble?.refitPanel()
        }
        schedule()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (phase == Phase.IDLE && level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            speech?.releaseNow()
            translator?.release()
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacksAndMessages(null)
        if (bubble != null) {
            unregisterReceiver(screenOff)
            getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(settingsChanged)
        }
        cancelRecording()
        closePanel()
        bubble?.hide()
        bubble = null
        translator?.close()
        translator = null
        speech?.close()
        speech = null
        return false
    }

    private fun schedule() {
        fieldChecks = 0
        handler.removeCallbacks(recheckField)
        handler.removeCallbacks(evaluate)
        handler.postDelayed(evaluate, debounce.delayFrom(SystemClock.uptimeMillis()))
    }

    private fun update() {
        if (bubble == null || !settings.disclosed) return
        val inputMethods = windows.filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map {
            val r = Rect()
            it.getBoundsInScreen(r)
            Bounds(r.left, r.top, r.right, r.bottom)
        }
        val density = resources.displayMetrics.density
        val keyboard = Detection.keyboard(inputMethods, (MIN_KEYBOARD_DP * density).toInt())
        val screenBottom = bubble?.screenBottom() ?: return
        if (keyboard != null && Detection.inTransit(keyboard, screenBottom, (TOLERANCE_DP * density).toInt())) {
            // Still sliding: keep things as they are (hiding here made the button flicker). A
            // keyboard that stays off the edge, such as a floating one, is accepted after a while.
            if (transitChecks++ < MAX_TRANSIT_CHECKS) {
                handler.postDelayed(evaluate, TRANSIT_RECHECK_MS)
                return
            }
        } else {
            transitChecks = 0
        }
        val look = keyboard != null || settings.anyField
        val node = if (look) focusedNode() else null
        val field = if (look) fieldOf(node) else Field.NONE
        val app = node?.packageName?.toString() ?: editorPackage()
        val typing = keyboard != null || field != Field.NONE
        val allowed = AppFilter.allows(settings.onlyListedApps, settings.listedApps, app, packageName)
        val dismissed = dismissal.hides(keyboard != null, field != Field.NONE, app, SystemClock.uptimeMillis())
        publish(if (typing && allowed && !dismissed) KeyboardState.Shown(keyboard, field, app) else KeyboardState.Hidden)
        // Browsers build a page's accessibility tree only once asked, and may send no event when
        // it is ready. So look a few more times before accepting that there is no field.
        handler.removeCallbacks(recheckField)
        if (keyboard != null && field == Field.NONE && fieldChecks < FIELD_RECHECK_MS.size) {
            handler.postDelayed(recheckField, FIELD_RECHECK_MS[fieldChecks++])
        }
    }

    /** The focused editable node. Unknown counts as none, so a password is never offered by mistake. */
    private fun focusedNode(): AccessibilityNodeInfo? =
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.refresh() && it.isEditable }

    /** What the window tree and the keyboard's input connection together say about the field. */
    private fun fieldOf(node: AccessibilityNodeInfo?): Field =
        Detection.combine(nodeField(node), editorInfo()?.inputType?.let(Detection::editorField) ?: Field.NONE)

    private fun editorInfo(): EditorInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val input = inputMethod ?: return null
        return if (input.currentInputStarted) input.currentInputEditorInfo else null
    }

    private fun editorPackage(): String? = editorInfo()?.packageName

    private fun nodeField(node: AccessibilityNodeInfo?): Field {
        if (node == null) return Field.NONE
        val looksLikePassword = Detection.isPassword(node.isPassword, node.inputType)
        return if (passwords.isPassword(node.hashCode(), looksLikePassword)) Field.PASSWORD else Field.TEXT
    }

    private fun publish(next: KeyboardState) {
        if (next == state) return
        state = next
        val shown = next as? KeyboardState.Shown
        if (shown?.field == Field.PASSWORD) {
            cancelRecording()
            closePanel()
            bubble?.hide()
        } else if (shown?.field == Field.TEXT) {
            // While the panel is open this only records where the keyboard is.
            bubble?.show(shown.keyboard)
        } else if (phase == Phase.IDLE) {
            closePanel()
            bubble?.hideButton()
        }
        // Otherwise a dictation is running: its panel stays, so it can be stopped or cancelled.
    }

    override fun onTap(view: View) {
        if (openPanel()) startRecording()
    }

    override fun onLongPress(view: View) {
        openPanel()
    }

    override fun onDismiss() {
        cancelRecording()
        (state as? KeyboardState.Shown).let { dismissal.dismiss(it?.app, it?.keyboard != null) }
        state = KeyboardState.Hidden
        bubble?.hide()
    }

    private fun openPanel(): Boolean {
        // Checked again at the moment of the tap, in case the field changed without an event.
        val field = fieldOf(focusedNode())
        if (field != Field.TEXT) {
            (state as? KeyboardState.Shown)?.let { publish(it.copy(field = field)) }
            return false
        }
        val created = Panel(Localization.wrap(this), ::text, bubbleColor(this, settings.bubbleColor), this)
        panel = created
        created.translate = settings.translate
        updateLanguages()
        bubble?.openPanel(created.view)
        return true
    }

    /** Takes the panel away; the floating button returns if there is still a field for it. */
    private fun closePanel() {
        if (panel == null) return
        panel = null
        translation?.cancelled = true
        bubble?.closePanel()
        state = KeyboardState.Hidden
        schedule()
    }

    override fun onRecord() {
        when (phase) {
            Phase.IDLE -> startRecording()
            Phase.RECORDING -> finishRecording()
            Phase.TRANSCRIBING -> Unit
        }
    }

    override fun onCopy() {
        if (phase != Phase.RECORDING) return
        copyOnly = true
        finishRecording()
    }

    override fun onCancel() {
        cancelRecording()
        closePanel()
    }

    override fun onTranslate(on: Boolean) {
        // Too late to change once a translation is under way.
        if (translation != null) return
        settings.translate = on
        panel?.translate = on
    }

    private fun name(code: String) =
        LanguageName.full(code, Localization.wrap(this).resources.configuration.locales[0])

    private fun updateLanguages() {
        val spoken = settings.selection?.language
        panel?.languages(spoken?.let(::name) ?: "—", name(settings.targetLanguage))
    }

    private fun spokenLanguages() = installedPacks().flatMap { it.languages }.distinct()

    /** Makes [language] the dictation language; a running recording switches to it from here on. */
    private fun speak(language: String) {
        val current = settings.selection
        if (phase == Phase.TRANSCRIBING || language == current?.language) return
        val packs = installedPacks().filter { language in it.languages }
        val pack = packs.find { it.id == current?.packId } ?: packs.firstOrNull() ?: return
        settings.selection = Selection(pack.id, language)
        updateLanguages()
        switchRecording()
    }

    override fun onPickSource() {
        panel?.choose(spokenLanguages().map { code -> name(code) to { speak(code) } }.sortedBy { it.first })
    }

    override fun onPickTarget() {
        val source = settings.selection?.language?.let(TranslationLanguages::forSpeech)
        val engine = translator ?: return
        val ready = TranslationCatalog.languages
            .filter { source != null && it != source && engine.installed(source, it) }
            .map { code ->
                name(code) to {
                    settings.targetLanguage = code
                    updateLanguages()
                }
            }
        panel?.choose(ready + (text(R.string.panel_get_translation) to { openApp(R.string.need_translation_files) }))
    }

    override fun onSwap() {
        if (phase == Phase.TRANSCRIBING) return
        val source = settings.selection?.language?.let(TranslationLanguages::forSpeech) ?: return
        val target = settings.targetLanguage
        val spoken = spokenLanguages().firstOrNull { TranslationLanguages.forSpeech(it) == target }
            ?: return toast(R.string.panel_no_speech_pack)
        settings.targetLanguage = source
        speak(spoken)
        updateLanguages()
    }

    /** From here on the recording is in the selected language. What was said keeps its own. */
    private fun switchRecording() {
        val recording = segments.takeIf { phase == Phase.RECORDING } ?: return
        val model = selectedModel() ?: return
        val keep = recording.switch(model)
        previewText = ""
        if (!settings.livePreview) return
        val engine = speech ?: return
        engine.finishPreview { text ->
            if (phase != Phase.RECORDING || segments !== recording) return@finishPreview
            // A stretch too short to keep is transcribed with the new language instead.
            if (keep) earlierText = TextSplice.join(earlierText, text)
            previewText = ""
            panel?.show(earlierText.ifEmpty { null })
        }
        engine.startPreview(model.file, model.language)
    }

    private fun installer() = PackInstaller(PackInstaller.directoryIn(noBackupFilesDir))

    private fun installedPacks() = installer().let { installer -> PackCatalog.packs.filter(installer::isInstalled) }

    private fun haptic() = panel?.view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    private fun finishRecording() {
        haptic()
        phase = Phase.TRANSCRIBING
        recorder?.stop()
    }

    private data class Model(val file: File, val language: String)

    private fun selectedModel(): Model? {
        val selection = settings.selection ?: return null
        val pack = PackCatalog.packs.find { it.id == selection.packId } ?: return null
        val installer = installer()
        return if (installer.isInstalled(pack)) Model(installer.modelFile(pack), selection.language) else null
    }

    private fun startRecording() {
        if (fieldOf(focusedNode()) != Field.TEXT) return onCancel()
        bubble?.hideResult()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return openApp(R.string.need_microphone)
        }
        val model = selectedModel() ?: return openApp(R.string.need_language)
        val engine = speech ?: return
        previewText = ""
        earlierText = ""
        copyOnly = false
        val recording = Segments(model, Recorder.BYTES_PER_SECOND / 3)
        segments = recording
        if (settings.livePreview) engine.startPreview(model.file, model.language) else engine.prepare(model.file)
        haptic()
        phase = Phase.RECORDING
        panel?.show(null)
        recorder = Recorder(
            handler,
            onLevel = { panel?.level(it) },
            onFinished = ::onRecorded,
            onAudio = { pcm ->
                recording.add(pcm.size)
                engine.feed(pcm)?.let { text -> handler.post { showPreview(text) } }
            },
        ).also { it.start() }
    }

    private fun showPreview(text: String) {
        if (phase != Phase.RECORDING || text.isEmpty() || text == previewText) return
        previewText = text
        panel?.show(TextSplice.join(earlierText, text))
    }

    private fun cancelRecording() {
        if (phase == Phase.IDLE) return
        job++
        translation?.cancelled = true
        translation = null
        recorder?.cancel()
        recorder = null
        segments = null
        speech?.stopPreview()
        phase = Phase.IDLE
        speech?.idle()
    }

    private fun onRecorded(outcome: Recorder.Outcome) {
        recorder = null
        speech?.stopPreview()
        phase = Phase.TRANSCRIBING
        val recording = segments
        segments = null
        val problem = when (outcome) {
            Recorder.Outcome.Silenced -> R.string.mic_busy
            Recorder.Outcome.Failed -> R.string.mic_failed
            is Recorder.Outcome.Audio ->
                if (outcome.pcm.size < Recorder.BYTES_PER_SECOND / 3) R.string.too_short else null
        }
        if (recording == null || problem != null || outcome !is Recorder.Outcome.Audio) {
            speech?.idle()
            toast(problem ?: R.string.need_language)
            return settle()
        }
        val started = job
        val stretches = recording.split(outcome.pcm).map { SpeechEngine.Stretch(it.value.file, it.value.language, it.pcm) }
        panel?.status(R.string.bubble_working)
        speech?.transcribe(stretches) { if (started == job) transcribed(it) }
    }

    private fun transcribed(result: Result<SpeechEngine.Transcript>) {
        val transcript = result.getOrNull()
        if (transcript == null) {
            Log.w(TAG, "transcription failed: ${result.exceptionOrNull()?.javaClass?.simpleName}")
            toast(R.string.transcription_failed)
            return settle()
        }
        if (transcript.text.isBlank()) {
            toast(R.string.no_speech)
            return settle()
        }
        val engine = translator
        if (!settings.translate || engine == null) return deliver(transcript.text, original = null)
        val target = settings.targetLanguage
        val plan = TranslationPlan.of(transcript.parts, target)
        if (plan.unsupported) toast(R.string.translation_unsupported)
        if (plan.sources.isEmpty()) return deliver(transcript.text, original = null)
        if (plan.sources.any { !engine.installed(it, target) }) {
            toast(R.string.need_translation_files)
            return deliver(transcript.text, original = null)
        }
        translate(plan.steps, target) { translated ->
            if (translated == null) {
                toast(R.string.translation_failed)
                deliver(transcript.text, original = null)
            } else {
                deliver(translated, original = transcript.text)
            }
        }
    }

    /** [done] gets null on failure, and is not called if the job was cancelled. */
    private fun translate(steps: List<TranslationPlan.Step>, target: String, done: (String?) -> Unit) {
        val engine = translator ?: return
        val started = job
        panel?.status(R.string.translating)
        translation = engine.translate(steps, target, Tone.DEFAULT, false, { panel?.show(it) }) { result ->
            if (started != job) return@translate
            translation = null
            val output = result.getOrNull()
            if (result.isFailure) {
                Log.w(TAG, "translation failed: ${result.exceptionOrNull()?.javaClass?.simpleName}")
                done(null)
            } else if (output != null) {
                done(output.text)
            }
        }
    }

    /** Inserts [text], or copies it. [original] is what was said, when [text] is its translation. */
    private fun deliver(text: String, original: String?) {
        val focused = focusedNode()
        val inserter = Inserter(this)
        val field = fieldOf(focused)
        // In a web page there may be no node, and the input connection alone takes the text.
        val node = focused?.takeIf { field == Field.TEXT }
        val app = node?.packageName?.toString() ?: editorPackage()
        val allowed = AppFilter.allows(settings.onlyListedApps, settings.listedApps, app, packageName)
        val insertion = if (!copyOnly && allowed && field == Field.TEXT) {
            inserter.insert(node, text, InsertMethod.entries)
        } else {
            null
        }
        if (insertion == null) {
            inserter.copy(text)
            // Android 13+ confirms a copy itself.
            if (!copyOnly) toast(R.string.copied) else if (Build.VERSION.SDK_INT < 33) toast(R.string.copy_done)
        }
        settle()
        if (insertion != null && original != null) offer(insertion, original)
    }

    /** The bar with Undo and, after dictating a translation, Use original. */
    private fun offer(insertion: Insertion, original: String?) {
        fun take(value: String?) {
            bubble?.hideResult()
            if (insertion.replace(value)) return
            if (value == null) return toast(R.string.undo_unavailable)
            Inserter(this).copy(value)
            toast(R.string.original_copied)
        }
        val bar = ResultBar(
            Localization.wrap(this),
            ::text,
            undo = { take(null) },
            original = original?.let { words -> { take(words) } },
            close = { bubble?.hideResult() },
        )
        bubble?.showResult(bar.view)
    }

    override fun onTranslateField() {
        if (phase != Phase.IDLE) return
        val node = focusedNode()?.takeIf { fieldOf(it) == Field.TEXT } ?: return toast(R.string.field_unreadable)
        val inserter = Inserter(this)
        val snapshot = inserter.whole(node)
        val words = inserter.read(node)
        if (words.isBlank()) return toast(R.string.field_empty)
        if (words.length > MAX_FIELD_CHARS) return toast(R.string.field_too_long)
        val spoken = settings.selection?.language?.let(TranslationLanguages::forSpeech) ?: return toast(R.string.need_language)
        val (source, target) = TranslationPlan.direction(words, spoken, settings.targetLanguage)
        if (source == target) return toast(R.string.field_same_language)
        if (translator?.installed(source, target) != true) return toast(R.string.need_translation_files)
        phase = Phase.TRANSCRIBING
        translate(listOf(TranslationPlan.Step(source, words)), target) { translated ->
            val insertion = translated?.let { inserter.replaceRead(node, snapshot, it) }
            if (translated == null) {
                toast(R.string.translation_failed)
            } else if (insertion == null) {
                inserter.copy(translated)
                toast(R.string.copied)
            }
            settle()
            if (insertion != null) offer(insertion, original = null)
        }
    }

    /** Returns to rest: the panel goes, and the button comes back if there is a field for it. */
    private fun settle() {
        phase = Phase.IDLE
        closePanel()
    }

    private fun toast(message: Int) = Toast.makeText(this, text(message), Toast.LENGTH_SHORT).show()

    private fun openApp(message: Int) {
        cancelRecording()
        closePanel()
        toast(message)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private companion object {
        const val TAG = "DictationService"
        const val MAX_FIELD_CHARS = 4000
        const val MIN_KEYBOARD_DP = 64
        const val TOLERANCE_DP = 4
        const val MAX_TRANSIT_CHECKS = 10
        const val TRANSIT_RECHECK_MS = 150L
        val FIELD_RECHECK_MS = longArrayOf(250, 500, 1000, 2000)
    }
}
