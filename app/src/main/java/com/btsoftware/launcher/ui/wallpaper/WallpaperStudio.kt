package com.btsoftware.launcher.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Perfect-Fit Wallpaper Studio — image picker + interactive cropper locked to
 * the device's exact screen aspect ratio (WindowMetrics), with a live Dim
 * overlay slider (0–60%), Blur slider (0–20dp) and one-tap apply via
 * WallpaperManager.setBitmap().
 */
@Composable
fun WallpaperStudio(onClose: () -> Unit) {
    val context = LocalContext.current
    val tokens = LocalThemeTokens.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var dimAmount by remember { mutableFloatStateOf(0f) }      // 0..0.6
    var blurDp by remember { mutableFloatStateOf(0f) }         // 0..20
    var userScale by remember { mutableFloatStateOf(1f) }      // zoom on top of cover-fit
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(Size.Zero) }
    var applying by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    // Exact screen aspect ratio from WindowMetrics (Android 11+) / display.
    val screenAspect = remember {
        val wm = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width().toFloat() / bounds.height().toFloat()
        } else {
            val dm = context.resources.displayMetrics
            dm.widthPixels.toFloat() / dm.heightPixels.toFloat()
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeFullBitmap(context, uri) }
                if (bmp != null) {
                    sourceBitmap = bmp
                    userScale = 1f
                    offset = Offset.Zero
                    status = null
                } else {
                    status = "Could not decode that image"
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .zIndex(70f)
            .background(Color(0xF50B0D12))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = tokens.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "PERFECT-FIT WALLPAPER STUDIO",
                    color = tokens.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    "Locked to screen aspect ${"%.3f".format(screenAspect)}",
                    color = tokens.onSurfaceVariant,
                    fontSize = 9.5.sp
                )
            }
        }

        // ---- Interactive cropper (aspect-locked viewport) ------------------
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(screenAspect)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .onSizeChanged { viewSize = Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(sourceBitmap, viewSize) {
                    if (sourceBitmap == null || viewSize == Size.Zero) return@pointerInput
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        userScale = (userScale * zoom).coerceIn(1f, 5f)
                        offset += pan
                        // Keep the crop viewport inside the image bounds.
                        val bmp = sourceBitmap ?: return@detectTransformGestures
                        val fit = coverScale(bmp, viewSize, screenAspect)
                        val total = fit * userScale
                        val dispW = bmp.width * total
                        val dispH = bmp.height * total
                        val maxDx = max(0f, (dispW - viewSize.width) / 2f)
                        val maxDy = max(0f, (dispH - viewSize.height) / 2f)
                        offset = Offset(
                            offset.x.coerceIn(-maxDx, maxDx),
                            offset.y.coerceIn(-maxDy, maxDy)
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = sourceBitmap
            if (bmp == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("No image selected", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(tokens.accent)
                            .clickablePick { picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            ) }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("PICK IMAGE", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    }
                }
            } else {
                androidx.compose.foundation.Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Wallpaper preview",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val fit = coverScale(bmp, viewSize, screenAspect)
                            val total = fit * userScale
                            scaleX = total
                            scaleY = total
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
                // Live dim overlay.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAmount))
                )
                // Crop guide (screen-aspect viewport outline).
                Box(
                    Modifier
                        .fillMaxSize()
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(2.dp))
                )
                // Aspect ratio badge.
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "1080 × ${"%.0f".format(1080 / screenAspect)}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            }
        }
        }

        // ---- Controls -------------------------------------------------------
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioSlider(
                label = "Dim overlay",
                valueText = "${(dimAmount * 100 / 0.6f).roundToInt().coerceIn(0, 100)}%",
                value = dimAmount,
                range = 0f..0.6f,
                tokens = tokens
            ) { dimAmount = it }

            StudioSlider(
                label = "Blur",
                valueText = "${blurDp.roundToInt()}dp",
                value = blurDp,
                range = 0f..20f,
                tokens = tokens
            ) { blurDp = it }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(tokens.surfaceVariant)
                        .clickablePick {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (sourceBitmap == null) "PICK IMAGE" else "REPLACE",
                        color = tokens.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    Modifier
                        .weight(1.4f)
                        .clip(RoundedCornerShape(50))
                        .background(if (sourceBitmap != null && !applying) tokens.accent else tokens.surfaceVariant)
                        .clickablePick(enabled = sourceBitmap != null && !applying) {
                            val bmp = sourceBitmap ?: return@clickablePick
                            applying = true
                            scope.launch {
                                val result = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val cropped = cropToViewport(
                                            bmp, viewSize, screenAspect, userScale, offset
                                        )
                                        val processed = applyEffects(
                                            cropped,
                                            dim = dimAmount,
                                            blurRadiusPx = blurDp * context.resources.displayMetrics.density
                                        )
                                        val wm = android.app.WallpaperManager.getInstance(context)
                                        wm.setBitmap(processed, null, true,
                                            android.app.WallpaperManager.FLAG_SYSTEM)
                                        processed.recycle()
                                        cropped.recycle()
                                    }
                                }
                                applying = false
                                status = if (result.isSuccess) "Wallpaper applied ✓"
                                else "Apply failed: ${result.exceptionOrNull()?.message}"
                            }
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (applying) {
                            Text("APPLYING…", color = tokens.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        } else {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("APPLY WALLPAPER", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
            status?.let {
                Text(it, color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Geometry + processing
// ---------------------------------------------------------------------------

/** Scale needed for the bitmap to *cover* the aspect-locked viewport. */
private fun coverScale(bmp: Bitmap, view: Size, aspect: Float): Float {
    if (view == Size.Zero || view.width <= 0f || view.height <= 0f) return 1f
    // The crop viewport is the full view box (already screen-shaped by layout).
    return max(view.width / bmp.width, view.height / bmp.height)
}

/** Crop the visible viewport out of the source bitmap at full resolution. */
private fun cropToViewport(
    bmp: Bitmap,
    view: Size,
    aspect: Float,
    userScale: Float,
    offset: Offset
): Bitmap {
    val fit = coverScale(bmp, view, aspect)
    val total = (fit * userScale).coerceAtLeast(0.0001f)
    // Viewport in source-pixel coordinates.
    val srcW = (view.width / total).coerceIn(1f, bmp.width.toFloat())
    val srcH = (view.height / total).coerceIn(1f, bmp.height.toFloat())
    // Where the viewport's top-left sits in source pixels.
    val displayedW = bmp.width * total
    val displayedH = bmp.height * total
    val leftInDisplay = (view.width - displayedW) / 2f + offset.x
    val topInDisplay = (view.height - displayedH) / 2f + offset.y
    var srcX = (-leftInDisplay / total)
    var srcY = (-topInDisplay / total)
    srcX = srcX.coerceIn(0f, (bmp.width - srcW).coerceAtLeast(0f))
    srcY = srcY.coerceIn(0f, (bmp.height - srcH).coerceAtLeast(0f))

    val x = srcX.roundToInt().coerceIn(0, bmp.width - 1)
    val y = srcY.roundToInt().coerceIn(0, bmp.height - 1)
    val w = min(srcW.roundToInt(), bmp.width - x).coerceAtLeast(1)
    val h = min(srcH.roundToInt(), bmp.height - y).coerceAtLeast(1)
    return Bitmap.createBitmap(bmp, x, y, w, h)
}

/**
 * Dim (0–60%) + separable box blur (0–20dp≈ radius). Pure Kotlin so it works
 * on every API level without RenderScript.
 */
private fun applyEffects(src: Bitmap, dim: Float, blurRadiusPx: Float): Bitmap {
    var bitmap = src
    val radius = blurRadiusPx.roundToInt().coerceIn(0, 48)
    if (radius > 0) {
        bitmap = boxBlur(bitmap, radius)
    }
    if (dim > 0f) {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        val paint = Paint().apply {
            color = AndroidColor.argb((dim * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)
            isAntiAlias = false
        }
        canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), paint)
        if (bitmap !== src) bitmap.recycle()
        bitmap = out
    }
    if (bitmap !== src && bitmap !== src) {
        // Caller recycles `src`; intermediate results are owned here.
    }
    return bitmap
}

/** Fast separable box blur (3 passes ≈ Gaussian). */
private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)

    // Horizontal pass.
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0; var a = 0; var n = 0
            for (k in -radius..radius) {
                val xx = x + k
                if (xx < 0 || xx >= w) continue
                val p = pixels[row + xx]
                a += (p shr 24) and 0xFF
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
                n++
            }
            tmp[row + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }
    // Vertical pass.
    for (x in 0 until w) {
        for (y in 0 until h) {
            var r = 0; var g = 0; var b = 0; var a = 0; var n = 0
            for (k in -radius..radius) {
                val yy = y + k
                if (yy < 0 || yy >= h) continue
                val p = tmp[yy * w + x]
                a += (p shr 24) and 0xFF
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
                n++
            }
            pixels[y * w + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
}

private fun decodeFullBitmap(context: android.content.Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val opts = android.graphics.BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, opts)
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it)
        }
    }
}.getOrNull()

// ---------------------------------------------------------------------------
// Small helpers
// ---------------------------------------------------------------------------

@Composable
private fun StudioSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tokens: ThemeTokens,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = tokens.onSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(110.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = tokens.accent,
                activeTrackColor = tokens.accent
            )
        )
        Text(
            valueText,
            color = tokens.accent,
            fontSize = 11.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            modifier = Modifier.width(52.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

/** clickable that no-ops while disabled (avoids nested clickable imports). */
private fun Modifier.clickablePick(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = this.then(
    Modifier.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectTapGestures(onTap = { onClick() })
    }
)

private val UnusedMatrix = Matrix()
private val UnusedRect = RectF()
