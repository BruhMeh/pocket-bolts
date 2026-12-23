package com.brumeh.pocketbolts.device

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.InputDevice
import android.view.WindowManager
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.controls.connectedPads
import com.brumeh.pocketbolts.folders.Folders

/**
 * What it takes to add a model to devices.json: identity, chip, screen, the pads Android sees and
 * RetroArch. Nothing personal: no serial, accounts, networks or apps.
 */
object DeviceReport {
    fun build(context: Context): String = buildString {
        appendLine("# Pocket Bolts device report v1 (app ${BuildConfig.VERSION_NAME})")
        appendLine("== identity ==")
        appendLine("manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} device=${Build.DEVICE} product=${Build.PRODUCT}")
        appendLine("build=${Build.DISPLAY} android=${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT})")
        appendLine("soc=${if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else "?"} board=${Build.BOARD} hardware=${Build.HARDWARE}")
        val renderer = com.brumeh.pocketbolts.emulators.Gpu.renderer
        appendLine("gpu=${renderer ?: "?"} driver_picks=${com.brumeh.pocketbolts.emulators.GpuDrivers.load(context).match(com.brumeh.pocketbolts.emulators.Gpu.socNames(), renderer)?.key ?: "none"}")
        appendLine("tier=${DeviceTier.current()} power_chosen=${context.getSharedPreferences("setup", 0).getString("power", null) ?: "none"} known_as=${runCatching { DeviceCatalog.thisDevice(context)?.id }.getOrNull() ?: "none"}")
        val b = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        appendLine("screen=${b.width()}x${b.height()} density=${context.resources.displayMetrics.densityDpi}")
        appendLine("== pads ==")
        connectedPads().ifEmpty { null }?.forEach { p ->
            val d = InputDevice.getDevice(p.id)
            val axes = d?.motionRanges?.filter { it.source and InputDevice.SOURCE_JOYSTICK != 0 }
                ?.joinToString(",") { android.view.MotionEvent.axisToString(it.axis).removePrefix("AXIS_") }
            appendLine("${p.name} vendor=${p.vendorId} product=${p.productId} axes=$axes")
        } ?: appendLine("none")
        appendLine("== storage ==")
        Folders.volumes(context).forEach { appendLine("${it.label} removable=${it.removable}") }
        appendLine("== retroarch ==")
        val ra = (context.applicationContext as com.brumeh.pocketbolts.PocketBoltsApp).retroArch.state()
        appendLine("version=${ra.version ?: "none"} play_store=${ra.playStoreBuild} sideload=${ra.canSideload}")
        appendLine("== last error ==")
        appendLine(com.brumeh.pocketbolts.Failure.last(context)?.let(::hidePaths) ?: "none")
        appendLine("== end ==")
    }

    /**
     * Saves the report in Download (MediaStore: no permission needed), for devices with nothing to
     * share to. One file per model: a report saved before by this install is overwritten, not
     * joined by "(1)", "(2)"... copies.
     */
    fun saveToDownloads(context: Context, report: String): String {
        val name = "PocketBolts-report-" + Build.MODEL.replace(Regex("[^A-Za-z0-9]+"), "-") + ".txt"
        val downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val resolver = context.contentResolver
        val existing = resolver.query(
            downloads, arrayOf(android.provider.MediaStore.MediaColumns._ID),
            "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(name, android.os.Environment.DIRECTORY_DOWNLOADS + "/"), null,
        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(downloads, c.getLong(0)) else null }
        val uri = existing ?: resolver.insert(downloads, android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }) ?: error("cannot write to Download")
        resolver.openOutputStream(uri, "wt")!!.use { it.write(report.toByteArray()) }
        return "Download/$name"
    }

    fun shareIntent(report: String): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Pocket Bolts device report: ${Build.MANUFACTURER} ${Build.MODEL}")
            .putExtra(Intent.EXTRA_TEXT, report),
        null,
    )

    /**
     * The share sheet's own list targets among [targets] (package to activity class): Google's Nearby
     * (Quick Share) shows as a button of its own, not in the list. With one list target the sheet opens
     * it by itself (the Micro Classic's Bluetooth, even after a tap); with none it shows nothing to pick.
     */
    fun listTargets(targets: List<Pair<String, String>>): Int =
        targets.count { (pkg, cls) -> !(pkg == "com.google.android.gms" && cls.contains("nearby", ignoreCase = true)) }

    /** Whether the share sheet would let the user choose: two list targets or more for the report. */
    fun canChoose(context: Context): Boolean = listTargets(
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("text/plain"), 0)
            .map { it.activityInfo.packageName to it.activityInfo.name },
    ) >= 2

    /** The report on the clipboard, for devices where nothing can receive it. */
    fun copy(context: Context) {
        val clip = android.content.ClipData.newPlainText("Pocket Bolts device report", build(context))
        context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
    }

    // Where the user's own files start: internal storage of every user (work profile too), as /storage,
    // /data/media and the FUSE and kernel views under /mnt show it; a card in each of those (its volume
    // id hidden too); and folder-grant URIs. The emulated/<user> roots and the volume roots stay readable.
    private const val MNT = """/mnt/(?:user/\d+|pass_through/\d+|runtime/[a-z_]+|media_rw)"""
    private val USER_ROOT = Regex(
        """/storage/(?:emulated/\d+|self/primary)(?=/)|/sdcard(?=/)|/data/media/\d+(?=/)|$MNT/(?:emulated/\d+|self/primary)(?=/)""" +
            """|/storage/(?!emulated\b|self\b)[^/\s:'"]+|$MNT/(?!emulated\b|self\b)[^/\s:'"]+|content://[^/\s]+/(?:tree|document)/[^/\s%]+%3A""",
        RegexOption.IGNORE_CASE,
    )
    private val APP_FOLDER = Regex("""^/Android/(?:data|obb)/[A-Za-z0-9._]+""")

    /**
     * [text] with what follows each storage root replaced by "…", so a report made public names no
     * file or folder of the user's: a card's volume id becomes `<card>`, an emulator's
     * Android/data or Android/obb folder stays. File names hold spaces, brackets and quotes, so a
     * path runs to the next ": ", new line or end (more hidden rather than less); a URI to the next space.
     */
    fun hidePaths(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (true) {
            val m = USER_ROOT.find(text, i) ?: break
            out.append(text, i, m.range.first)
            val root = m.value
            val uri = root.startsWith("content://", ignoreCase = true)
            out.append(
                when {
                    uri -> root.substringBeforeLast('/') + "/" + root.substringAfterLast('/').let { v -> if (v.startsWith("primary%3A", true)) v else "<card>%3A" }
                    // A card: its volume id, the root's last part, is hidden too.
                    (root.startsWith("/storage/", true) || root.startsWith("/mnt/", true)) && !root.contains("/emulated/", true) &&
                        !root.contains("/self/", true) -> root.substringBeforeLast('/') + "/<card>"
                    else -> root
                },
            )
            val from = m.range.last + 1
            // shortcut: a file or folder name that holds ": " ends the path there and shows what follows; rare, left as is.
            val end = if (uri) text.indexOfFirst(from) { it.isWhitespace() }
            else listOf(text.indexOf(": ", from), text.indexOf('\n', from)).filter { it >= 0 }.minOrNull() ?: text.length
            val rest = text.substring(from, end)
            if (!uri && !rest.startsWith("/")) { i = from; continue } // a volume root alone: nothing below it named
            val kept = if (uri) "" else APP_FOLDER.find(rest)?.value.orEmpty()
            out.append(kept)
            if (rest.length > kept.length) out.append(if (uri) "…" else "/…")
            i = end
        }
        return out.append(text, i, text.length).toString()
    }

    /** The first index at or after [from] where [p] holds, else the length. */
    private fun String.indexOfFirst(from: Int, p: (Char) -> Boolean): Int = (from until length).firstOrNull { p(this[it]) } ?: length

    /** Whether an app (a browser) can open the GitHub form; with none the GitHub button is hidden. */
    fun canOpenIssue(context: Context): Boolean =
        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ISSUE_FORM)).resolveActivity(context.packageManager) != null

    /**
     * Opens the GitHub form for this device, filled in. True when the report is in the link; false
     * when it was too long and went to the clipboard instead, for the user to paste.
     */
    fun openIssue(context: Context): Boolean {
        val report = build(context)
        val name = runCatching { DeviceCatalog.thisDevice(context) }.getOrNull()?.name
        val url = issueUrl(name, "${Build.MANUFACTURER} ${Build.MODEL}", BuildConfig.VERSION_NAME, report)
        val inLink = "&report=" in url
        if (!inLink) context.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Pocket Bolts device report", report))
        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return inLink
    }

    private const val ISSUE_FORM = "https://github.com/${com.brumeh.pocketbolts.update.AppUpdater.REPO}/issues/new?template="

    /**
     * Signed out, GitHub sends the link through its sign-in page, which drops (or fails on) links
     * past about 5000 characters; longer reports go through the clipboard instead.
     */
    const val MAX_ISSUE_URL = 4000

    /**
     * The GitHub form with title, model, version and the report filled in; the report is left out when
     * the link would pass [MAX_ISSUE_URL]. A model in the list ([name], the list's name for it) gets the
     * bug form under that name (something went wrong); an unknown one the device form, to add it, under
     * its [raw] brand and model. The report itself always holds the raw ones.
     */
    fun issueUrl(name: String?, raw: String, version: String, report: String): String {
        fun q(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val model = name ?: raw
        val form = if (name != null) "bug_report.yml&title=${q("Problem on $model")}" else "device_report.yml&title=${q("Device report: $model")}"
        val base = "$ISSUE_FORM$form&model=${q(model)}&version=${q(version)}"
        return "$base&report=${q("```\n${report.trimEnd()}\n```")}".takeIf { it.length <= MAX_ISSUE_URL } ?: base
    }

    /** Opens the share sheet with the report. Devices where it cannot let the user choose get Copy and Save instead. */
    fun share(context: Context) {
        runCatching { context.startActivity(shareIntent(build(context))) }
    }
}
