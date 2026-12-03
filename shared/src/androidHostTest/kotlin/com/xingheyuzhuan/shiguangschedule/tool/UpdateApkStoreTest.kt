package com.xingheyuzhuan.shiguangschedule.tool

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class UpdateApkStoreTest {
    companion object {
        private const val VERSION = "v9.40"
        private val apk by lazy {
            ByteArrayOutputStream().also { bytes ->
                ZipOutputStream(bytes).use { zip ->
                    zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
                    zip.write("test manifest".toByteArray())
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("classes.dex"))
                    zip.write(Random(940).nextBytes(3_000_000))
                    zip.closeEntry()
                }
            }.toByteArray()
        }
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        private fun integrity() = UpdateArtifactIntegrity(apk.size.toLong(), digest(apk), 130)
    }

    private fun withStore(block: (File, UpdateApkStore) -> Unit) {
        val directory = Files.createTempDirectory("update-download-test-").toFile()
        try { block(directory, UpdateApkStore(directory) { _, version, info -> version == VERSION && info.versionCode == 130 }) }
        finally { directory.deleteRecursively() }
    }

    private fun serve(bytes: ByteArray, length: Int? = bytes.size, status: Int = 200, block: (String) -> Unit) {
        ServerSocket(0).use { server ->
            server.soTimeout = 10_000
            val worker = thread(isDaemon = true) {
                runCatching {
                    server.accept().use { socket ->
                        socket.soTimeout = 10_000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) { }
                        val header = "HTTP/1.1 $status Test\r\nConnection: close\r\nContent-Type: application/vnd.android.package-archive\r\n" +
                            (length?.let { "Content-Length: $it\r\n" } ?: "") + "\r\n"
                        socket.getOutputStream().apply { write(header.toByteArray()); write(bytes); flush() }
                    }
                }
            }
            try { block("http://127.0.0.1:${server.localPort}/update.apk") }
            finally { server.close(); worker.join(1_000) }
        }
    }

    private fun download(store: UpdateApkStore, bytes: ByteArray = apk, length: Int? = bytes.size,
                         info: UpdateArtifactIntegrity = integrity(), progress: suspend (Int) -> Unit = {}): File? {
        var file: File? = null
        serve(bytes, length) { url -> file = runBlocking { store.download(url, VERSION, info, progress) } }
        return file
    }

    @Test fun interruptedAtThreePercentIsNotReusableAndRetryDownloadsFullApk() = withStore { directory, store ->
        val progress = mutableListOf<Int>()
        assertFailsWith<IOException> { download(store, apk.copyOf(apk.size * 3 / 100), apk.size, progress = { progress += it }) }
        assertFalse(100 in progress)
        assertNull(store.findReady(VERSION, integrity()))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
        val ready = assertNotNull(download(store, progress = { progress += it }))
        assertEquals(apk.size.toLong(), ready.length())
        assertEquals(100, progress.last())
        assertNotNull(store.findReady(VERSION, integrity()))
    }

    @Test fun legacyPartialApkWithZipHeaderIsDeleted() = withStore { directory, store ->
        File(directory, "update-$VERSION.apk").writeBytes(apk.copyOf(apk.size * 3 / 100))
        assertNull(store.findReady(VERSION, integrity()))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun evenCompleteLegacyApkNeedsVerifiedCompletionReceipt() = withStore { directory, store ->
        File(directory, "update-$VERSION.apk").writeBytes(apk)
        assertNull(store.findReady(VERSION, integrity()))
        assertFalse(File(directory, "update-$VERSION.apk").exists())
    }

    @Test fun eofWithoutContentLengthStillRejectsTruncatedZip() = withStore { _, store ->
        val truncated = apk.copyOf(apk.size * 3 / 100)
        val info = UpdateArtifactIntegrity(versionCode = 130)
        assertFailsWith<IOException> { download(store, truncated, null, info) }
        assertNull(store.findReady(VERSION, info))
    }

    @Test fun eofWithoutContentLengthChecksManifestSizeAndHash() = withStore { _, store ->
        assertFailsWith<IOException> { download(store, apk.copyOf(apk.size / 2), null) }
        assertNotNull(download(store, apk, null))
        assertNotNull(store.findReady(VERSION, integrity()))
    }

    @Test fun manifestSizeMismatchRejectsResponse() = withStore { directory, store ->
        assertFailsWith<IOException> { download(store, info = integrity().copy(size = apk.size + 1L)) }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun shaMismatchNeverPublishesOrReportsComplete() = withStore { directory, store ->
        val progress = mutableListOf<Int>()
        assertFailsWith<IOException> { download(store, info = integrity().copy(sha256 = "0".repeat(64)), progress = { progress += it }) }
        assertFalse(100 in progress)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun matchingSizeAndHashDoNotPermitNonApkZip() = withStore { _, store ->
        val data = Random(1).nextBytes(100_000)
        assertFailsWith<IOException> { download(store, data, data.size, UpdateArtifactIntegrity(data.size.toLong(), digest(data), 130)) }
    }

    @Test fun invalidPackageOrVersionDoesNotPublish() = withStore { directory, _ ->
        val store = UpdateApkStore(directory) { _, _, _ -> false }
        assertFailsWith<IOException> { download(store) }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancelledDownloadIsCleanedAndCancellationPropagates() = withStore { directory, store ->
        assertFailsWith<CancellationException> { download(store, progress = { throw CancellationException("test cancellation") }) }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
        assertNotNull(download(store))
    }

    @Test fun completeReceiptSurvivesProcessRecreationAndPermissionReturn() = withStore { directory, store ->
        val ready = assertNotNull(download(store))
        val reopened = UpdateApkStore(directory) { _, _, _ -> true }
        assertEquals(ready.absolutePath, reopened.findReady(VERSION, integrity())?.absolutePath)
        assertNull(reopened.findReady("v9.41", integrity()))
        assertTrue(ready.exists())
    }

    @Test fun sameLengthCorruptionAfterDownloadIsDetectedBeforeInstall() = withStore { _, store ->
        val ready = assertNotNull(download(store))
        val altered = ready.readBytes().apply { this[100_000] = (this[100_000].toInt() xor 1).toByte() }
        ready.writeBytes(altered)
        assertNull(store.findReady(VERSION, integrity()))
        assertFalse(ready.exists())
    }

    @Test fun partialHttpResponseIsRejectedAndCanBeRetried() = withStore { _, store ->
        serve(apk, status = 206) { url -> assertFailsWith<IOException> { runBlocking { store.download(url, VERSION, integrity()) {} } } }
        assertNull(store.findReady(VERSION, integrity()))
        assertNotNull(download(store))
    }
}
