package com.rizqing.blueoschibi.ui

import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import io.github.suqi8.coui.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.rizqing.blueoschibi.data.AppLogger
import com.rizqing.blueoschibi.overlay.ImeStateBridge

private val LOG_TAGS = listOf("ALL", "TOUCH", "OTA", "FILAMENT", "IME", "REACTION", "CRASH")

@Composable
fun BugReportLogDialog(
    isBm: Boolean,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val allLogs by AppLogger.entriesFlow.collectAsState()
    var selectedTag by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    val summary = remember(allLogs.size, refreshTick) { AppLogger.buildDeviceSummary(ctx) }
    val touchDiag = remember(allLogs.size, refreshTick) { AppLogger.buildTouchDiagnostics(ctx) }

    val filtered = remember(allLogs, selectedTag, searchQuery, refreshTick) {
        val tagFiltered = if (selectedTag == "ALL") {
            allLogs
        } else {
            allLogs.filter { it.tag.equals(selectedTag, ignoreCase = true) }
        }
        val q = searchQuery.trim()
        val searched = if (q.isEmpty()) {
            tagFiltered
        } else {
            tagFiltered.filter {
                it.message.contains(q, ignoreCase = true) ||
                    it.tag.contains(q, ignoreCase = true) ||
                    it.level.name.contains(q, ignoreCase = true)
            }
        }
        searched.asReversed()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val view = LocalView.current
        SideEffect {
            val win = (view.parent as? DialogWindowProvider)?.window
            if (win != null) {
                win.setDimAmount(0.6f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    win.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    win.attributes = win.attributes.apply {
                        blurBehindRadius = 40
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xEB14141A))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(26.dp))
                .padding(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBm) "Laporan & Log Ralat" else "Bug Report & Logs",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "${allLogs.size} entries • IME source: ${ImeStateBridge.lastSource}",
                        fontSize = 11.5.sp,
                        color = Color(0xFFA8B0C2),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF283A5E))
                            .clickable {
                                AppLogger.refresh()
                                refreshTick++
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (isBm) "Segar" else "Refresh",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF8AD8FF),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x26FFFFFF))
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (isBm) "Tutup" else "Close",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Device & App Summary Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x18FFFFFF))
                    .border(0.8.dp, Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SummaryLine("Device", "${summary.deviceModel} • Android ${summary.androidVersion} (API ${summary.sdkInt})")
                SummaryLine("App", "v${summary.appVersion} (Build ${summary.buildCode})")
                SummaryLine(
                    "Active Chibis",
                    if (summary.activeChibis.isEmpty()) "None" else summary.activeChibis.joinToString(", "),
                )
                SummaryLine(
                    "Status",
                    "Backend=${com.rizqing.blueoschibi.overlay.ChibiOverlayService.activeGraphicsBackend} • Overlay=${if (summary.overlayEnabled) "ON" else "OFF"} • A11y=${summary.accessibilityEnabled}",
                )
                SummaryLine(
                    "Touch",
                    "Alpha=${String.format(java.util.Locale.US, "%.2f", touchDiag.currentOverlayAlpha)} (max=${String.format(java.util.Locale.US, "%.2f", touchDiag.maximumObscuringOpacityForTouch)}) • Lock=${touchDiag.lockTouchThrough}",
                )
            }

            Spacer(Modifier.height(10.dp))

            // Quick Search Box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x16FFFFFF))
                    .border(0.8.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("🔍", fontSize = 12.sp)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = if (isBm) "Cari log..." else "Filter logs by keyword...",
                            fontSize = 12.sp,
                            color = Color(0xFF8E97AD),
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 12.sp, color = Color.White),
                        cursorBrush = SolidColor(Color(0xFF4F8DFF)),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Text(
                        text = "✕",
                        fontSize = 12.sp,
                        color = Color(0xFFA8B0C2),
                        modifier = Modifier.clickable { searchQuery = "" },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Filterable Tag Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LOG_TAGS.forEach { tag ->
                    val active = selectedTag == tag
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) Color(0xFF4F8DFF) else Color(0x1EFFFFFF))
                            .clickable { selectedTag = tag }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = tag,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = Color.White,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Log Column Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(Color(0x22FFFFFF))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("Time", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9BA5BA), modifier = Modifier.width(68.dp))
                Text("Lvl", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9BA5BA), modifier = Modifier.width(48.dp))
                Text("Tag", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9BA5BA), modifier = Modifier.width(58.dp))
                Text("Message", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9BA5BA), modifier = Modifier.weight(1f))
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 170.dp, max = 250.dp)
                    .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                    .background(Color(0x10FFFFFF))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = if (isBm) "Tiada log direkodkan lagi." else "No log entries recorded yet.",
                            fontSize = 12.sp,
                            color = Color(0xFF8B93A8),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                } else {
                    items(filtered) { entry ->
                        val (badgeBg, badgeText) = when (entry.level) {
                            AppLogger.Level.INFO -> Color(0x2B3B82F6) to Color(0xFF60A5FA)
                            AppLogger.Level.WARN -> Color(0x2BF59E0B) to Color(0xFFFBBF24)
                            AppLogger.Level.ERROR, AppLogger.Level.CRASH -> Color(0x33EF4444) to Color(0xFFF87171)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = entry.formattedTime,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF8E97AD),
                                modifier = Modifier.width(68.dp),
                                maxLines = 1,
                            )
                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .padding(end = 4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(badgeBg)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = entry.level.name,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = badgeText,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Text(
                                text = entry.tag,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = badgeText,
                                modifier = Modifier.width(58.dp),
                                maxLines = 1,
                            )
                            Text(
                                text = entry.message,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFE7EAF2),
                                modifier = Modifier.weight(1f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Export / Copy / Clear Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogActionButton(
                    label = "Export .TXT",
                    bg = Color(0xFF3E7BFA),
                    modifier = Modifier.weight(1f),
                ) {
                    AppLogger.exportAndShare(ctx, asJson = false)
                }
                LogActionButton(
                    label = "Export .JSON",
                    bg = Color(0xFF6C5CE7),
                    modifier = Modifier.weight(1f),
                ) {
                    AppLogger.exportAndShare(ctx, asJson = true)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogActionButton(
                    label = if (isBm) "Salin" else "Copy",
                    bg = Color(0x28FFFFFF),
                    modifier = Modifier.weight(1f),
                ) {
                    AppLogger.copyTxtReportToClipboard(ctx)
                    Toast.makeText(
                        ctx,
                        if (isBm) "Laporan disalin ke papan keratan" else "Bug report copied to clipboard",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                LogActionButton(
                    label = if (isBm) "Padam" else "Clear",
                    bg = Color(0x33FF5A5F),
                    modifier = Modifier.weight(1f),
                ) {
                    AppLogger.clear()
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "$label: ",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF9BA5BA),
        )
        Text(
            text = value,
            fontSize = 11.sp,
            color = Color(0xFFEAEFF8),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LogActionButton(
    label: String,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}
