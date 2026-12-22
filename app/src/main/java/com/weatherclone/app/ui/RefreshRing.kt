package com.weatherclone.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.weatherclone.app.data.Place
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Pull down on [content] to reload the weather for [place], with a ring animation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RingRefresh(vm: WeatherViewModel, place: Place, content: @Composable () -> Unit) {
    var refreshing by remember(place.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberPullToRefreshState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            if (!refreshing) {
                refreshing = true
                scope.launch {
                    try {
                        coroutineScope {
                            launch { delay(1500) } // keep the ring visible long enough to see
                            reload(vm, place)
                        }
                    } finally {
                        refreshing = false
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        state = state,
        indicator = {
            RefreshRing(
                refreshing = refreshing,
                pulled = { state.distanceFraction },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = top + 3.dp).size(28.dp),
            )
        },
    ) { content() }
}

/** Starts a fresh download and waits until it succeeds or fails (30 seconds at most). */
private suspend fun reload(vm: WeatherViewModel, place: Place) {
    val before = vm.weather[place.id]?.fetchedAt
    vm.failed.remove(place.id)
    vm.load(place, force = true)
    withTimeoutOrNull(30_000L) {
        snapshotFlow { vm.failed[place.id] == true || vm.weather[place.id]?.fetchedAt != before }.first { it }
    }
}

private val ringEase = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

@Composable
private fun RefreshRing(refreshing: Boolean, pulled: () -> Float, modifier: Modifier) {
    val visible by remember(refreshing) { derivedStateOf { refreshing || pulled() > 0f } }
    if (!visible) return

    val spin = rememberInfiniteTransition(label = "ring")
    val turn by spin.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2000, easing = LinearEasing)), label = "turn",
    )
    val phase by spin.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1500, easing = LinearEasing)), label = "stretch",
    )

    Canvas(modifier) {
        val pull = pulled().coerceIn(0f, 1f)
        val stroke = size.minDimension * 5f / 40f
        // Start and length of the line, in percent of the circle.
        val start: Float
        val length: Float
        if (!refreshing) {
            start = 0f
            length = 75f * pull
        } else if (phase < 0.5f) {
            val e = ringEase.transform(phase * 2f)
            start = 25f * e
            length = 75f * e
        } else {
            val e = ringEase.transform(phase * 2f - 1f)
            start = 25f + 75f * e
            length = 75f - 74f * e
        }
        drawArc(
            color = Color.White.copy(alpha = if (refreshing) 1f else pull),
            startAngle = start * 3.6f + (if (refreshing) turn else 0f),
            sweepAngle = (length * 3.6f).coerceAtLeast(0.1f),
            useCenter = false,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
