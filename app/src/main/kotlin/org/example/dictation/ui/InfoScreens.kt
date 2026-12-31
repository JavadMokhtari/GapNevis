// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.example.dictation.R
import org.example.dictation.core.engineVersion

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val tips = listOf(
        R.string.help_1_title to R.string.help_1,
        R.string.help_2_title to R.string.help_2,
        R.string.help_3_title to R.string.help_3,
        R.string.help_4_title to R.string.help_4,
        R.string.help_5_title to R.string.help_5,
    )
    Page(R.string.nav_help, onBack) {
        items(tips) { (title, body) ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(body))
                }
            }
        }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Page(R.string.nav_privacy, onBack) {
        item { Text(stringResource(R.string.disclosure_body)) }
        item { Text(stringResource(R.string.privacy_extra)) }
    }
}

private class Component(val name: String, val license: String, val file: String)

private val components = listOf(
    Component("Dictation", "GPL-3.0-or-later", "GPL-3.0.txt"),
    Component("TinyASR (engine and models)", "GPL-3.0-or-later", "GPL-3.0.txt"),
    Component("Silero VAD", "MIT", "silero_vad_LICENSE.txt"),
    Component("Vazirmatn font", "SIL Open Font License 1.1", "Vazirmatn-OFL.txt"),
    Component("Material Symbols", "Apache-2.0", "Apache-2.0.txt"),
    Component("Jetpack Compose and Kotlin", "Apache-2.0", "Apache-2.0.txt"),
    Component("JNA", "Apache-2.0 (dual-licensed)", "Apache-2.0.txt"),
    Component("UniFFI", "MPL-2.0", "MPL-2.0.txt"),
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // One list item per line: the GPL is too long to lay out as a single text.
    val lines = remember(open) {
        open?.let { file -> context.assets.open("licenses/$file").bufferedReader().use { it.readLines() } }.orEmpty()
    }
    BackHandler(enabled = open != null) { open = null }
    Page(R.string.nav_licenses, onBack = { if (open != null) open = null else onBack() }) {
        if (open == null) {
            items(components) {
                OptionRow(it.name, Modifier.clickable(role = Role.Button) { open = it.file }, it.license)
            }
        } else {
            items(lines) {
                Text(it, style = TextStyle(textDirection = TextDirection.Ltr).merge(MaterialTheme.typography.bodySmall))
            }
        }
    }
}

private const val CITATION =
    "W. Chen, S. Takamichi, S. Shiota, S. Fukayama, S. Cornell and S. Watanabe, “YODAS v3: Over 1 Million " +
        "Hours of High-Bandwidth, Stereophonic, Multilingual Speech”, Interspeech 2026, doi:10.21437/Interspeech.2026-386."

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    // Both come from res/values/config.xml.
    val developer = stringResource(R.string.developer_name)
    val source = stringResource(R.string.source_url)
    fun visit(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Page(R.string.nav_about, onBack) {
        item {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(72.dp).background(Color(0xFF3B5BDB), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_mic), null, Modifier.size(36.dp), tint = Color.White)
                }
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.about_tagline))
                Text(
                    stringResource(R.string.about_version, version, engineVersion().toLong()),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item {
            Text(
                if (developer.isNotBlank()) stringResource(R.string.about_developer, developer)
                else stringResource(R.string.about_contributors),
            )
        }
        item { Text(stringResource(R.string.about_license)) }
        if (source.isNotBlank()) {
            item { OutlinedButton({ visit(source) }) { Text(stringResource(R.string.about_source)) } }
            item { OutlinedButton({ visit(source.trimEnd('/') + "/issues") }) { Text(stringResource(R.string.about_issues)) } }
        }
        item { Text(stringResource(R.string.about_credits)) }
        item {
            Text(CITATION, style = TextStyle(textDirection = TextDirection.Ltr).merge(MaterialTheme.typography.bodySmall))
        }
    }
}
