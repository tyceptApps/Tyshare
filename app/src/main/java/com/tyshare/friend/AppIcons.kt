package com.tyshare.friend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The real launcher icon of an app being shared.
 * Sender: reads it from the installed app and ships a small PNG inside the transfer manifest.
 * Receiver: keeps that PNG, so the app shows its own logo while receiving and in the Transfers list afterwards.
 */
object AppIcons {
    val pkg = HashMap<String, String>()      // file name -> package name (sender side)
    val bmp = HashMap<String, Bitmap>()      // file name -> icon
    lateinit var dir: File                   // saved icons, one <itemId>.png per item

    private fun fromPkg(ctx: Context, p: String): Bitmap? = try { ctx.packageManager.getApplicationIcon(p).toBitmap(96, 96) } catch (e: Exception) { null }

    private fun bitmapFor(ctx: Context, name: String): Bitmap? = bmp[name] ?: pkg[name]?.let { fromPkg(ctx, it) }?.also { bmp[name] = it }

    /** Base64 PNG for the transfer manifest, or null if this file isn't an installed app. */
    fun b64(ctx: Context, name: String): String? {
        val b = bitmapFor(ctx, name) ?: return null
        val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o)
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    /** Receiver: remember the icon that came with the manifest. */
    fun learn(name: String, b64: String) {
        if (b64.isEmpty()) return
        try { val raw = Base64.decode(b64, Base64.NO_WRAP); BitmapFactory.decodeByteArray(raw, 0, raw.size)?.let { bmp[name] = it } } catch (e: Exception) { }
    }

    private var labels: Map<String, String>? = null
    private fun clean(s: String) = s.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().lowercase()

    /** Icon of the installed app whose name matches this file name (e.g. "Block Blast.apks"), for items that never had an icon saved. */
    fun byLabel(ctx: Context, name: String): ImageBitmap? {
        val m = labels ?: synchronized(this) {
            labels ?: run {
                val pm = ctx.packageManager
                val r = HashMap<String, String>()
                try { for (ai in pm.getInstalledApplications(0)) r.putIfAbsent(clean(pm.getApplicationLabel(ai).toString()), ai.packageName) } catch (e: Exception) { }
                labels = r; r
            }
        }
        val pk = m[clean(name.substringBeforeLast('.'))] ?: return null
        val b = fromPkg(ctx, pk) ?: return null
        bmp[name] = b
        return b.asImageBitmap()
    }

    fun forName(ctx: Context, name: String): ImageBitmap? = bitmapFor(ctx, name)?.asImageBitmap()

    fun forItem(ctx: Context, name: String, id: String?): ImageBitmap? {
        if (id != null) { val f = File(dir, "$id.png"); if (f.exists()) BitmapFactory.decodeFile(f.path)?.let { return it.asImageBitmap() } }
        return forName(ctx, name)
    }

    /** Keep the icon next to the saved item so it survives restarts. */
    fun saveFor(ctx: Context, id: String, name: String) {
        val b = bitmapFor(ctx, name) ?: return
        try { File(dir, "$id.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (e: Exception) { }
    }
}
