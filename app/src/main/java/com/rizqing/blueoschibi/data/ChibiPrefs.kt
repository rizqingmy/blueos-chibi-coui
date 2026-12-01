package com.rizqing.blueoschibi.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.math.max

data class ChibiConfig(
    val overlayEnabled: Boolean = false,
    val walk: Boolean = true,
    val sit: Boolean = true,
    val pat: Boolean = true,
    val acts: Boolean = true,
    val speech: Boolean = true,
    val unlitCel: Boolean = true,
    val sizeDp: Int = 124,
    val sitDepthPct: Int = 28,
    val idleFps: Int = 30,
    val soundMode: Int = 2, // 0=off, 1=sfx only, 2=sfx+voice
    val appearanceMode: Int = 0, // 0=System, 1=Light, 2=Dark
    val monetEnabled: Boolean = true,
    val monetStyleIndex: Int = 0, // 0=TonalSpot, 1=Vibrant, 2=Expressive, 3=Content, 4=Neutral, 5=Rainbow, 6=Fidelity, 7=Monochrome
    val monetSpec2025: Boolean = true,
    val seedColorIndex: Int = 0, // 0=Wallpaper Dynamic, 1..8=Accent Swatches
    val aboutBannerPath: String = "",
    val aboutBannerVersion: Long = 0L,
    val useBuiltInSample: Boolean = true,
    val hiddenModels: Set<String> = emptySet(),
)

data class ChibiModelEntry(
    val id: String,
    val displayName: String,
    val file: File?, // null => built-in asset sample_chibi.glb
    val sizeBytes: Long,
    val enabled: Boolean,
    val isBuiltIn: Boolean,
)

data class ImportResult(
    val addedModels: Int,
    val addedVoices: Int,
    val message: String,
)

object ChibiPrefs {
    private const val PREFS = "blueos_chibi_prefs"
    const val SAMPLE_ID = "__builtin_sample__"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun chibiDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "chibis").apply { mkdirs() }

    fun voiceDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "voices").apply { mkdirs() }

    fun bannerFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "about_banner.jpg")

    fun load(ctx: Context): ChibiConfig {
        val p = prefs(ctx)
        val hidden = p.getStringSet("hidden_models", emptySet())?.toSet() ?: emptySet()
        // Migrate legacy theme_mode if appearance_mode wasn't written yet
        val legacyMode = p.getInt("theme_mode", 3)
        val defaultAppearance = when (legacyMode) {
            1, 4 -> 1
            2, 5 -> 2
            else -> 0
        }
        val defaultMonet = legacyMode >= 3
        val savedBanner = p.getString("about_banner_path", "") ?: ""
        val bannerExists = savedBanner.isNotEmpty() && File(savedBanner).isFile
        return ChibiConfig(
            overlayEnabled = p.getBoolean("overlay_enabled", false),
            walk = p.getBoolean("walk", true),
            sit = p.getBoolean("sit", true),
            pat = p.getBoolean("pat", true),
            acts = p.getBoolean("acts", true),
            speech = p.getBoolean("speech", true),
            unlitCel = p.getBoolean("unlit_cel", true),
            sizeDp = p.getInt("size_dp", 124).coerceIn(80, 170),
            sitDepthPct = p.getInt("sit_depth_pct", 28).coerceIn(0, 60),
            idleFps = p.getInt("idle_fps", 30),
            soundMode = p.getInt("sound_mode", 2).coerceIn(0, 2),
            appearanceMode = p.getInt("appearance_mode", defaultAppearance).coerceIn(0, 2),
            monetEnabled = p.getBoolean("monet_enabled", defaultMonet),
            monetStyleIndex = p.getInt("monet_style_index", 0).coerceIn(0, 7),
            monetSpec2025 = p.getBoolean("monet_spec_2025", true),
            seedColorIndex = p.getInt("seed_color_index", 0).coerceIn(0, 8),
            aboutBannerPath = if (bannerExists) savedBanner else "",
            aboutBannerVersion = p.getLong("about_banner_version", 0L),
            useBuiltInSample = p.getBoolean("use_builtin_sample", true),
            hiddenModels = hidden,
        )
    }

    fun update(ctx: Context, block: (ChibiConfig) -> ChibiConfig): ChibiConfig {
        val next = block(load(ctx))
        prefs(ctx).edit()
            .putBoolean("overlay_enabled", next.overlayEnabled)
            .putBoolean("walk", next.walk)
            .putBoolean("sit", next.sit)
            .putBoolean("pat", next.pat)
            .putBoolean("acts", next.acts)
            .putBoolean("speech", next.speech)
            .putBoolean("unlit_cel", next.unlitCel)
            .putInt("size_dp", next.sizeDp)
            .putInt("sit_depth_pct", next.sitDepthPct)
            .putInt("idle_fps", next.idleFps)
            .putInt("sound_mode", next.soundMode)
            .putInt("appearance_mode", next.appearanceMode)
            .putBoolean("monet_enabled", next.monetEnabled)
            .putInt("monet_style_index", next.monetStyleIndex)
            .putBoolean("monet_spec_2025", next.monetSpec2025)
            .putInt("seed_color_index", next.seedColorIndex)
            .putString("about_banner_path", next.aboutBannerPath)
            .putLong("about_banner_version", next.aboutBannerVersion)
            .putBoolean("use_builtin_sample", next.useBuiltInSample)
            .putStringSet("hidden_models", next.hiddenModels)
            .apply()
        return next
    }

    fun registerListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun saveAboutBanner(ctx: Context, uri: Uri): ChibiConfig? {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sample = 1
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxDim / sample > 1600) sample *= 2

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return null
        val out = bannerFile(ctx)
        out.outputStream().use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        bmp.recycle()
        return update(ctx) {
            it.copy(
                aboutBannerPath = out.absolutePath,
                aboutBannerVersion = System.currentTimeMillis(),
            )
        }
    }

    fun clearAboutBanner(ctx: Context): ChibiConfig {
        bannerFile(ctx).delete()
        return update(ctx) {
            it.copy(aboutBannerPath = "", aboutBannerVersion = System.currentTimeMillis())
        }
    }

    fun listModels(ctx: Context): List<ChibiModelEntry> {
        val cfg = load(ctx)
        val imported = chibiDir(ctx)
            .listFiles { f -> f.isFile && f.extension.equals("glb", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
            .map { f ->
                val name = f.nameWithoutExtension.replace('_', ' ')
                ChibiModelEntry(
                    id = f.name,
                    displayName = name,
                    file = f,
                    sizeBytes = f.length(),
                    enabled = f.name !in cfg.hiddenModels,
                    isBuiltIn = false,
                )
            }
        val sample = ChibiModelEntry(
            id = SAMPLE_ID,
            displayName = "Shittim Mini-Chibi (Built-in)",
            file = null,
            sizeBytes = 53_796L,
            enabled = cfg.useBuiltInSample,
            isBuiltIn = true,
        )
        return listOf(sample) + imported
    }

    fun listVoices(ctx: Context): List<File> =
        voiceDir(ctx)
            .listFiles { f ->
                f.isFile && f.extension.lowercase() in setOf("ogg", "mp3", "wav")
            }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()

    fun deleteModel(ctx: Context, id: String) {
        if (id == SAMPLE_ID) {
            update(ctx) { it.copy(useBuiltInSample = false) }
            return
        }
        File(chibiDir(ctx), id).delete()
        update(ctx) { it.copy(hiddenModels = it.hiddenModels - id) }
    }

    fun toggleModel(ctx: Context, id: String, enabled: Boolean) {
        if (id == SAMPLE_ID) {
            update(ctx) { it.copy(useBuiltInSample = enabled) }
        } else {
            update(ctx) { cfg ->
                val nextHidden = if (enabled) cfg.hiddenModels - id else cfg.hiddenModels + id
                cfg.copy(hiddenModels = nextHidden)
            }
        }
    }

    fun importFromUri(ctx: Context, uri: Uri): ImportResult {
        val name = queryFileName(ctx, uri) ?: "imported_chibi"
        val ext = name.substringAfterLast('.', "").lowercase()
        val cDir = chibiDir(ctx)
        val vDir = voiceDir(ctx)
        var models = 0
        var voices = 0

        ctx.contentResolver.openInputStream(uri)?.use { input ->
            when (ext) {
                "glb" -> {
                    val safe = sanitizeName(name)
                    File(cDir, safe).outputStream().use { out -> input.copyTo(out) }
                    models++
                }
                "ogg", "mp3", "wav" -> {
                    val safe = sanitizeName(name)
                    File(vDir, safe).outputStream().use { out -> input.copyTo(out) }
                    voices++
                }
                "zip" -> {
                    ZipInputStream(input.buffered()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val base = entry.name.substringAfterLast('/').substringAfterLast('\\')
                                val entryExt = base.substringAfterLast('.', "").lowercase()
                                when (entryExt) {
                                    "glb" -> {
                                        File(cDir, sanitizeName(base)).outputStream().use { out ->
                                            zis.copyTo(out)
                                        }
                                        models++
                                    }
                                    "ogg", "mp3", "wav" -> {
                                        File(vDir, sanitizeName(base)).outputStream().use { out ->
                                            zis.copyTo(out)
                                        }
                                        voices++
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
                else -> {
                    val bytes = input.readBytes()
                    if (bytes.size >= 4 &&
                        bytes[0] == 'g'.code.toByte() &&
                        bytes[1] == 'l'.code.toByte() &&
                        bytes[2] == 'T'.code.toByte() &&
                        bytes[3] == 'F'.code.toByte()
                    ) {
                        val safe = sanitizeName(if (name.endsWith(".glb", true)) name else "$name.glb")
                        File(cDir, safe).writeBytes(bytes)
                        models++
                    }
                }
            }
        } ?: return ImportResult(0, 0, "Unable to open selected file.")

        val msg = when {
            models > 0 || voices > 0 -> "Imported $models .glb model(s) and $voices voice clip(s)."
            else -> "No .glb models or .ogg/.mp3/.wav audio found in $name."
        }
        return ImportResult(models, voices, msg)
    }

    private fun queryFileName(ctx: Context, uri: Uri): String? {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "model_${System.currentTimeMillis()}.glb" }
}
