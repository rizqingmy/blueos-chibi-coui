package com.rizqing.blueoschibi.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import io.github.suqi8.coui.kmp.basic.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ImageCropDialog(
    uri: Uri,
    title: String,
    aspectRatio: Float = 1f,
    isCircleMask: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Bitmap) -> Unit,
) {
    val ctx = LocalContext.current
    var sourceBmp by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }

    LaunchedEffect(uri) {
        sourceBmp = withContext(Dispatchers.IO) {
            try {
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } catch (_: Throwable) {
                null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val view = LocalView.current
        SideEffect {
            val win = (view.parent as? DialogWindowProvider)?.window
            if (win != null) {
                win.setDimAmount(0.65f)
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
                .padding(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "Pinch to zoom • Drag to pan",
                        fontSize = 11.5.sp,
                        color = Color(0xFFA8B0C2),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x22FFFFFF))
                        .clickable {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio.coerceIn(0.8f, 1.8f))
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0B0C10))
                    .clipToBounds()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            val maxPanX = (boxSize.width * (nextScale - 1f)) * 0.65f + boxSize.width * 0.25f
                            val maxPanY = (boxSize.height * (nextScale - 1f)) * 0.65f + boxSize.height * 0.25f
                            offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = sourceBmp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            },
                    )
                } else {
                    Text("Loading image...", fontSize = 13.sp, color = Color(0xFF9BA5BA))
                }

                // Crop mask overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 14.dp.toPx()
                    val availW = size.width - pad * 2f
                    val availH = size.height - pad * 2f
                    val targetW: Float
                    val targetH: Float
                    if (availW / availH > aspectRatio) {
                        targetH = availH
                        targetW = targetH * aspectRatio
                    } else {
                        targetW = availW
                        targetH = targetW / aspectRatio
                    }
                    val left = (size.width - targetW) / 2f
                    val top = (size.height - targetH) / 2f
                    val cropRect = Rect(left, top, left + targetW, top + targetH)
                    val maskPath = Path().apply {
                        if (isCircleMask) {
                            addOval(cropRect)
                        } else {
                            addRoundRect(RoundRect(cropRect, CornerRadius(18.dp.toPx(), 18.dp.toPx())))
                        }
                    }
                    clipPath(maskPath, clipOp = ClipOp.Difference) {
                        drawRect(Color(0x99000000))
                    }
                    drawPath(
                        path = maskPath,
                        color = Color(0xCCFFFFFF),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x24FFFFFF))
                        .clickable { onDismiss() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF3E7BFA))
                        .clickable(enabled = sourceBmp != null) {
                            val bmp = sourceBmp ?: return@clickable
                            val cropped = renderCroppedBitmap(
                                src = bmp,
                                viewW = boxSize.width.toFloat(),
                                viewH = boxSize.height.toFloat(),
                                scale = scale,
                                offsetX = offsetX,
                                offsetY = offsetY,
                                aspectRatio = aspectRatio,
                            )
                            onConfirm(cropped)
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Crop & Save", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

private fun renderCroppedBitmap(
    src: Bitmap,
    viewW: Float,
    viewH: Float,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    aspectRatio: Float,
): Bitmap {
    val vw = max(1f, viewW)
    val vh = max(1f, viewH)
    // Match ContentScale.Crop base fit
    val baseScale = max(vw / src.width.toFloat(), vh / src.height.toFloat())
    val totalScale = baseScale * scale

    val drawnW = src.width * totalScale
    val drawnH = src.height * totalScale
    val imgLeft = (vw - drawnW) / 2f + offsetX
    val imgTop = (vh - drawnH) / 2f + offsetY

    val padRatio = 0.08f
    val availW = vw * (1f - padRatio * 2f)
    val availH = vh * (1f - padRatio * 2f)
    val cropW: Float
    val cropH: Float
    if (availW / availH > aspectRatio) {
        cropH = availH
        cropW = cropH * aspectRatio
    } else {
        cropW = availW
        cropH = cropW / aspectRatio
    }
    val cropLeft = (vw - cropW) / 2f
    val cropTop = (vh - cropH) / 2f

    val sx = ((cropLeft - imgLeft) / totalScale).roundToInt().coerceIn(0, max(0, src.width - 2))
    val sy = ((cropTop - imgTop) / totalScale).roundToInt().coerceIn(0, max(0, src.height - 2))
    val sw = (cropW / totalScale).roundToInt().coerceIn(2, src.width - sx)
    val sh = (cropH / totalScale).roundToInt().coerceIn(2, src.height - sy)

    val cropped = Bitmap.createBitmap(src, sx, sy, sw, sh)
    val maxOut = 1024
    return if (cropped.width > maxOut || cropped.height > maxOut) {
        val ratio = min(maxOut.toFloat() / cropped.width, maxOut.toFloat() / cropped.height)
        Bitmap.createScaledBitmap(
            cropped,
            (cropped.width * ratio).roundToInt().coerceAtLeast(1),
            (cropped.height * ratio).roundToInt().coerceAtLeast(1),
            true,
        )
    } else {
        cropped
    }
}
