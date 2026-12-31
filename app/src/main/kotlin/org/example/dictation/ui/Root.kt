// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.example.dictation.R
import org.example.dictation.Selection
import org.example.dictation.Settings
import org.example.dictation.editor.EditorStore
import org.example.dictation.models.ModelStore
import org.example.dictation.models.PackState

enum class Screen(val title: Int, val icon: Int) {
    TRANSCRIBE(R.string.nav_transcribe, R.drawable.ic_edit),
    LANGUAGES(R.string.nav_packs, R.drawable.ic_download),
    TRANSLATION(R.string.nav_translation, R.drawable.ic_swap),
    SETTINGS(R.string.nav_settings, R.drawable.ic_settings),
    APPS(R.string.nav_apps, R.drawable.ic_apps),
    HELP(R.string.nav_help, R.drawable.ic_help),
    PRIVACY(R.string.nav_privacy, R.drawable.ic_privacy),
    LICENSES(R.string.nav_licenses, R.drawable.ic_license),
    ABOUT(R.string.nav_about, R.drawable.ic_info),
}

/** First-run setup, then the editor with every other screen in a side panel. */
@Composable
fun Root(settings: Settings, resumes: Int, incoming: Uri?, onIncomingUsed: () -> Unit) {
    val context = LocalContext.current
    var disclosed by remember { mutableStateOf(settings.disclosed) }
    var setupDone by remember { mutableStateOf(settings.setupDone) }
    var selection by remember { mutableStateOf(settings.selection) }
    var skipped by remember { mutableStateOf(settings.serviceSkipped) }
    var permissionResults by remember { mutableStateOf(0) }
    val microphone = remember(resumes, permissionResults) { hasMicrophone(context) }
    val service = remember(resumes) { isServiceOn(context) }
    // The button can change the language too, so look again on each return.
    LaunchedEffect(resumes) { selection = settings.selection }
    // A selection only counts while its model is on the device.
    val active = selection?.takeIf { ModelStore.states[it.packId] == PackState.Installed }
    val step = Setup.step(disclosed, microphone, service || skipped, active != null)

    fun select(value: Selection?) {
        settings.selection = value
        selection = value
    }

    if (!setupDone) {
        if (step == SetupStep.LANGUAGE) {
            ModelScreen(settings, selection, ::select, onBack = null)
        } else {
            Onboarding(
                step,
                settings,
                onAccept = {
                    settings.disclosed = true
                    disclosed = true
                },
                onChanged = { permissionResults++ },
                onSkipService = {
                    settings.serviceSkipped = true
                    skipped = true
                },
                onFinish = {
                    settings.setupDone = true
                    setupDone = true
                },
            )
        }
        return
    }

    var path by rememberSaveable { mutableStateOf(Screen.TRANSCRIBE.name) }
    val screen = Screen.valueOf(path.substringAfterLast(','))
    fun open(next: Screen) {
        path = when (next) {
            Screen.TRANSCRIBE -> next.name
            screen -> path
            else -> "$path,${next.name}"
        }
    }
    val back = { path = path.substringBeforeLast(',', Screen.TRANSCRIBE.name) }
    BackHandler(enabled = screen != Screen.TRANSCRIBE, onBack = back)
    LaunchedEffect(incoming) {
        if (incoming != null) {
            path = Screen.TRANSCRIBE.name
            EditorStore.transcribe(context, incoming)
            onIncomingUsed()
        }
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(
                        stringResource(R.string.app_name),
                        Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Screen.entries.forEach { item ->
                        NavigationDrawerItem(
                            label = { Text(stringResource(item.title)) },
                            selected = item == screen,
                            onClick = {
                                open(item)
                                scope.launch { drawer.close() }
                            },
                            icon = { AppIcon(item.icon) },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }
                }
            }
        },
        drawerState = drawer,
        gesturesEnabled = screen == Screen.TRANSCRIBE || drawer.isOpen,
    ) {
        when (screen) {
            Screen.TRANSCRIBE -> TranscribeScreen(
                active,
                ::select,
                missing = step,
                onMenu = { scope.launch { drawer.open() } },
                onSetup = { open(Screen.SETTINGS) },
                onLanguages = { open(Screen.LANGUAGES) },
            )
            Screen.LANGUAGES -> ModelScreen(settings, selection, ::select, onBack = back)
            Screen.TRANSLATION -> TranslationScreen(settings, back)
            Screen.SETTINGS -> SettingsScreen(
                settings,
                // Skipping or losing a permission is put right here.
                missing = Setup.step(true, microphone, service, true),
                onChanged = { permissionResults++ },
                onBack = back,
                onLanguages = { open(Screen.LANGUAGES) },
                onApps = { open(Screen.APPS) },
            )
            Screen.APPS -> AppsScreen(settings, back)
            Screen.HELP -> HelpScreen(back)
            Screen.PRIVACY -> PrivacyScreen(back)
            Screen.LICENSES -> LicensesScreen(back)
            Screen.ABOUT -> AboutScreen(back)
        }
    }
}
