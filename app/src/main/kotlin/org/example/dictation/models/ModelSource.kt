// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import java.net.URI
import java.net.URISyntaxException

object ModelSource {
    val DEFAULT =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/${PackCatalog.REVISION}/models/"

    /** The base URL with one trailing slash, or null unless it is a plain HTTPS address. */
    fun normalize(input: String): String? {
        val text = input.trim()
        val uri = try {
            URI(text)
        } catch (e: URISyntaxException) {
            return null
        }
        val plain = uri.userInfo == null && uri.query == null && uri.fragment == null
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.host.isNullOrEmpty() || !plain) return null
        return text.trimEnd('/') + "/"
    }
}
