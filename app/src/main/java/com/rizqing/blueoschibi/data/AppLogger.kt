package com.rizqing.blueoschibi.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.rizqing.blueoschibi.overlay.ImeStateBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Thread-safe diagnostic logger backed by an in-memory 500-entry ring buffer
 * and a rolling local file (`filesDir/logs/ba_companion.log`, capped at 500 KB).
 */
object AppLogger {

    enum class Level {
        INFO,
        WARN,
        ERROR,
        CRASH,
    }

    data class Entry(
        val timestampMs: Long,
        val formattedTime: String,
        val level: Level,
        val tag: String,
        val message: String,
    )

    data class DeviceSummary(
        val deviceModel: String,
        val androidVersion: String,
        val sdkInt: Int,
        val appVersion: String,
        val buildCode: Int,
        val activeChibis: List<String>,
        val overlayEnabled: Boolean,
        val overlayPermissionGranted: Boolean,
        val accessibilityEnabled: Boolean,
    )

    private const val MAX_MEMORY_ENTRIES = 500
    private const val MAX_FILE_BYTES = 500L * 1024L
    private const val TRIM_TARGET_BYTES = 250L * 1024L

    private val lock = Any()
    private val ringBuffer = ArrayDeque<Entry>(MAX_MEMORY_ENTRIES)
    private val fileExecutor = Executors.newSingleThreadExecutor()

    private val _entriesFlow = MutableStateFlow<List<Entry>>(emptyList())
    val entriesFlow: StateFlow<List<Entry>> = _entriesFlow.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var crashHookInstalled = false

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private val fullTimeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val dir = File(ctx.filesDir, "logs")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "ba_companion.log")
        logFile = file

        if (file.exists() && ringBuffer.isEmpty()) {
            try {
                val tailLines = file.readLines().takeLast(MAX_MEMORY_ENTRIES)
                val parsed = tailLines.mapNotNull { parseLine(it) }
                synchronized(lock) {
                    ringBuffer.clear()
                    parsed.forEach { ringBuffer.addLast(it) }
                    _entriesFlow.value = ringBuffer.toList()
                }
            } catch (_: Throwable) {
            }
        }

        if (!crashHookInstalled) {
            crashHookInstalled = true
            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val trace = Log.getStackTraceString(throwable)
                    val crashEntry = createEntry(
                        Level.CRASH,
                        "CRASH",
                        "Uncaught exception on thread '${thread.name}':\n$trace",
                    )
                    appendMemory(crashEntry)
                    appendFileSync(crashEntry)

                    File(ctx.filesDir, "last_crash.txt").writeText(trace)
                    val dlDir = File("/sdcard/Download/BACompanion")
                    if (dlDir.exists() || dlDir.mkdirs()) {
                        File(dlDir, "last_crash.txt").writeText(trace)
                    }
                } catch (_: Throwable) {
                }
                prevHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun i(tag: String, message: String) {
        log(Level.INFO, tag, message)
    }

    fun w(tag: String, message: String, tr: Throwable? = null) {
        val msg = if (tr != null) "$message (${tr.javaClass.simpleName}: ${tr.message})" else message
        log(Level.WARN, tag, msg)
    }

    fun e(tag: String, message: String, tr: Throwable? = null) {
        val msg = if (tr != null) "$message\n${Log.getStackTraceString(tr)}" else message
        log(Level.ERROR, tag, msg)
    }

    fun crash(tag: String, message: String, tr: Throwable? = null) {
        val msg = if (tr != null) "$message\n${Log.getStackTraceString(tr)}" else message
        val entry = createEntry(Level.CRASH, tag, msg)
        appendMemory(entry)
        appendFileSync(entry)
    }

    private fun log(level: Level, tag: String, message: String) {
        val entry = createEntry(level, tag, message)
        appendMemory(entry)
        fileExecutor.execute {
            appendFileSync(entry)
        }
        when (level) {
            Level.INFO -> Log.i("BA-$tag", message)
            Level.WARN -> Log.w("BA-$tag", message)
            Level.ERROR, Level.CRASH -> Log.e("BA-$tag", message)
        }
    }

    private fun createEntry(level: Level, tag: String, message: String): Entry {
        val now = System.currentTimeMillis()
        val formatted = timeFormat.get()?.format(Date(now)) ?: now.toString()
        return Entry(
            timestampMs = now,
            formattedTime = formatted,
            level = level,
            tag = tag.uppercase(Locale.US),
            message = message,
        )
    }

    private fun appendMemory(entry: Entry) {
        synchronized(lock) {
            if (ringBuffer.size >= MAX_MEMORY_ENTRIES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(entry)
            _entriesFlow.value = ringBuffer.toList()
        }
    }

    private fun formatFileLine(entry: Entry): String {
        val full = fullTimeFormat.get()?.format(Date(entry.timestampMs)) ?: entry.formattedTime
        val singleLineMsg = entry.message.replace("\r\n", " \\n ").replace("\n", " \\n ")
        return "$full | ${entry.level.name} | ${entry.tag} | $singleLineMsg"
    }

    private fun parseLine(line: String): Entry? {
        val parts = line.split(" | ", limit = 4)
        if (parts.size < 4) return null
        val level = runCatching { Level.valueOf(parts[1].trim()) }.getOrDefault(Level.INFO)
        val shortTime = parts[0].trim().substringAfter(' ', parts[0].trim())
        return Entry(
            timestampMs = System.currentTimeMillis(),
            formattedTime = shortTime,
            level = level,
            tag = parts[2].trim(),
            message = parts[3].replace(" \\n ", "\n"),
        )
    }

    private fun appendFileSync(entry: Entry) {
        val file = logFile ?: return
        synchronized(lock) {
            try {
                file.parentFile?.let { if (!it.exists()) it.mkdirs() }
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    val bytes = file.readBytes()
                    val startIdx = (bytes.size - TRIM_TARGET_BYTES.toInt()).coerceAtLeast(0)
                    val trimmed = bytes.copyOfRange(startIdx, bytes.size)
                    val text = String(trimmed, Charsets.UTF_8).substringAfter('\n', "")
                    file.writeText(text, Charsets.UTF_8)
                }
                file.appendText(formatFileLine(entry) + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    fun entries(): List<Entry> = synchronized(lock) { ringBuffer.toList() }

    fun clear() {
        synchronized(lock) {
            ringBuffer.clear()
            _entriesFlow.value = emptyList()
            try {
                logFile?.writeText("", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    fun refresh() {
        synchronized(lock) {
            _entriesFlow.value = ringBuffer.toList()
        }
    }

    fun buildTouchDiagnostics(ctx: Context): TouchDiagnostics {
        val cfg = ChibiPrefs.load(ctx)
        val maxObscuring = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(android.hardware.input.InputManager::class.java)
                ?.maximumObscuringOpacityForTouch ?: 0.8f
        } else {
            1.0f
        }
        return TouchDiagnostics(
            androidApi = Build.VERSION.SDK_INT,
            maximumObscuringOpacityForTouch = maxObscuring,
            currentOverlayAlpha = com.rizqing.blueoschibi.overlay.ChibiOverlayService.lastAppliedOverlayAlpha,
            lockTouchThrough = cfg.touchLocked,
        )
    }

    data class TouchDiagnostics(
        val androidApi: Int,
        val maximumObscuringOpacityForTouch: Float,
        val currentOverlayAlpha: Float,
        val lockTouchThrough: Boolean,
    )

    fun buildDeviceSummary(ctx: Context): DeviceSummary {
        val cfg = ChibiPrefs.load(ctx)
        val active = ChibiPrefs.listModels(ctx)
            .filter { it.enabled }
            .take(ChibiPrefs.MAX_ACTIVE_CHIBIS)
            .map { "${it.displayName} (${it.id})" }
        val deviceModel = DeviceNameResolver.getMarketingName(ctx)
        return DeviceSummary(
            deviceModel = deviceModel,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            appVersion = RepoHelper.APP_VERSION_NAME,
            buildCode = RepoHelper.APP_VERSION_CODE,
            activeChibis = active,
            overlayEnabled = cfg.overlayEnabled,
            overlayPermissionGranted = Settings.canDrawOverlays(ctx),
            accessibilityEnabled = ImeStateBridge.isEnabled(ctx),
        )
    }

    fun formatTxtReport(ctx: Context): String {
        val summary = buildDeviceSummary(ctx)
        val touchDiag = buildTouchDiagnostics(ctx)
        val cfg = ChibiPrefs.load(ctx)
        val logs = entries()
        val sb = StringBuilder()
        sb.appendLine("====================================================")
        sb.appendLine("BA Companion Diagnostic & Bug Report")
        sb.appendLine("Generated: ${fullTimeFormat.get()?.format(Date())}")
        sb.appendLine("====================================================")
        sb.appendLine("Device Model      : ${summary.deviceModel} (${Build.MODEL})")
        sb.appendLine("Android Version   : Android ${summary.androidVersion} (API ${summary.sdkInt})")
        sb.appendLine("App Version       : v${summary.appVersion} (Build ${summary.buildCode})")
        sb.appendLine("Overlay Enabled   : ${summary.overlayEnabled} (Permission: ${summary.overlayPermissionGranted})")
        sb.appendLine("Accessibility IME : ${summary.accessibilityEnabled} (Connected: ${ImeStateBridge.isServiceConnected})")
        sb.appendLine("Graphics Backend  : ${com.rizqing.blueoschibi.overlay.ChibiOverlayService.activeGraphicsBackend}")
        sb.appendLine("IME Source        : ${ImeStateBridge.lastSource}")
        sb.appendLine("Keyboard Lift     : ${cfg.keyboardLift} (Bottom Safe Margin: ${cfg.bottomSafeMarginDp} dp)")
        sb.appendLine("Active Chibis     : ${if (summary.activeChibis.isEmpty()) "None" else summary.activeChibis.joinToString(", ")}")
        sb.appendLine("----------------------------------------------------")
        sb.appendLine("Touch Diagnostics:")
        sb.appendLine("  Android API                    : ${touchDiag.androidApi}")
        sb.appendLine("  maximumObscuringOpacityForTouch: ${touchDiag.maximumObscuringOpacityForTouch}")
        sb.appendLine("  Current Overlay Alpha          : ${touchDiag.currentOverlayAlpha}")
        sb.appendLine("  Lock Touch-Through             : ${touchDiag.lockTouchThrough}")
        sb.appendLine("----------------------------------------------------")
        sb.appendLine("Logs (${logs.size} entries):")
        sb.appendLine("----------------------------------------------------")
        if (logs.isEmpty()) {
            sb.appendLine("(No log entries recorded yet)")
        } else {
            logs.forEach { entry ->
                sb.appendLine("[${entry.formattedTime}] [${entry.level.name}] [${entry.tag}] ${entry.message}")
            }
        }
        return sb.toString()
    }

    fun formatJsonReport(ctx: Context): String {
        val summary = buildDeviceSummary(ctx)
        val cfg = ChibiPrefs.load(ctx)
        val logs = entries()

        val root = JSONObject()
        root.put("generatedAt", fullTimeFormat.get()?.format(Date()))

        val dev = JSONObject().apply {
            put("deviceModel", summary.deviceModel)
            put("manufacturer", Build.MANUFACTURER)
            put("model", Build.MODEL)
            put("androidVersion", summary.androidVersion)
            put("sdkInt", summary.sdkInt)
            put("appVersion", summary.appVersion)
            put("buildCode", summary.buildCode)
            put("overlayPermissionGranted", summary.overlayPermissionGranted)
            put("accessibilityEnabled", summary.accessibilityEnabled)
            put("accessibilityConnected", ImeStateBridge.isServiceConnected)
            put("graphicsBackend", com.rizqing.blueoschibi.overlay.ChibiOverlayService.activeGraphicsBackend)
            put("imeSource", ImeStateBridge.lastSource)
        }
        root.put("deviceInfo", dev)

        val touchDiag = buildTouchDiagnostics(ctx)
        val touchDiagObj = JSONObject().apply {
            put("androidApi", touchDiag.androidApi)
            put("maximumObscuringOpacityForTouch", touchDiag.maximumObscuringOpacityForTouch.toDouble())
            put("currentOverlayAlpha", touchDiag.currentOverlayAlpha.toDouble())
            put("lockTouchThrough", touchDiag.lockTouchThrough)
        }
        root.put("touchDiagnostics", touchDiagObj)

        val settings = JSONObject().apply {
            put("overlayEnabled", cfg.overlayEnabled)
            put("keyboardLift", cfg.keyboardLift)
            put("bottomSafeMarginDp", cfg.bottomSafeMarginDp)
            put("sizeDp", cfg.sizeDp)
            put("renderQuality", cfg.renderQuality)
            put("idleFps", cfg.idleFps)
            put("lowPowerMode", cfg.lowPowerMode)
            put("unlitCel", cfg.unlitCel)
            put("gridEnabled", cfg.gridEnabled)
            put("gridCols", cfg.gridCols)
            put("gridRows", cfg.gridRows)
            put("touchLocked", cfg.touchLocked)
            put("reactionsMaster", cfg.reactionsMaster)
            put("languageMode", cfg.languageMode)
        }
        root.put("appSettings", settings)

        val chibisArr = JSONArray()
        summary.activeChibis.forEach { chibisArr.put(it) }
        root.put("activeChibis", chibisArr)

        val logsArr = JSONArray()
        logs.forEach { entry ->
            logsArr.put(
                JSONObject().apply {
                    put("timestampMs", entry.timestampMs)
                    put("time", entry.formattedTime)
                    put("level", entry.level.name)
                    put("tag", entry.tag)
                    put("message", entry.message)
                },
            )
        }
        root.put("logs", logsArr)
        return root.toString(2)
    }

    fun copyTxtReportToClipboard(ctx: Context) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("BA Companion Bug Report", formatTxtReport(ctx))
        cm.setPrimaryClip(clip)
    }

    fun exportAndShare(ctx: Context, asJson: Boolean) {
        val dir = File(ctx.cacheDir, "bug_reports")
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val ext = if (asJson) "json" else "txt"
        val mime = if (asJson) "application/json" else "text/plain"
        val outFile = File(dir, "ba_companion_report_$stamp.$ext")
        val content = if (asJson) formatJsonReport(ctx) else formatTxtReport(ctx)
        outFile.writeText(content, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "BA Companion Bug Report v${RepoHelper.APP_VERSION_NAME}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Bug Report (.$ext)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }
}
