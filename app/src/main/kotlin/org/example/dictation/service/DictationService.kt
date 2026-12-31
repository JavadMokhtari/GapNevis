// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.Manifest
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
class DictationService : AccessibilityService(), BubbleController.Listener {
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
            bubble?.phase = value
        }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            cancelRecording()
            bubble?.hide()
            state = KeyboardState.Hidden
            speech?.releaseNow() // nothing will be dictated for a while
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
            bubble?.hide()
            state = KeyboardState.Hidden
        } else {
            bubble?.refresh()
        }
        schedule()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (phase == Phase.IDLE && level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) speech?.releaseNow()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacksAndMessages(null)
        if (bubble != null) {
            unregisterReceiver(screenOff)
            getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(settingsChanged)
        }
        cancelRecording()
        bubble?.hide()
        bubble = null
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
            bubble?.hide()
        } else if (shown?.field == Field.TEXT) {
            updateLanguage()
            bubble?.show(shown.keyboard)
        } else if (phase == Phase.IDLE) {
            bubble?.hide()
        }
        // Otherwise a dictation is running: its button stays, so it can be stopped or cancelled.
    }

    override fun onTap(view: View) {
        when (phase) {
            Phase.IDLE -> startRecording(view)
            Phase.RECORDING -> finishRecording(view)
            Phase.TRANSCRIBING -> Unit
        }
    }

    override fun onCopy() {
        copyOnly = true
        if (phase == Phase.RECORDING) finishRecording(null)
    }

    override fun onCancel() {
        cancelRecording()
        if ((state as? KeyboardState.Shown)?.field != Field.TEXT) bubble?.hide()
    }

    override fun onDismiss() {
        cancelRecording()
        (state as? KeyboardState.Shown).let { dismissal.dismiss(it?.app, it?.keyboard != null) }
        state = KeyboardState.Hidden
        bubble?.hide()
    }

    override fun onLanguage() {
        val selection = settings.selection ?: return
        val next = QuickLanguages.next(selection.language, quickLanguages(selection.language))
        val packs = installedPacks().filter { next in it.languages }
        val pack = packs.find { it.id == selection.packId } ?: packs.firstOrNull() ?: return
        settings.selection = Selection(pack.id, next)
        updateLanguage()
        val name = LanguageName.full(next, Localization.wrap(this).resources.configuration.locales[0])
        switchRecording(name)
    }

    /** From here on the recording is in the selected language. What was said keeps its own. */
    private fun switchRecording(name: String) {
        val recording = segments.takeIf { phase == Phase.RECORDING }
        val model = selectedModel()
        if (recording == null || model == null) {
            bubble?.preview(name)
            return
        }
        val keep = recording.switch(model)
        previewText = ""
        bubble?.preview(label(name))
        if (!settings.livePreview) return
        val engine = speech ?: return
        engine.finishPreview { text ->
            if (phase != Phase.RECORDING || segments !== recording) return@finishPreview
            // A stretch too short to keep is transcribed with the new language instead.
            if (keep) earlierText = TextSplice.join(earlierText, text)
            previewText = ""
            bubble?.preview(label(name))
        }
        engine.startPreview(model.file, model.language)
    }

    /** The earlier words stay in view beside the new language's name until more are heard. */
    private fun label(name: String) = if (earlierText.isEmpty()) name else TextSplice.join(earlierText, "· $name")

    private fun installer() = PackInstaller(PackInstaller.directoryIn(noBackupFilesDir))

    private fun installedPacks() = installer().let { installer -> PackCatalog.packs.filter(installer::isInstalled) }

    private fun quickLanguages(current: String): List<String> {
        val installed = installedPacks()
        val pack = installed.find { it.id == settings.selection?.packId }
        return QuickLanguages.list(current, settings.recentLanguages, pack?.languages.orEmpty(), installed.flatMap { it.languages }.toSet())
    }

    private fun updateLanguage() {
        val current = settings.selection?.language
        bubble?.language = if (current == null || quickLanguages(current).size < 2) "" else current.take(2).uppercase()
    }

    private fun finishRecording(view: View?) {
        view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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

    private fun startRecording(view: View) {
        val shown = state as? KeyboardState.Shown ?: return
        // Checked again at the moment of the tap, in case the field changed without an event.
        val field = fieldOf(focusedNode())
        if (field != Field.TEXT) return publish(shown.copy(field = field))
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
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        updateLanguage()
        phase = Phase.RECORDING
        recorder = Recorder(
            handler,
            onLevel = { bubble?.level(it) },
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
        bubble?.preview(TextSplice.join(earlierText, text))
    }

    private fun cancelRecording() {
        if (phase == Phase.IDLE) return
        job++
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
        speech?.transcribe(stretches) { if (started == job) deliver(it) }
    }

    private fun deliver(result: Result<SpeechEngine.Transcript>) {
        val transcript = result.getOrNull()
        if (transcript == null) {
            Log.w(TAG, "transcription failed: ${result.exceptionOrNull()?.javaClass?.simpleName}")
            toast(R.string.transcription_failed)
        } else if (transcript.text.isBlank()) {
            toast(R.string.no_speech)
        } else {
            val focused = focusedNode()
            val inserter = Inserter(this)
            val field = fieldOf(focused)
            // In a web page there may be no node, and the input connection alone takes the text.
            val node = focused?.takeIf { field == Field.TEXT }
            val app = node?.packageName?.toString() ?: editorPackage()
            val allowed = AppFilter.allows(settings.onlyListedApps, settings.listedApps, app, packageName)
            val inserted = !copyOnly && allowed && field == Field.TEXT &&
                inserter.insert(node, transcript.text, InsertMethod.entries) != null
            if (!inserted) {
                inserter.copy(transcript.text)
                // Android 13+ confirms a copy itself.
                if (!copyOnly) toast(R.string.copied) else if (Build.VERSION.SDK_INT < 33) toast(R.string.copy_done)
            }
        }
        settle()
    }

    /** Returns to rest, hiding the button if its reason to be on screen has gone. */
    private fun settle() {
        phase = Phase.IDLE
        if ((state as? KeyboardState.Shown)?.field != Field.TEXT) bubble?.hide()
    }

    private fun toast(message: Int) = Toast.makeText(this, text(message), Toast.LENGTH_SHORT).show()

    private fun openApp(message: Int) {
        toast(message)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private companion object {
        const val TAG = "DictationService"
        const val MIN_KEYBOARD_DP = 64
        const val TOLERANCE_DP = 4
        const val MAX_TRANSIT_CHECKS = 10
        const val TRANSIT_RECHECK_MS = 150L
        val FIELD_RECHECK_MS = longArrayOf(250, 500, 1000, 2000)
    }
}
