package com.btsoftware.launcher.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.util.MathEvaluator

/**
 * Full-screen Command Palette overlay — opened by swiping up on the home
 * screen (the replacement for the removed app drawer).
 *
 * Layout follows design/palette-v1.jpg: dimmed scrim, focused glass search
 * field with accent gradient border, hint chips, then a glass results panel
 * with live math, fuzzy/T9 app matches and the Gemini hand-off row.
 */
@Composable
fun CommandPaletteOverlay(
    apps: List<AppInfo>,
    tokens: ThemeTokens,
    onLaunch: (AppInfo) -> Unit,
    onGemini: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    val mathResult = remember(query) { MathEvaluator.pretty(query) }
    val results = remember(query, apps) {
        if (query.isBlank()) emptyList()
        else apps.filter { AppRepository.matches(query, it.label) }.take(9)
    }

    // Auto-focus so the keyboard is ready the moment the palette opens.
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    BackHandler(onBack = onClose)

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(60f)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Scrim layer — tap anywhere outside the content dismisses.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(onClick = onClose)
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                // Vertical scroll keeps results reachable above the keyboard.
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- Search field --------------------------------------------
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE6101218))
                    .border(
                        1.dp,
                        Brush.horizontalGradient(
                            listOf(
                                tokens.accent.copy(alpha = 0.60f),
                                tokens.accentAlt.copy(alpha = 0.50f),
                                tokens.accent.copy(alpha = 0.60f)
                            )
                        ),
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = tokens.accent,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            "Search apps, math, or ask Gemini…",
                            color = tokens.onSurfaceVariant,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = tokens.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(tokens.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (query.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Clear",
                        tint = tokens.onSurfaceVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { query = "" }
                    )
                } else {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = tokens.onSurfaceVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onClose)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // ---- Hint chips ----------------------------------------------
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("T9", "Math", "Gemini").forEach { chip ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(tokens.surface.copy(alpha = 0.85f))
                            .border(1.dp, tokens.outline, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            chip,
                            color = tokens.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- Results panel -------------------------------------------
            if (query.isNotBlank()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(tokens.surface.copy(alpha = 0.97f))
                        .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                        .padding(vertical = 6.dp)
                ) {
                    // Live arithmetic with one-tap copy.
                    if (mathResult != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    copyToClipboard(context, mathResult.removePrefix("= "))
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                mathResult,
                                color = Color(0xFF3DDC84),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = "Copy result",
                                tint = tokens.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    results.forEach { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    query = ""
                                    onLaunch(app)
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            val icon = remember(app.key) {
                                com.btsoftware.launcher.core.LauncherGraphOrNull
                                    ?.appRepository?.iconFor(app)
                            }
                            if (icon != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp)
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .background(tokens.surfaceVariant, RoundedCornerShape(7.dp))
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                app.label,
                                color = tokens.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                app.packageName,
                                color = tokens.onSurfaceVariant,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(120.dp)
                            )
                        }
                    }

                    // Gemini hand-off.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val q = query
                                query = ""
                                onGemini(q)
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF4D8CFF), Color(0xFF9B5DFF))
                                    ),
                                    RoundedCornerShape(50)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✦", color = Color.White, fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Ask Gemini: “$query”",
                            color = tokens.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = tokens.accent
                        )
                    }
                }
            } else {
                // Empty state: recents hint keeps the panel from feeling blank.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(tokens.surface.copy(alpha = 0.92f))
                        .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Type to search apps",
                        color = tokens.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Try a sum, a T9 pattern, or ask Gemini",
                        color = tokens.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
