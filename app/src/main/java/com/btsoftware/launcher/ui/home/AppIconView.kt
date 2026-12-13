package com.btsoftware.launcher.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.IconMask
import com.btsoftware.launcher.data.model.ThemeTokens

/**
 * Adaptive app icon rendered at the exact grid pixel size with the selected
 * mask (Squircle / Circle / Rounded Square / Teardrop). Icon bitmaps come from
 * the bounded LruCache and are warmed asynchronously to keep composition <16ms.
 */
@Composable
fun AppIconView(
    app: AppInfo,
    mask: IconMask,
    tokens: ThemeTokens,
    size: Dp = 58.dp,
    showLabel: Boolean = true,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(app.key) { mutableStateOf<ImageBitmap?>(null) }
    if (bitmap == null) {
        // Kick async decode; composition resumes when the cached icon arrives.
        remember(app.key) {
            val graph = com.btsoftware.launcher.core.LauncherGraphOrNull
            if (graph != null) {
                val cached = graph.appRepository.iconFor(app)
                if (cached != null) {
                    bitmap = cached
                } else {
                    graph.appRepository.warmIcon(app) { bitmap = it }
                }
            }
            true
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconSurface(
                bitmap = bitmap,
                mask = mask,
                size = size,
                accent = tokens.accent
            )
            Badge(count = app.badgeCount, accent = tokens.accent)
        }
        if (showLabel) {
            Text(
                text = app.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    color = tokens.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = Shadow(
                        color = Color(0xB3000000),
                        offset = Offset(0f, 1f),
                        blurRadius = 4f
                    )
                ),
                modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp)
            )
        }
    }
}

@Composable
private fun IconSurface(
    bitmap: ImageBitmap?,
    mask: IconMask,
    size: Dp,
    accent: Color
) {
    BoxWithConstraints(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(25))
    ) {
        val px = constraints.maxWidth
        if (bitmap != null) {
            Canvas(Modifier.fillMaxSize()) {
                val path = AppRepository.maskPath(mask, size.toPx(), size.toPx())
                // maskPath is an android.graphics.Path — clip on the native
                // canvas and blit the bitmap at the exact cell size.
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    val save = nc.save()
                    nc.clipPath(path)
                    nc.drawBitmap(
                        bitmap.asAndroidBitmap(),
                        null,
                        android.graphics.Rect(0, 0, px, px),
                        null
                    )
                    nc.restoreToCount(save)
                }
            }
        } else {
            // Placeholder while decoding — flat squircle, no shimmer jank.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF2A2E38), RoundedCornerShape(25))
            )
        }
    }
}

/** Unread notification badge (top-end). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Badge(count: Int, accent: Color) {
    if (count <= 0) return
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(end = 1.dp)
            .size(if (count > 9) 16.dp else 14.dp)
            .clip(CircleShape)
            .background(Color(0xFFE53935))
            .border(1.5.dp, Color(0xFF0B0B0F), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            color = Color.White,
            fontSize = if (count > 9) 8.sp else 9.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

/** Folder icon: 2×2 mini grid of child icons inside a glass squircle. */
@Composable
fun FolderIconView(
    previews: List<ImageBitmap>,
    label: String,
    badgeCount: Int,
    tokens: ThemeTokens,
    size: Dp = 58.dp,
    showLabel: Boolean = true,
    mask: IconMask = IconMask.SQUIRCLE
) {
    // The folder name lives INSIDE the glass tile (Smart-Launcher style) —
    // labels under the tile overflowed the 2×2 cell box and were painted
    // over by the next row's tile, which is why they never showed.
    // Everything scales with the tile so proportions hold at any span size.
    val tileShape = RoundedCornerShape(size * 0.16f)
    val miniSize = size * 0.20f
    val miniPad = size * 0.028f
    Box(contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .size(size)
                .clip(tileShape)
                .background(tokens.surface.copy(alpha = 0.88f))
                .border(1.dp, tokens.outline, tileShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (previews.isEmpty()) {
                    // Empty state: faint placeholder grid keeps the tile alive.
                    Column {
                        repeat(3) {
                            Row {
                                repeat(3) {
                                    Box(
                                        Modifier
                                            .padding(miniPad)
                                            .size(miniSize)
                                            .clip(tileShape)
                                            .background(Color(0x1AFFFFFF))
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Manual 3×3 placement (no LazyGrid cost on the home canvas).
                    previews.take(9).chunked(3).forEach { rowIcons ->
                        Row {
                            for (i in 0 until 3) {
                                val art = rowIcons.getOrNull(i)
                                MaskedMini(
                                    bitmap = art,
                                    mask = mask,
                                    size = miniSize
                                )
                            }
                        }
                    }
                }
                if (showLabel) {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            color = tokens.onSurface,
                            fontSize = maxOf(size.value * 0.075f, 9f).sp,
                            fontWeight = FontWeight.Medium,
                            shadow = Shadow(
                                color = Color(0xB3000000),
                                offset = Offset(0f, 1f),
                                blurRadius = 4f
                            )
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = size * 0.07f, vertical = size * 0.03f)
                    )
                }
            }
        }
        Badge(count = badgeCount, accent = tokens.accent)
    }
}

/**
 * Folder mini-icon drawn through the SAME adaptive mask as full-size app
 * icons so every icon on the home screen shares one silhouette.
 */
@Composable
private fun MaskedMini(
    bitmap: ImageBitmap?,
    mask: IconMask,
    size: Dp
) {
    Box(
        Modifier
            .padding(size * 0.11f)
            .size(size)
    ) {
        if (bitmap != null) {
            Canvas(Modifier.fillMaxSize()) {
                val px = size.toPx()
                val path = AppRepository.maskPath(mask, px, px)
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    val save = nc.save()
                    nc.clipPath(path)
                    nc.drawBitmap(
                        bitmap.asAndroidBitmap(),
                        null,
                        android.graphics.Rect(0, 0, px.toInt(), px.toInt()),
                        null
                    )
                    nc.restoreToCount(save)
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x2AFFFFFF), RoundedCornerShape(size * 0.22f))
            )
        }
    }
}


