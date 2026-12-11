package org.nookling.phone

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * Brings the app's own switches back after the system took them away.
 *
 * MagicOS force-stops the app when it is swiped away or cleaned up, and Android then turns off a
 * force-stopped app's accessibility service (「看屏幕」). If the owner granted WRITE_SECURE_SETTINGS once
 * over adb (`adb shell pm grant org.nookling.phone android.permission.WRITE_SECURE_SETTINGS`), the app
 * puts its own ScreenEyeService back on when it is opened again. Only this app's entry is added; every
 * other accessibility service in the list is kept as it was. Without the grant nothing happens and the
 * app asks the owner to switch it on in Settings, as before.
 *
 * The notification listener stays allowed after a force-stop but is left unbound; asking for a rebind
 * needs no special permission.
 */
object PermissionRestore {
    private const val TAG = Pages.TAG

    fun canRestore(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Safe to call often (activity/service start); does nothing when everything is already on. */
    fun run(context: Context) {
        restoreScreenEye(context)
        rebindNoticeListener(context)
    }

    private fun restoreScreenEye(context: Context) {
        if (ScreenEyeService.isEnabledInSettings(context)) return
        if (!canRestore(context)) return
        val me = ComponentName(context, ScreenEyeService::class.java).flattenToString()
        runCatching {
            val cr = context.contentResolver
            val raw = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val entries = raw.split(':').map { it.trim() }.filter { it.isNotEmpty() && !it.equals(me, ignoreCase = true) }
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (entries + me).joinToString(":"))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            Log.i(TAG, "screen-eye accessibility service switched back on")
        }.onFailure { Log.w(TAG, "could not switch screen-eye back on", it) }
    }

    private fun rebindNoticeListener(context: Context) {
        if (Build.VERSION.SDK_INT < 24) return
        if (MessageNoticeService.running || !MessageNoticeService.isEnabledInSettings(context)) return
        runCatching {
            NotificationListenerService.requestRebind(ComponentName(context, MessageNoticeService::class.java))
        }.onFailure { Log.w(TAG, "notice listener rebind failed", it) }
    }
}
