// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import android.content.Context
import org.example.dictation.models.ModelSource

/** The chosen dictation language and the pack that provides it. */
data class Selection(val packId: String, val language: String)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Only a custom source is stored, so that app updates can move the default. */
    var source: String
        get() = prefs.getString("source", null) ?: ModelSource.DEFAULT
        set(value) = prefs.edit().apply {
            if (value == ModelSource.DEFAULT) remove("source") else putString("source", value)
        }.apply()

    /** Set by the first screen. Until then the service reads nothing. */
    var disclosed: Boolean
        get() = prefs.getBoolean("disclosed", false)
        set(value) = prefs.edit().putBoolean("disclosed", value).apply()

    var setupDone: Boolean
        get() = prefs.getBoolean("setup", false)
        set(value) = prefs.edit().putBoolean("setup", value).apply()

    /** Whether text is shown above the button while speaking. */
    var livePreview: Boolean
        get() = prefs.getBoolean("preview", true)
        set(value) = prefs.edit().putBoolean("preview", value).apply()

    /** "en" (the default), "fa" or "system". */
    var uiLanguage: String
        get() = prefs.getString("ui_language", "en")!!
        set(value) = prefs.edit().putString("ui_language", value).apply()

    /** Diameter of the floating button in dp. */
    var bubbleSize: Int
        get() = prefs.getInt("bubble_size", 56).coerceIn(48, 80) // 40 and 44 were offered before
        set(value) = prefs.edit().putInt("bubble_size", value.coerceIn(48, 80)).apply()

    /** ARGB, or 0 for the system accent. */
    var bubbleColor: Int
        get() = prefs.getInt("bubble_color", 0)
        set(value) = prefs.edit().putInt("bubble_color", value).apply()

    /** Also offer the button when a field has focus without an on-screen keyboard. */
    var anyField: Boolean
        get() = prefs.getBoolean("any_field", true)
        set(value) = prefs.edit().putBoolean("any_field", value).apply()

    var onlyListedApps: Boolean
        get() = prefs.getBoolean("only_listed", false)
        set(value) = prefs.edit().putBoolean("only_listed", value).apply()

    var listedApps: Set<String>
        get() = prefs.getStringSet("apps", null)?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("apps", value).apply()

    var recentLanguages: List<String>
        get() = prefs.getString("recent", "")!!.split(',').filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("recent", value.joinToString(",")).apply()

    /** The user chose to use the app without the floating button. */
    var serviceSkipped: Boolean
        get() = prefs.getBoolean("skip_service", false)
        set(value) = prefs.edit().putBoolean("skip_service", value).apply()

    /** Whether what is dictated gets translated before it is inserted. */
    var translate: Boolean
        get() = prefs.getBoolean("translate", false)
        set(value) = prefs.edit().putBoolean("translate", value).apply()

    /** The translation language code to translate into. */
    var targetLanguage: String
        get() = prefs.getString("target", "en")!!
        set(value) = prefs.edit().putString("target", value).apply()

    var selection: Selection?
        get() {
            val pack = prefs.getString("pack", null) ?: return null
            val language = prefs.getString("language", null) ?: return null
            return Selection(pack, language)
        }
        set(value) = prefs.edit()
            .putString("recent", (listOfNotNull(value?.language) + recentLanguages).distinct().take(4).joinToString(","))
            .putString("pack", value?.packId)
            .putString("language", value?.language)
            .apply()
}
