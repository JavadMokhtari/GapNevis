// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Collections
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.random.Random

class PackInstallerTest {
    private val model = Random(1).nextBytes(300_000)
    private val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(model) } }.toByteArray()
    private val pack = Pack(
        "test",
        MessageDigest.getInstance("SHA-256").digest(packed).joinToString("") { "%02x".format(it) },
        packed.size.toLong(),
        model.size.toLong(),
        listOf("en"),
    )
    private val directory: File = Files.createTempDirectory("packs").toFile()
    private val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
    private val base = "http://127.0.0.1:${server.localPort}/"
    private val ranges: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var honourRange = true
    private var redirect = false
    private var truncateAt: Int? = null
    private var body = packed

    private val installer = PackInstaller(directory) { it.protocol == "http" }

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val reader = it.getInputStream().bufferedReader()
                    val request = reader.readLine()
                    var range: String? = null
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                        if (line.startsWith("Range:", true)) range = line.substringAfter(':').trim()
                    }
                    range?.let(ranges::add)
                    val out = it.getOutputStream()
                    if (redirect && !request.contains("/moved/")) {
                        out.write("HTTP/1.1 302 Found\r\nLocation: /moved/test.tzf.gz\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    } else {
                        val from = if (honourRange) range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0 else 0
                        val status = if (from > 0) "206 Partial Content\r\nContent-Range: bytes $from-${body.size - 1}/${body.size}" else "200 OK"
                        out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(body, from, (truncateAt ?: body.size) - from)
                    }
                    out.flush()
                }
            }
        }
    }

    @After
    fun tearDown() {
        server.close()
        directory.deleteRecursively()
    }

    private fun install() = installer.install(pack, base, { false }, {})

    private fun failure(block: () -> Unit) =
        (runCatching(block).exceptionOrNull() as? InstallException)?.reason

    private fun assertInstalled() {
        assertTrue(installer.isInstalled(pack))
        assertArrayEquals(model, installer.modelFile(pack).readBytes())
        assertEquals(0, installer.partialBytes(pack))
    }

    @Test
    fun downloadsVerifiesAndUnpacks() {
        install()
        assertInstalled()
    }

    @Test
    fun resumesFromThePartialFileAcrossARedirect() {
        redirect = true
        File(directory, "test.tzf.gz.part").writeBytes(packed.copyOf(1000))
        install()
        assertInstalled()
        assertEquals(listOf("bytes=1000-", "bytes=1000-"), ranges)
    }

    @Test
    fun startsAgainWhenTheServerIgnoresTheRange() {
        honourRange = false
        File(directory, "test.tzf.gz.part").writeBytes(packed.copyOf(1000))
        install()
        assertInstalled()
    }

    @Test
    fun aDroppedConnectionKeepsThePartialFile() {
        truncateAt = 5000
        assertTrue(runCatching { install() }.isFailure)
        assertEquals(5000, installer.partialBytes(pack))
        truncateAt = null
        install()
        assertInstalled()
    }

    @Test
    fun rejectsAndRemovesAFileWithTheWrongHash() {
        body = packed.copyOf().also { it[100] = (it[100] + 1).toByte() }
        assertEquals(InstallException.Reason.CHECKSUM, failure { install() })
        assertFalse(installer.isInstalled(pack))
        assertEquals(0, installer.partialBytes(pack))
    }

    @Test
    fun cancellingStopsBeforeInstalling() {
        assertEquals(InstallException.Reason.CANCELLED, failure { installer.install(pack, base, { true }, {}) })
        assertFalse(installer.isInstalled(pack))
    }

    @Test
    fun refusesPlainHttpByDefault() {
        assertEquals(InstallException.Reason.INSECURE, failure { PackInstaller(directory).install(pack, base, { false }, {}) })
    }

    @Test
    fun deleteRemovesTheModel() {
        install()
        installer.delete(pack)
        assertFalse(installer.isInstalled(pack))
    }

    @Test
    fun acceptsOnlyPlainHttpsSources() {
        assertEquals("https://example.org/m/", ModelSource.normalize(" https://example.org/m "))
        listOf("http://example.org/", "example.org", "https://u@example.org/", "https://example.org/?a=1", "https://")
            .forEach { assertNull(it, ModelSource.normalize(it)) }
    }

    @Test
    fun theCatalogIsConsistent() {
        assertEquals(38, PackCatalog.packs.map { it.id }.toSet().size)
        assertTrue(PackCatalog.packs.all { it.sha256.length == 64 && it.languages.isNotEmpty() })
        assertEquals("Arabic (Egypt)", LanguageName.full("ar-EG", java.util.Locale.ENGLISH))
        assertEquals("Serbian (Latin)", LanguageName.full("sr_latn", java.util.Locale.ENGLISH))
    }
}
