// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

/** One downloadable model, covering one or more languages. */
data class Pack(
    val id: String,
    /** SHA-256 of the compressed file. */
    val sha256: String,
    val bytes: Long,
    val installedBytes: Long,
    val languages: List<String>,
    /** "tzf" for speech, "ttpack" for translation. */
    val format: String = "tzf",
) {
    val fileName: String get() = "$id.$format.gz"
}
