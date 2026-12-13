package com.btsoftware.launcher.ui.drawer

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.model.AppCategory
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.ui.home.AppIconView
import kotlinx.coroutines.launch

/**
 * Full App Vault (swipe up): fast categorized drawer (All, AI & Dev, Study,
 * Tools, Media, Social) with an A-Z fast scroller and a Biometric/PIN
 * Hidden Apps Vault.
 */
@Composable
fun AppVaultDrawer(
    tokens: ThemeTokens,
    config: LauncherConfig,
    onClose: () -> Unit,
    onLaunch: (AppInfo) -> Unit
) {
    val context = LocalContext.current
    val graph = remember { context.launcherGraph }
    val apps by graph.appRepository.apps.collectAsState()
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf(AppCategory.ALL) }
    var query by remember { mutableStateOf("") }
    var vaultUnlocked by remember { mutableStateOf(false) }
    var showVaultPrompt by remember { mutableStateOf(false) }
    var showPinPad by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf(false) }

    val visibleApps = remember(apps, category, query, vaultUnlocked) {
        var list = apps.filter { !it.isHidden || vaultUnlocked }
        if (category != AppCategory.ALL) list = list.filter { it.category == category }
        if (query.isNotBlank()) {
            list = list.filter {
                com.btsoftware.launcher.data.AppRepository.matches(query, it.label)
            }
        }
        list
    }

    // A-Z index for the fast scroller.
    val letterIndex = remember(visibleApps) {
        visibleApps.mapIndexedNotNull { i, app ->
            app.label.firstOrNull()?.uppercaseChar()?.let { it to i }
        }.distinctBy { it.first }
    }

    val gridState = rememberLazyGridState()

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { _, amount -> if (amount.y > 28f) onClose() }
                )
            }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 48.dp)
        ) {
            // Search + close header.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = tokens.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(tokens.accent),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) {
                                Text(
                                    "Search all apps…",
                                    color = tokens.onSurfaceVariant,
                                    fontSize = 14.sp
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x33101218))
                        .border(1.dp, tokens.outline, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, "Close drawer", tint = tokens.onSurface)
                }
            }

            // Category chips (+ Hidden Apps Vault).
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                AppCategory.entries.forEach { cat ->
                    val selected = cat == category
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) tokens.accent else tokens.surfaceVariant)
                            .clickable { category = cat }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            cat.label,
                            color = if (selected) Color.Black else tokens.onSurface,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (vaultUnlocked) Color(0xFF2A7A4B) else Color(0x663A3F4B))
                        .clickable {
                            if (vaultUnlocked) {
                                vaultUnlocked = false
                            } else {
                                showVaultPrompt = true
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (vaultUnlocked) "VAULT ✓" else "VAULT",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // App grid with A-Z fast scroller.
            Box(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 76.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 34.dp, top = 10.dp, bottom = 24.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleApps, key = { it.key }) { app ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onLaunch(app) }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppIconView(
                                app = app,
                                mask = config.iconMask,
                                tokens = tokens,
                                size = 50.dp
                            )
                        }
                    }
                }

                // A-Z fast scroller.
                if (letterIndex.isNotEmpty() && query.isBlank()) {
                    Column(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x33000000))
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        letterIndex.forEach { (letter, index) ->
                            Text(
                                letter.toString(),
                                color = tokens.accent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(14.dp)
                                    .clickable {
                                        scope.launch {
                                            runCatching { gridState.scrollToItem(index) }
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }

        // ---- Vault gate -----------------------------------------------------
        if (showVaultPrompt && !vaultUnlocked) {
            VaultGate(
                tokens = tokens,
                config = config,
                context = context,
                pinError = pinError,
                showPinPad = showPinPad,
                onPinAccept = { entered ->
                    val stored = config.vaultPin
                    when {
                        stored.isBlank() -> {
                            // First run: this PIN becomes the vault code.
                            scope.launch { graph.prefs.setVaultPin(entered) }
                            vaultUnlocked = true
                            showVaultPrompt = false
                            showPinPad = false
                            pinError = false
                        }
                        entered == stored -> {
                            vaultUnlocked = true
                            showVaultPrompt = false
                            showPinPad = false
                            pinError = false
                        }
                        else -> pinError = true
                    }
                },
                onUseBiometric = {
                    authenticateBiometric(context) { ok ->
                        if (ok) {
                            vaultUnlocked = true
                            showVaultPrompt = false
                            pinError = false
                        } else {
                            showPinPad = true
                            pinError = false
                        }
                    }
                },
                onUsePin = {
                    showPinPad = true
                    pinError = false
                },
                onClose = {
                    showVaultPrompt = false
                    showPinPad = false
                    pinError = false
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Vault gate (biometric + self-contained numeric PIN pad)
// ---------------------------------------------------------------------------

@Composable
private fun VaultGate(
    tokens: ThemeTokens,
    config: LauncherConfig,
    context: Context,
    pinError: Boolean,
    showPinPad: Boolean,
    onPinAccept: (String) -> Unit,
    onUseBiometric: () -> Unit,
    onUsePin: () -> Unit,
    onClose: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .width(280.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(tokens.surface.copy(alpha = 0.98f))
                .border(1.dp, tokens.outline, RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Hidden Apps Vault", color = tokens.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            if (!showPinPad) {
                Text(
                    "Unlock with biometrics or PIN",
                    color = tokens.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                if (config.biometricUnlockEnabled) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(tokens.accent)
                            .clickable(onClick = onUseBiometric),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("USE BIOMETRIC", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(tokens.surfaceVariant)
                        .clickable(onClick = onUsePin),
                    contentAlignment = Alignment.Center
                ) {
                    Text("USE PIN", color = tokens.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    if (pinError) "Incorrect PIN — try again" else "Enter vault PIN",
                    color = if (pinError) Color(0xFFFF5252) else tokens.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Text(
                    pin.map { "●" }.joinToString(" ").ifEmpty { " " },
                    color = tokens.accent,
                    fontSize = 18.sp,
                    letterSpacing = 4.sp,
                    fontFamily = FontFamily.Monospace
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("⌫", "0", "OK")
                    ).forEach { rowKeys ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowKeys.forEach { key ->
                                Box(
                                    Modifier
                                        .size(width = 64.dp, height = 44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(tokens.surfaceVariant)
                                        .clickable {
                                            when (key) {
                                                "⌫ ->" -> Unit
                                                "⌫" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                                "OK" -> if (pin.length >= 4) onPinAccept(pin)
                                                else -> if (pin.length < 8) pin += key
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        key,
                                        color = tokens.onSurface,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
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

// ---------------------------------------------------------------------------
// Biometric
// ---------------------------------------------------------------------------

private fun authenticateBiometric(context: Context, onResult: (Boolean) -> Unit) {
    val activity = context as? androidx.fragment.app.FragmentActivity ?: run {
        onResult(false)
        return
    }
    runCatching {
        val biometric = BiometricManager.from(context)
        val can = biometric.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(false)
            return@runCatching
        }
        val executor = if (android.os.Build.VERSION.SDK_INT >= 28) {
            context.mainExecutor
        } else {
            java.util.concurrent.Executors.newSingleThreadExecutor()
        }
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(false)
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("BT Launcher Vault")
            .setSubtitle("Unlock hidden apps")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }.onFailure { onResult(false) }
}
