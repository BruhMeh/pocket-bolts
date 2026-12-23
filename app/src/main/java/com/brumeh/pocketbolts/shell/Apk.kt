package com.brumeh.pocketbolts.shell

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads, checks and installs APKs from GitHub releases (Shizuku). */
internal object Apk {
    fun get(url: String): String = com.brumeh.pocketbolts.download {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        conn.inputStream.bufferedReader().use { it.readText() }
    }

    /**
     * A connection that asks for the file's own bytes. Android asks for gzip by default, and a CDN
     * (Sony's Akamai) then answers with the compressed length: 20 bytes for a 206 MB image.
     */
    fun connection(url: String, method: String = "GET"): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        setRequestProperty("Accept-Encoding", "identity")
        instanceFollowRedirects = true
        connectTimeout = 15_000
        readTimeout = 30_000
    }

    /** The body's size in bytes; null when the server does not say, or sent it encoded (that length is not the file's). */
    fun length(contentLength: Long, encoding: String?): Long? =
        contentLength.takeIf { it > 0 && (encoding.isNullOrEmpty() || encoding.equals("identity", ignoreCase = true)) }

    fun length(conn: HttpURLConnection): Long? = length(conn.contentLengthLong, conn.contentEncoding)

    /** The file's size from a HEAD request, null when the server does not say. Blocking. */
    fun size(url: String): Long? = com.brumeh.pocketbolts.download {
        val conn = connection(url, "HEAD")
        try { length(conn) } finally { conn.disconnect() }
    }

    /**
     * [url] into [target]. When the server gives the size, nothing starts unless [times] that size fits where [target] goes
     * (an APK: the file, pm's copy and the installed app; installs keep Space.RESERVE free too); a size it does not give goes on as before.
     */
    fun download(url: String, target: File, times: Int = 1, onProgress: (Float?) -> Unit) = com.brumeh.pocketbolts.download {
        target.parentFile?.mkdirs()
        val conn = connection(url)
        val total = length(conn)
        if (total != null) try { com.brumeh.pocketbolts.Space.ensure(target.parentFile ?: target, total * times, reserve = times > 1) } catch (e: com.brumeh.pocketbolts.NotEnoughSpace) { conn.disconnect(); throw e }
        conn.inputStream.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    onProgress(total?.let { done.toFloat() / it })
                }
            }
        }
    }

    /** Package name, version and signers of an APK file; null if it is not a valid APK. */
    fun archiveInfo(context: Context, apk: File): PackageInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }

    /** SHA-256 of each signing certificate. */
    fun signers(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners.orEmpty().map { sha256(it.toByteArray()) }.toSet()

    /**
     * Hands [apk] to the system installer; the result arrives at [ShizukuInstaller.InstallResultReceiver]
     * with [target] in [EXTRA_TARGET]. [quiet]: no confirmation when Android allows it (Android 12+,
     * an app updating itself after it installed the current version).
     */
    fun installWithSession(context: Context, apk: File, target: String, quiet: Boolean = false) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (quiet && Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite(apk.name, 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, ShizukuInstaller.InstallResultReceiver::class.java).putExtra(EXTRA_TARGET, target)
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    const val EXTRA_TARGET = "target"

    /** SHA-256 of [file], in hex. */
    fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").let { md ->
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
