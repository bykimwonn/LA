package com.btsoftware.launcher.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.data.model.FOLDER_SPAN
import com.btsoftware.launcher.data.model.FolderItem
import com.btsoftware.launcher.data.model.GridMode
import com.btsoftware.launcher.data.model.HomeItem
import com.btsoftware.launcher.data.model.IconMask
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.ThemeTokens
import kotlin.math.roundToInt

/** Shared drag-and-drop state for the home grid. */
internal class GridDragState {
    var itemKey by mutableStateOf<String?>(null)
    var dragging by mutableStateOf(false)
    var offset by mutableStateOf(Offset.Zero)
    var pointer by mutableStateOf(Offset.Zero)
    var targetCell by mutableStateOf<Pair<Int, Int>?>(null)
}

/**
 * Hybrid home canvas page: absolutely-positioned grid cells (so widgets can
 * span multiple rows/columns) with long-press drag-and-drop reordering.
 *
 * All drag visuals animate through Modifier.offset / graphicsLayer so they
 * run in the layout/draw phase without recomposition of the icon tree.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeGridPage(
    items: List<HomeItem>,
    grid: GridMode,
    config: LauncherConfig,
    tokens: ThemeTokens,
    page: Int,
    dragState: GridDragState,
    onLaunchApp: (com.btsoftware.launcher.data.model.AppInfo) -> Unit,
    onOpenFolder: (FolderItem) -> Unit,
    onAppLongPress: (com.btsoftware.launcher.data.model.AppInfo) -> Unit,
    onDrop: (key: String, row: Int, col: Int) -> Unit,
    onEmptyLongPress: () -> Unit,
    onSwipeUp: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    content: @Composable (Modifier) -> Unit = {}
) {
    val swipeAccumulator = remember(page) { floatArrayOf(0f) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Tap gestures on empty space: long-press menu + double-tap lock.
            .pointerInput(page, config.doubleTapToLock) {
                detectTapGestures(
                    onLongPress = { onEmptyLongPress() },
                    onDoubleTap = { onDoubleTap() }
                )
            }
            // Vertical swipe-up on empty home space → full Command Palette.
            .pointerInput(page, config.drawerSensitivity) {
                detectVerticalDragGestures(
                    onDragStart = { },
                    onVerticalDrag = { _, amount ->
                        if (amount < 0) {
                            swipeAccumulator[0] += amount
                        }
                    },
                    onDragEnd = {
                        if (swipeAccumulator[0] < -120f / config.drawerSensitivity) {
                            onSwipeUp()
                        }
                        swipeAccumulator[0] = 0f
                    },
                    onDragCancel = { swipeAccumulator[0] = 0f }
                )
            }
    ) {
        val cellW = constraints.maxWidth / grid.cols
        val density = LocalDensity.current
        // Cap the row pitch so big icons stay tight, then anchor the block
        // to the BOTTOM of the canvas — MIUI-style: icons sit low near the
        // dock, wallpaper breathes at the top.
        val maxCellH = with(density) { 84.dp.roundToPx() }
        val cellH = minOf(constraints.maxHeight / grid.rows, maxCellH)
        val gridOffsetY = (constraints.maxHeight - cellH * grid.rows).coerceAtLeast(0)

        // Drop target highlight.
        dragState.targetCell?.let { (r, c) ->
            Box(
                Modifier
                    .offset { IntOffset(c * cellW, r * cellH + gridOffsetY) }
                    .size(with(density) { cellW.toDp() }, with(density) { cellH.toDp() })
                    .padding(6.dp)
                    .background(tokens.accent.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .border(1.dp, tokens.accent.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            )
        }

        items.forEach { item ->
            val key = homeItemKey(item)
            val isDragged = dragState.itemKey == key && dragState.dragging
            val baseOffset = IntOffset(item.col * cellW, item.row * cellH + gridOffsetY)
            val extra = if (isDragged) {
                IntOffset(
                    dragState.offset.x.roundToInt(),
                    dragState.offset.y.roundToInt()
                )
            } else IntOffset.Zero

            Box(
                Modifier
                    .zIndex(if (isDragged) 10f else 0f)
                    .offset { IntOffset(baseOffset.x + extra.x, baseOffset.y + extra.y) }
                    .size(
                        with(density) { (cellW * spanColsOf(item)).toDp() },
                        with(density) { (cellH * spanRowsOf(item)).toDp() }
                    )
                    .padding(2.dp)
                    .graphicsLayer {
                        if (isDragged) {
                            scaleX = 1.08f
                            scaleY = 1.08f
                            alpha = 0.92f
                            shadowElevation = 18f
                        }
                    }
                    .pointerInput(key, cellW, cellH, gridOffsetY) {
                        // Page-space origin of this cell (for correct drop math).
                        val originX = item.col * cellW
                        val originY = item.row * cellH + gridOffsetY
                        var startPageX = 0f
                        var startPageY = 0f
                        detectDragGesturesAfterLongPress(
                            onDragStart = { start ->
                                startPageX = originX + start.x
                                startPageY = originY + start.y
                                dragState.itemKey = key
                                dragState.dragging = true
                                dragState.offset = Offset.Zero
                                dragState.pointer = Offset.Zero
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragState.offset += amount
                                dragState.pointer = change.position
                                // Which cell is under the pointer (page space)?
                                val px = startPageX + dragState.offset.x
                                val py = startPageY + dragState.offset.y - gridOffsetY
                                val col = (px / cellW).toInt().coerceIn(0, grid.cols - 1)
                                val row = (py / cellH).toInt().coerceIn(0, grid.rows - 1)
                                dragState.targetCell = row to col
                            },
                            onDragEnd = {
                                dragState.targetCell?.let { (r, c) -> onDrop(key, r, c) }
                                dragState.dragging = false
                                dragState.itemKey = null
                                dragState.targetCell = null
                            },
                            onDragCancel = {
                                dragState.dragging = false
                                dragState.itemKey = null
                                dragState.targetCell = null
                            }
                        )
                    }
                    .combinedClickable(
                        onClick = {
                            when (item) {
                                is HomeItem.App -> onLaunchApp(item.app)
                                is HomeItem.Folder -> onOpenFolder(item.folder)
                                is HomeItem.Widget -> Unit // widget handles its own clicks
                                is HomeItem.SystemWidget -> Unit
                            }
                        },
                        onLongClick = {
                            // Skip the menu while a drag gesture owns the pointer.
                            if (dragState.dragging) return@combinedClickable
                            when (item) {
                                is HomeItem.App -> onAppLongPress(item.app)
                                else -> Unit
                            }
                        }
                    )
            ) {
                when (item) {
                    is HomeItem.App -> AppIconView(
                        app = item.app,
                        mask = config.iconMask,
                        tokens = tokens
                    )
                    is HomeItem.Folder -> Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        FolderIconView(
                            previews = item.folder.previewIcons,
                            label = item.folder.name,
                            badgeCount = item.folder.badgeCount,
                            tokens = tokens,
                            // Compact MIUI-style tile: ~1.45 cells, centred
                            // in the 2×2 drop block instead of filling it.
                            size = with(density) {
                                (minOf(cellW, cellH) * 1.45f).toDp()
                            },
                            mask = config.iconMask
                        )
                    }
                    is HomeItem.Widget -> NativeWidgetCell(
                        widget = item.widget,
                        tokens = tokens
                    )
                    is HomeItem.SystemWidget -> SystemWidgetCell(
                        widget = item.widget
                    )
                }
            }
        }
    }
}

internal fun spanColsOf(item: HomeItem): Int = when (item) {
    is HomeItem.Widget -> item.widget.spanCols.coerceAtLeast(1)
    is HomeItem.SystemWidget -> item.widget.spanCols.coerceAtLeast(1)
    is HomeItem.Folder -> FOLDER_SPAN
    else -> 1
}

internal fun spanRowsOf(item: HomeItem): Int = when (item) {
    is HomeItem.Widget -> item.widget.spanRows.coerceAtLeast(1)
    is HomeItem.SystemWidget -> item.widget.spanRows.coerceAtLeast(1)
    is HomeItem.Folder -> FOLDER_SPAN
    else -> 1
}

fun homeItemKey(item: HomeItem): String = when (item) {
    is HomeItem.App -> "app:${item.app.packageName}"
    is HomeItem.Folder -> "folder:${item.folder.id}"
    is HomeItem.Widget -> "widget:${item.widget.id}"
    is HomeItem.SystemWidget -> "syswidget:${item.widget.id}"
}



/** Pager over the three home pages. */
@Composable
fun HomePager(
    pageCount: Int,
    initialPage: Int,
    modifier: Modifier = Modifier,
    content: @Composable (page: Int) -> Unit
) {
    val state = rememberPagerState(
        initialPage = initialPage,
        pageCount = { pageCount }
    )
    HorizontalPager(
        state = state,
        modifier = modifier,
        userScrollEnabled = true,
        beyondViewportPageCount = 1
    ) { page ->
        content(page)
    }
}
