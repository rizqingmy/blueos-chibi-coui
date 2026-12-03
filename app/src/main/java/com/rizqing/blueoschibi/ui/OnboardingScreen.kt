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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
                    }

                    else -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (bm) "Panduan Ringkas" else "Quick Tutorial",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        TutorialGuideCard(
                            title = if (bm) "1. Muat Turun Watak Baharu" else "1. Download New Characters",
                            body = if (bm) {
                                "Buka tab Chibi → ketik Browse BlueArchiveModels (GitHub) → cari dan ketik mana-mana watak untuk muat turun → aktifkan suis (sehingga 5 aktif serentak), atau import fail .glb / .zip tempatan."
                            } else {
                                "Open the Chibis tab → tap Browse BlueArchiveModels (GitHub) → search and tap any character to download → toggle them ON (up to 5 active at once), or import local .glb / .zip files."
                            },
                        )
                        TutorialGuideCard(
                            title = if (bm) "2. Seret, Ketik & Usap Chibi" else "2. Drag, Tap & Headpat Chibis",
                            body = if (bm) {
                                "Ketik sekali untuk sapaan, ketik dua kali untuk menari, usap kepala untuk hati, atau pegang & seret ke mana-mana."
                            } else {
                                "Single-tap to say hi, double-tap to dance, stroke their head for hearts, or hold & drag them anywhere."
                            },
                        )
                        TutorialGuideCard(
                            title = if (bm) "3. Reaksi Sistem Automatik" else "3. Automatic System Reactions",
                            body = if (bm) {
                                "Chibi bertindak balas apabila anda mainkan muzik, aktifkan Mod Senyap, Mod Pesawat, cas bateri, sambung fon telinga, atau hidupkan lampu suluh!"
                            } else {
                                "Chibis react live to Music playback, Silent mode, Airplane mode, Charging & Low Battery, Headphones, Wi-Fi, and Flashlight!"
                            },
                        )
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
