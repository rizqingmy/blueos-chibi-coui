package com.rizqing.blueoschibi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rizqing.blueoschibi.data.AppIconOptions
import com.rizqing.blueoschibi.data.AppStrings
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.data.GraphicsBackendLabels
import com.rizqing.blueoschibi.data.HomeGridPresets
import com.rizqing.blueoschibi.data.RenderQualityLabels
import com.rizqing.blueoschibi.data.RepoHelper
import com.rizqing.blueoschibi.data.SeasonModeLabels
import com.rizqing.blueoschibi.overlay.ImeStateBridge
import com.rizqing.blueoschibi.overlay.LiveActivityListenerService
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.io.File
import kotlin.math.roundToInt

private enum class SettingsCategory {
    Overlay,
    Reactions,
    Behavior,
    Performance,
    Customization,
    Accessibility,
    Diagnostics,
}

private data class CategoryMeta(
    val category: SettingsCategory,
    val icon: String,
    val titleEn: String,
    val titleBm: String,
    val subtitleEn: String,
    val subtitleBm: String,
    val accent: Color,
)

private val SETTINGS_CATEGORIES = listOf(
    CategoryMeta(
        category = SettingsCategory.Overlay,
        icon = "🪟",
        titleEn = "Overlay & Controls",
        titleBm = "Overlay & Kawalan",
        subtitleEn = "Floating pet, grid, keyboard float & touch",
        subtitleBm = "Chibi terapung, grid, papan kekunci & sentuhan",
        accent = Color(0xFF3E7BFA),
    ),
    CategoryMeta(
        category = SettingsCategory.Reactions,
        icon = "⚡",
        titleEn = "System Reactions & Live Activities",
        titleBm = "Reaksi Sistem & Aktiviti Langsung",
        subtitleEn = "Music, charging %, gyro shake, recording & alerts",
        subtitleBm = "Muzik, bateri %, giroskop, rakaman & amaran",
        accent = Color(0xFFF59E0B),
    ),
    CategoryMeta(
        category = SettingsCategory.Behavior,
        icon = "🐾",
        titleEn = "Chibi Behavior",
        titleBm = "Kelakuan Chibi",
        subtitleEn = "Walking, sitting, headpats, idle acts & bubbles",
        subtitleBm = "Berjalan, duduk, usap kepala, aksi & bualan",
        accent = Color(0xFFEC4899),
    ),
    CategoryMeta(
        category = SettingsCategory.Performance,
        icon = "⚙️",
        titleEn = "Performance & Render",
        titleBm = "Prestasi & Render",
        subtitleEn = "FPS, quality, size, opacity, cel look & audio",
        subtitleBm = "FPS, kualiti, saiz, kelegapan, cel & audio",
        accent = Color(0xFF10B981),
    ),
    CategoryMeta(
        category = SettingsCategory.Customization,
        icon = "🎨",
        titleEn = "Customization & Theme",
        titleBm = "Penyesuaian & Tema",
        subtitleEn = "Monet colors, profile gyro, seasons & app icons",
        subtitleBm = "Warna Monet, giroskop profil, musim & ikon",
        accent = Color(0xFF8B5CF6),
    ),
    CategoryMeta(
        category = SettingsCategory.Accessibility,
        icon = "🛡️",
        titleEn = "Accessibility & Permissions",
        titleBm = "Kebolehcapaian & Kebenaran",
        subtitleEn = "IME service, restricted helper, live alerts & battery",
        subtitleBm = "Perkhidmatan IME, tetapan terhad, notis & bateri",
        accent = Color(0xFF06B6D4),
    ),
    CategoryMeta(
        category = SettingsCategory.Diagnostics,
        icon = "🩺",
        titleEn = "App & Diagnostics",
        titleBm = "Aplikasi & Diagnostik",
        subtitleEn = "Language, tutorial, bug report logs & OTA update",
        subtitleBm = "Bahasa, panduan, log ralat & kemas kini OTA",
        accent = Color(0xFF64748B),
    ),
)

@Composable
fun SettingsScreen(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    strings: AppStrings,
    statusBanner: String?,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onPickIntroIcon: () -> Unit,
    onPinCustomIcon: () -> Unit,
    onResetIntroIcon: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenSoftwareUpdate: () -> Unit,
    onReplayTutorial: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val dark = isCouiDark(config)
    val canvasBg = if (dark) Color(0xFF060609) else COUITheme.colorScheme.background
    val cardBg = if (dark) Color(0xFF141418) else couiCardSurface(config)

    var activeCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var hubQuery by remember { mutableStateOf("") }
    var subQuery by remember { mutableStateOf("") }
    var showBugReportDialog by remember { mutableStateOf(false) }

    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var ignoringBattery by remember {
        val pm = context.getSystemService(PowerManager::class.java)
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false)
    }
    var a11yEnabled by remember { mutableStateOf(ImeStateBridge.isEnabled(context)) }
    var liveActivityEnabled by remember { mutableStateOf(LiveActivityListenerService.isEnabled(context)) }
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPerm = Settings.canDrawOverlays(context)
                val pm = context.getSystemService(PowerManager::class.java)
                ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                a11yEnabled = ImeStateBridge.isEnabled(context)
                liveActivityEnabled = LiveActivityListenerService.isEnabled(context)
                hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = activeCategory != null) {
        activeCategory = null
        subQuery = ""
    }

    if (showBugReportDialog) {
        BugReportLogDialog(
            isBm = strings.isBm,
            onDismiss = { showBugReportDialog = false },
        )
    }

    val avatarBitmap = remember(config.profileAvatarPath, config.profileAvatarVersion) {
        val f = config.profileAvatarPath.takeIf { it.isNotEmpty() }?.let(::File)
        if (f != null && f.isFile) {
            try {
                BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBg),
    ) {
        AnimatedContent(
            targetState = activeCategory,
            transitionSpec = {
                if (targetState != null) {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 5 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 6 })
                } else {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { -it / 5 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { it / 6 })
                }
            },
            label = "settings_nav",
        ) { cat ->
            if (cat == null) {
                SettingsHubView(
                    innerPadding = innerPadding,
                    scrollModifier = scrollModifier,
                    config = config,
                    strings = strings,
                    dark = dark,
                    cardBg = cardBg,
                    statusBanner = statusBanner,
                    query = hubQuery,
                    onQueryChange = { hubQuery = it },
                    avatarBitmap = avatarBitmap,
                    hasOverlayPerm = hasOverlayPerm,
                    ignoringBattery = ignoringBattery,
                    a11yEnabled = a11yEnabled,
                    liveActivityEnabled = liveActivityEnabled,
                    onOpenCategory = { chosen ->
                        subQuery = ""
                        activeCategory = chosen
                    },
                    onOpenAbout = onOpenAbout,
                    onUpdateConfig = onUpdateConfig,
                    onToggleOverlay = onToggleOverlay,
                    onOpenOverlayPermission = onOpenOverlayPermission,
                    onOpenBatteryOptimization = onOpenBatteryOptimization,
                    onOpenSoftwareUpdate = onOpenSoftwareUpdate,
                    onReplayTutorial = onReplayTutorial,
                    onPickIntroIcon = onPickIntroIcon,
                    onPinCustomIcon = onPinCustomIcon,
                    onResetIntroIcon = onResetIntroIcon,
                    onOpenBugReport = { showBugReportDialog = true },
                )
            } else {
                SettingsSubPageView(
                    category = cat,
                    innerPadding = innerPadding,
                    scrollModifier = scrollModifier,
                    config = config,
                    strings = strings,
                    dark = dark,
                    cardBg = cardBg,
                    query = subQuery,
                    onQueryChange = { subQuery = it },
                    onBack = {
                        activeCategory = null
                        subQuery = ""
                    },
                    hasOverlayPerm = hasOverlayPerm,
                    ignoringBattery = ignoringBattery,
                    a11yEnabled = a11yEnabled,
                    liveActivityEnabled = liveActivityEnabled,
                    hasNotifPerm = hasNotifPerm,
                    onUpdateConfig = onUpdateConfig,
                    onToggleOverlay = onToggleOverlay,
                    onOpenOverlayPermission = onOpenOverlayPermission,
                    onOpenBatteryOptimization = onOpenBatteryOptimization,
                    onOpenSoftwareUpdate = onOpenSoftwareUpdate,
                    onReplayTutorial = onReplayTutorial,
                    onPickIntroIcon = onPickIntroIcon,
                    onPinCustomIcon = onPinCustomIcon,
                    onResetIntroIcon = onResetIntroIcon,
                    onOpenBugReport = { showBugReportDialog = true },
                )
            }
        }
    }
}

@Composable
private fun SettingsHubView(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    strings: AppStrings,
    dark: Boolean,
    cardBg: Color,
    statusBanner: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    hasOverlayPerm: Boolean,
    ignoringBattery: Boolean,
    a11yEnabled: Boolean,
    liveActivityEnabled: Boolean,
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenAbout: () -> Unit,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenSoftwareUpdate: () -> Unit,
    onReplayTutorial: () -> Unit,
    onPickIntroIcon: () -> Unit,
    onPinCustomIcon: () -> Unit,
    onResetIntroIcon: () -> Unit,
    onOpenBugReport: () -> Unit,
) {
    val q = query.trim().lowercase()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!statusBanner.isNullOrBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.secondaryContainer),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(statusBanner, fontSize = 13.sp, color = COUITheme.colorScheme.labelPrimary)
                }
            }
        }

        // Top Bar: Search settings pill on left + circular Profile Avatar on right
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchPillBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = if (strings.isBm) "Cari tetapan..." else "Search settings",
                    dark = dark,
                    cardBg = cardBg,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(COUITheme.colorScheme.primary.copy(alpha = 0.22f))
                        .border(1.2.dp, Color(0x33FFFFFF), CircleShape)
                        .clickable { onOpenAbout() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap,
                            contentDescription = "Profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = config.userName.take(1).uppercase(),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                }
            }
        }

        if (q.isNotEmpty()) {
            item {
                SearchResultsList(
                    query = q,
                    config = config,
                    strings = strings,
                    dark = dark,
                    cardBg = cardBg,
                    hasOverlayPerm = hasOverlayPerm,
                    ignoringBattery = ignoringBattery,
                    a11yEnabled = a11yEnabled,
                    liveActivityEnabled = liveActivityEnabled,
                    onUpdateConfig = onUpdateConfig,
                    onToggleOverlay = onToggleOverlay,
                    onOpenOverlayPermission = onOpenOverlayPermission,
                    onOpenBatteryOptimization = onOpenBatteryOptimization,
                    onOpenSoftwareUpdate = onOpenSoftwareUpdate,
                    onReplayTutorial = onReplayTutorial,
                    onPickIntroIcon = onPickIntroIcon,
                    onPinCustomIcon = onPinCustomIcon,
                    onResetIntroIcon = onResetIntroIcon,
                    onOpenBugReport = onOpenBugReport,
                )
            }
        } else {
            items(SETTINGS_CATEGORIES.size) { idx ->
                val meta = SETTINGS_CATEGORIES[idx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(cardBg)
                        .border(0.8.dp, if (dark) Color(0x1CFFFFFF) else Color(0x12000000), RoundedCornerShape(22.dp))
                        .clickable { onOpenCategory(meta.category) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(meta.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = meta.icon, fontSize = 18.sp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBm) meta.titleBm else meta.titleEn,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (strings.isBm) meta.subtitleBm else meta.subtitleEn,
                            fontSize = 11.5.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "›",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSubPageView(
    category: SettingsCategory,
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    strings: AppStrings,
    dark: Boolean,
    cardBg: Color,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    hasOverlayPerm: Boolean,
    ignoringBattery: Boolean,
    a11yEnabled: Boolean,
    liveActivityEnabled: Boolean,
    hasNotifPerm: Boolean,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenSoftwareUpdate: () -> Unit,
    onReplayTutorial: () -> Unit,
    onPickIntroIcon: () -> Unit,
    onPinCustomIcon: () -> Unit,
    onResetIntroIcon: () -> Unit,
    onOpenBugReport: () -> Unit,
) {
    val context = LocalContext.current
    val meta = remember(category) { SETTINGS_CATEGORIES.first { it.category == category } }
    val q = query.trim().lowercase()
    fun matches(vararg words: String): Boolean = q.isEmpty() || words.any { it.contains(q, ignoreCase = true) }

    val gridLabels = remember { HomeGridPresets.map { it.label } }
    val gridIndex = HomeGridPresets.indexOfFirst {
        if (!config.gridEnabled) !it.enabled else it.enabled && it.cols == config.gridCols && it.rows == config.gridRows
    }.let { if (it >= 0) it else 1 }

    val fpsOptions = listOf("15 FPS (Coolest)", "24 FPS (Smooth)", "30 FPS (Balanced)", "60 FPS (Max)")
    val fpsIndex = when {
        config.idleFps <= 15 -> 0
        config.idleFps <= 24 -> 1
        config.idleFps <= 30 -> 2
        else -> 3
    }
    val soundOptions = listOf("Mute", "SFX Only", "SFX + Voices")
    val styleNames = MonetPaletteStyles.map { it.first }
    val swatchColors = listOf(Color(0xFF128AFA)) + SeedColors.drop(1).mapNotNull { it.second }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Sub-page Top Header: circular < Back button + large bold Title + Search pill
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(cardBg)
                        .border(0.8.dp, if (dark) Color(0x22FFFFFF) else Color(0x14000000), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "<",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                }
                Text(
                    text = if (strings.isBm) meta.titleBm else meta.titleEn,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                SearchPillBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = if (strings.isBm) "Cari tetapan..." else "Search settings",
                    dark = dark,
                    cardBg = cardBg,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        when (category) {
            SettingsCategory.Overlay -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Floating", "Overlay", "Pet", "Terapung")) {
                            SwitchPreference(
                                checked = config.overlayEnabled,
                                onCheckedChange = onToggleOverlay,
                                title = if (strings.isBm) "Haiwan Chibi Terapung" else "Floating Chibi Pet",
                                summary = if (strings.isBm) "Kekalkan chibi terapung walaupun aplikasi ditutup" else "Keep chibis floating even when app is closed",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Grid", "Layout", "Susun")) {
                            OverlayDropdownPreference(
                                items = gridLabels,
                                selectedIndex = gridIndex,
                                title = if (strings.isBm) "Grid Skrin Utama" else "Home Screen Layout Grid",
                                summary = if (strings.isBm) "Padankan ikon pelancar supaya chibi memanjat" else "Match your launcher icons so chibis climb rows",
                                onSelectedIndexChange = { idx ->
                                    val preset = HomeGridPresets[idx]
                                    onUpdateConfig {
                                        it.copy(gridEnabled = preset.enabled, gridCols = preset.cols, gridRows = preset.rows)
                                    }
                                },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Margin", "Bottom", "Safe", "Zon")) {
                            SliderPreference(
                                value = config.bottomSafeMarginDp.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(bottomSafeMarginDp = v.roundToInt()) } },
                                title = if (strings.isBm) "Zon Selamat Bawah" else "Bottom Safe Margin",
                                summary = if (config.bottomSafeMarginDp == 0) {
                                    "Off (0 dp) • Raise to keep chibis above keyboard"
                                } else {
                                    "Clamped ${config.bottomSafeMarginDp} dp above bottom edge"
                                },
                                valueText = "${config.bottomSafeMarginDp} dp",
                                valueRange = 0f..360f,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Keyboard", "Float", "Papan Kekunci")) {
                            SwitchPreference(
                                checked = config.keyboardLift,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(keyboardLift = v) } },
                                title = if (strings.isBm) "Terapung Atas Papan Kekunci" else "Float Above Keyboard",
                                summary = if (strings.isBm) "Angkat chibi secara automatik bila papan kekunci dibuka" else "Automatically lift chibis above the on-screen keyboard",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Touch", "Area", "Hitbox", "Sentuhan")) {
                            SliderPreference(
                                value = config.touchAreaPct.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(touchAreaPct = v.roundToInt()) } },
                                title = if (strings.isBm) "Kawasan Sentuhan Chibi" else "Chibi Touch Area",
                                summary = if (strings.isBm) "Laraskan kawasan sentuh tanpa memotong paparan" else "Adjust hitbox without cropping character view",
                                valueText = "${config.touchAreaPct}%",
                                valueRange = 45f..130f,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Lock", "Touch", "Kunci")) {
                            SwitchPreference(
                                checked = config.touchLocked,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(touchLocked = v) } },
                                title = if (strings.isBm) "Kunci Tembus Sentuhan" else "Lock Touch-Through",
                                summary = if (strings.isBm) "Lalukan semua sentuhan terus ke aplikasi di bawah" else "Pass all taps straight through chibis",
                            )
                        }
                    }
                }
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Overlay", "Permission", "Kebenaran")) {
                            ArrowPreference(
                                title = if (strings.isBm) "Kebenaran Overlay" else "Overlay Permission",
                                summary = if (hasOverlayPerm) (if (strings.isBm) "Dibenarkan" else "Granted") else "Tap to grant in Settings",
                                onClick = onOpenOverlayPermission,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Battery", "Running", "Background", "Kekal")) {
                            ArrowPreference(
                                title = strings.keepRunningTitle,
                                summary = if (ignoringBattery) strings.keepRunningAllowed else strings.keepRunningTap,
                                onClick = onOpenBatteryOptimization,
                            )
                        }
                    }
                }
            }

            SettingsCategory.Reactions -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        SwitchPreference(
                            checked = config.reactionsMaster,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(reactionsMaster = v) } },
                            title = if (strings.isBm) "Aktifkan Reaksi Sistem" else "Enable System Reactions",
                            summary = if (strings.isBm) "Chibi bertindak balas pada peristiwa telefon" else "Chibis react live to phone events",
                        )
                        Coui17Hairline(config = config)
                        ArrowPreference(
                            title = if (strings.isBm) "Akses Aktiviti Langsung" else "Live Activities Access",
                            summary = if (liveActivityEnabled) {
                                if (strings.isBm) "Aktif • Stopwatch, Pemasa & Rakaman" else "Active • Stopwatch, Timer, Alarm & Recording"
                            } else {
                                if (strings.isBm) "Ketik untuk benarkan akses notifikasi" else "Tap to enable Notification Listener"
                            },
                            onClick = {
                                try {
                                    context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                                } catch (_: Exception) {
                                }
                            },
                        )
                    }
                }
                if (config.reactionsMaster) {
                    item {
                        SubPageCard(dark = dark, cardBg = cardBg) {
                            if (matches("Music", "Muzik", "Media")) {
                                SwitchPreference(
                                    checked = config.reactMusic,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactMusic = v) } },
                                    title = if (strings.isBm) "Muzik / Media" else "Music / Media Playback",
                                    summary = "Dance with ♪ when music plays",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Silent", "Vibrate", "Senyap")) {
                                SwitchPreference(
                                    checked = config.reactSilent,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactSilent = v) } },
                                    title = if (strings.isBm) "Mod Senyap / Getar" else "Silent / Vibrate Mode",
                                    summary = "Go quiet & pause chatter in Silent Mode",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Airplane", "Pesawat")) {
                                SwitchPreference(
                                    checked = config.reactAirplane,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactAirplane = v) } },
                                    title = if (strings.isBm) "Mod Pesawat" else "Airplane Mode",
                                    summary = "Playful takeoff & landing reactions",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Charging", "Battery", "Bateri", "Cas")) {
                                SwitchPreference(
                                    checked = config.reactBattery,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactBattery = v) } },
                                    title = if (strings.isBm) "Pengecasan & Bateri" else "Charging & Battery",
                                    summary = "React to plug in/out, <=15% low, and 100% full",
                                )
                                Coui17Hairline(config = config)
                                if (config.reactBattery) {
                                    SwitchPreference(
                                        checked = config.customBatteryAlertEnabled,
                                        onCheckedChange = { v -> onUpdateConfig { it.copy(customBatteryAlertEnabled = v) } },
                                        title = if (strings.isBm) "Amaran Bateri (%)" else "Custom Battery Alert %",
                                        summary = "Remind to unplug at ${config.customBatteryAlertPct}%",
                                    )
                                    if (config.customBatteryAlertEnabled) {
                                        SliderPreference(
                                            value = config.customBatteryAlertPct.toFloat(),
                                            onValueChange = { v -> onUpdateConfig { it.copy(customBatteryAlertPct = v.roundToInt()) } },
                                            title = if (strings.isBm) "Sasaran Bateri %" else "Target Battery %",
                                            summary = "Range 50% to 95%",
                                            valueText = "${config.customBatteryAlertPct}%",
                                            valueRange = 50f..95f,
                                        )
                                    }
                                    Coui17Hairline(config = config)
                                }
                            }
                            if (matches("Gyro", "Shake", "Giroskop")) {
                                SwitchPreference(
                                    checked = config.gyroShakeEnabled,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(gyroShakeEnabled = v) } },
                                    title = if (strings.isBm) "Giroskop Watak" else "Character Gyro & Shake",
                                    summary = "Shake phone to make chibis bounce with 💫/😵",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Recording", "Rakaman", "Screen", "Audio")) {
                                SwitchPreference(
                                    checked = config.reactRecording,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactRecording = v) } },
                                    title = if (strings.isBm) "Rakaman Audio & Skrin" else "Audio & Screen Recording",
                                    summary = "React when mic or screen recording starts",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Live", "Activities", "Stopwatch", "Timer", "Alarm")) {
                                SwitchPreference(
                                    checked = config.reactLiveActivities,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactLiveActivities = v) } },
                                    title = if (strings.isBm) "Aktiviti Langsung (Stopwatch/Penggera)" else "Live Activities (Stopwatch/Alarm)",
                                    summary = "Cheer on running stopwatches & ringing alarms",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Earphones", "Bluetooth", "Audio", "Headphones")) {
                                SwitchPreference(
                                    checked = config.reactAudioDevice,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactAudioDevice = v) } },
                                    title = "Earphones & Bluetooth Audio",
                                    summary = "React when headphones or BT audio connect",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Wi-Fi", "Network", "Internet")) {
                                SwitchPreference(
                                    checked = config.reactNetwork,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactNetwork = v) } },
                                    title = "Wi-Fi / Network Status",
                                    summary = "React when network drops or reconnects",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Flashlight", "Torch", "Lampu")) {
                                SwitchPreference(
                                    checked = config.reactTorch,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactTorch = v) } },
                                    title = "Flashlight / Torch",
                                    summary = "React when camera flashlight turns on",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Dark", "Light", "Theme")) {
                                SwitchPreference(
                                    checked = config.reactTheme,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactTheme = v) } },
                                    title = "Dark / Light Mode",
                                    summary = "React when system theme switches",
                                )
                                Coui17Hairline(config = config)
                            }
                            if (matches("Social", "Media", "Sosial", "TikTok")) {
                                SwitchPreference(
                                    checked = config.reactSocialMedia,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(reactSocialMedia = v) } },
                                    title = if (strings.isBm) "Peringatan Media Sosial" else "Social Media Reminders",
                                    summary = "Friendly break reminders in TikTok, IG, YT, X",
                                )
                            }
                        }
                    }
                }
            }

            SettingsCategory.Behavior -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Walk", "Hop", "Jalan")) {
                            SwitchPreference(
                                checked = config.walk,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(walk = v) } },
                                title = "Walk & Hop",
                                summary = "Explore shelves and hop across ledges",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Sit", "Edge", "Duduk")) {
                            SwitchPreference(
                                checked = config.sit,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(sit = v) } },
                                title = "Sit on Edges",
                                summary = "Dangle legs on widget & icon rows",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Pat", "Head", "Usap")) {
                            SwitchPreference(
                                checked = config.pat,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(pat = v) } },
                                title = "Head Patting",
                                summary = "Stroke head for hearts and tilt",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Idle", "Acts", "Aksi")) {
                            SwitchPreference(
                                checked = config.acts,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(acts = v) } },
                                title = "Idle Café Animations",
                                summary = "Play cute character animations automatically",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Speech", "Bubbles", "Bualan")) {
                            SwitchPreference(
                                checked = config.speech,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(speech = v) } },
                                title = "Speech Bubbles",
                                summary = "Show dialogue bubbles above chibis",
                            )
                        }
                    }
                }
            }

            SettingsCategory.Performance -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Graphics", "Backend", "Vulkan", "OpenGL", "Grafik", "Enjin")) {
                            OverlayDropdownPreference(
                                items = GraphicsBackendLabels,
                                selectedIndex = config.graphicsBackend.coerceIn(0, 2),
                                title = if (strings.isBm) "Enjin Grafik" else "Graphics Backend",
                                summary = if (strings.isBm) {
                                    "Vulkan untuk kelancaran maksimum (automatik kembali ke OpenGL ES jika perlu)"
                                } else {
                                    "Vulkan preferred on Android 10+ with automatic OpenGL ES fallback"
                                },
                                onSelectedIndexChange = { idx ->
                                    onUpdateConfig { it.copy(graphicsBackend = idx) }
                                },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Low", "Power", "Battery", "Jimat")) {
                            SwitchPreference(
                                checked = config.lowPowerMode,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(lowPowerMode = v) } },
                                title = if (strings.isBm) "Mod Jimat Bateri" else "Low Power Mode",
                                summary = "Cap 12–24 FPS, 0.7x dynamic res & disable stage particles",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Quality", "Render", "Kualiti")) {
                            OverlayDropdownPreference(
                                items = RenderQualityLabels,
                                selectedIndex = config.renderQuality,
                                title = "Render Quality",
                                summary = "Use Eco or Balanced to stay cool & smooth",
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(renderQuality = idx) } },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("FPS", "Frame", "Rate")) {
                            OverlayDropdownPreference(
                                items = fpsOptions,
                                selectedIndex = fpsIndex,
                                title = "Idle Frame Rate",
                                summary = "Sleeps between frames to save battery & heat",
                                onSelectedIndexChange = { idx ->
                                    val fps = when (idx) {
                                        0 -> 15
                                        1 -> 24
                                        2 -> 30
                                        else -> 60
                                    }
                                    onUpdateConfig { it.copy(idleFps = fps) }
                                },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Size", "Saiz")) {
                            SliderPreference(
                                value = config.sizeDp.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(sizeDp = v.roundToInt()) } },
                                title = "Chibi Size",
                                summary = "Consistent visual height for all models",
                                valueText = "${config.sizeDp} dp",
                                valueRange = 80f..170f,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Opacity", "Kelegapan")) {
                            SliderPreference(
                                value = config.characterOpacityPct.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(characterOpacityPct = v.roundToInt()) } },
                                title = if (strings.isBm) "Kelegapan Watak" else "Character Opacity",
                                summary = "Fade overlay chibis live without restarting",
                                valueText = "${config.characterOpacityPct}%",
                                valueRange = 20f..100f,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Sit", "Offset")) {
                            SliderPreference(
                                value = config.sitDepthPct.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(sitDepthPct = v.roundToInt()) } },
                                title = "Sit Edge Offset",
                                summary = "Dip depth when sitting on a row",
                                valueText = "${config.sitDepthPct}%",
                                valueRange = 0f..60f,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Cel", "Unlit", "Look")) {
                            SwitchPreference(
                                checked = config.unlitCel,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(unlitCel = v) } },
                                title = "Game Cel Look (Unlit)",
                                summary = "Flat anime colors without harsh shadows",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Audio", "Sound", "Voice")) {
                            OverlayDropdownPreference(
                                items = soundOptions,
                                selectedIndex = config.soundMode,
                                title = "Chibi Audio",
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(soundMode = idx) } },
                            )
                        }
                    }
                }
            }

            SettingsCategory.Customization -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Monet", "Dynamic", "Theme")) {
                            SwitchPreference(
                                checked = config.monetEnabled,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(monetEnabled = v) } },
                                title = "Monet Dynamic Theme",
                                summary = "Extract palette from wallpaper or seed color",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Appearance", "Dark", "Light")) {
                            OverlayDropdownPreference(
                                items = AppearanceModeLabels,
                                selectedIndex = config.appearanceMode,
                                title = "Appearance Mode",
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(appearanceMode = idx) } },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (config.monetEnabled && matches("Palette", "Style")) {
                            OverlayDropdownPreference(
                                items = styleNames,
                                selectedIndex = config.monetStyleIndex,
                                title = "Monet Palette Style",
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(monetStyleIndex = idx) } },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (config.monetEnabled && matches("2025", "Spec")) {
                            SwitchPreference(
                                checked = config.monetSpec2025,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(monetSpec2025 = v) } },
                                title = "Monet 2025 Color Spec",
                                summary = "Use modern tonal color curves",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Gyro", "Tilt", "Profile", "Banner")) {
                            SwitchPreference(
                                checked = config.profileGyroTiltEnabled,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(profileGyroTiltEnabled = v) } },
                                title = if (strings.isBm) "Giroskop Profil & Sepanduk" else "Profile & Banner 3D Gyro Tilt",
                                summary = "Smoothly tilt the About hero card in 3D (±10°)",
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Season", "Atmosphere", "Particles")) {
                            OverlayDropdownPreference(
                                items = SeasonModeLabels,
                                selectedIndex = config.seasonMode.coerceIn(0, SeasonModeLabels.lastIndex),
                                title = "Season & Atmosphere",
                                summary = "Canvas particle effect on the Stage screen",
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(seasonMode = idx) } },
                            )
                        }
                    }
                }
                if (config.monetEnabled && matches("Seed", "Swatch", "Color", "Accent")) {
                    item {
                        SubPageCard(dark = dark, cardBg = cardBg) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Monet Accent Seed",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            color = COUITheme.colorScheme.labelPrimary,
                                        )
                                        Text(
                                            text = SeedColors.getOrNull(config.seedColorIndex)?.first ?: "Wallpaper Dynamic",
                                            fontSize = 12.sp,
                                            color = COUITheme.colorScheme.labelSecondary,
                                        )
                                    }
                                    TextButton(
                                        text = "Wallpaper",
                                        onClick = { onUpdateConfig { it.copy(seedColorIndex = 0) } },
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(swatchColors.size) { idx ->
                                        val swatch = swatchColors[idx]
                                        val selected = config.seedColorIndex == idx
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .then(
                                                    if (selected) {
                                                        Modifier.border(2.5.dp, Color.White, CircleShape)
                                                    } else {
                                                        Modifier.border(1.dp, Color(0x33FFFFFF), CircleShape)
                                                    },
                                                )
                                                .clickable { onUpdateConfig { it.copy(seedColorIndex = idx) } },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("App", "Icon", "Launcher")) {
                            OverlayDropdownPreference(
                                items = AppIconOptions.map { it.label },
                                selectedIndex = config.appIconIndex.coerceIn(0, AppIconOptions.lastIndex),
                                title = "App Icon",
                                summary = "Switch launcher icon style",
                                onSelectedIndexChange = { idx ->
                                    onUpdateConfig { it.copy(appIconIndex = idx) }
                                    ChibiPrefs.applyAppIcon(context, idx)
                                },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Pin", "Shortcut", "Photo")) {
                            ArrowPreference(
                                title = "Pin Custom Photo Icon",
                                summary = "Add a home screen shortcut using your cropped photo",
                                onClick = onPinCustomIcon,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Intro", "Icon", "Splash")) {
                            ArrowPreference(
                                title = "Custom Intro Icon",
                                summary = if (config.introIconPath.isNotEmpty()) "Custom photo active • Tap to change" else "Pick & crop photo for launch intro",
                                onClick = onPickIntroIcon,
                            )
                            if (config.introIconPath.isNotEmpty()) {
                                Coui17Hairline(config = config)
                                ArrowPreference(
                                    title = "Reset Intro Icon",
                                    summary = "Restore default launch icon",
                                    onClick = onResetIntroIcon,
                                )
                            }
                        }
                    }
                }
            }

            SettingsCategory.Accessibility -> {
                item {
                    var showRestrictedHelp by remember { mutableStateOf(false) }
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        ArrowPreference(
                            title = if (strings.isBm) "Perkhidmatan Kebolehcapaian (IME & Sosial)" else "Accessibility Service (IME & Social Media)",
                            summary = if (a11yEnabled) {
                                if (strings.isBm) "Aktif • Lompatan papan kekunci & peringatan sosial" else "Active • Keyboard jump & social media reminders"
                            } else {
                                if (strings.isBm) "Ketik untuk buka Tetapan Kebolehcapaian" else "Tap to open Accessibility Settings"
                            },
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                } catch (_: Exception) {
                                }
                            },
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showRestrictedHelp = !showRestrictedHelp }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = if (strings.isBm) {
                                    "Tersekat pada Tetapan Terhad? ${if (showRestrictedHelp) "▲" else "▼"}"
                                } else {
                                    "Stuck on Restricted Setting? ${if (showRestrictedHelp) "▲" else "▼"}"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = COUITheme.colorScheme.primary,
                            )
                            if (showRestrictedHelp) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (strings.isBm) {
                                        "Info Aplikasi → Menu 3 titik (⋮) → Benarkan tetapan terhad → Kebolehcapaian → Aplikasi dimuat turun → BA Companion"
                                    } else {
                                        "App Info → 3-dot menu (⋮) → Allow restricted settings → Accessibility → Downloaded apps → BA Companion"
                                    },
                                    fontSize = 11.5.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    text = if (strings.isBm) "Buka Info Aplikasi" else "Open App Info",
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}"),
                                                ),
                                            )
                                        } catch (_: Exception) {
                                        }
                                    },
                                )
                            }
                        }
                        Coui17Hairline(config = config)
                        ArrowPreference(
                            title = if (strings.isBm) "Akses Aktiviti Langsung (Notifikasi)" else "Live Activities / Notification Access",
                            summary = if (liveActivityEnabled) "Active • Stopwatch, Timer & Recording alerts" else "Tap to allow Notification Listener access",
                            onClick = {
                                try {
                                    context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                                } catch (_: Exception) {
                                }
                            },
                        )
                        Coui17Hairline(config = config)
                        ArrowPreference(
                            title = strings.keepRunningTitle,
                            summary = if (ignoringBattery) strings.keepRunningAllowed else strings.keepRunningTap,
                            onClick = onOpenBatteryOptimization,
                        )
                        Coui17Hairline(config = config)
                        ArrowPreference(
                            title = "Overlay Permission",
                            summary = if (hasOverlayPerm) "Granted" else "Tap to grant in Settings",
                            onClick = onOpenOverlayPermission,
                        )
                    }
                }
            }

            SettingsCategory.Diagnostics -> {
                item {
                    SubPageCard(dark = dark, cardBg = cardBg) {
                        if (matches("Language", "Bahasa", "English", "Melayu")) {
                            OverlayDropdownPreference(
                                items = listOf("System Default", "English", "Bahasa Melayu"),
                                selectedIndex = config.languageMode.coerceIn(0, 2),
                                title = strings.languageTitle,
                                summary = strings.languageSummary,
                                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(languageMode = idx) } },
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Tutorial", "Guide", "Panduan")) {
                            ArrowPreference(
                                title = strings.replayTutorial,
                                summary = strings.replayTutorialSummary,
                                onClick = onReplayTutorial,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Bug", "Log", "Report", "Ralat", "Export")) {
                            ArrowPreference(
                                title = if (strings.isBm) "Laporan & Log Ralat" else "Bug Report & Logs",
                                summary = "Inspect live logs & export .TXT / .JSON report",
                                onClick = onOpenBugReport,
                            )
                            Coui17Hairline(config = config)
                        }
                        if (matches("Update", "OTA", "Version")) {
                            ArrowPreference(
                                title = "Software Update",
                                summary = "Current v${RepoHelper.APP_VERSION_NAME} • Check GitHub Releases",
                                onClick = onOpenSoftwareUpdate,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPillBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    dark: Boolean,
    cardBg: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(cardBg)
            .border(0.8.dp, if (dark) Color(0x1CFFFFFF) else Color(0x12000000), RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = "🔍", fontSize = 14.sp)
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = COUITheme.colorScheme.labelPrimary,
                ),
                cursorBrush = SolidColor(COUITheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                text = "✕",
                fontSize = 14.sp,
                color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.clickable { onQueryChange("") },
            )
        }
    }
}

@Composable
private fun SubPageCard(
    dark: Boolean,
    cardBg: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cardBg)
            .border(0.8.dp, if (dark) Color(0x1CFFFFFF) else Color(0x12000000), RoundedCornerShape(22.dp)),
        content = content,
    )
}

@Composable
private fun SearchResultsList(
    query: String,
    config: ChibiConfig,
    strings: AppStrings,
    dark: Boolean,
    cardBg: Color,
    hasOverlayPerm: Boolean,
    ignoringBattery: Boolean,
    a11yEnabled: Boolean,
    liveActivityEnabled: Boolean,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenSoftwareUpdate: () -> Unit,
    onReplayTutorial: () -> Unit,
    onPickIntroIcon: () -> Unit,
    onPinCustomIcon: () -> Unit,
    onResetIntroIcon: () -> Unit,
    onOpenBugReport: () -> Unit,
) {
    val context = LocalContext.current
    fun hit(vararg keys: String): Boolean = keys.any { it.contains(query, ignoreCase = true) }

    SubPageCard(dark = dark, cardBg = cardBg) {
        if (hit("floating", "overlay", "pet", "terapung")) {
            SwitchPreference(
                checked = config.overlayEnabled,
                onCheckedChange = onToggleOverlay,
                title = "Floating Chibi Pet",
                summary = "Keep chibis floating even when app is closed",
            )
            Coui17Hairline(config = config)
        }
        if (hit("keyboard", "float", "papan kekunci")) {
            SwitchPreference(
                checked = config.keyboardLift,
                onCheckedChange = { v -> onUpdateConfig { it.copy(keyboardLift = v) } },
                title = "Float Above Keyboard",
                summary = "Lift chibis above the on-screen keyboard",
            )
            Coui17Hairline(config = config)
        }
        if (hit("bottom", "margin", "safe", "zon")) {
            SliderPreference(
                value = config.bottomSafeMarginDp.toFloat(),
                onValueChange = { v -> onUpdateConfig { it.copy(bottomSafeMarginDp = v.roundToInt()) } },
                title = "Bottom Safe Margin",
                summary = "${config.bottomSafeMarginDp} dp above bottom edge",
                valueText = "${config.bottomSafeMarginDp} dp",
                valueRange = 0f..360f,
            )
            Coui17Hairline(config = config)
        }
        if (hit("gyro", "shake", "giroskop")) {
            SwitchPreference(
                checked = config.gyroShakeEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(gyroShakeEnabled = v) } },
                title = "Character Gyro & Shake",
                summary = "Shake phone to make chibis bounce",
            )
            SwitchPreference(
                checked = config.profileGyroTiltEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(profileGyroTiltEnabled = v) } },
                title = "Profile & Banner 3D Gyro Tilt",
                summary = "Tilt About hero card in 3D (±10°)",
            )
            Coui17Hairline(config = config)
        }
        if (hit("battery", "charging", "bateri", "alert", "cas")) {
            SwitchPreference(
                checked = config.reactBattery,
                onCheckedChange = { v -> onUpdateConfig { it.copy(reactBattery = v) } },
                title = "Charging & Battery",
                summary = "React to plug in/out, low & 100% full",
            )
            SwitchPreference(
                checked = config.customBatteryAlertEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(customBatteryAlertEnabled = v) } },
                title = "Custom Battery Alert % (${config.customBatteryAlertPct}%)",
                summary = "Remind to unplug at target %",
            )
            Coui17Hairline(config = config)
        }
        if (hit("accessibility", "kebolehcapaian", "ime", "restricted")) {
            ArrowPreference(
                title = "Accessibility Service (IME & Social Media)",
                summary = if (a11yEnabled) "Active" else "Tap to enable in Settings",
                onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } catch (_: Exception) {
                    }
                },
            )
            Coui17Hairline(config = config)
        }
        if (hit("live", "activities", "stopwatch", "alarm", "recording", "rakaman")) {
            ArrowPreference(
                title = "Live Activities Access",
                summary = if (liveActivityEnabled) "Active" else "Tap to enable Notification Listener",
                onClick = {
                    try {
                        context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                    } catch (_: Exception) {
                    }
                },
            )
            Coui17Hairline(config = config)
        }
        if (hit("monet", "theme", "color", "icon", "intro", "shortcut")) {
            SwitchPreference(
                checked = config.monetEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(monetEnabled = v) } },
                title = "Monet Dynamic Theme",
                summary = "Extract palette from wallpaper or seed color",
            )
            ArrowPreference(
                title = "Custom Intro Icon",
                summary = if (config.introIconPath.isNotEmpty()) "Custom photo active" else "Pick custom photo",
                onClick = onPickIntroIcon,
            )
            ArrowPreference(
                title = "Pin Custom Photo Icon",
                summary = "Add home screen shortcut",
                onClick = onPinCustomIcon,
            )
            if (config.introIconPath.isNotEmpty()) {
                ArrowPreference(title = "Reset Intro Icon", summary = "Restore default", onClick = onResetIntroIcon)
            }
            Coui17Hairline(config = config)
        }
        if (hit("bug", "log", "report", "ralat", "export", "txt", "json")) {
            ArrowPreference(
                title = if (strings.isBm) "Laporan & Log Ralat" else "Bug Report & Logs",
                summary = "Export .TXT / .JSON report",
                onClick = onOpenBugReport,
            )
            Coui17Hairline(config = config)
        }
        if (hit("update", "ota", "version", "software")) {
            ArrowPreference(
                title = "Software Update",
                summary = "v${RepoHelper.APP_VERSION_NAME} • Check GitHub Releases",
                onClick = onOpenSoftwareUpdate,
            )
            Coui17Hairline(config = config)
        }
        if (hit("language", "bahasa", "tutorial", "guide")) {
            ArrowPreference(
                title = strings.replayTutorial,
                summary = strings.replayTutorialSummary,
                onClick = onReplayTutorial,
            )
            Coui17Hairline(config = config)
        }
        if (hit("graphics", "vulkan", "opengl", "backend", "grafik", "fps", "render")) {
            OverlayDropdownPreference(
                items = GraphicsBackendLabels,
                selectedIndex = config.graphicsBackend.coerceIn(0, 2),
                title = if (strings.isBm) "Enjin Grafik" else "Graphics Backend",
                summary = "Vulkan / OpenGL ES",
                onSelectedIndexChange = { idx -> onUpdateConfig { it.copy(graphicsBackend = idx) } },
            )
            Coui17Hairline(config = config)
        }
        if (hit("permission", "overlay", "background")) {
            ArrowPreference(
                title = "Overlay Permission",
                summary = if (hasOverlayPerm) "Granted" else "Tap to grant",
                onClick = onOpenOverlayPermission,
            )
            ArrowPreference(
                title = strings.keepRunningTitle,
                summary = if (ignoringBattery) strings.keepRunningAllowed else strings.keepRunningTap,
                onClick = onOpenBatteryOptimization,
            )
        }
    }
}
