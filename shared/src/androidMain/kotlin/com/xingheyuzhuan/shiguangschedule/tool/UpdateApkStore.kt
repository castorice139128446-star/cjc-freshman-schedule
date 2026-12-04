package com.xingheyuzhuan.shiguangschedule.tool

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Only a verified, atomically published APK with its completion receipt may be reused. */
internal class UpdateApkStore(
    private val directory: File,
    private val verifyPackage: (File, String, UpdateArtifactIntegrity) -> Boolean
) {
    companion object {
        private val downloadClient by lazy {
            HttpClient(CIO) {
                install(HttpTimeout) {
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 30_000
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            }
        }
    }

    private fun apk(version: String) = File(directory, "update-${version.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk")
    private fun receipt(file: File) = File(file.path + ".ready")
    private fun partial(file: File) = File(file.parentFile, file.nameWithoutExtension + ".part.apk")

    fun discard(version: String) {
        val file = apk(version)
        receipt(file).delete()
        File(receipt(file).path + ".part").delete()
        partial(file).delete()
        File(file.path + ".part").delete()
        file.delete()
    }

    private fun discardOldVersions(target: File) {
        val targetReceipt = receipt(target)
        directory.listFiles()?.forEach { file ->
            if (file.name.startsWith("update-") && file.isFile && file != target && file != targetReceipt) {
                file.delete()
            }
        }
    }

    fun findReady(version: String, integrity: UpdateArtifactIntegrity, checkActive: () -> Unit = {}): File? {
        checkActive()
        val file = apk(version)
        val valid = try {
            val info = Properties()
            if (file.isFile && receipt(file).isFile) receipt(file).inputStream().use { info.load(it) }
            val size = info.getProperty("size")?.toLongOrNull() ?: 0L
            val digest = info.getProperty("sha256").orEmpty()
            info.getProperty("version") == version && size >= 64 * 1024 &&
                file.length() == size && (integrity.size <= 0 || size == integrity.size) &&
                digest.matches(Regex("[a-f0-9]{64}")) &&
                (integrity.sha256.isBlank() || digest.equals(integrity.sha256, true)) &&
                sha256(file, checkActive) == digest && verifyPackage(file, version, integrity)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        checkActive()
        if (valid) return file
        // This also invalidates legacy APK files left behind by interrupted old downloaders.
        discard(version)
        return null
    }

    suspend fun download(
        url: String,
        version: String,
        integrity: UpdateArtifactIntegrity,
        onProgress: suspend (Int) -> Unit
    ): File {
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()
        directory.mkdirs()
        discard(version)
        val target = apk(version)
        val temporary = partial(target)
        var published = false
        var downloaded = 0L
        try {
            // CIO ties the response channel to this request. Cancellation wakes a suspended read and closes the response.
            downloadClient.prepareGet(url) {
                header(HttpHeaders.UserAgent, "LaodaScheduleUpdater")
                header(HttpHeaders.CacheControl, "no-cache, no-store")
                header(HttpHeaders.Pragma, "no-cache")
                header(HttpHeaders.AcceptEncoding, "identity")
            }.execute { response ->
                if (response.status != HttpStatusCode.OK) throw IOException("HTTP ${response.status.value}")
                val total = response.contentLength() ?: -1L
                if (integrity.size > 0 && total > 0 && total != integrity.size) throw IOException("APK length differs from release manifest")
                val expected = integrity.size.takeIf { it > 0 } ?: total
                val input = response.bodyAsChannel()
                var lastPercent = -2
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.readAvailable(buffer)
                        coroutineContext.ensureActive()
                        if (count == -1) break
                        if (count == 0) continue
                        downloaded += count
                        if (expected > 0 && downloaded > expected) throw IOException("APK exceeds expected length")
                        output.write(buffer, 0, count)
                        // 100% means verification and publication have finished, not just EOF.
                        val percent = if (expected > 0) ((downloaded * 100) / expected).toInt().coerceIn(0, 99) else -1
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
                if (downloaded < 64 * 1024 || (expected > 0 && downloaded != expected)) {
                    throw IOException("Incomplete APK download")
                }
            }
            coroutineContext.ensureActive()
            val digest = sha256(temporary, coroutineContext::ensureActive)
            if (integrity.sha256.isNotBlank() && !digest.equals(integrity.sha256, true)) throw IOException("APK SHA-256 mismatch")
            verifyZip(temporary, coroutineContext::ensureActive)
            if (!verifyPackage(temporary, version, integrity)) throw IOException("APK package, version or signing certificate mismatch")
            coroutineContext.ensureActive()
            if (!temporary.renameTo(target)) throw IOException("Unable to publish verified APK")
            val receiptPart = File(receipt(target).path + ".part")
            val info = Properties().apply {
                setProperty("version", version)
                setProperty("size", downloaded.toString())
                setProperty("sha256", digest)
            }
            receiptPart.outputStream().use { info.store(it, null); it.fd.sync() }
            if (!receiptPart.renameTo(receipt(target))) throw IOException("Unable to publish APK receipt")
            coroutineContext.ensureActive()
            onProgress(100)
            coroutineContext.ensureActive()
            published = true
            discardOldVersions(target)
            return target
        } finally {
            // Synchronous cleanup finishes before runUpdateFlow releases its lock.
            if (!published) discard(version)
        }
    }

    private fun verifyZip(file: File, checkActive: () -> Unit) {
        ZipFile(file).use { zip ->
            if (zip.getEntry("AndroidManifest.xml") == null || zip.getEntry("classes.dex") == null) throw IOException("Invalid APK contents")
            val entries = zip.entries()
            val buffer = ByteArray(64 * 1024)
            while (entries.hasMoreElements()) {
                checkActive()
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val crc = CRC32()
                var size = 0L
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        checkActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        crc.update(buffer, 0, count)
                        size += count
                    }
                }
                if (size != entry.size || crc.value != entry.crc) throw IOException("Corrupt APK entry")
            }
        }
    }

    private fun sha256(file: File, checkActive: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
