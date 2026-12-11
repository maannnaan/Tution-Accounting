package com.batchledger.app.ui.sms

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SmsFailed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.entity.SmsMessageEntity
import com.batchledger.app.domain.model.MobileProvider
import com.batchledger.app.domain.model.SmsStatus
import com.batchledger.app.domain.sms.MatchSuggestion
import com.batchledger.app.system.Reliability
import com.batchledger.app.ui.components.AlertBanner
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.StatusPill
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.theme.Tone
import com.batchledger.app.ui.util.rememberHaptics

@Composable
fun SmsInboxScreen(onOpenStudent: (String) -> Unit, vm: SmsInboxViewModel = hiltViewModel()) {
    val review by vm.review.collectAsStateWithLifecycle()
    val all by vm.all.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var tab by remember { mutableIntStateOf(0) }
    var hasPermission by remember { mutableStateOf(Reliability.hasSmsPermissions(context)) }
    var pasteOpen by remember { mutableStateOf(false) }
    var assignFor by remember { mutableStateOf<ReviewItem?>(null) }
    var detail by remember { mutableStateOf<SmsMessageEntity?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasPermission = Reliability.hasSmsPermissions(context) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = Reliability.hasSmsPermissions(context)
        if (hasPermission) vm.scan(30) { r -> actions.message("Scanned ${r.scanned} SMS · ${r.credited} credited · ${r.queued} to review", null, null) }
    }

    val assign: (ReviewItem, String, Long?) -> Unit = { item, studentId, amount ->
        vm.assign(item.sms.id, studentId, amount) { ok, msg ->
            if (ok) {
                haptics.confirm()
                actions.message(msg, "Undo") { vm.undo(item.sms.id) }
            } else {
                haptics.reject(); actions.message(msg, null, null)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SMS Inbox") },
                actions = {
                    IconButton(onClick = { pasteOpen = true }) { Icon(Icons.Filled.ContentPaste, "Paste an SMS") }
                    IconButton(onClick = {
                        vm.scan(30) { r -> actions.message("Scanned ${r.scanned} SMS · ${r.credited} credited · ${r.queued} to review · ${r.duplicates} already known", null, null) }
                    }, enabled = hasPermission && !scanning) { Icon(Icons.Filled.ManageSearch, "Scan inbox for missed payments") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!hasPermission) {
                AlertBanner(
                    icon = Icons.Filled.SmsFailed,
                    title = "SMS access is off",
                    message = "Allow it so bKash/Nagad payments are verified automatically",
                    tone = Finance.partial,
                    actionLabel = "Allow",
                    onClick = { permissionLauncher.launch(Reliability.smsPermissions) },
                    modifier = Modifier.padding(16.dp, 8.dp),
                )
            }
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Needs review" + (review?.size?.takeIf { it > 0 }?.let { " ($it)" } ?: "")) })
                Tab(tab == 1, { tab = 1 }, text = { Text("All payments") })
            }
            if (tab == 0) {
                val list = review
                when {
                    list == null -> SkeletonList()
                    list.isEmpty() -> EmptyState(
                        icon = Icons.Filled.DoneAll,
                        title = "All caught up",
                        message = "Payments whose reference didn't match a student will wait here for a one-tap assignment.",
                    )
                    else -> LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(list, key = { it.sms.id }) { item ->
                            ReviewCard(
                                item = item,
                                onAssign = { studentId -> if (item.sms.amountPaisa == null) assignFor = item else assign(item, studentId, null) },
                                onFind = { vm.searchQuery.value = ""; assignFor = item },
                                onDismiss = { vm.dismiss(item.sms.id); actions.message("Dismissed", "Undo") { vm.restore(item.sms.id) } },
                            )
                        }
                    }
                }
            } else {
                if (all.isEmpty()) {
                    EmptyState(Icons.Filled.Sms, "No payment SMS yet", "Every bKash and Nagad payment SMS you receive will be listed here.")
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(all, key = { it.id }) { sms ->
                        SmsRow(sms) { detail = sms }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }

    assignFor?.let { item ->
        AssignSheet(
            item = item,
            vm = vm,
            onDismiss = { assignFor = null },
            onPick = { studentId, amount -> assignFor = null; assign(item, studentId, amount) },
        )
    }
    if (pasteOpen) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("Paste a payment SMS") },
            text = {
                Column {
                    Text(
                        "For payments received on another phone. Pasted messages are never credited automatically: you confirm the student.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(text, { text = it }, minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { pasteOpen = false; vm.paste(text) { actions.message(it, null, null) } }, enabled = text.isNotBlank()) { Text("Process") }
            },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancel") } },
        )
    }
    detail?.let { sms ->
        SmsDetailSheet(sms, onDismiss = { detail = null }, onOpenStudent = { detail = null; onOpenStudent(it) }, onRestore = { vm.restore(sms.id); detail = null })
    }
}

@Composable
private fun providerTone(p: MobileProvider?): Tone = when (p) {
    MobileProvider.BKASH -> Tone(Color(0xFFE2136E), Color(0xFFE2136E).copy(alpha = 0.12f))
    MobileProvider.NAGAD -> Tone(Color(0xFFF26522), Color(0xFFF26522).copy(alpha = 0.12f))
    null -> Finance.neutral
}

@Composable
private fun ReviewCard(item: ReviewItem, onAssign: (String) -> Unit, onFind: () -> Unit, onDismiss: () -> Unit) {
    val sms = item.sms
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(sms.provider?.label ?: "SMS", providerTone(sms.provider))
                Spacer(Modifier.width(10.dp))
                Text(sms.amountPaisa?.let { Money.format(it) } ?: "Amount ?", style = MoneyStyles.large, modifier = Modifier.weight(1f))
                Text(Periods.formatDateTime(sms.receivedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(sms.senderPhone?.let { "From ${Phone.pretty(it)}" }, sms.trxId?.let { "TrxID $it" }).joinToString(" · ").ifEmpty { "No sender or TrxID found" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text("Ref: ", style = MaterialTheme.typography.bodyMedium)
                Text(
                    sms.rawRef?.let { "“$it”" } ?: "none written",
                    style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                )
            }
            sms.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Finance.partial.content, modifier = Modifier.padding(top = 2.dp)) }

            if (item.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Likely student", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                item.suggestions.take(3).forEach { s -> SuggestionRow(s) { onAssign(s.candidate.studentId) } }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onFind, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Search, null); Spacer(Modifier.width(6.dp)); Text("Find student")
                }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Not a fee") }
            }
        }
    }
}

@Composable
private fun SuggestionRow(s: MatchSuggestion, onAssign: () -> Unit) {
    Surface(
        onClick = onAssign,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            InitialsAvatar(s.candidate.name, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${s.candidate.name} · ${s.candidate.refCode}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onAssign, modifier = Modifier.heightIn(min = 40.dp)) { Text("Assign") }
        }
    }
}

@Composable
private fun SmsRow(sms: SmsMessageEntity, onClick: () -> Unit) {
    val (label, tone) = when (sms.status) {
        SmsStatus.AUTO_VERIFIED -> "AUTO ✓" to Finance.paid
        SmsStatus.MANUALLY_ASSIGNED -> "ASSIGNED" to Finance.advance
        SmsStatus.UNMATCHED -> "UNMATCHED" to Finance.partial
        SmsStatus.PARSE_FAILED -> "REVIEW" to Finance.partial
        SmsStatus.DISMISSED -> "DISMISSED" to Finance.neutral
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(6.dp).height(40.dp).clip(MaterialTheme.shapes.extraSmall).background(providerTone(sms.provider).content))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (sms.amountPaisa?.let { Money.format(it) } ?: "—") + "  ·  " + (sms.normalizedRef ?: sms.rawRef ?: "no ref"),
                style = MaterialTheme.typography.titleSmall, maxLines = 1,
            )
            Text(
                "${sms.provider?.label ?: "SMS"} · ${sms.trxId ?: "no TrxID"} · ${Periods.formatDateTime(sms.receivedAt)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
        StatusPill(label, tone)
    }
}

@Composable
private fun AssignSheet(item: ReviewItem, vm: SmsInboxViewModel, onDismiss: () -> Unit, onPick: (String, Long?) -> Unit) {
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    var amount by remember { mutableStateOf(item.sms.amountPaisa?.let { Money.editable(it) }.orEmpty()) }
    val amountPaisa = Money.parseTaka(amount) ?: 0
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("Assign payment", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, prefix = { Text("৳ ") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = item.sms.amountPaisa == null, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                supportingText = { if (item.sms.amountPaisa != null) Text("Read from the SMS") else Text("The SMS amount could not be read: type it") },
            )
            OutlinedTextField(
                query, { vm.searchQuery.value = it }, placeholder = { Text("Search name, ref, roll, phone") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (query.isBlank()) {
                    items(item.suggestions, key = { "s" + it.candidate.studentId }) { s ->
                        SuggestionRow(s) { if (amountPaisa > 0) onPick(s.candidate.studentId, amountPaisa.takeIf { item.sms.amountPaisa == null }) }
                    }
                }
                items(results, key = { it.student.id }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = amountPaisa > 0) { onPick(r.student.id, amountPaisa.takeIf { item.sms.amountPaisa == null }) }
                            .heightIn(min = 56.dp).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InitialsAvatar(r.student.name, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.student.name, style = MaterialTheme.typography.titleSmall)
                            Text("${r.student.refCode} · due ${Money.format(r.balancePaisa.coerceAtLeast(0))}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SmsDetailSheet(sms: SmsMessageEntity, onDismiss: () -> Unit, onOpenStudent: (String) -> Unit, onRestore: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("${sms.provider?.label ?: "SMS"} · ${sms.sender.ifBlank { "pasted" }}", style = MaterialTheme.typography.titleMedium)
            Text(Periods.formatDateTime(sms.receivedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                sms.body, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(12.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text("Parsed: amount ${sms.amountPaisa?.let { Money.format(it) } ?: "?"} · TrxID ${sms.trxId ?: "?"} · ref ${sms.rawRef ?: "none"} → ${sms.normalizedRef ?: "—"}", style = MaterialTheme.typography.bodySmall)
            sms.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Finance.partial.content) }
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sms.studentId?.let { id -> FilledTonalButton(onClick = { onOpenStudent(id) }) { Text("Open student") } }
                if (sms.status == SmsStatus.DISMISSED) OutlinedButton(onClick = onRestore) { Text("Back to review") }
            }
        }
    }
}
