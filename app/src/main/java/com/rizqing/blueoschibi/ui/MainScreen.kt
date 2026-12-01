package com.rizqing.blueoschibi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.rizqing.blueoschibi.chibi.ChibiStageView
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiModelEntry
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.overlay.ChibiOverlayService
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.ColorSwatchPicker
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Home
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Phone
import io.github.suqi8.coui.kmp.icon.extended.Photos
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Settings as CouiSettingsIcon
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.io.File
import kotlin.math.roundToInt

enum class AppTab(val label: String) {
    Stage("Stage"),
    Characters("Characters"),
    Settings("Settings"),
    About("About"),
}

@Composable
fun MainScreen(
    config: ChibiConfig,
    onConfigChange: (ChibiConfig) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var models by remember { mutableStateOf(ChibiPrefs.listModels(context)) }
    var voiceCount by remember { mutableIntStateOf(ChibiPrefs.listVoices(context).size) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var activeSummary by remember { mutableStateOf("Loading...") }
    var activeCount by remember { mutableIntStateOf(models.count { it.enabled }) }

    val refreshInventory = {
        models = ChibiPrefs.listModels(context)
        voiceCount = ChibiPrefs.listVoices(context).size
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val res = ChibiPrefs.importFromUri(context, uri)
            statusBanner = res.message
            refreshInventory()
        }
    }

    val bannerPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val updated = ChibiPrefs.saveAboutBanner(context, uri)
            if (updated != null) {
                onConfigChange(updated)
                statusBanner = "Updated About banner photo."
            } else {
                statusBanner = "Could not load selected photo."
            }
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        if (Settings.canDrawOverlays(context)) {
            val updated = ChibiPrefs.update(context) { it.copy(overlayEnabled = true) }
            onConfigChange(updated)
            ChibiOverlayService.start(context)
        }
    }

    val requestToggleOverlay: (Boolean) -> Unit = { enable ->
        if (!enable) {
            val updated = ChibiPrefs.update(context) { it.copy(overlayEnabled = false) }
            onConfigChange(updated)
            ChibiOverlayService.stop(context)
        } else if (!Settings.canDrawOverlays(context)) {
            statusBanner = "Grant 'Display over other apps' permission for non-root screen overlay."
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            context.startActivity(intent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val updated = ChibiPrefs.update(context) { it.copy(overlayEnabled = true) }
            onConfigChange(updated)
            ChibiOverlayService.start(context)
        }
    }

    val openUrl: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    val currentTab = AppTab.entries[selectedTab]
    val scrollBehavior = COUIScrollBehavior()

    Scaffold(
        topBar = {
            val subtitleText = if (config.overlayEnabled) {
                "COUI 17 • Home Screen Overlay Active ($activeCount)"
            } else {
                "COUI 17 • $activeCount Active Chibi(s)"
            }
            if (currentTab == AppTab.Stage) {
                SmallTopAppBar(
                    title = "BlueOS Chibi",
                    subtitle = subtitleText,
                )
            } else {
                TopAppBar(
                    title = currentTab.label,
                    largeTitle = currentTab.label,
                    subtitle = subtitleText,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        bottomBar = {
            FloatingNavigationBar(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                AppTab.entries.forEachIndexed { idx, tab ->
                    val icon = when (tab) {
                        AppTab.Stage -> COUIIcons.Home
                        AppTab.Characters -> COUIIcons.Layers
                        AppTab.Settings -> COUIIcons.CouiSettingsIcon
                        AppTab.About -> COUIIcons.Phone
                    }
                    FloatingNavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = icon,
                        label = tab.label,
                    )
                }
            }
        },
    ) { innerPadding ->
        when (currentTab) {
            AppTab.Stage -> StageTab(
                innerPadding = innerPadding,
                config = config,
                activeSummary = activeSummary,
                onStats = { count, summary ->
                    activeCount = count
                    activeSummary = summary
                },
                onToggleOverlay = requestToggleOverlay,
            )
            AppTab.Characters -> CharactersTab(
                innerPadding = innerPadding,
                scrollModifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                models = models,
                voiceCount = voiceCount,
                statusBanner = statusBanner,
                onImportClick = {
                    importLauncher.launch(arrayOf("*/*"))
                },
                onToggleModel = { id, enabled ->
                    ChibiPrefs.toggleModel(context, id, enabled)
                    onConfigChange(ChibiPrefs.load(context))
                    refreshInventory()
                },
                onDeleteModel = { id ->
                    ChibiPrefs.deleteModel(context, id)
                    onConfigChange(ChibiPrefs.load(context))
                    refreshInventory()
                },
                onClearVoices = {
                    ChibiPrefs.voiceDir(context).listFiles()?.forEach { it.delete() }
                    refreshInventory()
                    statusBanner = "Cleared imported voice clips."
                },
            )
            AppTab.Settings -> SettingsTab(
                innerPadding = innerPadding,
                scrollModifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                config = config,
                statusBanner = statusBanner,
                onUpdateConfig = { updater ->
                    val next = ChibiPrefs.update(context, updater)
                    onConfigChange(next)
                },
                onToggleOverlay = requestToggleOverlay,
                onOpenOverlayPermission = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
            )
            AppTab.About -> AboutTab(
                innerPadding = innerPadding,
                scrollModifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                config = config,
                models = models,
                voiceCount = voiceCount,
                onPickBanner = {
                    bannerPhotoLauncher.launch(arrayOf("image/*"))
                },
                onResetBanner = {
                    onConfigChange(ChibiPrefs.clearAboutBanner(context))
                },
                onOpenUrl = openUrl,
            )
        }
    }
}

@Composable
private fun StageTab(
    innerPadding: PaddingValues,
    config: ChibiConfig,
    activeSummary: String,
    onStats: (Int, String) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val stageView = remember { ChibiStageView(context) }

    LaunchedEffect(stageView) {
        stageView.setOnStatsListener(onStats)
    }

    DisposableEffect(Unit) {
        onDispose { stageView.dispose() }
    }

    var stageWidthDp by remember { mutableIntStateOf(360) }
    var stageHeightDp by remember { mutableIntStateOf(420) }
    var card1Rect by remember { mutableStateOf<ChibiStageView.Plat?>(null) }
    var card2Rect by remember { mutableStateOf<ChibiStageView.Plat?>(null) }

    LaunchedEffect(card1Rect, card2Rect, stageWidthDp, stageHeightDp) {
        val list = buildList {
            card1Rect?.let { add(it) }
            card2Rect?.let { add(it) }
            add(
                ChibiStageView.Plat(
                    l = 12f,
                    r = (stageWidthDp - 12).toFloat().coerceAtLeast(80f),
                    top = (stageHeightDp - 14).toFloat().coerceAtLeast(140f),
                    ground = true,
                ),
            )
        }
        stageView.setStagePlatforms(list)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(6.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            cornerRadius = 24.dp,
            insideMargin = PaddingValues(0.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        with(density) {
                            stageWidthDp = coords.size.width.toDp().value.roundToInt()
                            stageHeightDp = coords.size.height.toDp().value.roundToInt()
                        }
                    },
            ) {
                // Virtual COUI cards inside the stage acting as interactive platforms
                Card(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 16.dp, top = 96.dp)
                        .width(156.dp)
                        .onGloballyPositioned { c ->
                            with(density) {
                                val pos = c.positionInParent()
                                val l = pos.x.toDp().value + 6f
                                val r = l + c.size.width.toDp().value - 12f
                                val top = pos.y.toDp().value + 4f
                                card1Rect = ChibiStageView.Plat(l, r, top, ground = false)
                            }
                        },
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ),
                ) {
                    Text(
                        text = "Shittim Deck",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "Pat head • Hold & fling",
                        fontSize = 11.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }

                Card(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp, top = 48.dp)
                        .width(160.dp)
                        .onGloballyPositioned { c ->
                            with(density) {
                                val pos = c.positionInParent()
                                val l = pos.x.toDp().value + 6f
                                val r = l + c.size.width.toDp().value - 12f
                                val top = pos.y.toDp().value + 4f
                                card2Rect = ChibiStageView.Plat(l, r, top, ground = false)
                            }
                        },
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ),
                ) {
                    Text(
                        text = "Active Chibis",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = activeSummary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }

                // Interactive hint pill at top-center
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(COUITheme.colorScheme.secondaryContainer.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Tap stage to hop • Double-tap chibi to dance",
                        fontSize = 11.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }

                // Translucent Filament 3D Chibi Layer + Emote/Speech Fx View
                AndroidView(
                    factory = { stageView },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Interactions & Gifts",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "Cake",
                    onClick = { stageView.triggerGift(0) },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "Flower",
                    onClick = { stageView.triggerGift(1) },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "Box",
                    onClick = { stageView.triggerGift(2) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "Hop",
                    onClick = { stageView.triggerHopAll() },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "Headpat",
                    onClick = { stageView.triggerPatAll() },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "Dance",
                    onClick = { stageView.triggerDanceAll() },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = if (config.overlayEnabled) "Hide Home Screen Pet" else "Float on Home Screen",
                onClick = { onToggleOverlay(!config.overlayEnabled) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CharactersTab(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    models: List<ChibiModelEntry>,
    voiceCount: Int,
    statusBanner: String?,
    onImportClick: () -> Unit,
    onToggleModel: (String, Boolean) -> Unit,
    onDeleteModel: (String) -> Unit,
    onClearVoices: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (statusBanner != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Text(
                        text = statusBanner,
                        fontSize = 13.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "Import BlueOS / Blue Archive Assets")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "Import .glb / .zip / Voice Audio",
                        summary = "Select skinned .glb chibi models, .zip packs, or .ogg/.mp3/.wav voices",
                        onClick = onImportClick,
                    )
                }
            }
        }

        item {
            val enabledCount = models.count { it.enabled }
            PreferenceCategory(title = "Chibi Roster ($enabledCount / ${models.size} enabled)")
            CardListGroup {
                models.forEach { entry ->
                    item(key = entry.id) {
                        val kb = (entry.sizeBytes / 1024L).coerceAtLeast(1L)
                        SwitchPreference(
                            checked = entry.enabled,
                            onCheckedChange = { onToggleModel(entry.id, it) },
                            title = entry.displayName,
                            summary = if (entry.isBuiltIn) {
                                "Built-in demo model • $kb KB"
                            } else {
                                "Imported .glb • $kb KB"
                            },
                            endActions = {
                                if (!entry.isBuiltIn) {
                                    IconButton(onClick = { onDeleteModel(entry.id) }) {
                                        Icon(
                                            imageVector = COUIIcons.Delete,
                                            contentDescription = "Delete",
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        item {
            PreferenceCategory(title = "Voice Clips")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "Imported Voice Lines",
                        summary = if (voiceCount == 0) {
                            "No custom .ogg/.mp3/.wav voices imported yet (using SFX only)"
                        } else {
                            "$voiceCount voice file(s) ready — tap to clear"
                        },
                        onClick = {
                            if (voiceCount > 0) onClearVoices()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    statusBanner: String?,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
) {
    val context = LocalContext.current
    val hasOverlayPerm = Settings.canDrawOverlays(context)
    val fpsOptions = listOf("15 FPS (Battery)", "30 FPS (Balanced)", "60 FPS (Smooth)")
    val fpsIndex = when {
        config.idleFps <= 15 -> 0
        config.idleFps <= 30 -> 1
        else -> 2
    }
    val soundOptions = listOf("Mute", "Chibi SFX Only", "Chibi SFX + Voices")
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
            bottom = innerPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (statusBanner != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Text(
                        text = statusBanner,
                        fontSize = 13.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "Floating Screen Overlay (Non-Root)")
            CardListGroup {
                item {
                    SwitchPreference(
                        checked = config.overlayEnabled,
                        onCheckedChange = onToggleOverlay,
                        title = "Floating Chibi Pet",
                        summary = "Displays all enabled 3D chibis over your home screen and apps",
                    )
                }
                item {
                    ArrowPreference(
                        title = "Display Over Other Apps Permission",
                        summary = if (hasOverlayPerm) "Granted — ready for non-root overlay" else "Tap to grant overlay access in Android Settings",
                        onClick = onOpenOverlayPermission,
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "COUI 17 Monet & Theme")
            CardListGroup {
                item {
                    SwitchPreference(
                        checked = config.monetEnabled,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(monetEnabled = v) } },
                        title = "Monet Dynamic Theme",
                        summary = "Adapt ColorOS 17 surfaces & controls from wallpaper or seed color",
                    )
                }
                item {
                    OverlayDropdownPreference(
                        items = AppearanceModeLabels,
                        selectedIndex = config.appearanceMode,
                        title = "Appearance Mode",
                        onSelectedIndexChange = { idx ->
                            onUpdateConfig { it.copy(appearanceMode = idx) }
                        },
                    )
                }
                if (config.monetEnabled) {
                    item {
                        OverlayDropdownPreference(
                            items = styleNames,
                            selectedIndex = config.monetStyleIndex,
                            title = "Monet Palette Style",
                            onSelectedIndexChange = { idx ->
                                onUpdateConfig { it.copy(monetStyleIndex = idx) }
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            checked = config.monetSpec2025,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(monetSpec2025 = v) } },
                            title = "Monet 2025 Color Spec",
                            summary = "Use modern ColorOS 17 / Material tonal curves",
                        )
                    }
                }
            }
            if (config.monetEnabled) {
                Spacer(Modifier.height(8.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Monet Accent Seed",
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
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
                    ColorSwatchPicker(
                        colors = swatchColors,
                        selectedIndex = config.seedColorIndex,
                        onSwatchSelected = { idx ->
                            onUpdateConfig { it.copy(seedColorIndex = idx) }
                        },
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "Chibi Behavior")
            CardListGroup {
                item {
                    SwitchPreference(
                        checked = config.walk,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(walk = v) } },
                        title = "Walk & Hop Between Cards",
                        summary = "Wander along platforms and jump across ledges",
                    )
                }
                item {
                    SwitchPreference(
                        checked = config.sit,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(sit = v) } },
                        title = "Sit on Card Edges",
                        summary = "Sit down with legs dangling over widget cards",
                    )
                }
                item {
                    SwitchPreference(
                        checked = config.pat,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(pat = v) } },
                        title = "Head Patting",
                        summary = "Tilt head, squash gently, and spawn heart emotes when stroked",
                    )
                }
                item {
                    SwitchPreference(
                        checked = config.acts,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(acts = v) } },
                        title = "Idle Café & Reaction Acts",
                        summary = "Play character-specific idle animations automatically",
                    )
                }
                item {
                    SwitchPreference(
                        checked = config.speech,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(speech = v) } },
                        title = "Speech Bubbles",
                        summary = "Show cute dialogue bubbles above the chibi's head",
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "Renderer & Scale")
            CardListGroup {
                item {
                    SliderPreference(
                        value = config.sizeDp.toFloat(),
                        onValueChange = { v -> onUpdateConfig { it.copy(sizeDp = v.roundToInt()) } },
                        title = "Chibi Size",
                        summary = "Consistent visual height of every 3D chibi in dp",
                        valueText = "${config.sizeDp} dp",
                        valueRange = 80f..170f,
                    )
                }
                item {
                    SliderPreference(
                        value = config.sitDepthPct.toFloat(),
                        onValueChange = { v -> onUpdateConfig { it.copy(sitDepthPct = v.roundToInt()) } },
                        title = "Sit Edge Offset",
                        summary = "How far the chibi dips down when sitting on a ledge",
                        valueText = "${config.sitDepthPct}%",
                        valueRange = 0f..60f,
                    )
                }
                item {
                    SwitchPreference(
                        checked = config.unlitCel,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(unlitCel = v) } },
                        title = "Game Cel Look (Unlit)",
                        summary = "Patches KHR_materials_unlit on load for authentic flat anime colors",
                    )
                }
                item {
                    OverlayDropdownPreference(
                        items = fpsOptions,
                        selectedIndex = fpsIndex,
                        title = "Idle Frame Rate",
                        summary = "Always runs at 60 FPS during drag, pat, or hop",
                        onSelectedIndexChange = { idx ->
                            val fps = when (idx) {
                                0 -> 15
                                1 -> 30
                                else -> 60
                            }
                            onUpdateConfig { it.copy(idleFps = fps) }
                        },
                    )
                }
                item {
                    OverlayDropdownPreference(
                        items = soundOptions,
                        selectedIndex = config.soundMode,
                        title = "Chibi Audio",
                        onSelectedIndexChange = { idx ->
                            onUpdateConfig { it.copy(soundMode = idx) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutTab(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    models: List<ChibiModelEntry>,
    voiceCount: Int,
    onPickBanner: () -> Unit,
    onResetBanner: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val bannerBitmap = remember(config.aboutBannerPath, config.aboutBannerVersion) {
        val f = config.aboutBannerPath.takeIf { it.isNotEmpty() }?.let(::File)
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
    val enabledCount = models.count { it.enabled }
    val deviceModel = remember {
        val mfg = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val mdl = Build.MODEL
        if (mdl.startsWith(mfg, ignoreCase = true)) mdl else "$mfg $mdl"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ColorOS 17 "About device" style Hero Banner Card with custom photo support
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                insideMargin = PaddingValues(0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clickable { onPickBanner() },
                ) {
                    if (bannerBitmap != null) {
                        Image(
                            bitmap = bannerBitmap,
                            contentDescription = "Custom About Banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            COUITheme.colorScheme.primary.copy(alpha = 0.85f),
                                            COUITheme.colorScheme.secondaryContainer,
                                            COUITheme.colorScheme.primary.copy(alpha = 0.45f),
                                        ),
                                    ),
                                ),
                        ) {
                            // Subtle ColorOS 17 geometric halo accents
                            Box(
                                modifier = Modifier
                                    .size(160.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = 30.dp, y = (-30).dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            )
                            Box(
                                modifier = Modifier
                                    .size(110.dp)
                                    .align(Alignment.CenterStart)
                                    .offset(x = (-24).dp, y = 10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f)),
                            )
                        }
                    }

                    // Bottom readability scrim
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.62f),
                                    ),
                                ),
                            ),
                    )

                    // Top-right customize photo controls
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (bannerBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.Black.copy(alpha = 0.48f))
                                    .clickable { onResetBanner() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = COUIIcons.Refresh,
                                        contentDescription = "Reset Banner",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Reset",
                                        fontSize = 11.5.sp,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black.copy(alpha = 0.48f))
                                .clickable { onPickBanner() }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = COUIIcons.Photos,
                                    contentDescription = "Change Banner Photo",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (bannerBitmap != null) "Change Photo" else "Customize Banner",
                                    fontSize = 11.5.sp,
                                    color = Color.White,
                                )
                            }
                        }
                    }

                    // ColorOS 17 style bottom hero typography
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "COUI 17 • ColorOS Companion",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "BlueOS Chibi",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "Official Non-Root 3D Stage & Overlay • v1.0.0",
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }
        }

        // ColorOS 17 2-column Bento Spec Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AboutSpecTile(
                    title = "UI System",
                    value = "COUI 17",
                    detail = if (config.monetEnabled) "Monet Active" else "Standard Palette",
                    modifier = Modifier.weight(1f),
                )
                AboutSpecTile(
                    title = "3D Renderer",
                    value = "Filament",
                    detail = "v1.77.3 • ${if (config.unlitCel) "Unlit Cel" else "PBR"}",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AboutSpecTile(
                    title = "Device",
                    value = deviceModel,
                    detail = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    modifier = Modifier.weight(1f),
                )
                AboutSpecTile(
                    title = "Chibi Roster",
                    value = "$enabledCount Active",
                    detail = "${models.size} model(s) • $voiceCount voice(s)",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // ColorOS 17 Credits & Contributions List
        item {
            PreferenceCategory(title = "BlueOS Credits & Contributions")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "BlueOS by m89wppy",
                        summary = "Original 3D Chibi renderer, physics, emotes, GLB pose & SFX • Tap to open GitHub",
                        onClick = { onOpenUrl("https://github.com/m89wppy/BlueOS") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "COUI KMP by suqi8",
                        summary = "ColorOS 17 Compose Multiplatform UI & Monet engine • Tap to open GitHub",
                        onClick = { onOpenUrl("https://github.com/suqi8/coui") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "Google Filament & gltfio",
                        summary = "Real-time GLB bone skinning, crossfade & translucent SwapChain",
                        onClick = { onOpenUrl("https://github.com/google/filament") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "BlueOS Chibi Companion",
                        summary = "Built for Rizqing (rizqingmy/blueos-chibi-coui) • Non-rooted Android companion",
                        onClick = { onOpenUrl("https://github.com/rizqingmy/blueos-chibi-coui") },
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "About Banner")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "Pick Custom Banner Photo",
                        summary = if (config.aboutBannerPath.isNotEmpty()) {
                            "Custom photo applied — tap to choose a new photo from Gallery"
                        } else {
                            "Choose any photo from your Gallery for the ColorOS 17 About banner"
                        },
                        onClick = onPickBanner,
                    )
                }
                if (config.aboutBannerPath.isNotEmpty()) {
                    item {
                        ArrowPreference(
                            title = "Reset to Default Banner",
                            summary = "Restore the ColorOS 17 gradient banner",
                            onClick = onResetBanner,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSpecTile(
    title: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Text(
            text = title,
            fontSize = 11.5.sp,
            color = COUITheme.colorScheme.labelSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = detail,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = COUITheme.colorScheme.labelSecondary,
        )
    }
}
