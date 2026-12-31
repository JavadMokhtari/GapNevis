// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.example.dictation.R
import org.example.dictation.Selection
import org.example.dictation.editor.EditorStore
import org.example.dictation.models.LanguageName
import org.example.dictation.models.ModelStore
import org.example.dictation.models.PackCatalog
import org.example.dictation.models.PackState

/** Speech or an audio file in, editable text out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscribeScreen(
    selection: Selection?,
    onSelect: (Selection) -> Unit,
    missing: SetupStep,
    onMenu: () -> Unit,
    onSetup: () -> Unit,
    onLanguages: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val value = EditorStore.value
    val status = EditorStore.status
    val busy = status != EditorStore.Status.Idle
    val empty = value.text.isEmpty()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val message = EditorStore.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            EditorStore.message = null
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) EditorStore.record(context) else EditorStore.message = R.string.need_microphone
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) EditorStore.transcribe(context, uri)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val done = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(EditorStore.value.text.toByteArray()) }
            }.isSuccess
            EditorStore.message = if (done) R.string.editor_saved else R.string.editor_save_failed
        }
    }
    val cleared = stringResource(R.string.editor_cleared)
    val undo = stringResource(R.string.undo)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_transcribe)) },
                navigationIcon = { BarButton(R.drawable.ic_menu, R.string.menu, onClick = onMenu) },
                actions = {
                    BarButton(R.drawable.ic_copy, R.string.editor_copy, !empty) {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("dictation", value.text))
                        // Android 13+ confirms a copy itself.
                        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.copy_done, Toast.LENGTH_SHORT).show()
                    }
                    BarButton(R.drawable.ic_share, R.string.editor_share, !empty) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value.text)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                    BarButton(R.drawable.ic_save, R.string.editor_save, !empty) { save.launch("dictation.txt") }
                    BarButton(R.drawable.ic_delete, R.string.editor_clear, !empty && !busy) {
                        val old = EditorStore.clear()
                        scope.launch {
                            val answer = snackbar.showSnackbar(cleared, undo, duration = SnackbarDuration.Long)
                            if (answer == SnackbarResult.ActionPerformed) EditorStore.restore(old)
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (missing == SetupStep.SERVICE || missing == SetupStep.MICROPHONE) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.banner_service), Modifier.weight(1f))
                        TextButton(onSetup) { Text(stringResource(R.string.banner_fix)) }
                    }
                }
            }
            LanguagePicker(selection, onSelect, onLanguages)
            OutlinedTextField(
                value = value,
                onValueChange = EditorStore::edit,
                modifier = Modifier.fillMaxWidth().weight(1f),
                // Each paragraph takes its own direction, so Persian and English both read correctly.
                textStyle = TextStyle(fontFamily = Vazirmatn, fontSize = 18.sp, lineHeight = 30.sp, textDirection = TextDirection.Content),
                placeholder = { Text(stringResource(R.string.editor_hint)) },
            )
            when (status) {
                is EditorStore.Status.Recording -> {
                    val time = "%d:%02d".format(status.seconds / 60, status.seconds % 60)
                    Text(stringResource(R.string.editor_listening, time))
                    LinearProgressIndicator(progress = { status.level }, modifier = Modifier.fillMaxWidth())
                }
                EditorStore.Status.Working -> {
                    Text(stringResource(R.string.editor_working) + " " + stringResource(R.string.editor_keep_open))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                EditorStore.Status.Idle -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val recording = status is EditorStore.Status.Recording
                Button(
                    onClick = {
                        if (recording) {
                            EditorStore.finishRecording()
                        } else if (hasMicrophone(context)) {
                            EditorStore.record(context)
                        } else {
                            permission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = status != EditorStore.Status.Working,
                    modifier = Modifier.weight(1f),
                ) {
                    AppIcon(if (recording) R.drawable.ic_stop else R.drawable.ic_mic, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(if (recording) R.string.editor_stop else R.string.editor_record))
                }
                OutlinedButton(
                    onClick = { if (busy) EditorStore.cancel() else open.launch(arrayOf("audio/*", "video/*", "application/ogg")) },
                    modifier = Modifier.weight(1f),
                ) {
                    AppIcon(if (busy) R.drawable.ic_close else R.drawable.ic_file, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(if (busy) R.string.cancel else R.string.editor_file))
                }
            }
        }
    }
}

@Composable
private fun LanguagePicker(selection: Selection?, onSelect: (Selection) -> Unit, onLanguages: () -> Unit) {
    val locale = LocalContext.current.resources.configuration.locales[0]
    var open by remember { mutableStateOf(false) }
    val installed = PackCatalog.packs
        .filter { ModelStore.states[it.id] == PackState.Installed }
        .sortedBy { it.id != selection?.packId }
        .flatMap { pack -> pack.languages.map { Selection(pack.id, it) } }
        .distinctBy { it.language }
    if (selection == null) {
        FilledTonalButton(onLanguages) { Text(stringResource(R.string.editor_get_language)) }
        return
    }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(stringResource(R.string.language_current, LanguageName.full(selection.language, locale))) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            installed.forEach { item ->
                DropdownMenuItem(
                    text = { Text(LanguageName.full(item.language, locale)) },
                    onClick = {
                        onSelect(item)
                        open = false
                    },
                )
            }
        }
    }
}
