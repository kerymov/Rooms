package com.kerymov.ui_core.utils

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.defaultBottomSheetPadding() = this.padding(
    bottom = WindowInsets.statusBars
        .only(WindowInsetsSides.Top)
        .asPaddingValues()
        .calculateTopPadding()
)

@Composable
fun PaddingValues.toOuterScaffoldPadding(
    layoutDirection: LayoutDirection = LayoutDirection.Ltr
) = PaddingValues(
    top = 0.dp,
    bottom = this.calculateBottomPadding(),
    start = this.calculateStartPadding(layoutDirection = layoutDirection),
    end = this.calculateEndPadding(layoutDirection = layoutDirection)
)

@Composable
fun PaddingValues.toInnerScaffoldPadding(
    layoutDirection: LayoutDirection = LayoutDirection.Ltr
) = PaddingValues(
    top = this.calculateTopPadding(),
    bottom = 0.dp,
    start = this.calculateStartPadding(layoutDirection = layoutDirection),
    end = this.calculateEndPadding(layoutDirection = layoutDirection)
)

enum class FadeSide {
    LEFT, RIGHT, BOTTOM, TOP
}

fun Modifier.fadingEdge(
    vararg sides: FadeSide,
    color: Color,
    width: Dp,
    isVisible: Boolean,
    spec: AnimationSpec<Dp>?
) = composed {
    require(width > 0.dp) { "Invalid fade width: Width must be greater than 0" }

    val animatedWidth = spec?.let {
        animateDpAsState(
            targetValue = if (isVisible) width else 0.dp,
            animationSpec = spec,
            label = "Fade width"
        ).value
    }

    drawWithContent {
        this@drawWithContent.drawContent()

        sides.forEach { side ->
            val staticWidth = if (isVisible) width.toPx() else 0f
            val widthPx = animatedWidth?.toPx() ?: staticWidth
            if (widthPx <= 0f || this.size.width <= 0f || this.size.height <= 0f) return@forEach

            val (start, end) = this.size.getFadeOffsets(side)

            val fraction = when (side) {
                FadeSide.LEFT, FadeSide.RIGHT -> (widthPx / this.size.width * 2).coerceIn(0.001f, 1f)
                FadeSide.BOTTOM, FadeSide.TOP -> (widthPx / this.size.height * 2).coerceIn(0.001f, 1f)
            }

            drawRect(
                brush = Brush.linearGradient(
                    0f to color,
                    fraction to Color.Transparent,
                    start = start,
                    end = end
                ),
                size = this.size
            )
        }
    }
}

private fun Size.getFadeOffsets(side: FadeSide): Pair<Offset, Offset> {
    return when (side) {
        FadeSide.LEFT -> Offset.Zero to Offset(width, 0f)
        FadeSide.RIGHT -> Offset(width, 0f) to Offset.Zero
        FadeSide.BOTTOM -> Offset(0f, height) to Offset.Zero
        FadeSide.TOP -> Offset.Zero to Offset(0f, height)
    }
}

fun Modifier.rightFadingEdge(
    color: Color,
    isVisible: Boolean = true,
    width: Dp = 16.dp,
    spec: AnimationSpec<Dp>? = null
) = fadingEdge(FadeSide.RIGHT, color = color, width = width, isVisible = isVisible, spec = spec)