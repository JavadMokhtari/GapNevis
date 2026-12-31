// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import org.example.dictation.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.example.dictation.R

@Composable
fun Heading(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

/** Every first-run step except the language list, which is the model screen itself. */
@Composable
fun Onboarding(
    step: SetupStep,
    settings: Settings,
    onAccept: () -> Unit,
    onChanged: () -> Unit,
    onSkipService: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    Scaffold { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                SetupStep.DISCLOSURE -> {
                    // Before anything else, so that it can be read in the user's language.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en" to "English", "fa" to "فارسی").forEach { (code, name) ->
                            FilterChip(
                                selected = settings.uiLanguage == code,
                                onClick = {
                                    settings.uiLanguage = code
                                    (context as? Activity)?.recreate()
                                },
                                label = { Text(name) },
                            )
                        }
                    }
                    Heading(stringResource(R.string.disclosure_title))
                    Text(stringResource(R.string.disclosure_body))
                    Button(onAccept) { Text(stringResource(R.string.disclosure_accept)) }
                }
                SetupStep.MICROPHONE -> {
                    Heading(stringResource(R.string.mic_title))
                    MicrophoneStep(onChanged)
                }
                SetupStep.SERVICE -> {
                    Heading(stringResource(R.string.service_title))
                    ServiceStep()
                    TextButton(onSkipService) { Text(stringResource(R.string.service_skip)) }
                }
                SetupStep.LANGUAGE -> Unit
                SetupStep.DONE -> {
                    var practice by remember { mutableStateOf("") }
                    Heading(stringResource(R.string.done_title))
                    Text(stringResource(R.string.done_body))
                    OutlinedTextField(
                        value = practice,
                        onValueChange = { practice = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.done_field)) },
                    )
                    Button(onFinish) { Text(stringResource(R.string.done_finish)) }
                }
            }
        }
    }
}
