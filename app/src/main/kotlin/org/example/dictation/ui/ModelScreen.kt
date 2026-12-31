// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.example.dictation.R
import org.example.dictation.Selection
import org.example.dictation.Settings
import org.example.dictation.models.InstallException.Reason
import org.example.dictation.models.LanguageName
import org.example.dictation.models.ModelStore
import org.example.dictation.models.Pack
import org.example.dictation.models.PackCatalog
import org.example.dictation.models.PackState

@Composable
fun ModelScreen(
    settings: Settings,
    selection: Selection?,
    onSelection: (Selection?) -> Unit,
    onBack: (() -> Unit)?,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = LocalContext.current.resources.configuration.locales[0]
    val titled = remember(locale) { PackCatalog.packs.map { it to LanguageName.title(it, locale) } }
    val shown = titled
        .filter { (pack, title) ->
            title.contains(query, ignoreCase = true) ||
                pack.languages.any { LanguageName.full(it, locale).contains(query, ignoreCase = true) }
        }
        .sortedWith(compareBy({ ModelStore.states[it.first.id] != PackState.Installed }, { it.second }))
    // A selection only counts while its model is actually on the device.
    val active = selection?.takeIf { ModelStore.states[it.packId] == PackState.Installed }

    Page(R.string.nav_packs, onBack) {
        item {
            Text(
                active?.let { stringResource(R.string.language_current, LanguageName.full(it.language, locale)) }
                    ?: stringResource(R.string.language_none),
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.search)) },
                singleLine = true,
            )
        }
        items(shown, key = { it.first.id }) { (pack, title) ->
            PackCard(
                pack = pack,
                title = title,
                state = ModelStore.states[pack.id] ?: PackState.Idle(0, null),
                selected = active?.takeIf { it.packId == pack.id }?.language,
                onSelect = { onSelection(Selection(pack.id, it)) },
                onDownload = { ModelStore.download(pack, settings.source) },
                onDelete = {
                    ModelStore.delete(pack)
                    if (selection?.packId == pack.id) onSelection(null)
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackCard(
    pack: Pack,
    title: String,
    state: PackState,
    selected: String?,
    onSelect: (String) -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // A heading, so that screen reader users can jump from pack to pack.
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.pack_size, size(pack.bytes), size(pack.installedBytes)),
                style = MaterialTheme.typography.bodySmall,
            )
            when (state) {
                PackState.Installed -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pack.languages.forEach { code ->
                            FilterChip(
                                selected = code == selected,
                                onClick = { onSelect(code) },
                                label = { Text(LanguageName.full(code, locale)) },
                            )
                        }
                    }
                    Action(R.string.delete, R.string.delete_named, title, onDelete)
                }
                PackState.Queued -> {
                    Text(stringResource(R.string.queued))
                    Action(R.string.cancel, R.string.cancel_named, title) { ModelStore.cancel(pack) }
                }
                is PackState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.bytes.toFloat() / pack.bytes },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        if (state.bytes < pack.bytes) stringResource(R.string.downloading, size(state.bytes), size(pack.bytes))
                        else stringResource(R.string.verifying),
                    )
                    Action(R.string.cancel, R.string.cancel_named, title) { ModelStore.cancel(pack) }
                }
                is PackState.Idle -> {
                    state.failure?.let { Text(stringResource(message(it)), color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val resume = state.partialBytes > 0
                        val label = stringResource(if (resume) R.string.resume else R.string.download)
                        val description = stringResource(
                            if (resume) R.string.resume_named else R.string.download_named, title,
                        )
                        Button(onDownload, Modifier.semantics { contentDescription = description }) { Text(label) }
                        if (resume) Action(R.string.delete, R.string.delete_named, title, onDelete)
                    }
                }
            }
        }
    }
}

/** A text button that names its pack for screen readers. */
@Composable
private fun Action(label: Int, namedLabel: Int, title: String, onClick: () -> Unit) {
    val description = stringResource(namedLabel, title)
    TextButton(onClick, Modifier.semantics { contentDescription = description }) { Text(stringResource(label)) }
}

internal fun message(reason: Reason) = when (reason) {
    Reason.SERVER -> R.string.error_server
    Reason.INSECURE -> R.string.error_insecure
    Reason.CHECKSUM -> R.string.error_checksum
    Reason.SPACE -> R.string.error_space
    Reason.INTERRUPTED, Reason.CANCELLED -> R.string.error_interrupted
}
