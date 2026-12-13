package com.btsoftware.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.ConcurrentHashMap

/**
 * External icon pack APK parser — reads `res/xml/appfilter.xml` from any
 * installed icon pack and maps component names to scaled bitmaps.
 */
class IconPackManager(private val context: Context) {

    data class PackIcon(val componentName: String, val bitmap: ImageBitmap?)

    data class LoadedPack(
        val packageName: String,
        val componentIcons: Map<String, PackIcon>
    )

    /** componentKey ("pkg/cls") → pack icon resource name. */
    private val componentToResource = ConcurrentHashMap<String, String>()

    /** Package whose resources hold the drawable icons (the pack itself). */
    private var loadedPackPackage: String? = null

    fun load(iconPackPackage: String): LoadedPack {
        componentToResource.clear()
        loadedPackPackage = iconPackPackage
        val icons = HashMap<String, PackIcon>()
        runCatching {
            val packContext = context.createPackageContext(
                iconPackPackage,
                Context.CONTEXT_IGNORE_SECURITY
            )
            val res = packContext.resources
            // appfilter.xml lives in res/xml/ of the pack APK.
            val xmlId = res.getIdentifier("appfilter", "xml", iconPackPackage)
            if (xmlId != 0) {
                parseAppFilter(packContext, xmlId, icons)
            }
            // Some packs also ship an icon pack metadata intent; nothing else needed.
        }
        return LoadedPack(iconPackPackage, icons)
    }

    private fun parseAppFilter(
        packContext: Context,
        xmlId: Int,
        out: MutableMap<String, PackIcon>
    ) {
        val parser: XmlResourceParser = packContext.resources.getXml(xmlId)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val component = parser.getAttributeValue(null, "component")
                val drawableName = parser.getAttributeValue(null, "drawable")
                if (component != null && drawableName != null) {
                    // component format: "ComponentInfo{pkg/cls}"
                    val cleaned = component
                        .removePrefix("ComponentInfo{")
                        .removeSuffix("}")
                    componentToResource[cleaned] = drawableName
                    out[cleaned] = PackIcon(cleaned, null)
                }
            }
            event = parser.next()
        }
        parser.close()
    }

    /** Resolve a component to a bitmap from the pack, applying mask if provided. */
    fun iconFor(packageName: String, activityName: String, sizePx: Int): ImageBitmap? {
        val key = "$packageName/$activityName"
        val resourceName = componentToResource[key] ?: return null
        // Drawables live in the icon-pack APK, not the target app's APK.
        val packPkg = loadedPackPackage ?: return null
        return runCatching {
            val packContext = context.createPackageContext(
                packPkg,
                Context.CONTEXT_IGNORE_SECURITY
            )
            val res = packContext.resources
            val id = res.getIdentifier(
                resourceName, "drawable",
                packPkg
            )
            if (id == 0) return null
            val drawable: Drawable = res.getDrawable(id, null)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = if (drawable.intrinsicWidth > sizePx * 2) 2 else 1
            }
            val bmp = drawableToScaledBitmap(drawable, sizePx) ?: return null
            @Suppress("UNUSED_VARIABLE")
            val unused = opts
            bmp
        }.getOrNull()
    }

    private fun componentPackageOf(key: String): String? = key.substringBefore('/', null)

    private fun drawableToScaledBitmap(drawable: Drawable, size: Int): ImageBitmap? = runCatching {
        val bitmap = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else size
        val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else size
        val scale = minOf(size.toFloat() / w, size.toFloat() / h)
        val dw = (w * scale).toInt()
        val dh = (h * scale).toInt()
        val left = (size - dw) / 2
        val top = (size - dh) / 2
        drawable.setBounds(left, top, left + dw, top + dh)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()

    companion object {
        /** Installed packages that declare an icon pack intent filter. */
        fun availableIconPacks(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            val intent = android.content.Intent("org.adw.launcher.THEMES")
                .addCategory("org.adw.launcher.THEME")
            val legacy = android.content.Intent("com.gau.go.launcherex.theme")
            val list = mutableListOf<Pair<String, String>>()
            runCatching {
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).forEach { info ->
                    list += info.activityInfo.packageName to
                        info.loadLabel(pm).toString()
                }
                pm.queryIntentActivities(legacy, PackageManager.MATCH_ALL).forEach { info ->
                    val pkg = info.activityInfo.packageName
                    if (list.none { it.first == pkg }) {
                        list += pkg to info.loadLabel(pm).toString()
                    }
                }
            }
            return list.sortedBy { it.second.lowercase() }
        }
    }
}
