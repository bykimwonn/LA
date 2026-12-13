package com.btsoftware.launcher.ui.search

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.util.MathEvaluator

/**
 * Bottom Command Palette: persistent rounded dark-glass search bar with
 * T9/fuzzy app filtering, live arithmetic evaluation (one-tap copy) and
 * direct query forwarding to Gemini.
 */
@Composable
fun CommandPalette(
    apps: List<AppInfo>,
    tokens: ThemeTokens,
    focusRequester: FocusRequester? = null,
    onLaunch: (AppInfo) -> Unit,
    onGemini: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }

    val mathResult = remember(query) { MathEvaluator.pretty(query) }
    val results = remember(query, apps) {
        if (query.isBlank()) emptyList()
        else apps.filter { AppRepository.matches(query, it.label) }.take(6)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        // Results dropdown (fuzzy / T9 app matches + math + Gemini row).
        if (expanded && (query.isNotBlank())) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(tokens.surface.copy(alpha = 0.97f))
                    .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                    .padding(vertical = 6.dp)
            ) {
                // Live arithmetic result with one-tap copy.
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
                                expanded = false
                                query = ""
                                onLaunch(app)
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        val icon = remember(app.key) {
                            com.btsoftware.launcher.core.LauncherGraphOrNull?.appRepository?.iconFor(app)
                        }
                        if (icon != null) {
                            androidx.compose.foundation.Image(
                                bitmap = icon,
                                contentDescription = null,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(26.dp)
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

                // Forward query to Gemini.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expanded = false
                            onGemini(query)
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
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
            Spacer(Modifier.height(8.dp))
        }

        // Static rounded dark-glass search bar.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xB3101218).copy(alpha = 0.86f))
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
                .padding(horizontal = 16.dp)
                .clickable { expanded = true }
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
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        expanded = true
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = tokens.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(tokens.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester ?: remember { FocusRequester() })
                )
            }
            if (mathResult != null && query.isNotBlank()) {
                Text(
                    mathResult,
                    color = Color(0xFF3DDC84),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

internal fun copyToClipboard(context: Context, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("BT result", text))
    }
}

/**
 * Fires Gemini: ACTION_ASSIST first (opens Gemini/Assistant immediately),
 * with a fallback to the dedicated Bard/Gemini package.
 */
fun launchGemini(context: Context, query: String = "") {
    val assist = Intent(Intent.ACTION_ASSIST).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (query.isNotBlank()) putExtra(Intent.EXTRA_TEXT, query)
    }
    val handled = runCatching {
        context.startActivity(assist)
        true
    }.getOrDefault(false)

    if (!handled) {
        val gemini = Intent(Intent.ACTION_ASSIST).apply {
            setPackage("com.google.android.apps.bard")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (query.isNotBlank()) putExtra(Intent.EXTRA_TEXT, query)
        }
        runCatching { context.startActivity(gemini) }
            .onFailure {
                val assistant = Intent(Intent.ACTION_ASSIST).apply {
                    setPackage("com.google.android.googlequicksearchbox")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(assistant) }
            }
    }
}

/** Hands-free Gemini Live (voice assistant) trigger. */
fun launchGeminiLive(context: Context) {
    val voice = Intent("android.intent.action.VOICE_ASSIST").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(voice) }
        .onFailure { launchGemini(context) }
}
