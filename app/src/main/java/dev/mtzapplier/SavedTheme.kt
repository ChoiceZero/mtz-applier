package dev.mtzapplier

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** The theme the user picked, kept in app storage so it can be applied again later. */
data class LoadedTheme(val file: File, val info: MtzInfo, val sentAt: Long?)

/**
 * Keeps one theme: the last file the user opened, copied into app storage (`files/theme/`), so it
 * stays available after the original moves and can be reapplied from the notification.
 */
object SavedTheme {
    private const val PREFS = "saved_theme"
    private const val KEY_METHOD = "method"
    private const val KEY_SENT_AT = "sent_at"

    private fun dir(context: Context) = File(context.filesDir, "theme")

    /** The kept theme file, or null if none was opened yet. */
    fun file(context: Context): File? = dir(context).listFiles { f -> f.isFile && f.extension == "mtz" }?.firstOrNull()

    /** The kept theme with what it says about itself, or null if there is none (or it broke). */
    fun load(context: Context): LoadedTheme? {
        val file = file(context) ?: return null
        val info = runCatching { MtzFile.read(file) }.getOrNull() ?: return null
        return LoadedTheme(file, info, sentAt(context))
    }

    /**
     * Copies the theme at [uri] into app storage, replacing the kept one. Throws
     * [NotAThemeException] (and keeps the old theme) if the file isn't a theme.
     */
    fun import(context: Context, uri: Uri): LoadedTheme {
        val dir = dir(context).apply { mkdirs() }
        val incoming = File(context.cacheDir, "incoming.mtz")
        try {
            val input = checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }
            input.use { src -> incoming.outputStream().use { src.copyTo(it) } }
            val info = MtzFile.read(incoming)
            // Some providers give no file name; the theme's own title is the next best thing.
            val name = MtzFile.safeFileName(displayName(context, uri) ?: info.title)
            dir.listFiles()?.forEach { it.delete() }
            val kept = File(dir, name)
            incoming.copyTo(kept, overwrite = true)
            prefs(context).edit().remove(KEY_SENT_AT).apply()
            return LoadedTheme(kept, info, null)
        } finally {
            incoming.delete()
        }
    }

    /** When the kept theme was last handed to Themes, or null if it wasn't yet. */
    fun sentAt(context: Context): Long? = prefs(context).getLong(KEY_SENT_AT, 0L).takeIf { it > 0 }

    /** Records a handoff that opened Themes, and the way in that worked. */
    fun remember(context: Context, method: ApplyMethod) {
        prefs(context).edit()
            .putString(KEY_METHOD, method.name)
            .putLong(KEY_SENT_AT, System.currentTimeMillis())
            .apply()
    }

    /** The way in that last worked; [ApplyMethod.Apply] until one did. */
    fun method(context: Context): ApplyMethod =
        prefs(context).getString(KEY_METHOD, null)
            ?.let { name -> ApplyMethod.entries.firstOrNull { it.name == name } }
            ?: ApplyMethod.Apply

    /**
     * Hands the kept theme to Themes with [method], and on success remembers it and turns Keep
     * theme on. Null when no theme was opened yet.
     */
    fun apply(context: Context, method: ApplyMethod = method(context)): ThemeHandoff? {
        val file = file(context) ?: return null
        return ThemesApp.handOff(context, file, method).also { handoff ->
            if (handoff is ThemeHandoff.Opened) {
                remember(context, method)
                ThemeKeeper.start(context)
            }
        }
    }

    /** The file's name as its provider tells it, or null if it doesn't. */
    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
