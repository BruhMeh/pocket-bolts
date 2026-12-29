package com.brumeh.pocketbolts

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.brumeh.pocketbolts.achievements.RaRejected
import com.brumeh.pocketbolts.shell.NoBackendException
import com.brumeh.pocketbolts.shell.Privilege
import java.io.IOException

/** A download failed: [offline] when the device has no connection, else the server did not answer. */
open class DownloadFailed(cause: Throwable? = null) : IOException(cause) {
    val offline = offline(cause)
}

/** GitHub's limit for unsigned-in requests from this address is used up until [resetAt] (epoch seconds). */
class GithubLimit(val resetAt: Long) : DownloadFailed()

/** When automatic update checks may ask again: only an answered check counts as checked; a failed one waits a little. */
object Checks {
    /** After a check that got no connection. */
    const val RETRY_MS = 5 * 60_000L

    /** After an answered error (a source gone, a server error, a reply that does not parse): asking sooner would only spend GitHub's limit. */
    const val ANSWERED_MS = 60 * 60_000L

    /** Whether a check may ask at [now]: the last answered one ([checkedAt]) is [maxAge] old and no retry time ([retryAt]) is ahead. */
    fun mayAsk(now: Long, checkedAt: Long, maxAge: Long, retryAt: Long) = now - checkedAt >= maxAge && now >= retryAt

    /** After [t] failed a check at [now]: GitHub's limit waits for its reset (epoch seconds), no connection [RETRY_MS], an answered error [ANSWERED_MS]. */
    fun retryAt(now: Long, t: Throwable): Long =
        limit(t)?.let { maxOf(it.resetAt * 1000, now) } ?: (now + if (offline(t)) RETRY_MS else ANSWERED_MS)

    /** Whether a check should stop at [t]: no connection or GitHub's limit fail the next sources too; an answered error is that source's own. */
    fun stops(t: Throwable) = limit(t) != null || offline(t)

    private fun limit(t: Throwable) = generateSequence(t) { it.cause }.filterIsInstance<GithubLimit>().firstOrNull()
}

/** No connection somewhere in [t]'s causes. */
fun offline(t: Throwable?) = generateSequence(t) { it.cause }.any {
    it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.SocketTimeoutException ||
        it is java.net.NoRouteToHostException || it is javax.net.ssl.SSLException
}

/** Runs a network [block]: any I/O failure in it is a [DownloadFailed]. */
inline fun <T> download(block: () -> T): T = try { block() } catch (e: IOException) { throw if (e is DownloadFailed) e else DownloadFailed(e) }

/**
 * A to-do, not a failure: an app that was never opened has no settings to write yet. The setup
 * leaves it for the user's first opening (or its guided setup) instead of ending in red.
 */
fun needsFirstOpen(t: Throwable) = generateSequence(t) { it.cause }.any { it is NeverOpened }

/** [app] has never been opened, so its settings folder is not there yet. */
class NeverOpened(val app: String) : IllegalStateException("$app never opened")
class NotSettingsFile : IllegalStateException("not a settings file")
class FileUnreadable(cause: Throwable? = null) : IOException(cause)
class NoSpace : IOException("no space")

/** A download or unpack would not fit: [missing] bytes more are needed. Not an IOException, so download { } does not take it for the network. */
class NotEnoughSpace(val missing: Long) : IllegalStateException("not enough space: $missing bytes missing")

/** Free space before a download or an unpack. */
object Space {
    /** Kept free besides what an install writes ([ensure]'s reserve): Android refuses installs on a nearly full disk. */
    const val RESERVE = 64L shl 20

    /**
     * Bytes still missing for [need] with [free] of [total] bytes free (0: it fits); [reserve] adds [RESERVE]. A [total] of 0 is
     * free space that could not be read: nothing is missing, so the download goes on as before.
     */
    fun missing(need: Long, free: Long, reserve: Boolean = false, total: Long = Long.MAX_VALUE): Long =
        if (total == 0L) 0 else (need + (if (reserve) RESERVE else 0) - free).coerceAtLeast(0)

    /**
     * Throws [NotEnoughSpace] when [need] bytes do not fit where [dir] is (its nearest existing folder); [reserve] for what
     * is installed (APKs, cores). Free space it cannot read (statvfs failed: total 0) goes on, as before.
     */
    fun ensure(dir: java.io.File, need: Long, reserve: Boolean = false) {
        val d = generateSequence(dir.absoluteFile) { it.parentFile }.firstOrNull { it.exists() } ?: return
        missing(need, d.usableSpace, reserve, d.totalSpace).takeIf { it > 0 }?.let { throw NotEnoughSpace(it) }
    }

    /**
     * What unpacking [zip] adds, from its directory (nothing is read): each entry [into] places (null: skipped) counts its size
     * minus the file already there, so a pack unpacked again over itself needs only what is new. No [into]: every entry, nothing there.
     */
    fun unzipped(zip: java.io.File, into: ((String) -> java.io.File?)? = null): Long =
        java.util.zip.ZipFile(zip).use { z ->
            z.entries().asSequence().filter { !it.isDirectory }.sumOf { e ->
                val size = e.size.coerceAtLeast(0)
                if (into == null) size else into(e.name)?.let { f -> (size - (if (f.isFile) f.length() else 0)).coerceAtLeast(0) } ?: 0
            }
        }

    /** [bytes] for a sentence, rounded up: "1.4 GB", "320 MB". */
    fun text(bytes: Long): String =
        if (bytes >= 1L shl 30) "%.1f GB".format(Math.ceil(bytes * 10.0 / (1L shl 30)) / 10) else "${(bytes + (1L shl 20) - 1) shr 20} MB"
}
class CopyIncomplete : IOException("copy incomplete")
class RetroArchNotOpened(detail: String) : IllegalStateException(detail)
class FirstRunTimeout : IllegalStateException("RetroArch did not create its config")
class InstallFailed(detail: String) : IllegalStateException(detail)
class NoFileAccess(detail: String) : IllegalStateException(detail)
class ShellTimedOut(command: String) : IllegalStateException("timed out: $command")

/**
 * Values that must never reach a log, an exception text or the device report (the RetroAchievements
 * token and Web API key): registered when read, masked wherever text about a failure is written.
 */
object Secrets {
    private val values = java.util.concurrent.CopyOnWriteArraySet<String>()

    fun add(value: String?) {
        // Short values would mask ordinary words.
        if (value != null && value.length >= 8) values += value
    }

    fun mask(text: String): String = values.fold(text) { t, v -> t.replace(v, "***") }
}

/** A failure whose message is already a translated sentence for the user (a missing step this app names). */
class Told(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/**
 * What the user sees after a failed action: what failed ([title]) and what to do ([hint]), with
 * [arg] for the `%1$s` in the title. Raw exception text never shows; it goes to the log and the
 * device report. [about]: the app it is about, named first where the place doesn't tell.
 */
data class Failure(@StringRes val title: Int, @StringRes val hint: Int? = null, val arg: String? = null, val about: String? = null) {
    companion object {
        /**
         * The texts for [t], by type. [shellStopped]: a shell was there when the action started
         * and is gone now, which explains the failure whatever was thrown.
         */
        fun of(t: Throwable, shellStopped: Boolean = false): Failure {
            val chain = generateSequence(t) { it.cause }
            return when {
                shellStopped -> Failure(R.string.err_shizuku_stopped, R.string.err_shizuku_stopped_hint)
                t is NoBackendException -> if (t.required == Privilege.ROOT) Failure(R.string.err_needs_root, R.string.err_needs_root_hint) else Failure(R.string.emu_needs_access)
                t is Told -> Failure(R.string.err_said, arg = t.message)
                t is GithubLimit -> Failure(R.string.err_github_limit, R.string.err_github_limit_hint, resetTime(t.resetAt))
                t is DownloadFailed -> if (t.offline) Failure(R.string.err_offline, R.string.err_offline_hint) else Failure(R.string.err_server, R.string.err_server_hint)
                chain.any { it is NotEnoughSpace } -> Failure(R.string.err_space_missing, R.string.err_no_space_hint, Space.text(chain.filterIsInstance<NotEnoughSpace>().first().missing))
                t is NoSpace || chain.any { it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC } -> Failure(R.string.err_no_space, R.string.err_no_space_hint)
                t is RetroArchNotOpened -> Failure(R.string.folders_needs_ra)
                t is FirstRunTimeout -> Failure(R.string.err_first_run, R.string.err_first_run_hint)
                t is InstallFailed -> Failure(R.string.err_install, R.string.err_install_hint)
                t is NoFileAccess -> Failure(R.string.err_files, R.string.err_files_hint)
                t is NeverOpened -> Failure(R.string.err_never_opened, R.string.err_never_opened_hint, t.app)
                t is NotSettingsFile -> Failure(R.string.err_not_settings, R.string.err_not_settings_hint)
                t is FileUnreadable -> Failure(R.string.err_file, R.string.err_file_hint)
                t is CopyIncomplete -> Failure(R.string.err_copy, R.string.err_copy_hint)
                t is com.brumeh.pocketbolts.retroarch.CantKeep -> Failure(R.string.err_cant_keep, R.string.err_cant_keep_hint, t.file.name)
                t is com.brumeh.pocketbolts.achievements.RaRateLimited -> Failure(R.string.err_ra_busy, R.string.err_ra_busy_hint)
                t is RaRejected -> if (t.webKey) Failure(R.string.err_ra_key, R.string.err_ra_key_hint) else Failure(R.string.err_ra_sign_in, R.string.err_ra_sign_in_hint)
                t is ShellTimedOut -> Failure(R.string.err_timeout, R.string.err_timeout_hint)
                // A network call not wrapped in download { }: still no connection.
                offline(t) -> Failure(R.string.err_offline, R.string.err_offline_hint)
                else -> Failure(R.string.err_other, R.string.err_other_hint)
            }
        }

        /**
         * Logs [t] for [screen], keeps it as the last error for the device report and returns its
         * texts. [hadShell]: whether a shell was there when the action started.
         */
        fun report(context: Context, screen: String, t: Throwable, hadShell: Boolean): Failure {
            Log.w("Bolts", Secrets.mask("$screen failed\n" + Log.getStackTraceString(t)))
            val line = "${java.time.LocalDateTime.now().withNano(0)} $screen ${t.javaClass.name}: ${Secrets.mask(t.message.orEmpty()).take(300)}"
            context.getSharedPreferences(LAST_ERROR, 0).edit().putString(LAST_ERROR, line).apply()
            val app = context.applicationContext as PocketBoltsApp
            return of(t, shellStopped = hadShell && !app.shell.status.value.hasShell)
        }

        /** [epochSeconds] as a local time of day in the device's format ("14:05", "2:05 PM"). */
        fun resetTime(epochSeconds: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), locale: java.util.Locale = java.util.Locale.getDefault()): String =
            java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).withLocale(locale)
                .format(java.time.Instant.ofEpochSecond(epochSeconds).atZone(zone))

        /** The last error [report] kept, for the device report. */
        fun last(context: Context): String? = context.getSharedPreferences(LAST_ERROR, 0).getString(LAST_ERROR, null)

        private const val LAST_ERROR = "last_error"
    }
}

/** Runs [block] for [screen]; a failure comes back as its texts, already logged and kept for the device report. */
suspend fun attempt(context: Context, screen: String, block: suspend () -> Unit): Failure? {
    val hadShell = (context.applicationContext as PocketBoltsApp).shell.status.value.hasShell
    return try {
        block()
        null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Failure.report(context, screen, e, hadShell)
    }
}
