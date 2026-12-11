package com.batchledger.app.ui.batches

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.data.local.relation.BatchSummaryRow
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.StatusPill
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles

@Composable
fun BatchesScreen(onOpenBatch: (String) -> Unit, vm: BatchesViewModel = hiltViewModel()) {
    val batches by vm.batches.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Batches") },
                actions = { IconButton(onClick = vm::newBatch) { Icon(Icons.Filled.Add, "New batch") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val list = batches
            when {
                list == null -> SkeletonList()
                list.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Groups,
                    title = "Create your first batch",
                    message = "A batch is a group you teach together, like \"M10 · Math Class 10\". Students get ref codes from it (M10-01, M10-02…).",
                    actionLabel = "New batch",
                    onAction = vm::newBatch,
                )
                else -> LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list, key = { it.batch.id }) { row ->
                        BatchCard(
                            row = row,
                            onClick = { onOpenBatch(row.batch.id) },
                            onEdit = { vm.edit(row.batch) },
                            onArchive = { vm.setArchived(row.batch.id, !row.batch.archived) },
                            onDelete = { vm.delete(row.batch.id) { msg -> actions.message(msg, null, null) } },
                        )
                    }
                }
            }
        }
    }

    form?.let { f ->
        BatchEditSheet(
            form = f,
            onChange = vm::update,
            onSave = { vm.save { actions.message("Batch saved", null, null) } },
            onDismiss = vm::dismiss,
        )
    }
}

@Composable
private fun BatchCard(row: BatchSummaryRow, onClick: () -> Unit, onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit) {
    val b = row.batch
    var menu by remember { mutableStateOf(false) }
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().alpha(if (b.archived) 0.6f else 1f)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(b.batchCode, Finance.advance)
                Spacer(Modifier.width(10.dp))
                Text(b.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text(if (b.archived) "Unarchive" else "Archive") }, onClick = { menu = false; onArchive() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            val meta = listOf(b.subject, b.classLevel).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val sched = scheduleLabel(b.scheduleDays, b.startTime, b.endTime)
            if (sched.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Filled.CalendarMonth, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
                    Text(sched, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("${row.studentCount} students", style = MaterialTheme.typography.labelLarge)
                    val fee = Money.format(b.defaultFeePaisa) + when (b.feeModel) {
                        FeeModel.MONTHLY -> " / month"; FeeModel.COURSE_LUMP_SUM -> " / course"; FeeModel.PER_CLASS -> " / class"
                    }
                    Text(fee, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (row.duePaisa > 0) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${row.defaulterCount} owe", style = MaterialTheme.typography.labelMedium, color = Finance.overdue.content)
                        Text(Money.format(row.duePaisa), style = MoneyStyles.medium, color = Finance.overdue.content)
                    }
                } else if (row.studentCount > 0) {
                    StatusPill("All clear", Finance.paid)
                }
            }
        }
    }
}
