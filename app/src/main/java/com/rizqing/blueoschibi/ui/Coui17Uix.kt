package com.rizqing.blueoschibi.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rizqing.blueoschibi.data.ChibiConfig
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme

@Composable
fun isCouiDark(config: ChibiConfig): Boolean = when (config.appearanceMode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun couiCanvasColor(config: ChibiConfig): Color =
    if (isCouiDark(config)) Color(0xFF000000) else Color(0xFFF3F5FA)

@Composable
fun couiCardSurface(config: ChibiConfig): Color =
    if (isCouiDark(config)) Color(0xFF16161A) else Color(0xCCFFFFFF)

@Composable
fun couiHairlineColor(config: ChibiConfig): Color =
    if (isCouiDark(config)) Color(0x14FFFFFF) else Color(0x16000000)

fun couiGlassBorderBrush(dark: Boolean): Brush = Brush.linearGradient(
    colors = if (dark) {
        listOf(Color(0x40FFFFFF), Color(0x10FFFFFF))
    } else {
        listOf(Color(0x99FFFFFF), Color(0x22FFFFFF))
    },
)

/**
 * Clean uniform ColorOS canvas backdrop without stray corner blur boxes.
 */
@Composable
fun CouiGlassBackdrop(
    config: ChibiConfig,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = couiCanvasColor(config)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg),
    ) {
        content()
    }
}

@Composable
fun Coui17SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp,
        color = COUITheme.colorScheme.labelSecondary,
        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp, top = 4.dp),
    )
}

@Composable
fun Coui17GroupedCard(
    config: ChibiConfig,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = isCouiDark(config)
    val shape = RoundedCornerShape(cornerRadius)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (dark) Modifier else Modifier.border(0.8.dp, couiGlassBorderBrush(false), shape)),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        colors = CardDefaults.defaultColors(color = couiCardSurface(config)),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun Coui17Hairline(config: ChibiConfig) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(0.5.dp)
            .background(couiHairlineColor(config)),
    )
}

@Composable
fun Coui17PillBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    val primary = COUITheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(primary.copy(alpha = 0.16f))
            .padding(horizontal = 11.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = primary,
        )
    }
}
