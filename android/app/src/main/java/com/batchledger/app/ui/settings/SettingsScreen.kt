package com.batchledger.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.BuildConfig
import com.batchledger.app.core.Periods
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.ThemeMode
import com.batchledger.app.domain.engine.MessageTemplates
import com.batchledger.app.export.PrinterDevice
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.util.Share
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val failed by vm.failedCount.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val toast: (String) -> Unit = { actions.message(it, null, null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val s = settings ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).imePadding().padding(bottom = 32.dp),
        ) {
            if (busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(busy.orEmpty(), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp))
            }
            ProfileCard(s, vm, toast)
            MessagesCard(s, failed, vm, toast)
            ServerCard(s, vm, toast)
            Section("Reliability (Android 13–15+)") {
                Text(
                    "Fix every red item so payments are credited even with the screen off.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ReliabilityChecklist(Modifier.padding(top = 4.dp))
            }
            Section("SMS inbox") {
                Text(
                    "Look back through your inbox for bKash/Nagad payments the app missed (e.g. while the phone was off). Already-recorded TrxIDs are skipped.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { vm.scanInbox(7, toast) }, enabled = busy == null, modifier = Modifier.heightIn(min = 48.dp)) { Text("Last 7 days") }
                    OutlinedButton(onClick = { vm.scanInbox(60, toast) }, enabled = busy == null, modifier = Modifier.heightIn(min = 48.dp)) { Text("Last 60 days") }
                }
            }
            PrinterCard(s, vm, busy == null, toast)
            Section("Academic year & appearance") {
                AcademicStartPicker(s.academicYearStartMonth, vm::setAcademicStart)
                Text("Theme", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = s.themeMode == m, onClick = { vm.setTheme(m) },
                            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                        ) { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    }
                }
            }
            if (BuildConfig.DEBUG) DebugSmsCard(vm, toast)
            AboutCard(s)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun ProfileCard(s: AppSettings, vm: SettingsViewModel, toast: (String) -> Unit) {
    var name by rememberSaveable(s.centerName) { mutableStateOf(s.centerName) }
    var phone by rememberSaveable(s.centerPhone) { mutableStateOf(s.centerPhone) }
    var address by rememberSaveable(s.centerAddress) { mutableStateOf(s.centerAddress) }
    var bkash by rememberSaveable(s.bkashNumber) { mutableStateOf(s.bkashNumber) }
    var nagad by rememberSaveable(s.nagadNumber) { mutableStateOf(s.nagadNumber) }
    val dirty = name != s.centerName || phone != s.centerPhone || address != s.centerAddress || bkash != s.bkashNumber || nagad != s.nagadNumber
    val phoneKb = KeyboardOptions(keyboardType = KeyboardType.Phone)
    Section("Coaching centre") {
        OutlinedTextField(name, { name = it }, label = { Text("Centre name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it }, label = { Text("Contact phone") }, singleLine = true, keyboardOptions = phoneKb, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(address, { address = it }, label = { Text("Address (on receipts)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(bkash, { bkash = it }, label = { Text("bKash number") }, singleLine = true, keyboardOptions = phoneKb, modifier = Modifier.weight(1f))
            OutlinedTextField(nagad, { nagad = it }, label = { Text("Nagad number") }, singleLine = true, keyboardOptions = phoneKb, modifier = Modifier.weight(1f))
        }
        Text(
            "Guardians send money to these numbers with the student's ref code as Reference.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
        )
        FilledTonalButton(onClick = { vm.saveProfile(name, phone, address, bkash, nagad, toast) }, enabled = dirty, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
            Text("Save profile")
        }
    }
}

@Composable
private fun MessagesCard(s: AppSettings, failed: Int, vm: SettingsViewModel, toast: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Section("Guardian SMS") {
        Row(Modifier.fillMaxWidth().clickable { vm.setAutoConfirm(!s.autoConfirm) }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Auto-send payment confirmation", style = MaterialTheme.typography.bodyLarge)
                Text("Texts the guardian after every payment, cash or mobile.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = s.autoConfirm, onCheckedChange = vm::setAutoConfirm)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit templates") }
            if (failed > 0) {
                FilledTonalButton(onClick = { vm.retryFailed(toast) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry $failed failed") }
            }
        }
    }
    if (editing) TemplateSheet(s, onDismiss = { editing = false }) { c, r, i -> vm.saveTemplates(c, r, i) { toast(it); editing = false } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateSheet(s: AppSettings, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var confirmation by rememberSaveable { mutableStateOf(s.confirmationTemplate) }
    var reminder by rememberSaveable { mutableStateOf(s.reminderTemplate) }
    var instructions by rememberSaveable { mutableStateOf(s.instructionsTemplate) }
    val sample = remember(s) {
        mapOf(
            "name" to "Rahim Uddin", "ref" to "M10-04", "batch" to "Math 10", "amount" to "1,500", "due" to "0",
            "advance" to "0", "trxid" to "BGT7K2LM9Q", "receipt" to "R2612-0001", "date" to Periods.formatSmsDate(System.currentTimeMillis()),
            "month" to Periods.label(Periods.current()), "center" to s.centerName,
            "bkash" to s.bkashNumber.ifBlank { "01XXXXXXXXX" }, "nagad" to s.nagadNumber.ifBlank { "01XXXXXXXXX" },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Text("Message templates", style = MaterialTheme.typography.headlineSmall)
            Text("Placeholders are replaced per student:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MessageTemplates.PLACEHOLDERS.forEach { p -> AssistChip(onClick = {}, label = { Text("{$p}") }) }
            }
            TemplateField("Payment confirmation", confirmation, MessageTemplates.DEFAULT_CONFIRMATION, sample) { confirmation = it }
            TemplateField("Due reminder", reminder, MessageTemplates.DEFAULT_REMINDER, sample) { reminder = it }
            TemplateField("Payment instructions", instructions, MessageTemplates.DEFAULT_INSTRUCTIONS, sample) { instructions = it }
            FilledTonalButton(onClick = { onSave(confirmation, reminder, instructions) }, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).heightIn(min = 52.dp)) {
                Text("Save templates")
            }
        }
    }
}

@Composable
private fun TemplateField(label: String, value: String, default: String, sample: Map<String, String>, onChange: (String) -> Unit) {
    val rendered = MessageTemplates.render(value, sample)
    val parts = MessageTemplates.smsParts(rendered)
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (value != default) TextButton(onClick = { onChange(default) }) { Text("Reset") }
    }
    OutlinedTextField(value, onChange, minLines = 3, modifier = Modifier.fillMaxWidth())
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(rendered, style = MaterialTheme.typography.bodySmall)
            Text(
                "${rendered.length} chars · $parts SMS part${if (parts == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = if (parts > 2) Finance.partial.content else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ServerCard(s: AppSettings, vm: SettingsViewModel, toast: (String) -> Unit) {
    var url by rememberSaveable(s.apiBaseUrl) { mutableStateOf(s.apiBaseUrl.takeUnless { it.contains("example.com") }.orEmpty()) }
    var key by rememberSaveable(s.apiKey) { mutableStateOf(s.apiKey) }
    var show by remember { mutableStateOf(false) }
    Section("Cloud backup & SMS gateway") {
        Text(
            if (s.backendConfigured) "Last synced: ${if (s.lastSyncAt > 0) Periods.formatDateTime(s.lastSyncAt) else "never"}"
            else "Optional. Everything works offline; connect your server to back up data across phones and send guardian SMS.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            url, { url = it.trim() }, label = { Text("Server address") }, placeholder = { Text("https://ledger.yourcentre.com/") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        OutlinedTextField(
            key, { key = it.trim() }, label = { Text("API key") }, singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide key" else "Show key") }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            FilledTonalButton(onClick = { vm.saveBackend(url, key, toast) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Save & sync") }
            OutlinedButton(onClick = { vm.syncNow(toast) }, enabled = s.backendConfigured, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sync now") }
        }
    }
}

@Composable
private fun PrinterCard(s: AppSettings, vm: SettingsViewModel, idle: Boolean, toast: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<PrinterDevice>>(emptyList()) }
    val openPicker = {
        devices = vm.pairedPrinters()
        if (devices.isEmpty()) toast("No paired devices. Pair the printer in Bluetooth settings first (PIN is usually 0000 or 1234).")
        else picking = true
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openPicker() else toast("Bluetooth permission is needed to print")
    }
    Section("Thermal printer (58/80 mm)") {
        Text(
            if (s.printerAddress.isBlank()) "No printer selected. Receipts can still be shared as PDF."
            else "Selected: ${s.printerAddress}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 31 && !vm.printerPermissionGranted()) permission.launch(Manifest.permission.BLUETOOTH_CONNECT) else openPicker()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Choose printer") }
            if (s.printerAddress.isNotBlank()) {
                OutlinedButton(onClick = { vm.testPrint(s.printerAddress, toast) }, enabled = idle, modifier = Modifier.heightIn(min = 48.dp)) { Text("Test print") }
            }
        }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Paired Bluetooth devices") },
            text = {
                Column {
                    devices.forEach { d ->
                        Row(
                            Modifier.fillMaxWidth().selectable(d.address == s.printerAddress) { vm.setPrinter(d.address); picking = false }.heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = d.address == s.printerAddress, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(d.name, style = MaterialTheme.typography.bodyLarge)
                                Text(d.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun AcademicStartPicker(month: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = { m: Int -> Month.of(m).getDisplayName(TextStyle.FULL, Locale.getDefault()) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Academic year starts in", style = MaterialTheme.typography.bodyLarge)
            Text("Sets the 12 months shown in the fee matrix and batch sheets.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            TextButton(onClick = { open = true }) { Text(name(month)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                (1..12).forEach { m -> DropdownMenuItem(text = { Text(name(m)) }, onClick = { onPick(m); open = false }) }
            }
        }
    }
}

@Composable
private fun AboutCard(s: AppSettings) {
    val context = LocalContext.current
    Section("About") {
        Text("Batch Ledger ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Your data lives on this phone first. Mobile-money SMS are read only from the official bKash and NAGAD senders and never leave the device except as payment records synced to your own server.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
        )
        if (s.deviceId.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Device ID: ${s.deviceId.take(8)}…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { Share.copy(context, "Device ID", s.deviceId) }) { Text("Copy") }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Debug builds only: lets you exercise auto-verification on an emulator or test phone. */
@Composable
private fun DebugSmsCard(vm: SettingsViewModel, toast: (String) -> Unit) {
    fun sample(provider: String): String {
        val trx = (1..10).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
        val date = Periods.formatSmsDate(System.currentTimeMillis())
        return if (provider == "NAGAD") {
            "Money Received.\nAmount: Tk 1,500.00\nSender: 01712345678\nRef: M10-04\nTxnID: ${trx.take(8)}\nBalance: Tk 3,000.00\n$date 10:30"
        } else {
            "You have received Tk 1,500.00 from 01712345678. Ref M10-04. Fee Tk 0.00. Balance Tk 12,345.67. TrxID $trx at $date 10:30"
        }
    }
    var provider by rememberSaveable { mutableStateOf("bKash") }
    var body by rememberSaveable { mutableStateOf(sample("bKash")) }
    Section("Developer: simulate payment SMS") {
        Text(
            "Debug build only. Runs the real SMS pipeline as if this text came from the official sender. Change the Ref to one of your students; each sample gets a fresh TrxID.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            listOf("bKash", "NAGAD").forEachIndexed { i, p ->
                SegmentedButton(selected = provider == p, onClick = { provider = p; body = sample(p) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) {
                    Text(if (p == "NAGAD") "Nagad" else p)
                }
            }
        }
        OutlinedTextField(body, { body = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        FilledTonalButton(
            onClick = { vm.simulateSms(provider, body); toast("Simulated $provider SMS"); body = sample(provider) },
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
        ) { Text("Simulate incoming SMS") }
    }
}
