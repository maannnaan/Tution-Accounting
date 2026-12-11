package com.batchledger.app.ui.dues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.repository.DueRow
import com.batchledger.app.ui.components.AlertBanner
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.Share
import com.batchledger.app.ui.util.rememberHaptics
import kotlinx.coroutines.launch

@Composable
fun DuesScreen(onBack: () -> Unit, onOpenStudent: (String) -> Unit, vm: DuesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val backendOk by vm.backendConfigured.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    // Payments recorded elsewhere (Collect sheet, SMS) should drop people off this list.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Dues & reminders") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            if (state.rows.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                        BigActionButton(
                            text = if (state.selected.isEmpty()) "Select guardians to remind"
                            else "Preview ${state.selected.size} SMS reminder${if (state.selected.size == 1) "" else "s"}",
                            onClick = vm::openPreview,
                            enabled = state.selected.isNotEmpty() && !state.sending,
                            icon = Icons.AutoMirrored.Filled.Send,
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(state.batchId == null, { vm.setBatch(null) }, { Text("All batches") }) }
                    items(state.batches, key = { it.id }) { b ->
                        FilterChip(state.batchId == b.id, { vm.setBatch(b.id) }, { Text(b.batchCode) })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier month") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Dues through", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Periods.label(state.through), style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = { vm.shiftMonth(1) }, enabled = state.through < Periods.current().plusMonths(1)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later month")
                    }
                }
            }
            if (!backendOk) {
                item {
                    AlertBanner(
                        icon = Icons.Filled.CloudOff, title = "SMS gateway not connected",
                        message = "Reminders will wait in the outbox until you add the server address in Settings. WhatsApp works now.",
                        tone = Finance.partial, actionLabel = "OK", onClick = {},
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (state.loading) { item { SkeletonList() }; return@LazyColumn }
            if (state.rows.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.SentimentSatisfied,
                        title = "Nobody owes anything",
                        message = "Every student is clear through ${Periods.label(state.through)}.",
                        actionLabel = "Back", onAction = onBack,
                    )
                }
                return@LazyColumn
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${state.rows.size} students owe", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(state.totalPaisa), style = MoneyStyles.large, color = Finance.overdue.content)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Selected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(state.selectedPaisa), style = MoneyStyles.medium)
                        }
                    }
                }
            }
            item {
                val allSelected = state.textable.isNotEmpty() && state.selected.containsAll(state.textable.map { it.row.student.id })
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = vm::toggleAll).heightIn(min = 48.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = allSelected, onCheckedChange = { vm.toggleAll() })
                    Text("Select all with a valid phone (${state.textable.size})", style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            items(state.rows, key = { it.row.student.id }) { row ->
                DueRowItem(
                    row = row,
                    checked = row.row.student.id in state.selected,
                    onToggle = { vm.toggle(row.row.student.id) },
                    onOpen = { onOpenStudent(row.row.student.id) },
                    onWhatsApp = { scope.launch { Share.whatsApp(context, row.row.student.guardianPhone, vm.reminderText(row)) } },
                    onCollect = { actions.collect(row.row.student.id, row.dueThroughPaisa) },
                )
            }
        }
    }

    preview?.let { p ->
        ModalBottomSheet(onDismissRequest = vm::closePreview, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
                Text("Preview reminder", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Showing ${p.studentName}'s message. Each guardian gets their own child's name and due.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text(p.text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "${p.text.length} characters · ${p.parts} SMS part${if (p.parts == 1) "" else "s"} each · ${p.recipients * p.parts} SMS total",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(16.dp))
                BigActionButton(
                    text = "Send to ${p.recipients} guardian${if (p.recipients == 1) "" else "s"}",
                    onClick = { vm.send { n -> haptics.confirm(); actions.message("$n reminders queued", null, null) } },
                    loading = state.sending,
                    icon = Icons.AutoMirrored.Filled.Send,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DueRowItem(
    row: DueRow,
    checked: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onWhatsApp: () -> Unit,
    onCollect: () -> Unit,
) {
    val s = row.row.student
    val phoneOk = Phone.isValid(s.guardianPhone)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = phoneOk)
        InitialsAvatar(s.name, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${s.refCode} · ${if (phoneOk) Phone.pretty(s.guardianPhone) else "No valid phone"}",
                style = MaterialTheme.typography.bodySmall,
                color = if (phoneOk) MaterialTheme.colorScheme.onSurfaceVariant else Finance.overdue.content,
            )
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.clickable(onClick = onCollect).padding(horizontal = 4.dp)) {
            Text(Money.format(row.dueThroughPaisa), style = MoneyStyles.medium, color = Finance.overdue.content)
            Text("Collect", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onWhatsApp, enabled = phoneOk) { Icon(Icons.AutoMirrored.Filled.Chat, "Remind on WhatsApp", tint = if (phoneOk) Finance.paid.content else MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
