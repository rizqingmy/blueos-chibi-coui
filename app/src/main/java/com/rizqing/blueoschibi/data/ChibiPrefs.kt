package com.rizqing.blueoschibi.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val characterOpacityPct: Int = 100,
    val bottomSafeMarginDp: Int = 0,
    val idleFps: Int = 24,
    val renderQuality: Int = 1, // 0=Eco (Low-End), 1=Balanced (No MSAA), 2=High (4x MSAA)
    val lowPowerMode: Boolean = false,
    val soundMode: Int = 2, // 0=off, 1=sfx only, 2=sfx+voice
    val gridEnabled: Boolean = true,
    val gridCols: Int = 4,
    val gridRows: Int = 5,
    val touchAreaPct: Int = 85,
    val touchLocked: Boolean = false,
    val touchSafeOpacityCap: Boolean = true,
    val keyboardLift: Boolean = true,
    val keyboardOffsetDp: Int = 0, // Manual fallback height (0 = auto only)
    val userName: String = "Sensei",
    val languageMode: Int = 0, // 0=System, 1=English, 2=Bahasa Melayu
    val hasCompletedOnboarding: Boolean = false,
    val reactionsMaster: Boolean = true,
    val reactMusic: Boolean = true,
    val reactSilent: Boolean = true,
    val reactAirplane: Boolean = true,
    val reactBattery: Boolean = true,
    val reactAudioDevice: Boolean = true,
    val reactNetwork: Boolean = true,
    val reactTorch: Boolean = true,
    val reactTheme: Boolean = true,
    val reactSocialMedia: Boolean = true,
    val appearanceMode: Int = 0, // 0=System, 1=Light, 2=Dark
    val appIconIndex: Int = 0, // 0=Default, 1=Arona Sky, 2=Keqing Violet, 3=Sakura Pink
    val seasonMode: Int = 5, // 0=Off, 1=Winter, 2=Spring, 3=Summer, 4=Autumn, 5=Auto
    val monetEnabled: Boolean = true,
    val monetStyleIndex: Int = 0,
    val monetSpec2025: Boolean = true,
    val seedColorIndex: Int = 0,
    val aboutBannerPath: String = "",
    val aboutBannerVersion: Long = 0L,
    val introIconPath: String = "",
    val introIconVersion: Long = 0L,
    val profileAvatarPath: String = "",
    val profileAvatarVersion: Long = 0L,
    val profileId: String = "",
    val companionTimeSeconds: Long = 0L,
    val interactionCount: Long = 0L,
    val useBuiltInSample: Boolean = true,
    val hiddenModels: Set<String> = emptySet(),
    val lastOtaCheckMs: Long = 0L,
    val dismissedOtaTag: String = "",
    val detectionBackend: String = "ACCESSIBILITY", // ACCESSIBILITY | SHIZUKU | ROOT | NONE
    val profileBgPath: String = "",
    val profileBgVersion: Long = 0L,
    val gyroShakeEnabled: Boolean = true,
    val profileGyroTiltEnabled: Boolean = true,
    val customBatteryAlertEnabled: Boolean = true,
    val customBatteryAlertPct: Int = 80,
    val reactRecording: Boolean = true,
    val reactTimer: Boolean = true,
    val reactLiveActivities: Boolean = true,
    val graphicsBackend: Int = 0, // 0=Auto (Vulkan Preferred), 1=Vulkan, 2=OpenGL ES
)

data class GridPreset(val label: String, val cols: Int, val rows: Int, val enabled: Boolean)

val HomeGridPresets = listOf(
    GridPreset("4 × 4 Layout", 4, 4, true),
    GridPreset("4 × 5 Layout", 4, 5, true),
    GridPreset("5 × 4 Layout", 5, 4, true),
    GridPreset("5 × 5 Layout", 5, 5, true),
    GridPreset("5 × 6 Layout", 5, 6, true),
    GridPreset("Floor Only (Off)", 4, 5, false),
)

val RenderQualityLabels = listOf(
    "Eco (Low-End / Coolest)",
    "Balanced (Smooth & Cool)",
    "High (4× MSAA)",
)

val GraphicsBackendLabels = listOf(
    "Auto (OpenGL ES)",
    "Vulkan (Experimental)",
    "OpenGL ES",
)

data class AppIconOption(val label: String, val aliasClass: String)

val AppIconOptions = listOf(
    AppIconOption("Default (BA Companion)", "com.rizqing.blueoschibi.LauncherDefault"),
    AppIconOption("Arona Sky", "com.rizqing.blueoschibi.LauncherSky"),
    AppIconOption("Keqing Violet", "com.rizqing.blueoschibi.LauncherViolet"),
    AppIconOption("Sakura Pink", "com.rizqing.blueoschibi.LauncherSakura"),
)

val SeasonModeLabels = listOf(
    "Off",
    "Winter (Snow)",
    "Spring (Sakura Petals)",
    "Summer (Glowing Fireflies)",
    "Autumn (Falling Leaves)",
    "Auto (Current Month)",
)

fun resolveActiveSeason(mode: Int): Int {
    if (mode in 0..4) return mode
    return when (java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)) {
        java.util.Calendar.DECEMBER, java.util.Calendar.JANUARY, java.util.Calendar.FEBRUARY -> 1 // Winter
        java.util.Calendar.MARCH, java.util.Calendar.APRIL, java.util.Calendar.MAY -> 2 // Spring
        java.util.Calendar.JUNE, java.util.Calendar.JULY, java.util.Calendar.AUGUST -> 3 // Summer
        else -> 4 // Autumn
    }
}

data class RosterSnapshot(
    val allModels: List<ChibiModelEntry> = emptyList(),
    val activeModels: List<ChibiModelEntry> = emptyList(),
    val voiceCount: Int = 0,
) {
    val activeCount: Int get() = activeModels.size
    val activeSummary: String
        get() = activeModels.joinToString(", ") { it.displayName }.ifBlank { "No active model" }
}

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
    const val MAX_ACTIVE_CHIBIS = 5

    private val _rosterState = MutableStateFlow(RosterSnapshot())
    val rosterState: StateFlow<RosterSnapshot> = _rosterState.asStateFlow()

    fun refreshRoster(ctx: Context): RosterSnapshot {
        val all = listModels(ctx)
        val active = all.filter { it.enabled }.take(MAX_ACTIVE_CHIBIS)
        val snap = RosterSnapshot(
            allModels = all,
            activeModels = active,
            voiceCount = listVoices(ctx).size,
        )
        _rosterState.value = snap
        return snap
    }

    fun deviceBrandName(): String {
        val raw = (Build.MANUFACTURER.takeIf { it.isNotBlank() } ?: Build.BRAND).trim()
        if (raw.isEmpty()) return "phone"
        return when (raw.lowercase()) {
            "oneplus" -> "OnePlus"
            "oppo" -> "OPPO"
            "realme" -> "realme"
            "vivo" -> "vivo"
            "iqoo" -> "iQOO"
            "xiaomi" -> "Xiaomi"
            "redmi" -> "Redmi"
            "poco" -> "POCO"
            "samsung" -> "Samsung"
            "google" -> "Pixel"
            "nothing" -> "Nothing"
            "asus" -> "ASUS"
            "motorola" -> "Motorola"
            "sony" -> "Sony"
            "honor" -> "HONOR"
            "huawei" -> "HUAWEI"
            else -> raw.replaceFirstChar { it.uppercase() }
        }
    }

    fun applyAppIcon(ctx: Context, index: Int) {
        val safeIdx = index.coerceIn(0, AppIconOptions.lastIndex)
        val pm = ctx.applicationContext.packageManager
        val pkg = ctx.packageName
        AppIconOptions.forEachIndexed { i, opt ->
            val state = if (i == safeIdx) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            try {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, opt.aliasClass),
                    state,
                    PackageManager.DONT_KILL_APP,
                )
            } catch (_: Exception) {
            }
        }
    }

    fun pinCustomIconShortcutBitmap(ctx: Context, bmp: Bitmap): Boolean {
        val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(ctx.packageName, "com.rizqing.blueoschibi.MainActivity")
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val shortcut = ShortcutInfo.Builder(ctx, "ba_companion_custom_${System.currentTimeMillis()}")
            .setShortLabel("BA Companion")
            .setLongLabel("BA Companion")
            .setIcon(Icon.createWithAdaptiveBitmap(bmp))
            .setIntent(launchIntent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    fun pinCustomIconShortcut(ctx: Context, uri: Uri): Boolean {
        val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return false
        var sample = 1
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxDim / sample > 512) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            raw,
            0,
            raw.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return false
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(ctx.packageName, "com.rizqing.blueoschibi.MainActivity")
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val shortcut = ShortcutInfo.Builder(ctx, "ba_companion_custom_${System.currentTimeMillis()}")
            .setShortLabel("BA Companion")
            .setLongLabel("BA Companion")
            .setIcon(Icon.createWithAdaptiveBitmap(bmp))
            .setIntent(launchIntent)
            .build()
        return sm.requestPinShortcut(shortcut, null)
    }

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun chibiDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "chibis").apply { mkdirs() }

    fun voiceDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "voices").apply { mkdirs() }

    fun bannerFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "about_banner.jpg")

    fun introIconFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "intro_icon.jpg")

    fun avatarFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "profile_avatar.jpg")

    fun profileBgFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "profile_bg.jpg")

    fun load(ctx: Context): ChibiConfig {
        val p = prefs(ctx)
        val hidden = p.getStringSet("hidden_models", emptySet())?.toSet() ?: emptySet()
        val legacyMode = p.getInt("theme_mode", 3)
        val defaultAppearance = when (legacyMode) {
            1, 4 -> 1
            2, 5 -> 2
            else -> 0
        }
        val defaultMonet = legacyMode >= 3
        val savedBanner = p.getString("about_banner_path", "") ?: ""
        val bannerExists = savedBanner.isNotEmpty() && File(savedBanner).isFile
        val savedIntroIcon = p.getString("intro_icon_path", "") ?: ""
        val introIconExists = savedIntroIcon.isNotEmpty() && File(savedIntroIcon).isFile
        val savedAvatar = p.getString("profile_avatar_path", "") ?: ""
        val avatarExists = savedAvatar.isNotEmpty() && File(savedAvatar).isFile
        val savedProfileBg = p.getString("profile_bg_path", "") ?: ""
        val profileBgExists = savedProfileBg.isNotEmpty() && File(savedProfileBg).isFile
        var profileId = p.getString("profile_id", "") ?: ""
        if (profileId.isBlank()) {
            val hex = ((System.currentTimeMillis() xor android.os.Process.myPid().toLong()) and 0xFFFFFFL)
                .toString(16).uppercase().padStart(6, '0')
            profileId = "USR#$hex"
            p.edit().putString("profile_id", profileId).apply()
        }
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
            characterOpacityPct = p.getInt("character_opacity_pct", 100).coerceIn(20, 100),
            bottomSafeMarginDp = p.getInt("bottom_safe_margin_dp", 0).coerceIn(0, 360),
            idleFps = p.getInt("idle_fps", 24).coerceIn(12, 60),
            renderQuality = p.getInt("render_quality", 1).coerceIn(0, 2),
            lowPowerMode = p.getBoolean("low_power_mode", false),
            soundMode = p.getInt("sound_mode", 2).coerceIn(0, 2),
            gridEnabled = p.getBoolean("grid_enabled", true),
            gridCols = p.getInt("grid_cols", 4).coerceIn(3, 6),
            gridRows = p.getInt("grid_rows", 5).coerceIn(3, 7),
            touchAreaPct = p.getInt("touch_area_pct", 85).coerceIn(55, 130),
            touchLocked = p.getBoolean("touch_locked", false),
            touchSafeOpacityCap = p.getBoolean("touch_safe_opacity_cap", true),
            keyboardLift = p.getBoolean("keyboard_lift", true),
            keyboardOffsetDp = p.getInt("keyboard_offset_dp", 0).coerceIn(0, 360),
            userName = (p.getString("user_name", "Sensei") ?: "Sensei").ifBlank { "Sensei" },
            languageMode = p.getInt("language_mode", 0).coerceIn(0, 2),
            hasCompletedOnboarding = p.getBoolean("has_completed_onboarding", false),
            reactionsMaster = p.getBoolean("reactions_master", true),
            reactMusic = p.getBoolean("react_music", true),
            reactSilent = p.getBoolean("react_silent", true),
            reactAirplane = p.getBoolean("react_airplane", true),
            reactBattery = p.getBoolean("react_battery", true),
            reactAudioDevice = p.getBoolean("react_audio_device", true),
            reactNetwork = p.getBoolean("react_network", true),
            reactTorch = p.getBoolean("react_torch", true),
            reactTheme = p.getBoolean("react_theme", true),
            reactSocialMedia = p.getBoolean("react_social_media", true),
            appearanceMode = p.getInt("appearance_mode", defaultAppearance).coerceIn(0, 2),
            appIconIndex = p.getInt("app_icon_index", 0).coerceIn(0, AppIconOptions.lastIndex),
            seasonMode = p.getInt("season_mode", 5).coerceIn(0, 5),
            monetEnabled = p.getBoolean("monet_enabled", defaultMonet),
            monetStyleIndex = p.getInt("monet_style_index", 0).coerceIn(0, 7),
            monetSpec2025 = p.getBoolean("monet_spec_2025", true),
            seedColorIndex = p.getInt("seed_color_index", 0).coerceIn(0, 8),
            aboutBannerPath = if (bannerExists) savedBanner else "",
            aboutBannerVersion = p.getLong("about_banner_version", 0L),
            introIconPath = if (introIconExists) savedIntroIcon else "",
            introIconVersion = p.getLong("intro_icon_version", 0L),
            profileAvatarPath = if (avatarExists) savedAvatar else "",
            profileAvatarVersion = p.getLong("profile_avatar_version", 0L),
            profileId = profileId,
            companionTimeSeconds = p.getLong("companion_time_seconds", 0L).coerceAtLeast(0L),
            interactionCount = p.getLong("interaction_count", 0L).coerceAtLeast(0L),
            useBuiltInSample = p.getBoolean("use_builtin_sample", true),
            hiddenModels = hidden,
            lastOtaCheckMs = p.getLong("last_ota_check_ms", 0L),
            dismissedOtaTag = p.getString("dismissed_ota_tag", "") ?: "",
            detectionBackend = p.getString("detection_backend", "ACCESSIBILITY") ?: "ACCESSIBILITY",
            profileBgPath = if (profileBgExists) savedProfileBg else "",
            profileBgVersion = p.getLong("profile_bg_version", 0L),
            gyroShakeEnabled = p.getBoolean("gyro_shake_enabled", true),
            profileGyroTiltEnabled = p.getBoolean("profile_gyro_tilt_enabled", true),
            customBatteryAlertEnabled = p.getBoolean("custom_battery_alert_enabled", true),
            customBatteryAlertPct = p.getInt("custom_battery_alert_pct", 80).coerceIn(50, 95),
            reactRecording = p.getBoolean("react_recording", true),
            reactTimer = p.getBoolean("react_timer", true),
            reactLiveActivities = p.getBoolean("react_live_activities", true),
            graphicsBackend = p.getInt("graphics_backend", 0).coerceIn(0, 2),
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
            .putInt("character_opacity_pct", next.characterOpacityPct)
            .putInt("bottom_safe_margin_dp", next.bottomSafeMarginDp)
            .putInt("idle_fps", next.idleFps)
            .putInt("render_quality", next.renderQuality)
            .putBoolean("low_power_mode", next.lowPowerMode)
            .putInt("sound_mode", next.soundMode)
            .putBoolean("grid_enabled", next.gridEnabled)
            .putInt("grid_cols", next.gridCols)
            .putInt("grid_rows", next.gridRows)
            .putInt("touch_area_pct", next.touchAreaPct)
            .putBoolean("touch_locked", next.touchLocked)
            .putBoolean("touch_safe_opacity_cap", next.touchSafeOpacityCap)
            .putBoolean("keyboard_lift", next.keyboardLift)
            .putInt("keyboard_offset_dp", next.keyboardOffsetDp)
            .putString("user_name", next.userName.ifBlank { "Sensei" })
            .putInt("language_mode", next.languageMode)
            .putBoolean("has_completed_onboarding", next.hasCompletedOnboarding)
            .putBoolean("reactions_master", next.reactionsMaster)
            .putBoolean("react_music", next.reactMusic)
            .putBoolean("react_silent", next.reactSilent)
            .putBoolean("react_airplane", next.reactAirplane)
            .putBoolean("react_battery", next.reactBattery)
            .putBoolean("react_audio_device", next.reactAudioDevice)
            .putBoolean("react_network", next.reactNetwork)
            .putBoolean("react_torch", next.reactTorch)
            .putBoolean("react_theme", next.reactTheme)
            .putBoolean("react_social_media", next.reactSocialMedia)
            .putInt("appearance_mode", next.appearanceMode)
            .putInt("app_icon_index", next.appIconIndex)
            .putInt("season_mode", next.seasonMode)
            .putBoolean("monet_enabled", next.monetEnabled)
            .putInt("monet_style_index", next.monetStyleIndex)
            .putBoolean("monet_spec_2025", next.monetSpec2025)
            .putInt("seed_color_index", next.seedColorIndex)
            .putString("about_banner_path", next.aboutBannerPath)
            .putLong("about_banner_version", next.aboutBannerVersion)
            .putString("intro_icon_path", next.introIconPath)
            .putLong("intro_icon_version", next.introIconVersion)
            .putString("profile_avatar_path", next.profileAvatarPath)
            .putLong("profile_avatar_version", next.profileAvatarVersion)
            .putString("profile_id", next.profileId)
            .putLong("companion_time_seconds", next.companionTimeSeconds)
            .putLong("interaction_count", next.interactionCount)
            .putBoolean("use_builtin_sample", next.useBuiltInSample)
            .putStringSet("hidden_models", next.hiddenModels)
            .putLong("last_ota_check_ms", next.lastOtaCheckMs)
            .putString("dismissed_ota_tag", next.dismissedOtaTag)
            .putString("detection_backend", next.detectionBackend)
            .putString("profile_bg_path", next.profileBgPath)
            .putLong("profile_bg_version", next.profileBgVersion)
            .putBoolean("gyro_shake_enabled", next.gyroShakeEnabled)
            .putBoolean("profile_gyro_tilt_enabled", next.profileGyroTiltEnabled)
            .putBoolean("custom_battery_alert_enabled", next.customBatteryAlertEnabled)
            .putInt("custom_battery_alert_pct", next.customBatteryAlertPct.coerceIn(50, 95))
            .putBoolean("react_recording", next.reactRecording)
            .putBoolean("react_timer", next.reactTimer)
            .putBoolean("react_live_activities", next.reactLiveActivities)
            .putInt("graphics_backend", next.graphicsBackend.coerceIn(0, 2))
            .apply()
        return next
    }

    fun registerListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).unregisterOnSharedPreferenceChangeListener(listener)
    }

    private fun saveScaledPhoto(ctx: Context, uri: Uri, out: File, maxDimPx: Int): Boolean {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return false

        var sample = 1
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxDim / sample > maxDimPx) sample *= 2

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return false
        out.outputStream().use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        bmp.recycle()
        return true
    }

    private fun saveBitmapFile(bmp: Bitmap, out: File): Boolean {
        return try {
            out.outputStream().use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun saveAboutBannerBitmap(ctx: Context, bmp: Bitmap): ChibiConfig? {
        val out = bannerFile(ctx)
        if (!saveBitmapFile(bmp, out)) return null
        return update(ctx) {
            it.copy(aboutBannerPath = out.absolutePath, aboutBannerVersion = System.currentTimeMillis())
        }
    }

    fun saveIntroIconBitmap(ctx: Context, bmp: Bitmap): ChibiConfig? {
        val out = introIconFile(ctx)
        if (!saveBitmapFile(bmp, out)) return null
        return update(ctx) {
            it.copy(introIconPath = out.absolutePath, introIconVersion = System.currentTimeMillis())
        }
    }

    fun saveProfileAvatarBitmap(ctx: Context, bmp: Bitmap): ChibiConfig? {
        val out = avatarFile(ctx)
        if (!saveBitmapFile(bmp, out)) return null
        return update(ctx) {
            it.copy(profileAvatarPath = out.absolutePath, profileAvatarVersion = System.currentTimeMillis())
        }
    }

    fun saveProfileBgBitmap(ctx: Context, bmp: Bitmap): ChibiConfig? {
        val out = profileBgFile(ctx)
        if (!saveBitmapFile(bmp, out)) return null
        return update(ctx) {
            it.copy(profileBgPath = out.absolutePath, profileBgVersion = System.currentTimeMillis())
        }
    }

    fun clearProfileBg(ctx: Context): ChibiConfig {
        profileBgFile(ctx).delete()
        return update(ctx) {
            it.copy(profileBgPath = "", profileBgVersion = System.currentTimeMillis())
        }
    }

    fun saveAboutBanner(ctx: Context, uri: Uri): ChibiConfig? {
        val out = bannerFile(ctx)
        if (!saveScaledPhoto(ctx, uri, out, 1600)) return null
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

    fun saveIntroIcon(ctx: Context, uri: Uri): ChibiConfig? {
        val out = introIconFile(ctx)
        if (!saveScaledPhoto(ctx, uri, out, 768)) return null
        return update(ctx) {
            it.copy(
                introIconPath = out.absolutePath,
                introIconVersion = System.currentTimeMillis(),
            )
        }
    }

    fun clearIntroIcon(ctx: Context): ChibiConfig {
        introIconFile(ctx).delete()
        return update(ctx) {
            it.copy(introIconPath = "", introIconVersion = System.currentTimeMillis())
        }
    }

    fun saveProfileAvatar(ctx: Context, uri: Uri): ChibiConfig? {
        val out = avatarFile(ctx)
        if (!saveScaledPhoto(ctx, uri, out, 512)) return null
        return update(ctx) {
            it.copy(
                profileAvatarPath = out.absolutePath,
                profileAvatarVersion = System.currentTimeMillis(),
            )
        }
    }

    fun clearProfileAvatar(ctx: Context): ChibiConfig {
        avatarFile(ctx).delete()
        return update(ctx) {
            it.copy(profileAvatarPath = "", profileAvatarVersion = System.currentTimeMillis())
        }
    }

    fun incrementInteractions(ctx: Context, delta: Long = 1L) {
        val p = prefs(ctx)
        val next = p.getLong("interaction_count", 0L) + delta
        p.edit().putLong("interaction_count", next).apply()
    }

    fun addCompanionSeconds(ctx: Context, deltaSec: Long) {
        if (deltaSec <= 0L) return
        val p = prefs(ctx)
        val next = p.getLong("companion_time_seconds", 0L) + deltaSec
        p.edit().putLong("companion_time_seconds", next).apply()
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
            refreshRoster(ctx)
            return
        }
        File(chibiDir(ctx), id).delete()
        update(ctx) { it.copy(hiddenModels = it.hiddenModels - id) }
        refreshRoster(ctx)
    }

    fun toggleModel(ctx: Context, id: String, enabled: Boolean): Boolean {
        if (enabled) {
            val activeCount = listModels(ctx).count { it.enabled }
            if (activeCount >= MAX_ACTIVE_CHIBIS) {
                return false
            }
        }
        if (id == SAMPLE_ID) {
            update(ctx) { it.copy(useBuiltInSample = enabled) }
        } else {
            update(ctx) { cfg ->
                val nextHidden = if (enabled) cfg.hiddenModels - id else cfg.hiddenModels + id
                cfg.copy(hiddenModels = nextHidden)
            }
        }
        refreshRoster(ctx)
        return true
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
