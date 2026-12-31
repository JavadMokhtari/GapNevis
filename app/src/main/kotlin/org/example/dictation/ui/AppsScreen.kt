// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.example.dictation.R
import org.example.dictation.Settings

private class AppEntry(val id: String, val name: String, val icon: ImageBitmap)

private fun launchableApps(context: Context): List<AppEntry> {
    val manager = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return manager.queryIntentActivities(launcher, 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val icon = it.loadIcon(manager)
            icon.setBounds(0, 0, 96, 96)
            icon.draw(Canvas(bitmap))
            AppEntry(it.activityInfo.packageName, it.loadLabel(manager).toString(), bitmap.asImageBitmap())
        }
}

/** Where the floating button appears. */
@Composable
fun AppsScreen(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    var only by remember { mutableStateOf(settings.onlyListedApps) }
    var listed by remember { mutableStateOf(settings.listedApps) }
    var query by rememberSaveable { mutableStateOf("") }
    val apps by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.IO) {
            val first = settings.listedApps
            launchableApps(context).sortedWith(compareBy({ it.id !in first }, { it.name.lowercase() }))
        }
    }

    Page(R.string.nav_apps, onBack) {
        item {
            Column {
                listOf(false to R.string.apps_all, true to R.string.apps_only).forEach { (value, label) ->
                    OptionRow(
                        stringResource(label),
                        Modifier.selectable(selected = only == value, role = Role.RadioButton) {
                            only = value
                            settings.onlyListedApps = value
                        },
                        leading = { RadioButton(selected = only == value, onClick = null) },
                    )
                }
            }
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
        val all = apps
        if (all == null) {
            item {
                Text(stringResource(R.string.apps_loading))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        } else {
            items(all.filter { it.name.contains(query, ignoreCase = true) }, key = { it.id }) { app ->
                val checked = app.id in listed
                OptionRow(
                    app.name,
                    Modifier.toggleable(value = checked, role = Role.Checkbox) {
                        listed = if (it) listed + app.id else listed - app.id
                        settings.listedApps = listed
                    },
                    leading = { Image(app.icon, null, Modifier.size(40.dp)) },
                    trailing = { Checkbox(checked = checked, onCheckedChange = null) },
                )
            }
        }
    }
}
