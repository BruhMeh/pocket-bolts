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
        appendLine(com.brumeh.pocketbolts.Failure.last(context) ?: "none")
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

    /** Opens the share sheet with the report. Devices where it cannot let the user choose get Copy and Save instead. */
    fun share(context: Context) {
        runCatching { context.startActivity(shareIntent(build(context))) }
    }
}
