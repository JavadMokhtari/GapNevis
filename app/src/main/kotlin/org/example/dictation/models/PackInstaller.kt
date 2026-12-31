// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

class InstallException(val reason: Reason) : IOException(reason.name) {
    enum class Reason { SERVER, INSECURE, CHECKSUM, SPACE, INTERRUPTED, CANCELLED }
}

/**
 * Downloads, verifies and unpacks packs into [directory]. Blocking; use one thread.
 * The hash always comes from the built-in catalog, so a mirror cannot substitute a model.
 */
class PackInstaller(
    private val directory: File,
    /** Applied to every URL including redirects. Only tests relax it. */
    private val allowed: (URL) -> Boolean = { it.protocol == "https" },
) {
    companion object {
        /** Models live in the app's no-backup directory. */
        fun directoryIn(noBackupDirectory: File) = File(noBackupDirectory, "models")
    }

    fun modelFile(pack: Pack) = File(directory, "${pack.id}.${pack.format}")

    private fun partialFile(pack: Pack) = File(directory, "${pack.fileName}.part")

    private fun unpackFile(pack: Pack) = File(directory, "${pack.id}.${pack.format}.tmp")

    fun isInstalled(pack: Pack) = modelFile(pack).length() == pack.installedBytes

    fun partialBytes(pack: Pack) = partialFile(pack).length()

    fun delete(pack: Pack) {
        listOf(modelFile(pack), partialFile(pack), unpackFile(pack)).forEach { it.delete() }
    }

    fun install(pack: Pack, base: String, cancelled: () -> Boolean, progress: (Long) -> Unit) {
        directory.mkdirs()
        val partial = partialFile(pack)
        if (partial.length() > pack.bytes) partial.delete()
        val needed = pack.bytes - partial.length() + pack.installedBytes
        if (directory.usableSpace < needed) fail(InstallException.Reason.SPACE)
        if (partial.length() < pack.bytes) download(URL(base + pack.fileName), pack, partial, cancelled, progress)
        progress(pack.bytes)

        if (sha256(partial) != pack.sha256) {
            partial.delete()
            fail(InstallException.Reason.CHECKSUM)
        }
        val unpacked = unpackFile(pack)
        GZIPInputStream(partial.inputStream()).use { input -> unpacked.outputStream().use(input::copyTo) }
        if (unpacked.length() != pack.installedBytes || !unpacked.renameTo(modelFile(pack))) {
            unpacked.delete()
            fail(InstallException.Reason.CHECKSUM)
        }
        partial.delete()
    }

    private fun download(
        url: URL,
        pack: Pack,
        partial: File,
        cancelled: () -> Boolean,
        progress: (Long) -> Unit,
    ) {
        if (cancelled()) fail(InstallException.Reason.CANCELLED)
        val offset = partial.length()
        val connection = open(url, offset)
        try {
            val resume = when (connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val range = connection.getHeaderField("Content-Range").orEmpty()
                    if (!range.startsWith("bytes $offset-")) fail(InstallException.Reason.SERVER)
                    true
                }
                HttpURLConnection.HTTP_OK -> false // no resume support: start again
                416 -> {
                    partial.delete()
                    fail(InstallException.Reason.SERVER)
                }
                else -> fail(InstallException.Reason.SERVER)
            }
            var total = if (resume) offset else 0L
            connection.inputStream.use { input ->
                FileOutputStream(partial, resume).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) fail(InstallException.Reason.CANCELLED)
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > pack.bytes) break // not the file in the catalog
                        output.write(buffer, 0, count)
                        progress(total)
                    }
                }
            }
            if (total > pack.bytes) {
                partial.delete()
                fail(InstallException.Reason.CHECKSUM)
            }
            if (total < pack.bytes) fail(InstallException.Reason.INTERRUPTED) // keep for resume
        } finally {
            connection.disconnect()
        }
    }

    /** Follows redirects by hand so that each hop is checked and keeps the Range header. */
    private fun open(start: URL, offset: Long): HttpURLConnection {
        var url = start
        repeat(6) {
            if (!allowed(url)) fail(InstallException.Reason.INSECURE)
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return connection
            val location = connection.getHeaderField("Location") ?: fail(InstallException.Reason.SERVER)
            connection.disconnect()
            url = URL(url, location)
        }
        fail(InstallException.Reason.SERVER)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fail(reason: InstallException.Reason): Nothing = throw InstallException(reason)
}
