package com.example.mymusic

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong
import kotlin.math.roundToInt

@Composable internal fun MiniProgressRail(clock: PlaybackClock) {
    val color = accent
    val trackColor = white.copy(alpha = .08f)
    Spacer(Modifier.fillMaxWidth().height(2.dp).drawWithCache {
        val width = size.width.roundToInt()
        val pixels = derivedStateOf(structuralEqualityPolicy()) { progressPixels(clock.position, clock.duration, width) }
        onDrawBehind {
            drawRect(trackColor)
            drawRect(color, size = Size(pixels.value.toFloat(), size.height))
        }
    })
}

@Composable internal fun PlaybackSeekBar(clock: PlaybackClock, trackId: Long, enabled: Boolean, onSeek: (Long) -> Unit, tint: Color) {
    val scrub = remember(trackId) { mutableStateOf<Float?>(null) }
    val total = clock.duration.coerceAtLeast(1L).toFloat()
    val inactive = muted.copy(alpha = .35f)
    Column {
        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
            Spacer(Modifier.matchParentSize().drawWithCache {
                val inset = 9.dp.toPx()
                val width = (size.width - inset * 2).coerceAtLeast(0f)
                val heights = FloatArray(56) { index ->
                    (5f + 15f * kotlin.math.abs(kotlin.math.sin(index * .67f + trackId % 23)) *
                        (.4f + .6f * kotlin.math.abs(kotlin.math.sin(index * .19f)))).dp.toPx()
                }
                val playbackPixels = derivedStateOf(structuralEqualityPolicy()) {
                    progressPixels(clock.position, clock.duration, width.roundToInt())
                }
                onDrawBehind {
                    val fraction = (scrub.value?.div(total) ?: (playbackPixels.value / width.coerceAtLeast(1f))).coerceIn(0f, 1f)
                    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                    val origin = Offset(if (rtl) size.width - inset else inset, center.y)
                    val end = Offset(if (rtl) inset else size.width - inset, center.y)
                    val thumb = Offset(origin.x + (end.x - origin.x) * fraction, center.y)
                    heights.forEachIndexed { index, height ->
                        val progress = index.toFloat() / heights.lastIndex
                        val x = origin.x + (end.x - origin.x) * progress
                        drawLine(if (progress <= fraction) tint else inactive, Offset(x, center.y - height / 2),
                            Offset(x, center.y + height / 2), 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                    drawCircle(tint, 7.dp.toPx(), thumb)
                    drawCircle(Color.White, 2.5.dp.toPx(), thumb)
                }
            })
            SeekInput(clock, scrub, total, enabled, onSeek)
        }
        PlaybackTimeLabels(clock, scrub)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SeekInput(clock: PlaybackClock, scrub: MutableState<Float?>, total: Float,
    enabled: Boolean, onSeek: (Long) -> Unit) {
    val seconds by remember(clock) { derivedStateOf { clock.position / 1000 } }
    Slider(value = scrub.value ?: (seconds * 1000).toFloat().coerceIn(0f, total),
        onValueChange = { scrub.value = it },
        onValueChangeFinished = { scrub.value?.let { onSeek(it.roundToLong()) }; scrub.value = null },
        valueRange = 0f..total, modifier = Modifier.fillMaxWidth(), enabled = enabled && clock.duration > 0,
        thumb = { Spacer(Modifier.size(18.dp)) },
        track = { Spacer(Modifier.fillMaxWidth().height(28.dp)) })
}

@Composable private fun PlaybackTimeLabels(clock: PlaybackClock, scrub: State<Float?>) {
    val seconds by remember(clock) { derivedStateOf { clock.position / 1000 } }
    Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(scrub.value?.roundToLong() ?: seconds * 1000), color = muted, fontSize = 11.sp)
        Text(formatTime(clock.duration), color = muted, fontSize = 11.sp)
    }
}
