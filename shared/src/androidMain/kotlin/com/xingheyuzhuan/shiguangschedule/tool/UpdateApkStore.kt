package com.xingheyuzhuan.shiguangschedule.tool

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Only a verified, atomically published APK with its completion receipt may be reused. */
internal class UpdateApkStore(
    private val directory: File,
    private val verifyPackage: (File, String, UpdateArtifactIntegrity) -> Boolean
) {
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

    fun findReady(version: String, integrity: UpdateArtifactIntegrity): File? {
        val file = apk(version)
        val valid = runCatching {
            if (!receipt(file).isFile || !file.isFile) return@runCatching false
            val info = Properties().apply { receipt(file).inputStream().use { load(it) } }
            val size = info.getProperty("size")?.toLongOrNull() ?: return@runCatching false
            val digest = info.getProperty("sha256").orEmpty()
            info.getProperty("version") == version && size >= 64 * 1024 &&
                file.length() == size && (integrity.size <= 0 || size == integrity.size) &&
                digest.matches(Regex("[a-f0-9]{64}")) &&
                (integrity.sha256.isBlank() || digest.equals(integrity.sha256, true)) &&
                sha256(file) == digest && verifyPackage(file, version, integrity)
        }.getOrDefault(false)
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
        directory.mkdirs()
        discard(version)
        val target = apk(version)
        val temporary = partial(target)
        var connection: HttpURLConnection? = null
        var published = false
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", "LaodaScheduleUpdater")
                setRequestProperty("Cache-Control", "no-cache, no-store")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("Accept-Encoding", "identity")
            }
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            if (integrity.size > 0 && total > 0 && total != integrity.size) throw IOException("APK length differs from release manifest")
            val expected = integrity.size.takeIf { it > 0 } ?: total
            var downloaded = 0L
            var lastPercent = -2
            connection.inputStream.use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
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
            }
            if (downloaded < 64 * 1024 || (total > 0 && downloaded != total) ||
                (integrity.size > 0 && downloaded != integrity.size)) throw IOException("Incomplete APK download")
            val digest = sha256(temporary)
            if (integrity.sha256.isNotBlank() && !digest.equals(integrity.sha256, true)) throw IOException("APK SHA-256 mismatch")
            verifyZip(temporary)
            if (!verifyPackage(temporary, version, integrity)) throw IOException("APK package, version or signing certificate mismatch")
            if (!temporary.renameTo(target)) throw IOException("Unable to publish verified APK")
            val receiptPart = File(receipt(target).path + ".part")
            val info = Properties().apply {
                setProperty("version", version)
                setProperty("size", downloaded.toString())
                setProperty("sha256", digest)
            }
            receiptPart.outputStream().use { info.store(it, null); it.fd.sync() }
            if (!receiptPart.renameTo(receipt(target))) throw IOException("Unable to publish APK receipt")
            onProgress(100)
            published = true
            return target
        } finally {
            try { connection?.disconnect() } finally { if (!published) discard(version) }
        }
    }

    private fun verifyZip(file: File) {
        ZipFile(file).use { zip ->
            if (zip.getEntry("AndroidManifest.xml") == null || zip.getEntry("classes.dex") == null) throw IOException("Invalid APK contents")
            val entries = zip.entries()
            val buffer = ByteArray(64 * 1024)
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val crc = CRC32()
                var size = 0L
                zip.getInputStream(entry).use { input ->
                    while (true) {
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

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
