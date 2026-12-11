package com.batchledger.app.ui.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.domain.model.OutboxStatus
import com.batchledger.app.domain.model.Verification
import com.batchledger.app.ui.components.ChannelIcon
import com.batchledger.app.ui.components.MoneyText
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.StatusPill
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.Share
import kotlinx.coroutines.launch

@Composable
fun TransactionDetailSheet(
    vm: TransactionDetailViewModel,
    transactionId: String,
    onDismiss: () -> Unit,
    onOpenStudent: (String) -> Unit,
) {
    LaunchedEffect(transactionId) { vm.load(transactionId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val actions = LocalAppActions.current
    val scope = rememberCoroutineScope()
    var askVoid by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val item = state.item
        if (item == null || item.tx.id != transactionId) {
            SkeletonList(rows = 4)
            return@ModalBottomSheet
        }
        val tx = item.tx
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelIcon(tx.channel)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MoneyText(tx.amountPaisa, style = MoneyStyles.large, color = if (tx.voided) MaterialTheme.colorScheme.onSurfaceVariant else Finance.paid.content, strike = tx.voided)
                    Text("Receipt ${tx.receiptNo}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    tx.voided -> StatusPill("VOIDED", Finance.overdue)
                    tx.verification == Verification.AUTO_VERIFIED -> StatusPill("AUTO-VERIFIED", Finance.paid)
                    tx.verification == Verification.MANUALLY_MATCHED -> StatusPill("MATCHED", Finance.advance)
                    else -> StatusPill("MANUAL", Finance.neutral)
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                onClick = { onDismiss(); onOpenStudent(tx.studentId) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.studentName, style = MaterialTheme.typography.titleSmall)
                        Text("${item.refCode} · ${item.batchCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Open profile", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(8.dp))
            Meta("Date & time", Periods.formatDateTime(tx.receivedAt))
            Meta("Channel", tx.channel.label)
            tx.trxId?.let { trx ->
                Meta("TrxID", trx) { IconButton(onClick = { Share.copy(context, "TrxID", trx) }) { Icon(Icons.Filled.ContentCopy, "Copy TrxID") } }
            }
            tx.senderPhone?.let { Meta("Sender", Phone.pretty(it)) }
            Meta("Verification", tx.verification.label)
            if (tx.allocationSummary.isNotBlank()) Meta("Applied to", tx.allocationSummary)
            Meta(
                "Balance after",
                when {
                    tx.balanceAfterPaisa > 0 -> "Due ${Money.format(tx.balanceAfterPaisa)}"
                    tx.balanceAfterPaisa < 0 -> "Advance ${Money.format(-tx.balanceAfterPaisa)}"
                    else -> "Settled"
                },
            )
            if (tx.note.isNotBlank()) Meta("Note", tx.note)
            if (tx.voided) Meta("Void reason", tx.voidReason.orEmpty())

            // Confirmation SMS delivery
            Spacer(Modifier.height(12.dp))
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Sms, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text("Guardian confirmation", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        val out = state.outbox
                        when (out?.status) {
                            OutboxStatus.SENT -> StatusPill("SENT", Finance.paid)
                            OutboxStatus.FAILED -> StatusPill("FAILED", Finance.overdue)
                            OutboxStatus.QUEUED -> StatusPill("QUEUED", Finance.partial)
                            null -> StatusPill("NOT SENT", Finance.neutral)
                        }
                    }
                    state.outbox?.let { out ->
                        if (out.status == OutboxStatus.FAILED && out.lastError != null) {
                            Text(out.lastError, style = MaterialTheme.typography.bodySmall, color = Finance.overdue.content, modifier = Modifier.padding(top = 6.dp))
                        }
                        out.sentAt?.let { Text("Sent ${Periods.formatDateTime(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { vm.resend { actions.message(it, null, null) } },
                            enabled = !tx.voided,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Resend confirmation")
                        }
                        val body = state.outbox?.body ?: vm.receiptText()
                        OutlinedButton(onClick = { Share.whatsApp(context, item.guardianPhone, body) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(6.dp)); Text("WhatsApp")
                        }
                    }
                }
            }

            // Raw SMS
            tx.rawSms?.let { raw ->
                Spacer(Modifier.height(12.dp))
                Text(
                    if (showRaw) "Hide original SMS" else "Show original SMS",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showRaw = !showRaw }.padding(vertical = 8.dp),
                )
                if (showRaw) {
                    Text(
                        raw,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(12.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { vm.receiptPdf()?.let { Share.file(context, it, "application/pdf", "Share receipt") } } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Icon(Icons.Filled.PictureAsPdf, null); Spacer(Modifier.width(4.dp)); Text("Receipt") }
                OutlinedButton(onClick = { vm.print { actions.message(it, null, null) } }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Print, null); Spacer(Modifier.width(4.dp)); Text("Print")
                }
                if (!tx.voided) {
                    OutlinedButton(onClick = { askVoid = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Block, null, tint = Finance.overdue.content); Spacer(Modifier.width(4.dp)); Text("Void", color = Finance.overdue.content)
                    }
                }
            }
        }

        if (askVoid) {
            var reason by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { askVoid = false },
                title = { Text("Void this payment?") },
                text = {
                    Column {
                        Text("The payment stays in the history marked VOIDED and stops counting toward the balance. This can't be undone.")
                        OutlinedTextField(reason, { reason = it }, label = { Text("Reason") }, modifier = Modifier.padding(top = 12.dp))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.void(reason) { askVoid = false; actions.message("Payment voided", null, null) } }, enabled = reason.isNotBlank()) {
                        Text("Void", color = Finance.overdue.content)
                    }
                },
                dismissButton = { TextButton(onClick = { askVoid = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun Meta(label: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(118.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}
