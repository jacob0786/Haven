package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import tech.mmarca.openvitals.ui.theme.Spacing

/** The page the tiles sit on, for scrolling it while a tile is held at its edge. */
internal class DashboardDragViewport(
    val bounds: () -> Rect?,
    val scrollBy: suspend (Float) -> Unit,
)

/** The tile in the hand: where it was picked up and how far the finger has carried it. */
private class DashboardDragState {
    val widgetBounds = mutableStateMapOf<DashboardWidgetId, Rect>()
    var widgetId by mutableStateOf<DashboardWidgetId?>(null)
        private set
    private var startBounds by mutableStateOf<Rect?>(null)
    private var offset by mutableStateOf(Offset.Zero)

    val draggedBounds: Rect?
        get() = widgetId?.let { id -> (startBounds ?: widgetBounds[id])?.translate(offset) }

    fun begin(id: DashboardWidgetId) {
        if (widgetId == id) return
        widgetId = id
        startBounds = widgetBounds[id]
        offset = Offset.Zero
    }

    fun dragBy(id: DashboardWidgetId, amount: Offset) {
        if (widgetId == id) offset += amount
    }

    fun clear() {
        widgetId = null
        startBounds = null
        offset = Offset.Zero
    }

    fun keepOnly(visibleIds: Set<DashboardWidgetId>) {
        widgetBounds.keys.retainAll(visibleIds)
        if (widgetId !in visibleIds) clear()
    }
}

/**
 * The summary's tiles: the hero section, the actions, then every other tile in one grid down the
 * page. Tiles with nothing to show ([emptyIds]) wait behind a toggle, so the page holds readings.
 */
@Composable
internal fun DashboardWidgetSections(
    visibleIds: List<DashboardWidgetId>,
    emptyIds: Set<DashboardWidgetId>,
    specsById: Map<DashboardWidgetId, DashboardWidgetSpec>,
    isEditingDashboard: Boolean,
    viewport: DashboardDragViewport,
    onMoveWidgetToTarget: (DashboardWidgetId, DashboardWidgetId) -> Unit,
    onRemoveWidget: (DashboardWidgetId) -> Unit,
    actionContent: @Composable () -> Unit,
    hiddenContent: @Composable () -> Unit,
) {
    var showEmptyTiles by rememberSaveable { mutableStateOf(false) }
    val fixedIds = remember(visibleIds) {
        dashboardWidgetIdsThatFitRows(widgetIds = visibleIds, rows = DashboardFixedWidgetRows)
    }
    val gridIds = remember(visibleIds, fixedIds, emptyIds, showEmptyTiles) {
        visibleIds.filterNot { it in fixedIds || (!showEmptyTiles && it in emptyIds) }
    }
    val drag = remember { DashboardDragState() }
    var contentBounds by remember { mutableStateOf<Rect?>(null) }
    var fixedSectionBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(visibleIds) { drag.keepOnly(visibleIds.toSet()) }
    LaunchedEffect(isEditingDashboard) { if (!isEditingDashboard) drag.clear() }
    DashboardEdgeScroll(drag, viewport)

    fun dropWidget(widgetId: DashboardWidgetId) {
        val dropCenter = drag.draggedBounds?.center ?: return
        val targetIds = if (fixedSectionBounds?.contains(dropCenter) == true) fixedIds else gridIds
        val closestId = targetIds
            .filter { it != widgetId && it in drag.widgetBounds }
            .minByOrNull { (drag.widgetBounds.getValue(it).center - dropCenter).getDistanceSquared() }
            ?: return
        // Within its own section the grid has already reordered under the finger; only a tile
        // dropped right on another still has to move. Across sections the closest tile gives way.
        if (widgetId !in targetIds || drag.widgetBounds.getValue(closestId).contains(dropCenter)) {
            onMoveWidgetToTarget(widgetId, closestId)
        }
    }

    val onDraggingWidgetChanged: (DashboardWidgetId?) -> Unit = { widgetId ->
        if (widgetId == null) drag.clear() else drag.begin(widgetId)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> contentBounds = coordinates.boundsInRoot() },
    ) {
        Column {
            DashboardWidgetGrid(
                ids = fixedIds,
                rows = DashboardFixedWidgetRows,
                specsById = specsById,
                isEditingDashboard = isEditingDashboard,
                widgetBounds = drag.widgetBounds,
                dragOverlayWidgetId = drag.widgetId,
                onDraggingWidgetChanged = onDraggingWidgetChanged,
                onDragWidgetBy = drag::dragBy,
                onDropWidget = ::dropWidget,
                onMoveWidgetToTarget = onMoveWidgetToTarget,
                onRemoveWidget = onRemoveWidget,
                modifier = Modifier
                    .onGloballyPositioned { coordinates -> fixedSectionBounds = coordinates.boundsInRoot() },
                topPadding = Spacing.md,
                bottomPadding = Spacing.md,
                squareRowSpan = true,
            )

            actionContent()

            DashboardWidgetGrid(
                ids = gridIds,
                rows = dashboardWidgetGridRows(gridIds),
                specsById = specsById,
                isEditingDashboard = isEditingDashboard,
                widgetBounds = drag.widgetBounds,
                dragOverlayWidgetId = drag.widgetId,
                onDraggingWidgetChanged = onDraggingWidgetChanged,
                onDragWidgetBy = drag::dragBy,
                onDropWidget = ::dropWidget,
                onMoveWidgetToTarget = onMoveWidgetToTarget,
                onRemoveWidget = onRemoveWidget,
                topPadding = Spacing.xs,
                bottomPadding = Spacing.xs,
            )

            if (emptyIds.isNotEmpty()) {
                DashboardEmptyTilesToggle(
                    expanded = showEmptyTiles,
                    onToggle = { showEmptyTiles = !showEmptyTiles },
                )
            }

            hiddenContent()
        }

        DashboardDraggedWidgetOverlay(
            widgetId = drag.widgetId,
            draggedBounds = drag.draggedBounds,
            contentBounds = contentBounds,
            specsById = specsById,
        )
    }
}

/** Scrolls the page while a held tile is near its top or bottom, so a long grid can be crossed. */
@Composable
private fun DashboardEdgeScroll(drag: DashboardDragState, viewport: DashboardDragViewport) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { DashboardEdgeScrollThreshold.toPx() }
    val pxPerSecond = with(density) { DashboardEdgeScrollPerSecond.toPx() }
    LaunchedEffect(drag.widgetId) {
        if (drag.widgetId == null) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val seconds = (frame - lastFrame) / NanosPerSecond
            lastFrame = frame
            val center = drag.draggedBounds?.center ?: continue
            val page = viewport.bounds() ?: continue
            when {
                center.y < page.top + thresholdPx -> viewport.scrollBy(-pxPerSecond * seconds)
                center.y > page.bottom - thresholdPx -> viewport.scrollBy(pxPerSecond * seconds)
            }
        }
    }
}

private const val NanosPerSecond = 1_000_000_000f

@Composable
private fun DashboardDraggedWidgetOverlay(
    widgetId: DashboardWidgetId?,
    draggedBounds: Rect?,
    contentBounds: Rect?,
    specsById: Map<DashboardWidgetId, DashboardWidgetSpec>,
) {
    val widgetId = widgetId ?: return
    val spec = specsById[widgetId] ?: return
    val bounds = draggedBounds ?: return
    val containerBounds = contentBounds ?: return
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .width(with(density) { bounds.width.toDp() })
            .height(with(density) { bounds.height.toDp() })
            .zIndex(10f)
            .graphicsLayer {
                translationX = bounds.left - containerBounds.left
                translationY = bounds.top - containerBounds.top
            },
    ) {
        DashboardWidgetTile(
            spec = spec,
            specsById = specsById,
            isEditingDashboard = false,
            isDragging = true,
            hideContent = false,
            dragHandleModifier = Modifier,
            onRemove = {},
            onMovePrevious = null,
            onMoveNext = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
