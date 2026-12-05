package com.rizqing.blueoschibi.ui

import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.rizqing.blueoschibi.BuildConfig
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.OtaReleaseInfo
import com.rizqing.blueoschibi.data.RepoHelper
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SoftwareUpdateScreen(
    config: ChibiConfig,
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    BackHandler(enabled = true) { onClose() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastUpdatedText = remember {
        try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()).format(Date(info.lastUpdateTime))
        } catch (_: Exception) {
            "Unknown"
        }
    }

    var checking by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var changelogExpanded by remember { mutableStateOf(true) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloadedBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var showChangelogSheet by remember { mutableStateOf(false) }
    val otaPrefs = remember { context.getSharedPreferences("ota_cache", android.content.Context.MODE_PRIVATE) }
    var cachedTitle by remember {
        mutableStateOf(otaPrefs.getString("title", "BA Companion v${BuildConfig.VERSION_NAME}") ?: "BA Companion")
    }
    var cachedNotes by remember {
        mutableStateOf(
            otaPrefs.getString("notes", "Check GitHub Releases at rizqingmy/blueos-chibi-coui for full release notes.")
                ?: "Check GitHub Releases at rizqingmy/blueos-chibi-coui for full release notes.",
        )
    }

    val runCheck: () -> Unit = {
        if (!checking && !downloading) {
            checking = true
            errorMsg = null
            scope.launch {
                RepoHelper.checkLatestOta()
                    .onSuccess { rel ->
                        release = rel
                        errorMsg = null
                        if (rel != null) {
                            cachedTitle = "${rel.title} (${rel.tagName})"
                            cachedNotes = rel.notes.ifBlank { "Bug fixes and stability improvements." }
                            otaPrefs.edit().putString("title", cachedTitle).putString("notes", cachedNotes).apply()
                            RepoHelper.notifyUpdateIfNew(context, rel)
                        }
                    }
                    .onFailure { err ->
                        errorMsg = err.message ?: "Unable to reach GitHub"
                    }
                checking = false
            }
        }
    }

    LaunchedEffect(Unit) {
        RepoHelper.checkLatestOta()
            .onSuccess { rel ->
                release = rel
                errorMsg = null
            }
            .onFailure { err ->
                errorMsg = err.message ?: "Unable to reach GitHub"
            }
        checking = false
    }

    val primary = COUITheme.colorScheme.primary
    val secondary = COUITheme.colorScheme.secondaryContainer
    val pulse = rememberInfiniteTransition(label = "ota_pulse")
    val ring1 by pulse.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.58f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring1",
    )
    val ring1Alpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "ring1_a",
    )
    val ring2 by pulse.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.58f,
        animationSpec = infiniteRepeatable(tween(1300, delayMillis = 450, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring2",
    )
    val ring2Alpha by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1300, delayMillis = 450, easing = LinearEasing), RepeatMode.Restart),
        label = "ring2_a",
    )
    val shimmerX by pulse.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer",
    )

    val rel = release
    val updateAvailable = rel?.isUpdateAvailable == true
    val statusHeadline = when {
        checking -> "Checking for updates..."
        errorMsg != null -> "Check failed"
        updateAvailable -> "New Version Available"
        else -> "Official Version • Up to date"
    }

    CouiGlassBackdrop(config = config) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                SmallTopAppBar(
                    title = "Software Update",
                    subtitle = "BA Companion",
                    color = Color.Transparent,
                    actions = {
                        TextButton(
                            text = "Done",
                            onClick = onClose,
                        )
                    },
                )
            },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(couiCanvasColor(config))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (updateAvailable && rel != null) {
                    val ready = downloadedApk
                    TextButton(
                        text = when {
                            downloading -> "Downloading ${(progress * 100).toInt()}%..."
                            ready != null && ready.isFile -> "Install ${rel.tagName}"
                            rel.apkUrl.isNotBlank() -> "Download & Install"
                            else -> "Open GitHub Release"
                        },
                        onClick = {
                            if (downloading) return@TextButton
                            if (ready != null && ready.isFile) {
                                RepoHelper.launchApkInstaller(context, ready)
                            } else if (rel.apkUrl.isNotBlank()) {
                                downloading = true
                                progress = 0f
                                downloadedBytes = 0L
                                totalBytes = rel.apkSizeBytes
                                scope.launch {
                                    RepoHelper.downloadOtaApk(context, rel) { p, dl, tot ->
                                        progress = p
                                        downloadedBytes = dl
                                        if (tot > 0L) totalBytes = tot
                                    }.onSuccess { apk ->
                                        downloadedApk = apk
                                        RepoHelper.launchApkInstaller(context, apk)
                                    }.onFailure { err ->
                                        errorMsg = "Download failed: ${err.message}"
                                    }
                                    downloading = false
                                }
                            } else {
                                onOpenUrl(rel.htmlUrl)
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                    )
                } else {
                    TextButton(
                        text = if (checking) "Checking..." else "Check for Updates",
                        onClick = runCheck,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 26.dp),
                colors = CardDefaults.defaultColors(
                    color = couiCardSurface(config),
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checking) {
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .scale(ring1)
                                    .alpha(ring1Alpha)
                                    .clip(CircleShape)
                                    .background(primary),
                            )
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .scale(ring2)
                                    .alpha(ring2Alpha)
                                    .clip(CircleShape)
                                    .background(primary),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(primary.copy(alpha = 0.28f), secondary),
                                        start = if (checking) Offset(shimmerX, 0f) else Offset.Zero,
                                        end = if (checking) Offset(shimmerX + 240f, 240f) else Offset(240f, 240f),
                                    ),
                                )
                                .padding(4.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_launcher_art),
                                contentDescription = "BA Companion",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(20.dp)),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "BA Companion",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(primary.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} | Official",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = statusHeadline,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (updateAvailable) primary else COUITheme.colorScheme.labelSecondary,
                    )
                    if (errorMsg != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = errorMsg!!,
                            fontSize = 12.sp,
                            color = COUITheme.colorScheme.error,
                        )
                    }
                }
            }

            Coui17SectionHeader(title = "Version Details")
            Coui17GroupedCard(config = config) {
                ArrowPreference(
                    title = "Installed Version",
                    summary = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Tap for notes",
                    onClick = { showChangelogSheet = true },
                )
                Coui17Hairline(config = config)
                ArrowPreference(
                    title = "Update Channel",
                    summary = "GitHub Releases • rizqingmy/blueos-chibi-coui",
                    onClick = { onOpenUrl("https://github.com/rizqingmy/blueos-chibi-coui/releases") },
                )
                Coui17Hairline(config = config)
                ArrowPreference(
                    title = "Last Updated",
                    summary = "$lastUpdatedText • Tap for changelog",
                    onClick = { showChangelogSheet = true },
                )
            }

            if (showChangelogSheet) {
                val formattedNotes = remember(cachedNotes, release) {
                    val raw = release?.notes?.takeIf { it.isNotBlank() } ?: cachedNotes
                    raw.replace(Regex("(?m)^#{1,6}\\s*"), "• ")
                        .replace("**", "")
                        .replace("__", "")
                        .trim()
                }
                Dialog(
                    onDismissRequest = { showChangelogSheet = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    val view = LocalView.current
                    SideEffect {
                        val win = (view.parent as? DialogWindowProvider)?.window
                        if (win != null) {
                            win.setDimAmount(0.6f)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                win.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                                win.attributes = win.attributes.apply { blurBehindRadius = 40 }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color(0xEB14141A))
                            .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(26.dp))
                            .padding(20.dp),
                    ) {
                        Text(
                            text = release?.let { "${it.title} (${it.tagName})" } ?: cachedTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Installed: v${BuildConfig.VERSION_NAME} • Updated $lastUpdatedText",
                            fontSize = 11.5.sp,
                            color = Color(0xFFA8B0C2),
                        )
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = formattedNotes,
                                fontSize = 13.sp,
                                color = Color(0xFFE7EAF2),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x24FFFFFF))
                                    .clickable {
                                        onOpenUrl("https://github.com/rizqingmy/blueos-chibi-coui/releases")
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("GitHub Releases", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF3E7BFA))
                                    .clickable { showChangelogSheet = false }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Done", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }

            if (updateAvailable && rel != null) {
                val cleanNotes = remember(rel.notes) {
                    rel.notes
                        .replace(Regex("(?m)^#{1,6}\\s*"), "")
                        .replace("**", "")
                        .replace("__", "")
                        .trim()
                        .ifBlank { "Bug fixes and stability improvements." }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    insideMargin = PaddingValues(18.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { changelogExpanded = !changelogExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${rel.title} (${rel.tagName})",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            val sizeLabel = if (rel.apkSizeBytes > 0L) {
                                String.format("%.1f MB • ", rel.apkSizeBytes / (1024f * 1024f))
                            } else {
                                ""
                            }
                            Text(
                                text = "${sizeLabel}${if (changelogExpanded) "Tap to collapse" else "Tap to expand"}",
                                fontSize = 12.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }

                    AnimatedVisibility(visible = changelogExpanded) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            Text(
                                text = cleanNotes,
                                fontSize = 13.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }
                }
            }

            if (downloading) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    insideMargin = PaddingValues(16.dp),
                    colors = CardDefaults.defaultColors(color = couiCardSurface(config)),
                ) {
                    val dlMb = String.format(Locale.US, "%.1f MB", downloadedBytes / (1024f * 1024f))
                    val totMb = if (totalBytes > 0L) {
                        String.format(Locale.US, " / %.1f MB", totalBytes / (1024f * 1024f))
                    } else {
                        ""
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Downloading update...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = "$dlMb$totMb (${(progress * 100).toInt()}%)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x24FFFFFF)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(primary),
                        )
                    }
                }
            }
        }
    }
    }
}
