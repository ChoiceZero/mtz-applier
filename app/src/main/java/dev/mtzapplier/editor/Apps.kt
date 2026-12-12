package dev.mtzapplier.editor

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An app on the home screen: the icons a theme can replace. */
data class AppEntry(val pkg: String, val label: String, val activity: String)

object InstalledApps {
    fun launcher(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.activityInfo.name) }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun icon(context: Context, pkg: String): Drawable? = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
}

/** An installed icon pack (the ADW/Nova format most packs use). */
data class IconPack(val pkg: String, val label: String)

/** What an icon pack maps: app components to drawables, and its fallback for other apps. */
data class IconPackFilter(
    val icons: Map<String, String>,
    val back: String?,
    val mask: String?,
    val upon: String?,
    val scale: Float,
) {
    /** The drawable for [app]: its exact activity, or any activity of its package. */
    fun drawableFor(app: AppEntry): String? =
        icons["${app.pkg}/${app.activity}"] ?: icons.entries.firstOrNull { it.key.substringBefore('/') == app.pkg }?.value
}

object IconPacks {
    private val ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme", "com.teslacoilsw.launcher.THEME")

    fun installed(context: Context): List<IconPack> {
        val pm = context.packageManager
        return ACTIONS.flatMap { pm.queryIntentActivities(Intent(it), PackageManager.GET_META_DATA) }
            .map { IconPack(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    private fun resources(context: Context, pack: String): Resources = context.packageManager.getResourcesForApplication(pack)

    fun filter(context: Context, pack: String): IconPackFilter = filter(resources(context, pack), pack)

    /** The pack's `appfilter.xml`, from [res] (an installed pack's, or an `.apk` file's). */
    @SuppressLint("DiscouragedApi") // Icon packs are only addressable by resource name.
    fun filter(res: Resources, pack: String): IconPackFilter {
        val parser: XmlPullParser = res.getIdentifier("appfilter", "xml", pack).takeIf { it != 0 }?.let { res.getXml(it) }
            ?: runCatching {
                val input = res.assets.open("appfilter.xml")
                XmlPullParserFactory.newInstance().newPullParser().apply { setInput(input, "utf-8") }
            }.getOrNull()
            ?: return IconPackFilter(emptyMap(), null, null, null, 1f)
        val icons = LinkedHashMap<String, String>()
        var back: String? = null
        var mask: String? = null
        var upon: String? = null
        var scale = 1f
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        val component = parser.getAttributeValue(null, "component")
                        val drawable = parser.getAttributeValue(null, "drawable")
                        val inner = component?.removePrefix("ComponentInfo{")?.removeSuffix("}")
                        if (inner != null && drawable != null && '/' in inner) {
                            val (pkg, cls) = inner.split('/', limit = 2)
                            icons.putIfAbsent("$pkg/${if (cls.startsWith(".")) pkg + cls else cls}", drawable)
                        }
                    }
                    "iconback" -> back = back ?: parser.getAttributeValue(null, "img1") ?: parser.getAttributeValue(null, "img")
                    "iconmask" -> mask = parser.getAttributeValue(null, "img1") ?: parser.getAttributeValue(null, "img")
                    "iconupon" -> upon = parser.getAttributeValue(null, "img1") ?: parser.getAttributeValue(null, "img")
                    "scale" -> scale = parser.getAttributeValue(null, "factor")?.toFloatOrNull() ?: 1f
                }
            }
            parser.next()
        }
        return IconPackFilter(icons, back, mask, upon, scale)
    }

    fun drawable(context: Context, pack: String, name: String): Drawable? =
        runCatching { drawable(resources(context, pack), pack, name) }.getOrNull()

    @SuppressLint("DiscouragedApi")
    fun drawable(res: Resources, pack: String, name: String): Drawable? = runCatching {
        val id = res.getIdentifier(name, "drawable", pack).takeIf { it != 0 } ?: res.getIdentifier(name, "mipmap", pack)
        if (id == 0) null else res.getDrawable(id, null)
    }.getOrNull()
}
