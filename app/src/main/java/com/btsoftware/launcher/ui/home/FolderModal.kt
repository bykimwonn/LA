package com.btsoftware.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.btsoftware.launcher.data.model.FolderItem
import com.btsoftware.launcher.data.model.IconMask
import com.btsoftware.launcher.data.model.ThemeTokens

/**
 * Translucent frosted-glass folder modal with inline renaming and unread
 * notification badge counts.
 */
@Composable
fun FolderModal(
    folder: FolderItem,
    mask: IconMask,
    tokens: ThemeTokens,
    onRename: (String) -> Unit,
    onLaunch: (com.btsoftware.launcher.data.model.AppInfo) -> Unit,
    onMoveToHome: (com.btsoftware.launcher.data.model.AppInfo) -> Unit,
    onHideApp: (com.btsoftware.launcher.data.model.AppInfo) -> Unit,
    onClose: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var nameDraft by remember(folder.id) { mutableStateOf(folder.name) }
    var menuFor by remember { mutableStateOf<com.btsoftware.launcher.data.model.AppInfo?>(null) }
    // MIUIX-style pop-in: the panel scales + fades in the moment it opens.
    val visible = remember { MutableTransitionState(false) }.apply { targetState = true }
    val panelScale by animateFloatAsState(
        targetValue = if (visible.targetState) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "folderScale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (visible.targetState) 1f else 0f,
        animationSpec = tween(150),
        label = "folderAlpha"
    )

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = tokens.scrimAlpha))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth(0.86f)
                    .graphicsLayer {
                        scaleX = panelScale
                        scaleY = panelScale
                        alpha = panelAlpha
                    }
                    .clip(RoundedCornerShape(28.dp))
                    // Approximated frosted glass: translucent surface + hairline border.
                    .background(tokens.surface.copy(alpha = 0.94f))
                    .border(1.dp, tokens.outline, RoundedCornerShape(28.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header: name / inline rename field.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (editing) {
                        BasicTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = tokens.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(remember { androidx.compose.ui.focus.FocusRequester() })
                                .clip(RoundedCornerShape(8.dp))
                                .background(tokens.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        IconButton(onClick = {
                            onRename(nameDraft.ifBlank { folder.name })
                            editing = false
                        }) {
                            Text("OK", color = tokens.accent, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        }
                    } else {
                        Text(
                            text = folder.name,
                            color = tokens.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (folder.badgeCount > 0) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFFE53935))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    "${folder.badgeCount}",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Filled.Edit, "Rename", tint = tokens.onSurfaceVariant)
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, "Close", tint = tokens.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (folder.apps.isEmpty()) {
                    Box(
                        Modifier
                            .height(120.dp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Empty folder — drag apps here",
                            color = tokens.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 72.dp),
                        modifier = Modifier.height(
                            (110 * ((folder.apps.size + 3) / 4).coerceAtLeast(1)).dp
                                .coerceAtMost(320.dp)
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(folder.apps, key = { it.key }) { app ->
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .pointerInput(app) {
                                            detectTapGestures(
                                                onTap = { onLaunch(app) },
                                                onLongPress = { menuFor = app }
                                            )
                                        }
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AppIconView(
                                        app = app,
                                        mask = mask,
                                        tokens = tokens,
                                        size = 48.dp
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuFor?.key == app.key,
                                    onDismissRequest = { menuFor = null }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Move to home",
                                                color = tokens.onSurface,
                                                fontSize = 13.sp
                                            )
                                        },
                                        onClick = {
                                            menuFor = null
                                            onMoveToHome(app)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Hide from launcher",
                                                color = tokens.onSurface,
                                                fontSize = 13.sp
                                            )
                                        },
                                        onClick = {
                                            menuFor = null
                                            onHideApp(app)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
