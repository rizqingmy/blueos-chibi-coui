package com.rizqing.blueoschibi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rizqing.blueoschibi.R
import com.rizqing.blueoschibi.data.ChibiConfig
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.data.ChibiStrings
import com.rizqing.blueoschibi.overlay.ImeStateBridge
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    config: ChibiConfig,
    onConfigChange: (ChibiConfig) -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 4 })
    val bm = ChibiStrings.isMalay(config.languageMode)

    var nameInput by remember(config.userName) {
        mutableStateOf(if (config.userName == "Sensei") "" else config.userName)
    }

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotif by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasBattery by remember {
        val pm = context.getSystemService(PowerManager::class.java)
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlay = Settings.canDrawOverlays(context)
                hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                val pm = context.getSystemService(PowerManager::class.java)
                hasBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotif = granted
    }

    val completeOnboarding: () -> Unit = {
        val finalName = nameInput.trim().ifBlank { "Sensei" }
        val updated = ChibiPrefs.update(context) {
            it.copy(
                userName = finalName,
                hasCompletedOnboarding = true,
            )
        }
        onConfigChange(updated)
        onFinished()
    }

    Scaffold(
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(COUITheme.colorScheme.background)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    repeat(4) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) {
                                        COUITheme.colorScheme.primary
                                    } else {
                                        COUITheme.colorScheme.secondaryContainer
                                    },
                                ),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pagerState.currentPage > 0) {
                        TextButton(
                            text = if (bm) "Kembali" else "Back",
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        TextButton(
                            text = if (bm) "Langkau" else "Skip",
                            onClick = completeOnboarding,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        text = when {
                            pagerState.currentPage == 3 -> if (bm) "Selesai" else "Finish"
                            else -> if (bm) "Seterusnya" else "Next"
                        },
                        onClick = {
                            if (pagerState.currentPage < 3) {
                                if (pagerState.currentPage == 1) {
                                    val updated = ChibiPrefs.update(context) {
                                        it.copy(userName = nameInput.trim().ifBlank { "Sensei" })
                                    }
                                    onConfigChange(updated)
                                }
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            } else {
                                completeOnboarding()
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) { page ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (page) {
                    0 -> {
                        Spacer(Modifier.height(18.dp))
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_art),
                            contentDescription = "BA Companion",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(110.dp)
                                .clip(RoundedCornerShape(30.dp)),
                        )
                        Text(
                            text = if (bm) "Selamat Datang ke BA Companion" else "Welcome to BA Companion",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = if (bm) {
                                "Teman chibi 3D interaktif yang hidup di skrin utama & pentas telefon anda."
                            } else {
                                "Interactive 3D chibi companions living right on your Stage & home screen."
                            },
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = if (bm) "Pilih Bahasa / Choose Language" else "Choose Language / Pilih Bahasa",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Chip(
                                    selected = config.languageMode == 0,
                                    onClick = { onConfigChange(ChibiPrefs.update(context) { it.copy(languageMode = 0) }) },
                                    label = "Auto",
                                )
                                Chip(
                                    selected = config.languageMode == 1,
                                    onClick = { onConfigChange(ChibiPrefs.update(context) { it.copy(languageMode = 1) }) },
                                    label = "English",
                                )
                                Chip(
                                    selected = config.languageMode == 2,
                                    onClick = { onConfigChange(ChibiPrefs.update(context) { it.copy(languageMode = 2) }) },
                                    label = "Bahasa Melayu",
                                )
                            }
                        }
                    }

                    1 -> {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (bm) "Siapakah Nama Anda?" else "What Should Chibis Call You?",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = if (bm) {
                                "Chibi akan menyapa dan berterima kasih menggunakan nama anda (lalai: Sensei)."
                            } else {
                                "Chibis will greet and thank you by name (defaults to Sensei if blank)."
                            },
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            TextField(
                                value = nameInput,
                                onValueChange = { nameInput = it },
                                label = if (bm) "Nama Anda (cth: Rizqing)" else "Your Name (e.g. Sensei)",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                showClearButton = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val previewCfg = config.copy(userName = nameInput.trim().ifBlank { "Sensei" })
                        val previewLine = remember(previewCfg.userName, previewCfg.languageMode) {
                            ChibiStrings.appreciationLine(previewCfg)
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.secondaryContainer),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = if (bm) "Pratonton Bualan Chibi:" else "Live Speech Bubble Preview:",
                                fontSize = 11.5.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "\"$previewLine\"",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                        }
                    }

                    2 -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (bm) "Persediaan Kebenaran" else "Permissions Setup",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = if (bm) {
                                "Berikan kebenaran berikut supaya chibi terapung lancar dan tidak dimatikan sistem."
                            } else {
                                "Grant these permissions so chibis float smoothly and stay alive in the background."
                            },
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            color = COUITheme.colorScheme.labelSecondary,
                        )

                        PermissionCheckCard(
                            title = if (bm) "Paparan Di Atas Aplikasi Lain" else "Display Over Other Apps",
                            subtitle = if (bm) "Diperlukan untuk chibi terapung di skrin utama" else "Required for floating chibis on your home screen",
                            granted = hasOverlay,
                            bm = bm,
                            onGrant = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                        )

                        PermissionCheckCard(
                            title = if (bm) "Notifikasi" else "Notifications",
                            subtitle = if (bm) "Untuk butang Hentikan & notifikasi kemas kini" else "For Stop Overlay action & update notifications",
                            granted = hasNotif,
                            bm = bm,
                            onGrant = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                        )

                        PermissionCheckCard(
                            title = if (bm) "Kekal Aktif di Latar Belakang" else "Keep Running in Background",
                            subtitle = if (bm) "Matikan pengoptimuman bateri" else "Disable battery optimization so overlay stays alive",
                            granted = hasBattery,
                            bm = bm,
                            onGrant = {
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
                        )

                        // Accessibility Setup & Restricted Settings Helper
                        val a11yGranted = remember(hasOverlay, hasBattery) { ImeStateBridge.isEnabled(context) }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = if (bm) "Pengesanan Papan Kekunci & Media Sosial (Kebolehcapaian)" else "Keyboard Jump & Social Reminders (Accessibility)",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (bm) {
                                    "Pilihan tanpa root: Aktifkan Kebolehcapaian untuk lompatan papan kekunci & peringatan media sosial.\nTersekat pada 'Tetapan Terhad'? Info Aplikasi → Menu 3 titik (⋮) → Benarkan tetapan terhad → Kebolehcapaian → Aplikasi dimuat turun → BA Companion."
                                } else {
                                    "Optional (No Root): Enable Accessibility so chibis hop above the keyboard & react to social apps.\nStuck on 'Restricted setting'? App Info → 3-dot menu (⋮) → Allow restricted settings → Accessibility → Downloaded apps → BA Companion."
                                },
                                fontSize = 12.5.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    text = if (bm) "Info Aplikasi" else "Open App Info",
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
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = if (a11yGranted) {
                                        if (bm) "Aktif ✓" else "Active ✓"
                                    } else {
                                        if (bm) "Kebolehcapaian" else "Accessibility"
                                    },
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        } catch (_: Exception) {
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    else -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (bm) "Panduan Interaktif" else "Interactive Tutorial",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        AnimatedDragTapDemoCard(bm = bm)
                        AnimatedDownloadGuideCard(bm = bm)
                        AnimatedReactionsPreviewCard(bm = bm)
                        TutorialGuideCard(
                            title = if (bm) "4. Butang Hentikan Kecemasan" else "4. Stop Overlay Anytime",
                            body = if (bm) {
                                "Tarik panel notifikasi dan tekan \"Hentikan\" pada bila-bila masa untuk mematikan overlay serta-merta."
                            } else {
                                "Pull down the notification shade and tap \"Stop Overlay\" anytime to immediately remove all floating chibis."
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCheckCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    bm: Boolean,
    onGrant: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
            Spacer(Modifier.width(10.dp))
            TextButton(
                text = if (granted) (if (bm) "Dibenarkan" else "Granted") else (if (bm) "Benarkan" else "Grant"),
                onClick = onGrant,
                colors = if (granted) ButtonDefaults.textButtonColors() else ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun TutorialGuideCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = body,
            fontSize = 13.sp,
            color = COUITheme.colorScheme.labelSecondary,
        )
    }
}

@Composable
private fun AnimatedDragTapDemoCard(bm: Boolean) {
    val inf = rememberInfiniteTransition(label = "drag_tap_demo")
    val hopY by inf.animateFloat(
        initialValue = 0f,
        targetValue = -16f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "hop",
    )
    val ripple by inf.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "ripple",
    )
    val rippleAlpha by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "ripple_a",
    )
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 104.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(COUITheme.colorScheme.secondaryContainer)
                    .border(1.5.dp, COUITheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .scale(ripple)
                        .alpha(rippleAlpha)
                        .clip(CircleShape)
                        .background(COUITheme.colorScheme.primary),
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.offset(y = hopY.dp),
                ) {
                    Text("Hi~ 💙", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.primary)
                    Text("🐾", fontSize = 22.sp)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (bm) "1. Seret, Ketik & Usap Chibi" else "1. Drag, Tap & Headpat",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (bm) {
                        "Ketik sekali untuk sapaan, dua kali untuk menari, usap kepala untuk hati, atau pegang & seret ke mana-mana."
                    } else {
                        "Single-tap to say hi, double-tap to dance, stroke their head for hearts, or hold & drag anywhere."
                    },
                    fontSize = 12.5.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
        }
    }
}

@Composable
private fun AnimatedDownloadGuideCard(bm: Boolean) {
    val inf = rememberInfiniteTransition(label = "dl_guide")
    val stepFloat by inf.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "dl_step",
    )
    val activeStep = stepFloat.toInt().coerceIn(0, 3)
    val steps = listOf("Chibis Tab", "BlueArchiveModels", "Download", "Toggle ON")
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Text(
            text = if (bm) "2. Muat Turun Watak Baharu" else "2. Download New Characters",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            steps.forEachIndexed { idx, label ->
                val active = idx == activeStep
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (active) COUITheme.colorScheme.primary else COUITheme.colorScheme.secondaryContainer,
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 9.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else COUITheme.colorScheme.labelSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (bm) {
                "Sehingga 5 watak aktif serentak, atau import fail .glb / .zip tempatan."
            } else {
                "Run up to 5 active chibis at once, or import your own local .glb / .zip files."
            },
            fontSize = 12.5.sp,
            color = COUITheme.colorScheme.labelSecondary,
        )
    }
}

@Composable
private fun AnimatedReactionsPreviewCard(bm: Boolean) {
    val inf = rememberInfiniteTransition(label = "react_prev")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "react_idx",
    )
    val active = pulse.toInt().coerceIn(0, 3)
    val icons = listOf("♪" to "Music", "⚡" to "Charging", "🔇" to "Silent", "💫" to "Shake")
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Text(
            text = if (bm) "3. Reaksi Sistem & Giroskop" else "3. Live System & Gyro Reactions",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            icons.forEachIndexed { idx, (glyph, name) ->
                val isFocused = idx == active
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        scaleX = if (isFocused) 1.18f else 0.94f
                        scaleY = if (isFocused) 1.18f else 0.94f
                        alpha = if (isFocused) 1f else 0.6f
                    },
                ) {
                    Text(glyph, fontSize = 22.sp)
                    Text(name, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.labelSecondary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (bm) {
                "Bertindak balas pada muzik, pengecas, rakaman, pemasa, dan goncangan telefon!"
            } else {
                "Reacts live to music, charging targets, recording, timers, and phone shakes!"
            },
            fontSize = 12.5.sp,
            color = COUITheme.colorScheme.labelSecondary,
        )
    }
}
