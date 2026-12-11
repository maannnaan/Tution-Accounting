package com.batchledger.app.ui.collect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.data.repository.quickStatus
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.DueBadge
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.rememberHaptics
import kotlinx.coroutines.launch

private val CHANNELS = listOf(PaymentChannel.CASH, PaymentChannel.BKASH, PaymentChannel.NAGAD, PaymentChannel.BANK)

@Composable
fun CollectSheet(
    vm: CollectViewModel,
    onDismiss: () -> Unit,
    onCollected: (TransactionEntity) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var showNote by remember { mutableStateOf(false) }

    LaunchedEffect(state.error) { if (state.error != null) haptics.reject() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (state.loading || state.student == null) {
            SkeletonList(rows = 3)
            return@ModalBottomSheet
        }
        val row = state.student!!
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialsAvatar(row.student.name, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.student.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${row.student.refCode} · ${row.batchName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DueBadge(row.balancePaisa, row.quickStatus())
            }

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = state.amountText,
                onValueChange = vm::setAmount,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MoneyStyles.input,
                prefix = { Text("৳ ", style = MoneyStyles.input, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                label = { Text("Amount received") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.error != null,
                supportingText = state.error?.let { { Text(it) } },
            )

            // Quick amounts
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.duePaisa > 0) {
                    AssistChip(onClick = { vm.setAmountPaisa(state.duePaisa) }, label = { Text("Full due ${Money.format(state.duePaisa)}") })
                }
                if (state.monthlyNetPaisa > 0) {
                    AssistChip(onClick = { vm.setAmountPaisa(state.monthlyNetPaisa) }, label = { Text("1 month") })
                    AssistChip(onClick = { vm.setAmountPaisa(state.monthlyNetPaisa * 2) }, label = { Text("2 months") })
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Received by", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                CHANNELS.forEachIndexed { i, c ->
                    SegmentedButton(
                        selected = state.channel == c,
                        onClick = { vm.setChannel(c); haptics.tick() },
                        shape = SegmentedButtonDefaults.itemShape(i, CHANNELS.size),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(c.label, maxLines = 1) }
                }
            }
            if (state.channel != PaymentChannel.CASH) {
                OutlinedTextField(
                    value = state.trxId,
                    onValueChange = vm::setTrxId,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("TrxID (optional, prevents double entry)") },
                    singleLine = true,
                )
            }

            // FIFO preview
            state.preview?.let { p ->
                Spacer(Modifier.height(14.dp))
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("This payment clears (oldest first)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        if (p.lines.isEmpty()) {
                            Text("No dues: the full amount is kept as advance", style = MaterialTheme.typography.bodyMedium)
                        }
                        p.lines.forEach { l ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                val label = if (l.charge.kind == FeeKind.MONTHLY || l.charge.kind == FeeKind.PER_CLASS) Periods.label(l.charge.period) else l.charge.title
                                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(
                                    Money.format(l.appliedPaisa) + if (l.clears) " ✓" else " (part)",
                                    style = MoneyStyles.small,
                                    color = if (l.clears) Finance.paid.content else Finance.partial.content,
                                )
                            }
                        }
                        if (p.toAdvancePaisa > 0) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text("Advance", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(Money.format(p.toAdvancePaisa), style = MoneyStyles.small, color = Finance.advance.content)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                p.dueAfterPaisa > 0 -> "Still due after this: ${Money.format(p.dueAfterPaisa)}"
                                p.advanceAfterPaisa > 0 -> "Advance after this: ${Money.format(p.advanceAfterPaisa)}"
                                else -> "All dues cleared"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (p.dueAfterPaisa > 0) Finance.overdue.content else Finance.paid.content,
                        )
                    }
                }
            }

            if (showNote) {
                OutlinedTextField(
                    value = state.note,
                    onValueChange = vm::setNote,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Note") },
                )
            } else {
                TextButton(onClick = { showNote = true }) { Text("Add a note") }
            }

            Spacer(Modifier.height(8.dp))
            BigActionButton(
                text = "Collect ${Money.format(state.amountPaisa)}",
                onClick = {
                    vm.submit { tx ->
                        haptics.confirm()
                        scope.launch { sheetState.hide() }.invokeOnCompletion { onCollected(tx) }
                    }
                },
                enabled = state.canSubmit,
                loading = state.saving,
                container = Finance.paid.content,
                content = MaterialTheme.colorScheme.surface,
                icon = Icons.Filled.CheckCircle,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
