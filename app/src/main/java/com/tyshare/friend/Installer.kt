package com.tyshare.friend

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Installs a received .apk, or an .apks / .xapk bundle (base + split APKs), straight from Tyshare.
 * Apps with split APKs are sent as one .apks bundle, and Android's normal installer can't open that,
 * so we hand every APK inside it to the system PackageInstaller in a single session.
 */
// Install lang, ayaw pangutana
object Installer {
    private const val ACT = "com.tyshare.friend.INSTALL_RESULT"
    private var listening = false
    private var host: java.lang.ref.WeakReference<Activity?>? = null

    // Unsa na nahitabo, bay
    var status by mutableStateOf("")

    private fun Context.findActivity(): Activity? {
        var c: Context = this
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun askAllow(ctx: Context) {
        try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
    }

    private fun listen(app: Context) {
        if (listening) return
        listening = true
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val code = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
                when (code) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION") val confirm = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm == null) { status = "Android didn’t give an install screen"; c.say(status); return }
                        val a = host?.get()
                        try {
                            // Activity gamita, dili background
                            if (a != null && !a.isFinishing) a.startActivity(confirm) else c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            status = ""
                        } catch (e: Exception) { status = "Couldn’t open the installer: ${e.message}"; c.say(status) }
                    }
                    PackageInstaller.STATUS_SUCCESS -> { status = "Installed"; c.say("Installed") }
                    else -> { val m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed"; status = "$m (code $code)"; c.say(m) }
                }
            }
        }, IntentFilter(ACT), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Blocking (copies the file): call from a background thread. Throws if the package can't be read. */
    fun install(ctx: Context, file: File, name: String) {
        val app = ctx.applicationContext
        host = java.lang.ref.WeakReference(ctx.findActivity())
        status = "Preparing, big apps take a moment…"
        val pi = app.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        val s = pi.openSession(id)
        try {
            var n = 0
            val bundle = name.endsWith(".apks", true) || name.endsWith(".xapk", true)
            if (bundle) {
                ZipInputStream(file.inputStream().buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (!e.isDirectory && e.name.endsWith(".apk", true)) s.openWrite("part${n++}.apk", 0, -1).use { o -> z.copyTo(o, 256 * 1024); s.fsync(o) }
                        z.closeEntry()
                    }
                }
            } else {
                s.openWrite("base.apk", 0, file.length()).use { o -> file.inputStream().use { it.copyTo(o, 256 * 1024) }; s.fsync(o) }
                n = 1
            }
            if (n == 0) throw IllegalStateException("No APK files inside")
            listen(app)
            val pend = PendingIntent.getBroadcast(app, id, Intent(ACT).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
            s.commit(pend.intentSender)
            status = "Waiting for Android’s install screen…"
        } catch (e: Exception) {
            status = "Couldn’t install: ${e.message}"; s.abandon(); throw e
        } finally { s.close() }
    }
}
