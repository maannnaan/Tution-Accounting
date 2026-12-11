package com.batchledger.app.ui.reports

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.ui.batches.ExportKind
import com.batchledger.app.ui.components.SectionHeader
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.theme.Tone
import com.batchledger.app.ui.util.Share
import java.io.File
import kotlin.math.roundToInt

@Composable
fun ReportsScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val actions = LocalAppActions.current
    val share: (ExportKind) -> (File?, String?) -> Unit = { kind ->
        { file, error ->
            if (file != null) Share.file(context, file, kind.mime, "Share report")
            else actions.message(error ?: "Export failed", null, null)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profit & loss") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(Periods.label(state.month), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.shiftMonth(1) }, enabled = state.month < Periods.current()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }
            val r = state.report
            if (r == null) { item { SkeletonList(4) }; return@LazyColumn }

            item {
                ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Net profit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Money.format(r.netPaisa), style = MoneyStyles.hero,
                            color = if (r.netPaisa >= 0) Finance.paid.content else Finance.overdue.content,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Figure("Collected", r.totalIncomePaisa, Finance.paid, Modifier.weight(1f))
                            Figure("Spent", r.totalExpensePaisa, Finance.partial, Modifier.weight(1f))
                        }
                        if (r.billedPaisa > 0) {
                            val pct = (r.collectionRate * 100).roundToInt()
                            Text(
                                "Collection rate: $pct% of ${Money.format(r.billedPaisa)} billed this month",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                            LinearProgressIndicator(
                                progress = { r.collectionRate.coerceAtMost(1f) },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(CircleShape),
                                color = Finance.paid.content, trackColor = Finance.overdue.container, drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.pnl(ExportKind.PDF, share(ExportKind.PDF)) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.PictureAsPdf, null); Text("  PDF")
                    }
                    OutlinedButton(onClick = { vm.pnl(ExportKind.XLSX, share(ExportKind.XLSX)) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.TableChart, null); Text("  Excel")
                    }
                }
            }
            item { SectionHeader("Income by channel", Modifier.padding(horizontal = 16.dp)) }
            if (r.income.isEmpty()) item { Muted("No payments recorded this month.") }
            items(r.income, key = { "c" + it.channel.name }) { c ->
                Line(c.channel.label, "${c.count} payment${if (c.count == 1) "" else "s"}", c.totalPaisa, Finance.paid)
            }
            item { SectionHeader("Expenses by category", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
            if (r.expenses.isEmpty()) item { Muted("No expenses logged this month.") }
            items(r.expenses, key = { "e" + it.category.name }) { c ->
                Line(c.category.label, "${c.count} item${if (c.count == 1) "" else "s"}", c.totalPaisa, Finance.partial)
            }
            item {
                HorizontalDivider(Modifier.padding(16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SectionHeader("Batch sheets", Modifier.padding(horizontal = 16.dp))
                Muted("Month-by-month paid/due grid for the academic year, one row per student.")
            }
            items(state.batches, key = { it.id }) { b -> BatchExportRow(b) { kind -> vm.batch(b.id, kind, share(kind)) } }
        }
    }
}

@Composable
private fun Figure(label: String, poisha: Long, tone: Tone, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Money.format(poisha), style = MoneyStyles.medium, color = tone.content)
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun Line(title: String, caption: String, poisha: Long, tone: Tone) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(tone.content))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(Money.format(poisha), style = MoneyStyles.medium, color = tone.content)
    }
}

@Composable
private fun BatchExportRow(batch: BatchEntity, onExport: (ExportKind) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("${batch.batchCode} · ${batch.name}") },
        supportingContent = { Text(batch.subject.ifBlank { batch.feeModel.label }) },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.FileDownload, "Export ${batch.batchCode}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ExportKind.entries.forEach { k ->
                        DropdownMenuItem(text = { Text(k.label) }, onClick = { menu = false; onExport(k) })
                    }
                }
            }
        },
    )
}
