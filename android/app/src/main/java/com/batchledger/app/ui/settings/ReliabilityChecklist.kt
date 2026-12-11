package com.batchledger.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.batchledger.app.system.Reliability
import com.batchledger.app.ui.theme.Finance

data class ReliabilityStatus(val sms: Boolean, val notifications: Boolean, val battery: Boolean, val autostartScreen: Boolean) {
    val essentialsOk: Boolean get() = sms && notifications && battery
}

/**
 * The four things that decide whether a bKash SMS turns into a receipt while the phone sits
 * in a pocket: SMS access, notifications, battery exemption and (on Chinese OEM skins)
 * autostart. Re-checked every time the user comes back from a system settings screen.
 */
@Composable
fun ReliabilityChecklist(
    modifier: Modifier = Modifier,
    showTips: Boolean = true,
    onStatus: (ReliabilityStatus) -> Unit = {},
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val status = remember(tick) {
        ReliabilityStatus(
            sms = Reliability.hasSmsPermissions(context),
            notifications = Reliability.hasNotificationPermission(context),
            battery = Reliability.isIgnoringBatteryOptimizations(context),
            autostartScreen = Reliability.hasOemAutostartScreen(context),
        )
    }
    LaunchedEffect(status) { onStatus(status) }
    var smsAsked by rememberSaveable { mutableStateOf(false) }
    var notifAsked by rememberSaveable { mutableStateOf(false) }
    var autostartOpened by rememberSaveable { mutableStateOf(false) }

    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { smsAsked = true; tick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifAsked = true; tick++ }

    Column(modifier) {
        CheckRow(
            title = "Read bKash / Nagad SMS",
            detail = if (status.sms) "Payments are booked the moment the SMS arrives."
            else if (smsAsked && Build.VERSION.SDK_INT >= 33) "Blocked? Open App info → ⋮ (top right) → Allow restricted settings, then allow SMS."
            else "Needed to credit payments automatically. Only messages from bKash and NAGAD are read.",
            ok = status.sms,
            actionLabel = if (smsAsked) "Open settings" else "Allow",
            onFix = { if (smsAsked) Reliability.openAppSettings(context) else smsLauncher.launch(Reliability.smsPermissions) },
        )
        CheckRow(
            title = "Notifications",
            detail = if (status.notifications) "You'll be told about every payment and anything that needs review."
            else "So you hear about payments that need a student assigned.",
            ok = status.notifications,
            actionLabel = if (notifAsked || Build.VERSION.SDK_INT < 33) "Open settings" else "Allow",
            onFix = {
                if (Build.VERSION.SDK_INT >= 33 && !notifAsked) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else Reliability.openNotificationSettings(context)
            },
        )
        CheckRow(
            title = "Run in background (battery)",
            detail = if (status.battery) "Android won't put the SMS processor to sleep."
            else "Without this, Android may delay or drop SMS processing when the screen is off.",
            ok = status.battery,
            actionLabel = "Allow",
            onFix = { Reliability.requestIgnoreBatteryOptimizations(context) },
        )
        if (status.autostartScreen) {
            CheckRow(
                title = "Autostart (${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }})",
                detail = "This phone brand blocks apps from starting after a reboot unless you allow it. Turn Batch Ledger ON in the list that opens.",
                ok = if (autostartOpened) null else false,
                actionLabel = "Open",
                onFix = { autostartOpened = true; Reliability.openOemAutostart(context) },
            )
        }
        if (showTips) {
            Text("Tips for your phone", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            Reliability.manufacturerTips().forEachIndexed { i, tip ->
                Text("${i + 1}. $tip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
            }
            TextButton(onClick = { Reliability.openAppSettings(context) }) { Text("Open app info") }
        }
    }
}

@Composable
private fun CheckRow(title: String, detail: String, ok: Boolean?, actionLabel: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint) = when (ok) {
            true -> Icons.Filled.CheckCircle to Finance.paid.content
            false -> Icons.Filled.ErrorOutline to Finance.overdue.content
            null -> Icons.Filled.HelpOutline to Finance.partial.content
        }
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok != true) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) { Text(actionLabel) }
        }
    }
}
