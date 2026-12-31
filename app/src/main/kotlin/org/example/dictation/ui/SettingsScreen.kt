// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.example.dictation.R
import org.example.dictation.Settings
import org.example.dictation.models.ModelSource
import org.example.dictation.service.bubbleColor
import kotlin.math.roundToInt

/** 0 is the phone's own accent. */
private val swatches = listOf(0, 0xFF3B5BDB, 0xFF0B7285, 0xFF2B8A3E, 0xFFE8590C, 0xFFC2255C, 0xFF495057).map { it.toInt() }

@Composable
fun SettingsScreen(
    settings: Settings,
    missing: SetupStep,
    onChanged: () -> Unit,
    onBack: () -> Unit,
    onLanguages: () -> Unit,
    onApps: () -> Unit,
) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(settings.uiLanguage) }
    var size by remember { mutableStateOf(settings.bubbleSize.toFloat()) }
    var color by remember { mutableStateOf(settings.bubbleColor) }
    var hue by remember { mutableStateOf(220f) }
    var anyField by remember { mutableStateOf(settings.anyField) }
    var preview by remember { mutableStateOf(settings.livePreview) }
    var source by remember { mutableStateOf(settings.source) }
    var dialog by rememberSaveable { mutableStateOf(false) }
    var reset by rememberSaveable { mutableStateOf(false) }

    fun pick(chosen: Int) {
        color = chosen
        settings.bubbleColor = chosen
    }

    Page(R.string.nav_settings, onBack) {
        if (missing == SetupStep.MICROPHONE) item { MicrophoneStep(onChanged) }
        if (missing == SetupStep.SERVICE) item { ServiceStep() }

        item { Section(R.string.section_language) }
        item {
            Column {
                listOf("en" to "English", "fa" to "فارسی", "system" to stringResource(R.string.language_system)).forEach { (code, name) ->
                    Choice(name, language == code) {
                        if (language != code) {
                            language = code
                            settings.uiLanguage = code
                            (context as? Activity)?.recreate()
                        }
                    }
                }
            }
        }

        item { Section(R.string.section_button) }
        item {
            val shown = Color(bubbleColor(context, color))
            Box(Modifier.fillMaxWidth().height(88.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(size.dp).background(shown, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(R.drawable.ic_mic), null, Modifier.size((size / 2).dp),
                        tint = if (shown.luminance() > 0.5f) Color.Black else Color.White,
                    )
                }
            }
        }
        item {
            Text(stringResource(R.string.button_size, size.roundToInt()))
            Slider(
                value = size,
                onValueChange = { size = it },
                valueRange = 40f..80f,
                steps = 9,
                onValueChangeFinished = { settings.bubbleSize = size.roundToInt() },
            )
        }
        item {
            Text(stringResource(R.string.button_color))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                swatches.forEachIndexed { index, swatch ->
                    val name = if (swatch == 0) stringResource(R.string.color_system) else stringResource(R.string.color_named, index)
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .selectable(selected = color == swatch, role = Role.RadioButton) { pick(swatch) }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        val ring = if (color == swatch) MaterialTheme.colorScheme.onSurface else Color.Transparent
                        Box(
                            Modifier.size(40.dp).border(2.dp, ring, CircleShape).size(32.dp).background(Color(bubbleColor(context, swatch)), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (swatch == 0) Text("A", color = Color.White)
                        }
                    }
                }
            }
        }
        item {
            val custom = stringResource(R.string.color_custom)
            Text(custom)
            Slider(
                value = hue,
                onValueChange = { hue = it },
                valueRange = 0f..360f,
                onValueChangeFinished = { pick(Color.hsv(hue.coerceIn(0f, 359f), 0.7f, 0.7f).toArgb()) },
                modifier = Modifier.semantics { contentDescription = custom },
            )
        }
        item {
            Column {
                Choice(stringResource(R.string.show_any), anyField, stringResource(R.string.show_any_help)) {
                    anyField = true
                    settings.anyField = true
                }
                Choice(stringResource(R.string.show_keyboard), !anyField) {
                    anyField = false
                    settings.anyField = false
                }
                OptionRow(
                    stringResource(R.string.setting_preview),
                    Modifier.toggleable(value = preview, role = Role.Switch) {
                        preview = it
                        settings.livePreview = it
                    },
                    stringResource(R.string.setting_preview_help),
                    trailing = { Switch(checked = preview, onCheckedChange = null) },
                )
                OptionRow(
                    stringResource(R.string.setting_apps),
                    Modifier.clickable(role = Role.Button, onClick = onApps),
                    stringResource(R.string.setting_apps_help),
                    leading = { AppIcon(R.drawable.ic_apps) },
                )
                OptionRow(
                    stringResource(if (reset) R.string.setting_position_done else R.string.setting_position),
                    Modifier.clickable(role = Role.Button) {
                        context.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().clear().apply()
                        reset = true
                    },
                )
            }
        }

        item { Section(R.string.nav_packs) }
        item {
            Column {
                OptionRow(
                    stringResource(R.string.nav_packs),
                    Modifier.clickable(role = Role.Button, onClick = onLanguages),
                    leading = { AppIcon(R.drawable.ic_download) },
                )
                OptionRow(
                    stringResource(R.string.source_title),
                    Modifier.clickable(role = Role.Button) { dialog = true },
                    if (source == ModelSource.DEFAULT) "Hugging Face" else stringResource(R.string.source_mirror),
                )
            }
        }
    }

    if (dialog) {
        SourceDialog(source, onDismiss = { dialog = false }) {
            settings.source = it
            source = it
            dialog = false
        }
    }
}

@Composable
private fun Choice(title: String, selected: Boolean, detail: String? = null, onClick: () -> Unit) {
    OptionRow(
        title,
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        detail,
        leading = { RadioButton(selected = selected, onClick = null) },
    )
}

/** The address is only shown when the user asks for a mirror of their own. */
@Composable
private fun SourceDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var mirror by rememberSaveable { mutableStateOf(current != ModelSource.DEFAULT) }
    var text by rememberSaveable { mutableStateOf(if (current == ModelSource.DEFAULT) "" else current) }
    val chosen = if (mirror) ModelSource.normalize(text) else ModelSource.DEFAULT
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.source_title)) },
        text = {
            Column {
                Choice("Hugging Face", !mirror) { mirror = false }
                Choice(stringResource(R.string.source_mirror), mirror) { mirror = true }
                if (mirror) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(stringResource(R.string.source_address)) },
                        isError = text.isNotEmpty() && chosen == null,
                        singleLine = true,
                    )
                }
                Text(stringResource(R.string.source_help), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { chosen?.let(onSave) }, enabled = chosen != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
