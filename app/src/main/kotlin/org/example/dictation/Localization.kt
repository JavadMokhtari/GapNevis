// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** English unless the user picks Persian or "as the system". */
object Localization {
    fun wrap(context: Context): Context {
        val choice = Settings(context).uiLanguage
        if (choice == "system") return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(choice))
        return context.createConfigurationContext(config)
    }
}
