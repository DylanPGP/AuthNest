package com.authnest.app.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class ThemeMode { System, Light, Dark }

enum class Accent(val key: String, val dark: Long, val light: Long) {
    Amber("amber", 0xFFF2A33C, 0xFFB86E00),
    Blue("blue", 0xFF5AA9FF, 0xFF1B6FD6),
    Green("green", 0xFF4CC38A, 0xFF1B8A55),
    Violet("violet", 0xFFA78BFA, 0xFF6B46D6),
    Rose("rose", 0xFFFF7A9C, 0xFFC4285A);

    companion object {
        fun from(key: String?): Accent = entries.firstOrNull { it.key == key } ?: Amber
    }
}

data class Appearance(
    val mode: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Amber,
    val hasBackground: Boolean = false,
    val bgOpacity: Float = 0.25f,
    val bgVersion: Int = 0
)

/** Non-sensitive preferences only. Tokens live in [com.authnest.app.data.secure.TokenStore]. */
class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("authnest_prefs", Context.MODE_PRIVATE)

    val backgroundFile: File get() = File(context.filesDir, "background.jpg")
    val stagedFile: File get() = File(context.cacheDir, "background_staged.jpg")

    private val _appearance = MutableStateFlow(loadAppearance())
    val appearance: StateFlow<Appearance> = _appearance.asStateFlow()

    private val _identity = MutableStateFlow(loadIdentity())
    val identity: StateFlow<GitIdentity> = _identity.asStateFlow()

    var lastRepo: String?
        get() = prefs.getString("last_repo", null)
        set(v) { prefs.edit().putString("last_repo", v).apply() }

    private fun loadAppearance(): Appearance = Appearance(
        mode = runCatching { ThemeMode.valueOf(prefs.getString("mode", "System")!!) }.getOrDefault(ThemeMode.System),
        accent = Accent.from(prefs.getString("accent", null)),
        hasBackground = prefs.getBoolean("has_bg", false) && backgroundFile.exists(),
        bgOpacity = prefs.getFloat("bg_opacity", 0.25f),
        bgVersion = prefs.getInt("bg_version", 0)
    )

    fun saveAppearance(a: Appearance) {
        prefs.edit()
            .putString("mode", a.mode.name)
            .putString("accent", a.accent.key)
            .putBoolean("has_bg", a.hasBackground)
            .putFloat("bg_opacity", a.bgOpacity)
            .putInt("bg_version", a.bgVersion)
            .apply()
        _appearance.value = a
    }

    private fun loadIdentity() = GitIdentity(
        authorName = prefs.getString("id_author_name", "").orEmpty(),
        authorEmail = prefs.getString("id_author_email", "").orEmpty(),
        committerName = prefs.getString("id_committer_name", "").orEmpty(),
        committerEmail = prefs.getString("id_committer_email", "").orEmpty(),
        authorDate = prefs.getString("id_author_date", "").orEmpty(),
        committerDate = prefs.getString("id_committer_date", "").orEmpty(),
        defaultMessage = prefs.getString("id_default_message", "").orEmpty()
    )

    fun saveIdentity(i: GitIdentity) {
        prefs.edit()
            .putString("id_author_name", i.authorName)
            .putString("id_author_email", i.authorEmail)
            .putString("id_committer_name", i.committerName)
            .putString("id_committer_email", i.committerEmail)
            .putString("id_author_date", i.authorDate)
            .putString("id_committer_date", i.committerDate)
            .putString("id_default_message", i.defaultMessage)
            .apply()
        _identity.value = i
    }

    /** Copies a picked image into app-private cache (downscaled, EXIF-rotated). Returns false on failure. */
    fun stageBackground(uri: Uri): Boolean = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / sample > 2000) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return@runCatching false
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val bmp = if (degrees != 0f) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
        } else decoded
        stagedFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        true
    }.getOrDefault(false)

    fun commitStagedBackground(): Boolean {
        if (!stagedFile.exists()) return false
        backgroundFile.delete()
        return stagedFile.renameTo(backgroundFile) || runCatching {
            stagedFile.copyTo(backgroundFile, overwrite = true); stagedFile.delete(); true
        }.getOrDefault(false)
    }

    fun discardStaged() { stagedFile.delete() }
    fun removeBackground() { backgroundFile.delete(); stagedFile.delete() }
}
