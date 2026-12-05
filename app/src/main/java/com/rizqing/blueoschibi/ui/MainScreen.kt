package com.rizqing.blueoschibi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.chibi.ChibiStageView
import com.rizqing.blueoschibi.data.AppIconOptions
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiModelEntry
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.data.ChibiStrings
import com.rizqing.blueoschibi.data.HomeGridPresets
import com.rizqing.blueoschibi.data.OtaReleaseInfo
import com.rizqing.blueoschibi.data.RemoteChibiModel
import com.rizqing.blueoschibi.data.RenderQualityLabels
import com.rizqing.blueoschibi.data.RepoHelper
import com.rizqing.blueoschibi.data.SeasonModeLabels
import com.rizqing.blueoschibi.overlay.ChibiOverlayService
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.ColorSwatchPicker
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Home
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Photos
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Settings as CouiSettingsIcon
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

enum class AppTab(val label: String) {
    Stage("Stage"),
    Characters("Chibis"),
    Settings("Settings"),
    About("About"),
}

private val SquarePhoneIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "SquarePhone",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            // Crisp square-cornered smartphone silhouette matching About Phone icon
            moveTo(6.2f, 2.5f)
            lineTo(17.8f, 2.5f)
            lineTo(19f, 3.7f)
            lineTo(19f, 20.3f)
            lineTo(17.8f, 21.5f)
            lineTo(6.2f, 21.5f)
            lineTo(5f, 20.3f)
            lineTo(5f, 3.7f)
            close()
            // Inner screen cutout
            moveTo(6.9f, 5.1f)
            lineTo(17.1f, 5.1f)
            lineTo(17.1f, 18.0f)
            lineTo(6.9f, 18.0f)
            close()
        }
        // Bottom indicator pill inside lower bezel cutout or subtle accent
        path(fill = SolidColor(Color.Black)) {
            moveTo(10.2f, 19.1f)
            lineTo(13.8f, 19.1f)
            lineTo(13.8f, 20.3f)
            lineTo(10.2f, 20.3f)
            close()
        }
    }.build()
}

private enum class CropTarget {
    AVATAR,
    BANNER,
    PROFILE_BG,
    SHORTCUT,
    INTRO_ICON,
}

@Composable
fun MochyMusicIntro(
    config: ChibiConfig,
    onFinished: () -> Unit,
) {
    var stage by remember { mutableIntStateOf(1) }
    val stage1Alpha = remember { Animatable(0f) }
    val stage1Scale = remember { Animatable(0.76f) }
    val stage1Blur = remember { Animatable(20f) }
    val stage2Alpha = remember { Animatable(0f) }
    val stage2Scale = remember { Animatable(0.88f) }

    val customIconBitmap = remember(config.introIconPath, config.introIconVersion) {
        val f = config.introIconPath.takeIf { it.isNotEmpty() }?.let(::File)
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

    LaunchedEffect(Unit) {
        // Stage 1 (~650ms): Pure black background, custom/chibi icon scales in with blur-to-sharp fade
        launch { stage1Alpha.animateTo(1f, tween(340)) }
        launch {
            stage1Scale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch { stage1Blur.animateTo(0f, tween(420, easing = FastOutSlowInEasing)) }
        delay(650L)

        // Stage 2 (~650ms): Cross-fade smoothly into BA Companion app logo with gentle pulse
        stage = 2
        launch { stage1Alpha.animateTo(0f, tween(260)) }
        launch { stage2Alpha.animateTo(1f, tween(320)) }
        launch {
            stage2Scale.animateTo(
                1.05f,
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
            )
        }
        delay(650L)
        onFinished()
    }

    val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stage1Blur.value > 0.4f) {
        Modifier.blur(stage1Blur.value.dp)
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onFinished() },
        contentAlignment = Alignment.Center,
    ) {
        // Stage 1: Custom Intro Icon / Default Chibi Icon
        Box(
            modifier = Modifier
                .size(124.dp)
                .graphicsLayer {
                    alpha = stage1Alpha.value
                    scaleX = stage1Scale.value
                    scaleY = stage1Scale.value
                }
                .then(blurMod)
                .clip(RoundedCornerShape(34.dp))
                .background(Color(0x18FFFFFF))
                .padding(4.dp),
        ) {
            if (customIconBitmap != null) {
                Image(
                    bitmap = customIconBitmap,
                    contentDescription = "Intro Icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(30.dp)),
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_art),
                    contentDescription = "Intro Icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(30.dp)),
                )
            }
        }

        // Stage 2: BA Companion App Logo + Title
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = stage2Alpha.value
                scaleX = stage2Scale.value
                scaleY = stage2Scale.value
            },
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art),
                contentDescription = "BA Companion",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(28.dp)),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "BA Companion",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (stage >= 2) "Tap anywhere to skip" else "",
                fontSize = 12.sp,
                color = Color(0x99FFFFFF),
            )
        }
    }
}

@Composable
fun MainScreen(
    config: ChibiConfig,
    openOtaOnLaunch: Boolean = false,
    onConfigChange: (ChibiConfig) -> Unit,
) {
    val context = LocalContext.current
    val strings = remember(config.languageMode) { ChibiStrings.forConfig(config) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showSoftwareUpdate by remember { mutableStateOf(openOtaOnLaunch) }
    var pendingOtaBanner by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    val roster by ChibiPrefs.rosterState.collectAsState()
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        ChibiPrefs.refreshRoster(context)
        val nowMs = System.currentTimeMillis()
        if (nowMs - config.lastOtaCheckMs >= 6 * 3600_000L) {
            onConfigChange(ChibiPrefs.update(context) { it.copy(lastOtaCheckMs = nowMs) })
            RepoHelper.checkLatestOta().onSuccess { rel ->
                if (rel != null && rel.isUpdateAvailable && rel.tagName != config.dismissedOtaTag) {
                    RepoHelper.notifyUpdateIfNew(context, rel)
                    pendingOtaBanner = rel
                }
            }
        }
    }

    val models = roster.allModels
    val voiceCount = roster.voiceCount
    val activeCount = roster.activeCount
    val activeSummary = roster.activeSummary

    val refreshInventory = {
        ChibiPrefs.refreshRoster(context)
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

    var cropRequest by remember { mutableStateOf<Pair<Uri, CropTarget>?>(null) }

    val avatarPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) cropRequest = uri to CropTarget.AVATAR
    }

    val bannerPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) cropRequest = uri to CropTarget.BANNER
    }

    val profileBgPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) cropRequest = uri to CropTarget.PROFILE_BG
    }

    val customShortcutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) cropRequest = uri to CropTarget.SHORTCUT
    }

    val introIconLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) cropRequest = uri to CropTarget.INTRO_ICON
    }

    cropRequest?.let { (cropUri, target) ->
        val (cropTitle, ratio, circleMask) = when (target) {
            CropTarget.AVATAR -> Triple("Crop Profile Avatar", 1f, true)
            CropTarget.BANNER -> Triple("Crop About Banner", 1.55f, false)
            CropTarget.PROFILE_BG -> Triple("Crop Profile Background", 1.55f, false)
            CropTarget.SHORTCUT -> Triple("Crop Shortcut Icon", 1f, false)
            CropTarget.INTRO_ICON -> Triple("Crop Launch Intro Icon", 1f, false)
        }
        ImageCropDialog(
            uri = cropUri,
            title = cropTitle,
            aspectRatio = ratio,
            isCircleMask = circleMask,
            onDismiss = { cropRequest = null },
            onConfirm = { bmp ->
                cropRequest = null
                when (target) {
                    CropTarget.AVATAR -> {
                        val updated = ChibiPrefs.saveProfileAvatarBitmap(context, bmp)
                        if (updated != null) {
                            onConfigChange(updated)
                            statusBanner = "Updated profile avatar."
                        }
                    }
                    CropTarget.BANNER -> {
                        val updated = ChibiPrefs.saveAboutBannerBitmap(context, bmp)
                        if (updated != null) {
                            onConfigChange(updated)
                            statusBanner = "Updated About banner photo."
                        }
                    }
                    CropTarget.PROFILE_BG -> {
                        val updated = ChibiPrefs.saveProfileBgBitmap(context, bmp)
                        if (updated != null) {
                            onConfigChange(updated)
                            statusBanner = "Updated profile background."
                        }
                    }
                    CropTarget.SHORTCUT -> {
                        val ok = ChibiPrefs.pinCustomIconShortcutBitmap(context, bmp)
                        statusBanner = if (ok) "Home screen shortcut request sent!" else "Launcher does not support pinned shortcuts."
                    }
                    CropTarget.INTRO_ICON -> {
                        val updated = ChibiPrefs.saveIntroIconBitmap(context, bmp)
                        if (updated != null) {
                            onConfigChange(updated)
                            statusBanner = "Updated launch intro icon."
                        }
                    }
                }
            },
        )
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
            statusBanner = "Grant 'Display over other apps' permission for screen overlay."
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

    if (showSoftwareUpdate) {
        SoftwareUpdateScreen(
            config = config,
            onClose = { showSoftwareUpdate = false },
            onOpenUrl = openUrl,
        )
        return
    }

    val currentTab = AppTab.entries[selectedTab]
    val scrollBehavior = COUIScrollBehavior()

    CouiGlassBackdrop(config = config) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
            val subtitleText = if (config.overlayEnabled) {
                "Overlay Active • ${config.gridCols}×${config.gridRows}"
            } else {
                "$activeCount Active ${if (activeCount == 1) "Chibi" else "Chibis"}"
            }
            if (currentTab == AppTab.Stage) {
                SmallTopAppBar(
                    title = "BA Companion",
                    subtitle = subtitleText,
                    color = Color.Transparent,
                )
            } else {
                TopAppBar(
                    title = currentTab.label,
                    largeTitle = currentTab.label,
                    subtitle = subtitleText,
                    color = Color.Transparent,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        bottomBar = {
            val navGlassColor = if (isCouiDark(config)) Color(0xE6141418) else Color(0xF0FFFFFF)
            FloatingNavigationBar(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                color = navGlassColor,
            ) {
                AppTab.entries.forEachIndexed { idx, tab ->
                    val icon = when (tab) {
                        AppTab.Stage -> COUIIcons.Home
                        AppTab.Characters -> COUIIcons.Layers
                        AppTab.Settings -> COUIIcons.CouiSettingsIcon
                        AppTab.About -> SquarePhoneIcon
                    }
                    val label = when (tab) {
                        AppTab.Stage -> strings.tabStage
                        AppTab.Characters -> strings.tabChibis
                        AppTab.Settings -> strings.tabSettings
                        AppTab.About -> strings.tabAbout
                    }
                    FloatingNavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = icon,
                        label = label,
                    )
                }
            }
        },
    ) { innerPadding ->
        when (currentTab) {
            AppTab.Stage -> StageTab(
                innerPadding = innerPadding,
                config = config,
                strings = strings,
                activeSummary = activeSummary,
                otaBanner = pendingOtaBanner,
                onOpenOta = { showSoftwareUpdate = true },
                onDismissOta = { tag ->
                    pendingOtaBanner = null
                    onConfigChange(ChibiPrefs.update(context) { it.copy(dismissedOtaTag = tag) })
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
                onOpenUrl = openUrl,
                onModelDownloaded = { msg ->
                    statusBanner = msg
                    refreshInventory()
                },
                onToggleModel = { id, enabled ->
                    if (!ChibiPrefs.toggleModel(context, id, enabled)) {
                        statusBanner = "Maximum ${ChibiPrefs.MAX_ACTIVE_CHIBIS} active chibis allowed at once."
                    } else {
                        onConfigChange(ChibiPrefs.load(context))
                        refreshInventory()
                    }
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
            AppTab.Settings -> SettingsScreen(
                innerPadding = innerPadding,
                scrollModifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                config = config,
                strings = strings,
                statusBanner = statusBanner,
                onUpdateConfig = { updater ->
                    val next = ChibiPrefs.update(context, updater)
                    onConfigChange(next)
                },
                onToggleOverlay = requestToggleOverlay,
                onPickIntroIcon = {
                    introIconLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPinCustomIcon = {
                    customShortcutLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onResetIntroIcon = {
                    onConfigChange(ChibiPrefs.clearIntroIcon(context))
                },
                onOpenOverlayPermission = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
                onOpenSoftwareUpdate = { showSoftwareUpdate = true },
                onReplayTutorial = {
                    onConfigChange(ChibiPrefs.update(context) { it.copy(hasCompletedOnboarding = false) })
                },
                onOpenBatteryOptimization = {
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    } catch (_: Exception) {
                        try {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        } catch (_: Exception) {
                            try {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                                Toast.makeText(
                                    context,
                                    "Open Battery Usage > Allow Background Activity",
                                    Toast.LENGTH_LONG,
                                ).show()
                            } catch (_: Exception) {
                            }
                        }
                    }
                },
                onOpenAbout = { selectedTab = AppTab.About.ordinal },
            )
            AppTab.About -> AboutTab(
                innerPadding = innerPadding,
                scrollModifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                config = config,
                strings = strings,
                models = models,
                voiceCount = voiceCount,
                onUpdateConfig = { updater ->
                    onConfigChange(ChibiPrefs.update(context, updater))
                },
                onPickBanner = {
                    bannerPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPickAvatar = {
                    avatarPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPickProfileBg = {
                    profileBgPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onResetAvatar = {
                    onConfigChange(ChibiPrefs.clearProfileAvatar(context))
                },
                onResetProfileBg = {
                    onConfigChange(ChibiPrefs.clearProfileBg(context))
                },
                onResetBanner = {
                    onConfigChange(ChibiPrefs.clearAboutBanner(context))
                },
                onOpenSoftwareUpdate = { showSoftwareUpdate = true },
                onOpenUrl = openUrl,
            )
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageTab(
    innerPadding: PaddingValues,
    config: ChibiConfig,
    strings: com.rizqing.blueoschibi.data.AppStrings,
    activeSummary: String,
    otaBanner: OtaReleaseInfo?,
    onOpenOta: () -> Unit,
    onDismissOta: (String) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerMgr = remember { context.getSystemService(PowerManager::class.java) }
    val stageView = remember { ChibiStageView(context) }

    DisposableEffect(lifecycleOwner, stageView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> stageView.setStageVisible(false)
                Lifecycle.Event.ON_RESUME -> stageView.setStageVisible(true)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stageView.dispose()
        }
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
            .padding(horizontal = 14.dp),
    ) {
        if (otaBanner != null) {
            Spacer(Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.secondaryContainer),
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = String.format(strings.updateAvailableBanner, otaBanner.tagName),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = otaBanner.title,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            text = strings.dismiss,
                            onClick = { onDismissOta(otaBanner.tagName) },
                        )
                        TextButton(
                            text = strings.updateNow,
                            onClick = onOpenOta,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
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
                Card(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 16.dp, top = 22.dp)
                        .width(164.dp)
                        .onGloballyPositioned { c ->
                            with(density) {
                                val pos = c.positionInParent()
                                val l = pos.x.toDp().value + 6f
                                val r = l + c.size.width.toDp().value - 12f
                                val top = pos.y.toDp().value + 4f
                                card1Rect = ChibiStageView.Plat(l, r, top, ground = false)
                            }
                        },
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    ),
                ) {
                    Text(
                        text = "Shittim Deck",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Tap stage to hop",
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }

                Card(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 16.dp, top = 122.dp)
                        .width(172.dp)
                        .onGloballyPositioned { c ->
                            with(density) {
                                val pos = c.positionInParent()
                                val l = pos.x.toDp().value + 6f
                                val r = l + c.size.width.toDp().value - 12f
                                val top = pos.y.toDp().value + 4f
                                card2Rect = ChibiStageView.Plat(l, r, top, ground = false)
                            }
                        },
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = CardDefaults.defaultColors(
                        color = COUITheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    ),
                ) {
                    Text(
                        text = "Active Chibis",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = activeSummary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }

                AndroidView(
                    factory = { stageView },
                    modifier = Modifier.fillMaxSize(),
                )

                val lowPower = config.lowPowerMode || (powerMgr?.isPowerSaveMode == true)
                if (!lowPower) {
                    SeasonalAtmosphereOverlay(
                        seasonMode = config.seasonMode,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                item { Chip(selected = false, onClick = { stageView.triggerPatAll() }, label = "Appreciate 💙") }
                item { Chip(selected = false, onClick = { stageView.triggerHopAll() }, label = "Hop") }
                item { Chip(selected = false, onClick = { stageView.triggerDanceAll() }, label = "Dance") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("music_on") }, label = "Music ♪") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("silent_on") }, label = "Silent 🔇") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("airplane_on") }, label = "Airplane ✈️") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("charge_on") }, label = "Plug In ⚡") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("charge_off") }, label = "Unplug 🔋") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("battery_full") }, label = "Battery Full 💯") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("battery_low") }, label = "Low Batt 🪫") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("rec_screen") }, label = "Recording 📹") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("stopwatch_run") }, label = "Stopwatch ⏱️") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("shake") }, label = "Shake 💫") }
                item { Chip(selected = false, onClick = { stageView.triggerReaction("torch_on") }, label = "Torch 🔦") }
                item { Chip(selected = false, onClick = { stageView.triggerGift(0) }, label = "Cake") }
                item { Chip(selected = false, onClick = { stageView.triggerGift(1) }, label = "Flower") }
                item { Chip(selected = false, onClick = { stageView.triggerGift(2) }, label = "Gift Box") }
            }
            Spacer(Modifier.height(10.dp))
            TextButton(
                text = if (config.overlayEnabled) strings.hideHomePet else strings.floatOnHome,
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
    onOpenUrl: (String) -> Unit,
    onModelDownloaded: (String) -> Unit,
    onToggleModel: (String, Boolean) -> Unit,
    onDeleteModel: (String) -> Unit,
    onClearVoices: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRepo by remember { mutableStateOf(false) }
    var loadingRepo by remember { mutableStateOf(false) }
    var repoError by remember { mutableStateOf<String?>(null) }
    var remoteModels by remember { mutableStateOf<List<RemoteChibiModel>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var downloadingFile by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    val existingNames = remember(models) { models.mapNotNull { it.file?.name }.toSet() }
    val filteredRemote = remember(remoteModels, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val list = if (q.isEmpty()) remoteModels else remoteModels.filter { it.displayName.lowercase().contains(q) }
        list.take(40)
    }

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
            PreferenceCategory(title = "Import & Model Store")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "Import Local .glb / .zip / Audio",
                        summary = "Add skinned chibis or voice packs from device",
                        onClick = onImportClick,
                    )
                }
                item {
                    ArrowPreference(
                        title = if (showRepo) "Hide BlueArchiveModels Store" else "Browse BlueArchiveModels (GitHub)",
                        summary = if (remoteModels.isNotEmpty()) {
                            "${remoteModels.size} models available • Tap to ${if (showRepo) "collapse" else "browse"}"
                        } else {
                            "Download chibis straight from lihaohong6/BlueArchiveModels"
                        },
                        onClick = {
                            showRepo = !showRepo
                            if (showRepo && remoteModels.isEmpty() && !loadingRepo) {
                                loadingRepo = true
                                repoError = null
                                scope.launch {
                                    RepoHelper.fetchBlueArchiveModels()
                                        .onSuccess { remoteModels = it }
                                        .onFailure { repoError = it.message ?: "Failed loading models" }
                                    loadingRepo = false
                                }
                            }
                        },
                    )
                }
                item {
                    ArrowPreference(
                        title = "Open BlueArchiveModels Link",
                        summary = RepoHelper.MODELS_REPO_URL,
                        onClick = { onOpenUrl(RepoHelper.MODELS_REPO_URL) },
                    )
                }
            }
        }

        if (showRepo) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "Search character (e.g. Arisu, Hoshino, Shiroko)",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        showClearButton = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    when {
                        loadingRepo -> Text(
                            text = "Fetching model list from GitHub...",
                            fontSize = 12.5.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                        repoError != null -> Text(
                            text = "Error: $repoError",
                            fontSize = 12.5.sp,
                            color = COUITheme.colorScheme.error,
                        )
                        else -> Text(
                            text = "Showing ${filteredRemote.size} of ${remoteModels.size} models",
                            fontSize = 12.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }

            if (filteredRemote.isNotEmpty()) {
                item {
                    CardListGroup {
                        filteredRemote.forEach { rm ->
                            item(key = "remote_${rm.fileName}") {
                                val mb = String.format("%.1f MB", rm.sizeBytes / (1024f * 1024f))
                                val safeName = rm.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                val alreadyInstalled = safeName in existingNames
                                val isDl = downloadingFile == rm.fileName
                                ArrowPreference(
                                    title = rm.displayName,
                                    summary = when {
                                        isDl -> "Downloading... $downloadProgress%"
                                        alreadyInstalled -> "$mb • Downloaded"
                                        else -> "$mb • Tap to download"
                                    },
                                    onClick = {
                                        if (downloadingFile == null) {
                                            downloadingFile = rm.fileName
                                            downloadProgress = 0
                                            scope.launch {
                                                RepoHelper.downloadModel(context, rm) { p ->
                                                    downloadProgress = (p * 100f).roundToInt()
                                                }.onSuccess {
                                                    onModelDownloaded("Downloaded ${rm.displayName}")
                                                }.onFailure {
                                                    onModelDownloaded("Download failed: ${it.message}")
                                                }
                                                downloadingFile = null
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            val enabledCount = models.count { it.enabled }
            PreferenceCategory(title = "Chibi Roster ($enabledCount / ${ChibiPrefs.MAX_ACTIVE_CHIBIS} max active)")
            CardListGroup {
                models.forEach { entry ->
                    item(key = entry.id) {
                        val kb = (entry.sizeBytes / 1024L).coerceAtLeast(1L)
                        SwitchPreference(
                            checked = entry.enabled,
                            onCheckedChange = { onToggleModel(entry.id, it) },
                            title = entry.displayName,
                            summary = if (entry.isBuiltIn) {
                                "Built-in demo • $kb KB"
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
                            "No custom voices imported (SFX only)"
                        } else {
                            "$voiceCount voice file(s) • Tap to clear"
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
private fun AboutTab(
    innerPadding: PaddingValues,
    scrollModifier: Modifier,
    config: ChibiConfig,
    strings: com.rizqing.blueoschibi.data.AppStrings,
    models: List<ChibiModelEntry>,
    voiceCount: Int,
    onUpdateConfig: ((ChibiConfig) -> ChibiConfig) -> Unit,
    onPickBanner: () -> Unit,
    onPickAvatar: () -> Unit,
    onPickProfileBg: () -> Unit,
    onResetAvatar: () -> Unit,
    onResetProfileBg: () -> Unit,
    onResetBanner: () -> Unit,
    onOpenSoftwareUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onUpdateConfig { ChibiPrefs.load(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var otaChecking by remember { mutableStateOf(false) }
    var otaStatus by remember { mutableStateOf("Tap to check rizqingmy/blueos-chibi-coui releases") }
    var otaRelease by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var otaDownloading by remember { mutableStateOf(false) }
    var otaProgress by remember { mutableIntStateOf(0) }
    var otaApkFile by remember { mutableStateOf<File?>(null) }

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
    val profileBgBitmap = remember(config.profileBgPath, config.profileBgVersion) {
        val f = config.profileBgPath.takeIf { it.isNotEmpty() }?.let(::File)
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
    var gyroTiltX by remember { mutableFloatStateOf(0f) }
    var gyroTiltY by remember { mutableFloatStateOf(0f) }
    DisposableEffect(config.profileGyroTiltEnabled) {
        if (!config.profileGyroTiltEnabled) {
            gyroTiltX = 0f
            gyroTiltY = 0f
            onDispose { }
        } else {
            val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? SensorManager
            val rotSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            val rotMat = FloatArray(9)
            val ori = FloatArray(3)
            var basePitch: Float? = null
            var baseRoll: Float? = null
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val e = event ?: return
                    if (e.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                        SensorManager.getRotationMatrixFromVector(rotMat, e.values)
                        SensorManager.getOrientation(rotMat, ori)
                        val pitch = Math.toDegrees(ori[1].toDouble()).toFloat()
                        val roll = Math.toDegrees(ori[2].toDouble()).toFloat()
                        if (basePitch == null) basePitch = pitch
                        if (baseRoll == null) baseRoll = roll
                        val targetX = (-(pitch - (basePitch ?: pitch))).coerceIn(-10f, 10f)
                        val targetY = ((roll - (baseRoll ?: roll))).coerceIn(-10f, 10f)
                        gyroTiltX += (targetX - gyroTiltX) * 0.18f
                        gyroTiltY += (targetY - gyroTiltY) * 0.18f
                    } else if (e.sensor.type == Sensor.TYPE_GYROSCOPE) {
                        gyroTiltX = (gyroTiltX * 0.92f + e.values[0] * 3.5f).coerceIn(-10f, 10f)
                        gyroTiltY = (gyroTiltY * 0.92f + e.values[1] * 3.5f).coerceIn(-10f, 10f)
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            if (sm != null && rotSensor != null) {
                sm.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            onDispose {
                sm?.unregisterListener(listener)
            }
        }
    }
    val enabledCount = models.count { it.enabled }
    val deviceModel = remember(context) {
        com.rizqing.blueoschibi.data.DeviceNameResolver.getMarketingName(context)
    }

    var showEditProfile by remember { mutableStateOf(false) }
    var showBugReportDialog by remember { mutableStateOf(false) }
    var profileNameDraft by remember(config.userName) { mutableStateOf(config.userName) }
    var profileIdDraft by remember(config.profileId) {
        mutableStateOf(config.profileId.removePrefix("USR#"))
    }
    var heroFlipped by remember { mutableStateOf(false) }
    val heroRotation by animateFloatAsState(
        targetValue = if (heroFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing),
        label = "about_hero_flip",
    )
    val flipMotionBlurDp = ((1f - abs(heroRotation - 90f) / 90f).coerceIn(0f, 1f) * 10f).dp
    val density = LocalDensity.current.density

    if (showBugReportDialog) {
        BugReportLogDialog(
            isBm = strings.isBm,
            onDismiss = { showBugReportDialog = false },
        )
    }

    if (showEditProfile) {
        Dialog(
            onDismissRequest = { showEditProfile = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val dialogView = LocalView.current
            DisposableEffect(dialogView) {
                val window = (dialogView.parent as? DialogWindowProvider)?.window
                if (window != null) {
                    window.setDimAmount(0.6f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        try {
                            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                            window.attributes = window.attributes.apply {
                                blurBehindRadius = 40
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                onDispose {}
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xEB14141A))
                    .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(26.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (strings.isBm) "Ubah Profil" else "Edit Profile",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    TextField(
                        value = profileNameDraft,
                        onValueChange = { profileNameDraft = it },
                        label = "Display Name (e.g. Sensei)",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = profileIdDraft,
                            onValueChange = { raw ->
                                profileIdDraft = raw.uppercase().filter { it.isLetterOrDigit() }.take(12)
                            },
                            label = "Profile Tag (USR#...)",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "Random",
                            onClick = {
                                val hex = ((System.currentTimeMillis() xor (Math.random() * 1_000_000).toLong()) and 0xFFFFFFL)
                                    .toString(16).uppercase().padStart(6, '0')
                                profileIdDraft = hex
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = if (strings.isBm) "Tukar Foto" else "Change Avatar",
                            onClick = onPickAvatar,
                            modifier = Modifier.weight(1f),
                        )
                        if (avatarBitmap != null) {
                            TextButton(
                                text = "Reset",
                                onClick = onResetAvatar,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = if (strings.isBm) "Tukar Latar" else "Change Background",
                            onClick = onPickProfileBg,
                            modifier = Modifier.weight(1f),
                        )
                        if (profileBgBitmap != null) {
                            TextButton(
                                text = "Reset",
                                onClick = onResetProfileBg,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = if (strings.isBm) "Batal" else "Cancel",
                            onClick = { showEditProfile = false },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = if (strings.isBm) "Simpan" else "Save",
                            onClick = {
                                val cleanName = profileNameDraft.trim().ifBlank { "Sensei" }
                                val cleanTag = profileIdDraft.trim().uppercase().filter { it.isLetterOrDigit() }
                                    .ifBlank { config.profileId.removePrefix("USR#") }
                                onUpdateConfig {
                                    it.copy(
                                        userName = cleanName,
                                        profileId = "USR#$cleanTag",
                                    )
                                }
                                showEditProfile = false
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    val blurUnderlying = if (showEditProfile && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(12.dp)
    } else {
        Modifier
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(blurUnderlying)
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val dark = isCouiDark(config)
            val statCardBg = if (dark) Color(0xFF141418) else couiCardSurface(config)
            val flipBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && flipMotionBlurDp > 0.2.dp) {
                Modifier.blur(flipMotionBlurDp)
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .graphicsLayer {
                        rotationX = if (config.profileGyroTiltEnabled) gyroTiltX else 0f
                        rotationY = heroRotation + (if (config.profileGyroTiltEnabled) gyroTiltY else 0f)
                        cameraDistance = 12f * density
                    }
                    .then(flipBlurMod),
            ) {
                if (heroRotation <= 90f) {
                    // Front Face: Mochy Music-Style Profile Card (fixed 330dp height)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(26.dp))
                            .background(if (dark) Color(0xFF0E0E13) else couiCardSurface(config))
                            .border(1.dp, couiGlassBorderBrush(dark), RoundedCornerShape(26.dp)),
                    ) {
                        if (profileBgBitmap != null) {
                            Image(
                                bitmap = profileBgBitmap,
                                contentDescription = "Profile Background",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color(0x99000000), Color(0xCC000000)),
                                        ),
                                    ),
                            )
                        }
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val step = 18.dp.toPx()
                            val dotColor = if (dark) Color(0x16FFFFFF) else Color(0x12000000)
                            var x = step * 0.5f
                            while (x < size.width) {
                                var y = step * 0.5f
                                while (y < size.height) {
                                    drawCircle(color = dotColor, radius = 1.dp.toPx(), center = Offset(x, y))
                                    y += step
                                }
                                x += step
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(14.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (dark) Color(0x33FFFFFF) else Color(0x18000000))
                                .clickable { heroFlipped = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "↻ Banner",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(COUITheme.colorScheme.secondaryContainer)
                                    .border(1.5.dp, couiGlassBorderBrush(dark), CircleShape)
                                    .clickable { onPickAvatar() },
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap,
                                        contentDescription = "Profile Avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_launcher_art),
                                        contentDescription = "Profile Avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = config.userName,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "PROFILE ${config.profileId}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (dark) Color(0xFF1E1E24) else COUITheme.colorScheme.secondaryContainer)
                                    .border(0.8.dp, couiGlassBorderBrush(dark), RoundedCornerShape(999.dp))
                                    .clickable {
                                        profileNameDraft = config.userName
                                        profileIdDraft = config.profileId.removePrefix("USR#")
                                        showEditProfile = true
                                    }
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = if (strings.isBm) "Ubah profil" else "Edit profile",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Coui17Hairline(config = config)
                            Spacer(Modifier.height(14.dp))

                            val totalMin = (config.companionTimeSeconds / 60L).toInt()
                            val hrs = totalMin / 60
                            val mins = totalMin % 60
                            val timeText = if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .width(154.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(statCardBg)
                                            .border(0.8.dp, couiGlassBorderBrush(dark), RoundedCornerShape(20.dp))
                                            .padding(14.dp),
                                    ) {
                                        Column {
                                            Text(
                                                text = "COMPANION TIME",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = timeText,
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = COUITheme.colorScheme.labelPrimary,
                                            )
                                            Text(
                                                text = "ALL TIME",
                                                fontSize = 10.sp,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                        }
                                    }
                                }
                                item {
                                    Box(
                                        modifier = Modifier
                                            .width(140.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(statCardBg)
                                            .border(0.8.dp, couiGlassBorderBrush(dark), RoundedCornerShape(20.dp))
                                            .padding(14.dp),
                                    ) {
                                        Column {
                                            Text(
                                                text = "INTERACTIONS",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "${config.interactionCount}",
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = COUITheme.colorScheme.labelPrimary,
                                            )
                                            Text(
                                                text = "Taps & pats",
                                                fontSize = 10.sp,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                        }
                                    }
                                }
                                item {
                                    Box(
                                        modifier = Modifier
                                            .width(140.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(statCardBg)
                                            .border(0.8.dp, couiGlassBorderBrush(dark), RoundedCornerShape(20.dp))
                                            .padding(14.dp),
                                    ) {
                                        Column {
                                            Text(
                                                text = "CHIBI ROSTER",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "$enabledCount / ${models.size}",
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = COUITheme.colorScheme.labelPrimary,
                                            )
                                            Text(
                                                text = "Active models",
                                                fontSize = 10.sp,
                                                color = COUITheme.colorScheme.labelSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Back Face: About Banner Card (pre-rotated 180° inside fixed 330dp height)
                    Card(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f },
                        cornerRadius = 26.dp,
                        insideMargin = PaddingValues(0.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { heroFlipped = false },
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
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.68f),
                                            ),
                                        ),
                                    ),
                            )

                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (bannerBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.Black.copy(alpha = 0.5f))
                                            .clickable { onResetBanner() }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(text = "Reset", fontSize = 11.5.sp, color = Color.White)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.5f))
                                        .clickable { onPickBanner() }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (bannerBitmap != null) "Change Photo" else "Customize Banner",
                                        fontSize = 11.5.sp,
                                        color = Color.White,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .clickable { heroFlipped = false }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(text = "↻ Profile", fontSize = 11.5.sp, color = Color.White)
                                }
                            }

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
                                        text = "v${RepoHelper.APP_VERSION_NAME}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "BA Companion",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                                Text(
                                    text = "Non-Root 3D Stage & Overlay",
                                    fontSize = 12.5.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AboutSpecTile(
                    title = "Version",
                    value = "v${RepoHelper.APP_VERSION_NAME}",
                    detail = "Build ${RepoHelper.APP_VERSION_CODE}",
                    modifier = Modifier.weight(1f),
                )
                AboutSpecTile(
                    title = "3D Engine",
                    value = "Filament",
                    detail = "v1.77.3 • ${RenderQualityLabels[config.renderQuality].substringBefore(" ")}",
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

        item {
            Coui17SectionHeader(title = "Software Update")
            Coui17GroupedCard(config = config) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSoftwareUpdate() }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.softwareUpdate,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        val themeTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && config.monetEnabled) {
                            "Monet Active"
                        } else {
                            "Static Theme"
                        }
                        Text(
                            text = "v${RepoHelper.APP_VERSION_NAME} • $themeTag • $otaStatus",
                            fontSize = 12.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }
            val rel = otaRelease
            if (rel != null && rel.isUpdateAvailable) {
                Spacer(Modifier.height(10.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "${rel.title} (${rel.tagName})",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    if (rel.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = rel.notes,
                            fontSize = 12.5.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val readyApk = otaApkFile
                    TextButton(
                        text = when {
                            otaDownloading -> "Downloading Update... $otaProgress%"
                            readyApk != null && readyApk.isFile -> "Install ${rel.tagName}"
                            rel.apkUrl.isNotBlank() -> {
                                val mb = String.format("%.1f MB", rel.apkSizeBytes / (1024f * 1024f))
                                "Download & Install ($mb)"
                            }
                            else -> "Open Release Page"
                        },
                        onClick = {
                            if (otaDownloading) return@TextButton
                            if (readyApk != null && readyApk.isFile) {
                                RepoHelper.launchApkInstaller(context, readyApk)
                            } else if (rel.apkUrl.isNotBlank()) {
                                otaDownloading = true
                                otaProgress = 0
                                scope.launch {
                                    RepoHelper.downloadOtaApk(context, rel) { p, _, _ ->
                                        otaProgress = (p * 100f).roundToInt()
                                    }.onSuccess { apk ->
                                        otaApkFile = apk
                                        RepoHelper.launchApkInstaller(context, apk)
                                    }.onFailure {
                                        otaStatus = "Download failed: ${it.message}"
                                    }
                                    otaDownloading = false
                                }
                            } else {
                                onOpenUrl(rel.htmlUrl)
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            Coui17SectionHeader(title = if (strings.isBm) "Diagnostik" else "Diagnostics")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = if (strings.isBm) "Laporan & Log Ralat" else "Bug Report & Logs",
                        summary = if (strings.isBm) {
                            "Papar log masa nyata & kongsi .TXT / .JSON"
                        } else {
                            "View live logs & share .TXT / .JSON report"
                        },
                        onClick = { showBugReportDialog = true },
                    )
                }
            }
        }

        item {
            PreferenceCategory(title = "Credits & Contributions")
            CardListGroup {
                item {
                    ArrowPreference(
                        title = "BlueOS by m89wppy",
                        summary = "3D Chibi physics, emotes, GLB pose & SFX",
                        onClick = { onOpenUrl("https://github.com/m89wppy/BlueOS") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "COUI KMP by suqi8",
                        summary = "ColorOS 17 Compose UI & Monet engine (v2.1.0)",
                        onClick = { onOpenUrl("https://github.com/suqi8/coui") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "Google Filament & gltfio",
                        summary = "Real-time GLB skinning & translucent renderer",
                        onClick = { onOpenUrl("https://github.com/google/filament") },
                    )
                }
                item {
                    ArrowPreference(
                        title = "BA Companion",
                        summary = "By Rizqing (rizqingmy/blueos-chibi-coui)",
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
                            "Custom photo active • Tap to change"
                        } else {
                            "Pick any photo from your Gallery"
                        },
                        onClick = onPickBanner,
                    )
                }
                if (config.aboutBannerPath.isNotEmpty()) {
                    item {
                        ArrowPreference(
                            title = "Reset to Default Banner",
                            summary = "Restore gradient banner",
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
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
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

@Composable
private fun CollapsibleSectionHeader(
    title: String,
    countBadge: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "sec_chev",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle() }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = COUITheme.colorScheme.primary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(COUITheme.colorScheme.primary.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = countBadge,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = COUITheme.colorScheme.primary,
                )
            }
            Text(
                text = "⌄",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRot },
            )
        }
    }
}

@Composable
private fun TwoColToggleTile(
    icon: String,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val primary = COUITheme.colorScheme.primary
    val bg = if (checked) primary.copy(alpha = 0.22f) else Color(0x1CFFFFFF)
    val borderCol = if (checked) primary.copy(alpha = 0.6f) else Color(0x22FFFFFF)
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(20.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = icon, fontSize = 18.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                color = COUITheme.colorScheme.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (checked) "ON" else "OFF",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (checked) primary else COUITheme.colorScheme.labelSecondary,
            )
        }
    }
}

@Composable
private fun CompactActionTile(
    icon: String,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = COUITheme.colorScheme.primary
    val bg = if (active) primary.copy(alpha = 0.16f) else Color(0x18FFFFFF)
    val borderCol = if (active) primary.copy(alpha = 0.45f) else Color(0x20FFFFFF)
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = icon, fontSize = 17.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.labelPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = if (active) primary else COUITheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
