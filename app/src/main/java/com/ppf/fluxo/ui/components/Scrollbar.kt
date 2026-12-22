package com.ppf.fluxo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Barra de desplazamiento vertical reutilizable para un `LazyColumn` (o cualquier lista que
 * use un [LazyListState]).
 *
 * Se dibuja superpuesta en el borde derecho del contenedor: el thumb ocupa una fracción del
 * alto proporcional a los elementos visibles y se puede **arrastrar** para desplazar la lista
 * de forma proporcional. Tocar fuera del thumb salta a esa posición. Permanece siempre visible
 * con opacidad reducida y se vuelve opaca mientras se arrastra.
 *
 * Rendimiento: la posición y el tamaño del thumb se calculan en un [derivedStateOf] y se leen
 * únicamente dentro del `Canvas` (fase de dibujo), por lo que hacer scroll solo invalida el
 * redibujado de la barra y no provoca recomposiciones del resto de la pantalla.
 *
 * @param lazyListState Estado de la lista que controla el scrollbar.
 * @param thumbColor Color del thumb (por defecto el Primary del tema, #7C5CFF).
 * @param trackColor Color de fondo del carril; transparente por defecto.
 * @param width Ancho del área táctil/visual del componente.
 * @param minThumbHeight Altura mínima del thumb para listas muy largas.
 */
@Composable
fun Scrollbar(
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
    thumbColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = Color.Transparent,
    width: Dp = 12.dp,
    minThumbHeight: Dp = 36.dp
) {
    val density = LocalDensity.current
    val minThumbPx = with(density) { minThumbHeight.toPx() }

    // Cálculo derivado: solo notifica cuando cambian las proporciones reales del thumb
    val scrollbarState = remember(lazyListState) {
        derivedStateOf { computeScrollbarState(lazyListState) }
    }
    // Booleano derivado: la composición solo se entera cuando cambia la capacidad de scroll
    val isScrollable by remember(lazyListState) {
        derivedStateOf { scrollbarState.value.isScrollable }
    }

    var isDragging by remember { mutableStateOf(false) }
    // Posición del thumb mientras se arrastra (px); null => se calcula desde LazyListState
    var draggingThumbTop by remember { mutableStateOf<Float?>(null) }

    val dragModifier = if (isScrollable) {
        Modifier.pointerInput(lazyListState, minThumbPx) {
            val pointerScope = this
            coroutineScope {
                var dragThumbTop = 0f
                var dragTravel = 0f
                var scrollJob: Job? = null

                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        val state = scrollbarState.value
                        val fullHeight = pointerScope.size.height.toFloat()
                        val thumbHeight = thumbHeightPx(
                            heightFraction = state.heightFraction,
                            viewportHeight = fullHeight,
                            minThumbPx = minThumbPx
                        )
                        val travel = (fullHeight - thumbHeight).coerceAtLeast(0f)
                        val currentThumbTop = state.scrollFraction * travel
                        val touchingThumb = offset.y >= currentThumbTop &&
                            offset.y <= currentThumbTop + thumbHeight
                        val targetTop = if (touchingThumb) {
                            currentThumbTop
                        } else {
                            (offset.y - thumbHeight / 2f).coerceIn(0f, travel)
                        }
                        dragTravel = travel
                        dragThumbTop = targetTop
                        isDragging = true
                        draggingThumbTop = targetTop

                        if (!touchingThumb && travel > 0f) {
                            scrollJob?.cancel()
                            scrollJob = launch {
                                scrollToFraction(lazyListState, targetTop / travel)
                            }
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (dragTravel > 0f) {
                            change.consume()
                            dragThumbTop = (dragThumbTop + dragAmount)
                                .coerceIn(0f, dragTravel)
                            draggingThumbTop = dragThumbTop
                            val fraction = dragThumbTop / dragTravel
                            scrollJob?.cancel()
                            scrollJob = launch {
                                scrollToFraction(lazyListState, fraction)
                            }
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        draggingThumbTop = null
                    },
                    onDragCancel = {
                        isDragging = false
                        draggingThumbTop = null
                    }
                )
            }
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxHeight()
            .width(width)
            .then(dragModifier)
    ) {
        // Lectura en fase de dibujo: no recomputa composición al hacer scroll
        val state = scrollbarState.value
        if (state.heightFraction <= 0f) return@Canvas

        val fullHeight = size.height
        val thumbHeight = thumbHeightPx(
            heightFraction = state.heightFraction,
            viewportHeight = fullHeight,
            minThumbPx = minThumbPx
        )
        val travel = (fullHeight - thumbHeight).coerceAtLeast(0f)

        // Carril opcional (transparente por defecto)
        if (trackColor.alpha > 0f) {
            val trackWidth = size.width * TRACK_WIDTH_FRACTION
            drawRoundRect(
                color = trackColor,
                topLeft = Offset((size.width - trackWidth) / 2f, 0f),
                size = Size(trackWidth, fullHeight),
                cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
            )
        }

        // Thumb redondeado: opaco al arrastrar, semitransparente en reposo
        val thumbWidth = size.width * THUMB_WIDTH_FRACTION
        val thumbAlpha = if (isDragging) 1f else IDLE_THUMB_ALPHA
        val thumbTop = (draggingThumbTop ?: (state.scrollFraction * travel))
            .coerceIn(0f, travel)
        drawRoundRect(
            color = thumbColor.copy(alpha = thumbColor.alpha * thumbAlpha),
            topLeft = Offset((size.width - thumbWidth) / 2f, thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbWidth / 2f, thumbWidth / 2f)
        )
    }
}

private const val IDLE_THUMB_ALPHA = 0.5f
private const val MIN_THUMB_FRACTION = 0.08f
private const val TRACK_WIDTH_FRACTION = 0.5f
private const val THUMB_WIDTH_FRACTION = 0.75f

/** Proporciones del thumb respecto al viewport (0..1), independientes del tamaño en px. */
private data class ScrollbarState(
    val heightFraction: Float,
    val scrollFraction: Float,
    val isScrollable: Boolean
)

/**
 * Calcula la fracción de altura del thumb y su posición de scroll (0 = inicio, 1 = final)
 * a partir del estado actual de la lista. En los extremos se fuerza 0/1 para que el thumb
 * llegue siempre a los topes.
 */
private fun computeScrollbarState(lazyListState: LazyListState): ScrollbarState {
    val layoutInfo = lazyListState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo.size
    if (totalItems <= 0 || visibleItems <= 0) {
        return ScrollbarState(heightFraction = 0f, scrollFraction = 0f, isScrollable = false)
    }

    val heightFraction = (visibleItems.toFloat() / totalItems.toFloat())
        .coerceIn(MIN_THUMB_FRACTION, 1f)

    val maxScrollIndex = (totalItems - visibleItems).coerceAtLeast(0)
    val canScrollBackward = lazyListState.canScrollBackward
    val canScrollForward = lazyListState.canScrollForward
    val scrollFraction = when {
        maxScrollIndex <= 0 -> 0f
        !canScrollForward -> 1f
        !canScrollBackward -> 0f
        else -> {
            val firstIndex = lazyListState.firstVisibleItemIndex
            val firstItemSize = layoutInfo.visibleItemsInfo
                .firstOrNull { item -> item.index == firstIndex }
                ?.size
                ?.coerceAtLeast(1)
                ?: 1
            val offsetFraction = (
                lazyListState.firstVisibleItemScrollOffset.toFloat() / firstItemSize.toFloat()
                ).coerceIn(0f, 1f)
            ((firstIndex + offsetFraction) / maxScrollIndex.toFloat()).coerceIn(0f, 1f)
        }
    }

    return ScrollbarState(
        heightFraction = heightFraction,
        scrollFraction = scrollFraction,
        isScrollable = totalItems > visibleItems && (canScrollBackward || canScrollForward)
    )
}

/** Altura del thumb en px a partir de su fracción y del alto del carril. */
private fun thumbHeightPx(
    heightFraction: Float,
    viewportHeight: Float,
    minThumbPx: Float
): Float {
    if (heightFraction <= 0f || viewportHeight <= 0f) return 0f
    return (viewportHeight * heightFraction)
        .coerceAtLeast(minThumbPx)
        .coerceAtMost(viewportHeight)
}

/**
 * Lleva la lista a la posición proporcional [fraction] (0 = inicio, 1 = final) desplazándose
 * al elemento equivalente y aplicando la fracción restante como offset dentro de él.
 */
private suspend fun scrollToFraction(lazyListState: LazyListState, fraction: Float) {
    val info = lazyListState.layoutInfo
    val totalItems = info.totalItemsCount
    val visibleItems = info.visibleItemsInfo.size
    if (totalItems <= 0 || visibleItems <= 0) return

    val maxScrollIndex = (totalItems - visibleItems).coerceAtLeast(0)
    if (maxScrollIndex <= 0) return

    val targetPosition = fraction.coerceIn(0f, 1f) * maxScrollIndex
    val targetIndex = targetPosition.toInt().coerceIn(0, totalItems - 1)
    val offsetFraction = targetPosition - targetIndex
    val averageItemSize = info.visibleItemsInfo
        .map { item -> item.size }
        .average()
        .toInt()
        .coerceAtLeast(1)

    lazyListState.scrollToItem(
        index = targetIndex,
        scrollOffset = (offsetFraction * averageItemSize).toInt()
    )
}
