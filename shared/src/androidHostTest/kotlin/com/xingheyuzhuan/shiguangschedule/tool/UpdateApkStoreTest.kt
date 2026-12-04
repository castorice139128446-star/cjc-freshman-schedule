package com.xingheyuzhuan.shiguangschedule.tool

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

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

    private fun serve(
        bytes: ByteArray,
        length: Int? = bytes.size,
        status: Int = 200,
        afterSend: () -> Unit = {},
        block: (String) -> Unit
    ) {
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
                        afterSend()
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

    @Test fun publishingNewApkRemovesOldUpdateFilesAndKeepsCurrentReceipt() = withStore { directory, store ->
        val oldFiles = listOf(
            "update-v9.39.apk",
            "update-v9.39.apk.ready",
            "update-v9.39.part.apk",
            "update-v9.39.apk.part",
            "update-v9.39.apk.ready.part",
            "update-$VERSION.1.apk"
        ).map { name -> File(directory, name).apply { writeText("old cache") } }
        val unrelated = File(directory, "other-cache.apk").apply { writeText("unrelated") }
        val nested = File(directory, "update-nested").apply { mkdir() }
        val nestedFile = File(nested, "update-v9.39.apk").apply { writeText("nested") }

        val ready = assertNotNull(download(store))
        assertTrue(oldFiles.none(File::exists))
        assertTrue(unrelated.isFile)
        assertTrue(nestedFile.isFile)
        assertEquals(ready, store.findReady(VERSION, integrity()))
    }

    @Test fun cancelledUnknownLengthDownloadStopsBeforeAnotherReadAndRemovesPartialApk() = withStore { directory, store ->
        val releaseServer = CountDownLatch(1)
        serve(apk.copyOf(64 * 1024), length = null, afterSend = {
            releaseServer.await(5, TimeUnit.SECONDS)
        }) { url ->
            runBlocking {
                val job = launch(Dispatchers.IO) {
                    assertFailsWith<CancellationException> {
                        store.download(url, VERSION, UpdateArtifactIntegrity(versionCode = 130)) { percent ->
                            assertEquals(-1, percent)
                            assertTrue(File(directory, "update-$VERSION.part.apk").isFile)
                            currentCoroutineContext().cancel()
                        }
                    }
                }
                try {
                    withTimeout(3_000) { job.join() }
                } finally {
                    releaseServer.countDown()
                }
            }
        }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancelWhileWaitingForMoreNetworkBytesCleansFilesBeforeJoining() = withStore { directory, store ->
        val releaseServer = CountDownLatch(1)
        serve(apk.copyOf(64 * 1024), length = apk.size, afterSend = {
            releaseServer.await(8, TimeUnit.SECONDS)
        }) { url ->
            runBlocking {
                val receivedBytes = CompletableDeferred<Unit>()
                val request = launch(Dispatchers.IO) {
                    store.download(url, VERSION, integrity()) { receivedBytes.complete(Unit) }
                }
                try {
                    withTimeout(5_000) { receivedBytes.await() }
                    // The server has sent its only body fragment, leaving the client waiting for the next read.
                    delay(100)
                    assertTrue(File(directory, "update-$VERSION.part.apk").length() > 0)
                    assertTrue(request.isActive)
                    withTimeout(2_000) { request.cancelAndJoin() }
                    assertTrue(request.isCancelled)
                    assertTrue(directory.listFiles().orEmpty().isEmpty())
                } finally {
                    releaseServer.countDown()
                }
            }
        }
        assertNotNull(download(store))
    }

    @Test fun completeReceiptSurvivesProcessRecreationAndPermissionReturn() = withStore { directory, store ->
        val ready = assertNotNull(download(store))
        val reopened = UpdateApkStore(directory) { _, _, _ -> true }
        assertEquals(ready.absolutePath, reopened.findReady(VERSION, integrity())?.absolutePath)
        assertNull(reopened.findReady("v9.41", integrity()))
        assertTrue(ready.exists())
    }

    @Test fun recreatedCheckerInstallsCachedApkUsingSavedRequest() = withStore { directory, store ->
        val ready = assertNotNull(download(store))
        val saved = PendingUpdateInstall(VERSION, "https://example.test/update.apk", integrity(), UpdateInstallPhase.AwaitingPermission)
        val restored = Json.decodeFromString<PendingUpdateInstall>(Json.encodeToString(saved))
        assertEquals(saved, restored)
        val checker = UpdateChecker()
        val installer = StoreInstaller(UpdateApkStore(directory) { _, _, _ -> true })

        runBlocking {
            assertNull(checker.artifactIntegrity(restored.versionTag, restored.downloadUrl))
            assertEquals(UpdateFlowResult.InstallLaunched, checker.runUpdateFlow(
                restored.downloadUrl, restored.versionTag, restored.integrity, allowDownload = false, installer
            ) { error("Cached APK should not be downloaded again") })
        }
        assertEquals(0, installer.downloads)
        assertEquals(ready.absolutePath, installer.installed?.absolutePath)
    }

    @Test fun recreatedCheckerReportsCorruptCacheAndCanRetryWithSavedIntegrity() = withStore { directory, store ->
        val ready = assertNotNull(download(store))
        ready.writeBytes(apk.copyOf(apk.size / 2))
        val checker = UpdateChecker()
        val savedIntegrity = integrity()
        val installer = StoreInstaller(UpdateApkStore(directory) { _, _, _ -> true })

        serve(apk) { url ->
            runBlocking {
                assertNull(checker.artifactIntegrity(VERSION, url))
                assertEquals(UpdateFlowResult.DownloadFailed, checker.runUpdateFlow(
                    url, VERSION, savedIntegrity, allowDownload = false, installer
                ) {})
                assertEquals(0, installer.downloads)
                assertFalse(ready.exists())
                assertNull(installer.installed)

                assertEquals(UpdateFlowResult.InstallLaunched, checker.runUpdateFlow(
                    url, VERSION, savedIntegrity, allowDownload = true, installer
                ) {})
            }
        }
        assertEquals(1, installer.downloads)
        assertEquals(ready, installer.installed)
    }

    private class StoreInstaller(private val store: UpdateApkStore) : UpdateInstaller {
        var downloads = 0
        var installed: File? = null

        override fun canInstallPackages() = true

        override suspend fun hasDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean =
            store.findReady(versionTag, integrity) != null

        override suspend fun downloadApk(
            url: String,
            versionTag: String,
            integrity: UpdateArtifactIntegrity,
            onProgress: suspend (Int) -> Unit
        ): Boolean {
            downloads++
            store.download(url, versionTag, integrity, onProgress)
            return true
        }

        override suspend fun installDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean {
            installed = store.findReady(versionTag, integrity)
            return installed != null
        }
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
