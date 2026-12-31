// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.example.dictation.R
import org.example.dictation.Settings
import org.example.dictation.models.LanguageName
import org.example.dictation.models.ModelStore
import org.example.dictation.models.Pack
import org.example.dictation.models.PackState
import org.example.dictation.models.TranslationCatalog
import org.example.dictation.models.TranslationLanguages

/** Download the files for one direction of translation, and delete languages again. */
@Composable
fun TranslationScreen(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    fun name(code: String) = LanguageName.full(code, locale)
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    fun state(pack: Pack) = ModelStore.states[ModelStore.key(pack)] ?: PackState.Idle(0, null)

    val spoken = settings.selection?.language?.let(TranslationLanguages::forSpeech)
    var from by rememberSaveable { mutableStateOf(spoken ?: "fa") }
    var to by rememberSaveable { mutableStateOf(settings.targetLanguage) }
    val languages = remember(locale) { TranslationCatalog.languages.sortedBy(::name) }

    val parts = if (from == to) emptyList() else TranslationCatalog.partsFor(from, to)
    val missing = parts.filter { state(it) != PackState.Installed }
    val busy = missing.filter { state(it) is PackState.Queued || state(it) is PackState.Downloading }
    val failed = missing.mapNotNull { (state(it) as? PackState.Idle)?.failure }.firstOrNull()

    val installed = languages.mapNotNull { code ->
        val files = TranslationCatalog.parts.filter { it.id == code || it.id == "${code}_in" || it.id == "${code}_out" }
        val present = files.filter { state(it) == PackState.Installed }
        if (present.isEmpty()) null else code to present
    }

    Page(R.string.nav_translation, onBack) {
        item { Text(stringResource(R.string.translation_intro)) }
        item { Pick(R.string.panel_from, from, languages, ::name) { from = it } }
        item { Pick(R.string.panel_to, to, languages, ::name) { to = it } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    from == to -> Text(stringResource(R.string.field_same_language))
                    missing.isEmpty() -> Text(stringResource(R.string.translation_ready))
                    busy.isNotEmpty() -> {
                        val total = missing.sumOf { it.bytes }
                        val done = missing.sumOf { (state(it) as? PackState.Downloading)?.bytes ?: 0L }
                        LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.downloading, size(done), size(total)))
                        TextButton(onClick = { busy.forEach(ModelStore::cancel) }) { Text(stringResource(R.string.cancel)) }
                    }
                    else -> {
                        failed?.let { Text(stringResource(message(it)), color = MaterialTheme.colorScheme.error) }
                        Button(onClick = {
                            settings.targetLanguage = to
                            missing.forEach { ModelStore.download(it, settings.source) }
                        }) {
                            Text("${stringResource(R.string.download)} (${size(missing.sumOf { it.bytes })})")
                        }
                    }
                }
            }
        }
        item { Section(R.string.translation_installed) }
        items(installed, key = { it.first }) { (code, files) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(name(code), style = MaterialTheme.typography.titleMedium)
                        Text(size(files.sumOf { it.installedBytes }), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = {
                        files.forEach(ModelStore::delete)
                        // The shared core goes with the last language.
                        if (installed.size == 1) TranslationCatalog.parts.filter { it.id == "core" }.forEach(ModelStore::delete)
                    }) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}

@Composable
private fun Pick(label: Int, chosen: String, codes: List<String>, name: (String) -> String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("${stringResource(label)} ${name(chosen)}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            codes.forEach { code ->
                DropdownMenuItem(text = { Text(name(code)) }, onClick = {
                    open = false
                    onPick(code)
                })
            }
        }
    }
}
