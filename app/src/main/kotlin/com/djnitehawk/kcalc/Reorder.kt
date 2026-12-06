package com.djnitehawk.kcalc

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Drag to reorder [items], laid out as rows [gap] apart in a column scrolled by [scroll]: the dragged row, its offset
 * from its slot, and how far the finger has moved. Rows are told apart by [key]. Build it with [rememberReorderState];
 * each row takes [reorderable], and its [ReorderHandle] starts the drag.
 */
internal class ReorderState<T>(
    private val items: MutableList<T>,
    private val key: (T) -> String,
    private val scroll: ScrollState,
    private val gap: Float,
    private val autoScrollStep: Float,
) {
    var draggingId by mutableStateOf<String?>(null)
        private set
    var dragOffset by mutableFloatStateOf(0f)
        private set
    private var fingerMoved by mutableFloatStateOf(0f)
    val rowHeights = mutableMapOf<String, Int>()

    fun start(id: String) {
        draggingId = id
        dragOffset = 0f
        fingerMoved = 0f
    }

    fun stop() {
        draggingId = null
    }

    fun moveFinger(delta: Float) {
        fingerMoved += delta
        dragBy(delta)
    }

    // Swaps the dragged row with a neighbor once it is halfway past it, keeping it under the finger.
    private fun dragBy(delta: Float) {
        dragOffset += delta
        val i = items.indexOfFirst { key(it) == draggingId }
        if (i < 0) return
        val below = items.getOrNull(i + 1)?.let { (rowHeights[key(it)] ?: 0) + gap }
        val above = items.getOrNull(i - 1)?.let { (rowHeights[key(it)] ?: 0) + gap }
        if (below != null && dragOffset > below / 2) {
            items.add(i + 1, items.removeAt(i))
            dragOffset -= below
        } else if (above != null && dragOffset < -above / 2) {
            items.add(i - 1, items.removeAt(i))
            dragOffset += above
        }
    }

    // Scrolls while the dragged row [id] is pushed past an edge of the list, so it can reach rows out of view. Waits
    // for the finger to move that way, so grabbing a partly hidden row doesn't scroll on its own.
    suspend fun autoScroll(id: String) {
        while (true) {
            val index = items.indexOfFirst { key(it) == id }
            if (index < 0) break
            val top = items.take(index).sumOf { rowHeights[key(it)] ?: 0 } + gap * index + dragOffset - scroll.value
            val bottom = top + (rowHeights[id] ?: 0)
            val viewport = scroll.viewportSize
            val step = when {
                top < 0 && bottom <= viewport && fingerMoved < 0 -> -autoScrollStep
                bottom > viewport && top >= 0 && fingerMoved > 0 -> autoScrollStep
                else -> 0f
            }
            if (step != 0f) dragBy(scroll.scrollBy(step))
            withFrameNanos { }
        }
    }
}

/** A [ReorderState] for [items], whose rows are [gap] apart in a column scrolled by [scroll]; also runs its auto-scroll. */
@Composable
internal fun <T> rememberReorderState(items: MutableList<T>, scroll: ScrollState, gap: Dp, key: (T) -> String): ReorderState<T> {
    val density = LocalDensity.current
    val state = remember(items, scroll, density, gap) {
        with(density) { ReorderState(items, key, scroll, gap.toPx(), 4.dp.toPx()) }
    }
    LaunchedEffect(state, state.draggingId) {
        state.autoScroll(state.draggingId ?: return@LaunchedEffect)
    }
    return state
}

/** A row's place in [state]'s list: measured for the swaps, lifted above the others and following the finger while dragged. */
internal fun Modifier.reorderable(state: ReorderState<*>, id: String) = this
    .onSizeChanged { state.rowHeights[id] = it.height }
    .zIndex(if (id == state.draggingId) 1f else 0f)
    .graphicsLayer { translationY = if (id == state.draggingId) state.dragOffset else 0f }

/**
 * The handle that drags row [id]. Narrow, so the row's content gets the room, with the dots pushed to the right edge.
 * The glyph's dots end 7dp inside its 24dp box, so centered in 16dp they'd end 3dp short.
 */
@Composable
internal fun ReorderHandle(state: ReorderState<*>, id: String) {
    Box(
        Modifier
            .size(width = 16.dp, height = 40.dp)
            .pointerInput(state, id) {
                detectVerticalDragGestures(
                    onDragStart = { state.start(id) },
                    onDragEnd = { state.stop() },
                    onDragCancel = { state.stop() },
                ) { change, delta ->
                    change.consume()
                    state.moveFinger(delta)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_drag_indicator),
            contentDescription = "Drag to reorder",
            // Full size, overflowing the narrow box rather than shrunk into it.
            Modifier
                .offset(x = 3.dp)
                .requiredSize(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
