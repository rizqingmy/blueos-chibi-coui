package com.rizqing.blueoschibi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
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
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Favorites
import io.github.suqi8.coui.kmp.icon.extended.Home
import io.github.suqi8.coui.kmp.icon.extended.Import
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Settings as CouiSettingsIcon
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.roundToInt

enum class AppTab(val label: String) {
    Stage("Stage"),
    Characters("Characters"),
    Settings("Settings"),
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
    var activeCount by remember { mutableIntStateOf(0) }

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

    val currentTab = AppTab.entries[selectedTab]

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "BlueOS Chibi",
                subtitle = if (config.overlayEnabled) {
                    "COUI 17 • Screen Overlay Active"
                } else {
                    "COUI 17 • Non-Root Companion ($activeCount active)"
                },
            )
        },
        bottomBar = {
            FloatingNavigationBar(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                AppTab.entries.forEachIndexed { idx, tab ->
                    val icon = when (tab) {
                        AppTab.Stage -> COUIIcons.Home
                        AppTab.Characters -> COUIIcons.Layers
                        AppTab.Settings -> COUIIcons.CouiSettingsIcon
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
        Spacer(Modifier.height(8.dp))

        // Interactive 3D Chibi Stage with two COUI platform cards for chibis to stand/sit/hop on
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(COUITheme.colorScheme.cardBackground)
                .onGloballyPositioned { coords ->
                    with(density) {
                        stageWidthDp = coords.size.width.toDp().value.roundToInt()
                        stageHeightDp = coords.size.height.toDp().value.roundToInt()
                    }
                },
        ) {
            // Virtual BlueOS-style cards acting as platforms
            Card(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 112.dp)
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
            ) {
                Text(
                    text = "Shittim Deck",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Text(
                    text = "Swipe head to pat • Hold to drag",
                    fontSize = 11.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }

            Card(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp, top = 56.dp)
                    .width(156.dp)
                    .onGloballyPositioned { c ->
                        with(density) {
                            val pos = c.positionInParent()
                            val l = pos.x.toDp().value + 6f
                            val r = l + c.size.width.toDp().value - 12f
                            val top = pos.y.toDp().value + 4f
                            card2Rect = ChibiStageView.Plat(l, r, top, ground = false)
                        }
                    },
            ) {
                Text(
                    text = "Active Models",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Text(
                    text = activeSummary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }

            // Translucent Filament 3D Chibi Layer + Emote/Speech Fx View
            AndroidView(
                factory = { stageView },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(12.dp))

        // Gift & Interaction Quick Bar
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
                    text = if (config.overlayEnabled) "Hide Pet" else "Float Pet",
                    onClick = { onToggleOverlay(!config.overlayEnabled) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CharactersTab(
    innerPadding: PaddingValues,
    models: List<ChibiModelEntry>,
    voiceCount: Int,
    statusBanner: String?,
    onImportClick: () -> Unit,
    onToggleModel: (String, Boolean) -> Unit,
    onDeleteModel: (String) -> Unit,
    onClearVoices: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = statusBanner,
                        fontSize = 13.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Import BlueOS / Blue Archive Assets",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Pick any skinned .glb chibi model, a .zip pack (extracts .glb + .ogg/.mp3/.wav voices), or standalone voice clips. A built-in sample chibi is included so you can test immediately.",
                    fontSize = 13.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
                Spacer(Modifier.height(12.dp))
                TextButton(
                    text = "Import .glb / .zip / .ogg",
                    onClick = onImportClick,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            PreferenceCategory(title = "Chibi Models (${models.size})")
            CardListGroup {
                models.forEach { entry ->
                    item(key = entry.id) {
                        val kb = (entry.sizeBytes / 1024L).coerceAtLeast(1L)
                        SwitchPreference(
                            checked = entry.enabled,
                            onCheckedChange = { onToggleModel(entry.id, it) },
                            title = entry.displayName,
                            summary = if (entry.isBuiltIn) {
                                "Built-in demo model • ${kb} KB"
                            } else {
                                "Imported .glb • ${kb} KB"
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
    val themeNames = CouiColorMode.entries.map { it.label }
    val seedNames = SeedColors.map { it.first }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
                Card(modifier = Modifier.fillMaxWidth()) {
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
                        summary = "Displays an interactive 3D chibi over your home screen and apps without root",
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
                        title = "Idle Café & Victory Acts",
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
                        summary = "Height of the 3D chibi in dp",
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

        item {
            PreferenceCategory(title = "COUI 17 Appearance")
            CardListGroup {
                item {
                    OverlayDropdownPreference(
                        items = themeNames,
                        selectedIndex = config.themeMode,
                        title = "Color Mode",
                        onSelectedIndexChange = { idx ->
                            onUpdateConfig { it.copy(themeMode = idx) }
                        },
                    )
                }
                item {
                    OverlayDropdownPreference(
                        items = seedNames,
                        selectedIndex = config.seedColorIndex,
                        title = "Monet Seed Color",
                        onSelectedIndexChange = { idx ->
                            onUpdateConfig { it.copy(seedColorIndex = idx) }
                        },
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "About & Attribution")
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = COUIIcons.Info, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "BlueOS Chibi Companion",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• 3D Chibi renderer, physics, emotes, and SFX are based on BlueOS by m89wppy (https://github.com/m89wppy/BlueOS).\n• UI built with COUI (ColorOS 17 Compose Multiplatform UI) by suqi8 (https://github.com/suqi8/coui).\n• Built for Rizqing as a non-rooted Android app.",
                    fontSize = 12.5.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
        }
    }
}
