package com.kerymov.ui_room.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest

private const val SCRAMBLE_IMAGE_ASPECT_RATIO = 4f / 3f
private val svgDecoderFactory = SvgDecoder.Factory()

@Composable
fun ScrambleImage(
    svg: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .requiredSizeIn(minWidth = 92.dp, minHeight = 69.dp)
            .aspectRatio(SCRAMBLE_IMAGE_ASPECT_RATIO)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        if (!svg.isNullOrBlank()) {
            val imageRequest = remember(svg, context) {
                ImageRequest.Builder(context)
                    .data(svg.toByteArray(Charsets.UTF_8))
                    .memoryCacheKey("scramble_svg_${svg.length}_${svg.hashCode()}")
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .decoderFactory(svgDecoderFactory)
                    .crossfade(false)
                    .build()
            }

            AsyncImage(
                model = imageRequest,
                contentDescription = "Scramble preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
