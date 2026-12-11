package com.batchledger.app.ui.student

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.domain.engine.AllocatedCharge
import com.batchledger.app.domain.engine.MonthCell
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.StatusPill
import com.batchledger.app.ui.components.forMonth
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import java.time.YearMonth

/** Month detail: what was charged, what FIFO has paid, and one-tap "collect through this month". */
@Composable
fun MonthSheet(
    month: YearMonth,
    cell: MonthCell?,
    charges: List<AllocatedCharge>,
    clearThroughPaisa: Long,
    onDismiss: () -> Unit,
    onCollect: (Long?) -> Unit,
    onWaive: (feeId: String, amountPaisa: Long, reason: String) -> Unit,
    onDelete: (feeId: String) -> Unit,
) {
    var waiving by remember { mutableStateOf<AllocatedCharge?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Periods.label(month), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                cell?.let { StatusPill(it.status.name.replace('_', ' '), Finance.forMonth(it.status)) }
            }
            Spacer(Modifier.height(12.dp))
            if (charges.isEmpty()) {
                Text(
                    "No fee for this month.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            charges.forEach { a ->
                val c = a.charge
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(Money.format(c.netPaisa), style = MoneyStyles.medium)
                    }
                    if (c.discountPaisa > 0) Text("Discount ${Money.format(c.discountPaisa)}", style = MaterialTheme.typography.bodySmall, color = Finance.advance.content)
                    if (c.waiverPaisa > 0) Text("Waived ${Money.format(c.waiverPaisa)}" + (c.waiverReason?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = Finance.advance.content)
                    Text(
                        "Paid ${Money.format(a.paidPaisa)}" + if (a.remainingPaisa > 0) " · Remaining ${Money.format(a.remainingPaisa)}" else " · Settled",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (a.remainingPaisa > 0) Finance.overdue.content else Finance.paid.content,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { waiving = a }) { Text(if (c.waiverPaisa > 0) "Change waiver" else "Waive / discount") }
                        TextButton(onClick = { onDelete(c.id); onDismiss() }) { Text("Remove charge", color = Finance.overdue.content) }
                    }
                }
                HorizontalDivider()
            }
            Spacer(Modifier.height(16.dp))
            if (clearThroughPaisa > 0) {
                Text(
                    "Older months are cleared first. To settle everything up to ${Periods.label(month)}:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                BigActionButton(
                    "Collect ${Money.format(clearThroughPaisa)}",
                    onClick = { onCollect(clearThroughPaisa) },
                    container = Finance.paid.content,
                    content = MaterialTheme.colorScheme.surface,
                    icon = Icons.Filled.CheckCircle,
                )
            } else {
                BigActionButton("Collect advance payment", onClick = { onCollect(null) })
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    waiving?.let { a ->
        val max = (a.charge.grossPaisa - a.charge.discountPaisa).coerceAtLeast(0)
        var amount by remember(a.charge.id) { mutableStateOf(Money.editable(if (a.charge.waiverPaisa > 0) a.charge.waiverPaisa else a.remainingPaisa.coerceAtLeast(0))) }
        var reason by remember(a.charge.id) { mutableStateOf(a.charge.waiverReason.orEmpty()) }
        AlertDialog(
            onDismissRequest = { waiving = null },
            title = { Text("Waive part of ${a.charge.title}") },
            text = {
                Column {
                    Text("Up to ${Money.format(max)}. Enter 0 to remove a waiver.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, prefix = { Text("৳ ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.padding(top = 8.dp),
                    )
                    OutlinedTextField(reason, { reason = it }, label = { Text("Reason (e.g. sibling, illness)") }, singleLine = true, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onWaive(a.charge.id, (Money.parseTaka(amount) ?: 0).coerceAtMost(max), reason)
                    waiving = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { waiving = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun AddChargeDialog(onDismiss: () -> Unit, onAdd: (title: String, amountPaisa: Long, month: YearMonth) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var month by remember { mutableStateOf(Periods.current()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a charge") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("What for (Exam fee, Books…)") }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, prefix = { Text("৳ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.padding(top = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Month", modifier = Modifier.weight(1f))
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                    Text(Periods.label(month))
                    IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(title, Money.parseTaka(amount) ?: 0, month) }, enabled = (Money.parseTaka(amount) ?: 0) > 0) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modifier = Modifier.heightIn(max = 520.dp),
    )
}
