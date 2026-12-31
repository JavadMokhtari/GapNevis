// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import org.example.dictation.R

fun hasMicrophone(context: Context) =
    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

fun isServiceOn(context: Context): Boolean =
    context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.packageName == context.packageName }

private fun openAppInfo(context: Context) = context.startActivity(
    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
)

@Composable
fun MicrophoneStep(onResult: () -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        onResult()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.mic_explain))
        Button({ request.launch(Manifest.permission.RECORD_AUDIO) }) { Text(stringResource(R.string.mic_allow)) }
        // After two refusals Android stops asking, and only App info can grant it.
        if (refused) {
            Text(stringResource(R.string.mic_refused))
            OutlinedButton({ openAppInfo(context) }) { Text(stringResource(R.string.open_app_info)) }
        }
    }
}

@Composable
fun ServiceStep() {
    val context = LocalContext.current
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.service_explain))
        Button({
            tried = true
            context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }) { Text(stringResource(R.string.accessibility_open)) }
        // Restricted settings exist from Android 13. The menu item appears only after one refusal.
        if (Build.VERSION.SDK_INT >= 33) {
            Text(stringResource(if (tried) R.string.restricted_after_try else R.string.restricted_before_try))
            if (tried) {
                Drawing(R.string.restricted_drawing_description) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.restricted_drawing_title))
                        Text("⋮", style = MaterialTheme.typography.headlineMedium)
                    }
                    Card { Text(stringResource(R.string.restricted_drawing_item), Modifier.padding(12.dp)) }
                }
                OutlinedButton({ openAppInfo(context) }) { Text(stringResource(R.string.open_app_info)) }
            }
        }
    }
}

/** A schematic of a system screen, read out by TalkBack as one description. */
@Composable
private fun Drawing(description: Int, content: @Composable () -> Unit) {
    val label = stringResource(description)
    Card(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
