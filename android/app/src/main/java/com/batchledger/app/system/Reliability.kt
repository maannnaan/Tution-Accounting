package com.batchledger.app.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Everything that keeps background SMS capture alive on real Bangladeshi phones
 * (Xiaomi/Redmi, Realme/Oppo, Vivo, Samsung, Tecno/Infinix/itel, Walton, Symphony).
 */
object Reliability {

    fun hasSmsPermissions(context: Context): Boolean =
        granted(context, Manifest.permission.RECEIVE_SMS) && granted(context, Manifest.permission.READ_SMS)

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val smsPermissions = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)

    /** Direct system dialog "Let app always run in background?"; falls back to the settings list. */
    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        if (!tryStart(context, direct)) {
            tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    fun openAppSettings(context: Context) {
        tryStart(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }

    fun openNotificationSettings(context: Context) {
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (!tryStart(context, i)) openAppSettings(context)
    }

    private val manufacturer: String get() = Build.MANUFACTURER.lowercase()

    /** Known OEM "Autostart / background launch" screens. Tried in order; first that resolves wins. */
    private fun autostartIntents(): List<Intent> {
        fun c(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))
        return when {
            manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco") -> listOf(
                c("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            )
            manufacturer.contains("oppo") || manufacturer.contains("realme") || manufacturer.contains("oneplus") -> listOf(
                c("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                c("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                c("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                c("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            )
            manufacturer.contains("vivo") || manufacturer.contains("iqoo") -> listOf(
                c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                c("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            )
            manufacturer.contains("huawei") || manufacturer.contains("honor") -> listOf(
                c("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                c("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            )
            manufacturer.contains("samsung") -> listOf(
                c("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                c("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            )
            manufacturer.contains("asus") -> listOf(
                c("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
            )
            manufacturer.contains("tecno") || manufacturer.contains("infinix") || manufacturer.contains("itel") -> listOf(
                c("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            )
            else -> emptyList()
        }
    }

    fun hasOemAutostartScreen(context: Context): Boolean =
        autostartIntents().any { it.resolveActivity(context.packageManager) != null }

    fun openOemAutostart(context: Context): Boolean {
        for (i in autostartIntents()) if (tryStart(context, i)) return true
        openAppSettings(context)
        return false
    }

    /** Plain-language steps for the current phone brand, shown in Settings → Reliability. */
    fun manufacturerTips(): List<String> = when {
        manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco") -> listOf(
            "Security app → Autostart → turn ON for Batch Ledger.",
            "Settings → Apps → Batch Ledger → Battery saver → No restrictions.",
            "Open Recents, long-press Batch Ledger → tap the lock icon.",
        )
        manufacturer.contains("samsung") -> listOf(
            "Settings → Battery → Background usage limits → Never sleeping apps → add Batch Ledger.",
            "Settings → Apps → Batch Ledger → Battery → Unrestricted.",
        )
        manufacturer.contains("oppo") || manufacturer.contains("realme") || manufacturer.contains("oneplus") -> listOf(
            "Settings → Apps → Batch Ledger → Battery usage → allow background activity and Auto launch.",
            "Lock the app in Recents (pull down on its card).",
        )
        manufacturer.contains("vivo") || manufacturer.contains("iqoo") -> listOf(
            "i Manager → App manager → Autostart manager → allow Batch Ledger.",
            "Settings → Battery → Background power consumption → allow high background usage.",
        )
        manufacturer.contains("tecno") || manufacturer.contains("infinix") || manufacturer.contains("itel") -> listOf(
            "Phone Master → App management → Auto-start → allow Batch Ledger.",
            "Settings → Battery → App launch → Batch Ledger → Manage manually, all switches ON.",
        )
        else -> listOf(
            "Settings → Apps → Batch Ledger → Battery → Unrestricted / Don't optimise.",
            "Do not swipe the app away with 'Clear all' if your phone kills apps aggressively.",
        )
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
}
