package com.batchledger.app.ui.student

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.domain.engine.LedgerEntry
import com.batchledger.app.domain.engine.LedgerType
import com.batchledger.app.domain.engine.MonthCell
import com.batchledger.app.domain.model.MonthStatus
import com.batchledger.app.domain.model.StudentStatus
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SectionHeader
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.StatusPill
import com.batchledger.app.ui.components.forMonth
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.Share
import kotlinx.coroutines.launch
import java.time.YearMonth

@Composable
fun StudentProfileScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    vm: StudentProfileViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    var monthOpen by remember { mutableStateOf<YearMonth?>(null) }
    var addCharge by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(state.account?.student?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = { scope.launch { vm.statementPdf()?.let { Share.file(context, it, "application/pdf", "Share statement") } } }) {
                        Icon(Icons.Filled.PictureAsPdf, "PDF statement")
                    }
                    IconButton(onClick = { onEdit(vm.studentId) }) { Icon(Icons.Filled.Edit, "Edit") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Statement to WhatsApp") }, onClick = {
                                menu = false
                                scope.launch { vm.statementPdf()?.let { Share.file(context, it, "application/pdf", "Share statement", targetPackage = "com.whatsapp") } }
                            })
                            DropdownMenuItem(text = { Text("Print statement (thermal)") }, onClick = { menu = false; vm.printStatement { actions.message(it, null, null) } })
                            DropdownMenuItem(text = { Text("Add a charge (exam, books…)") }, onClick = { menu = false; addCharge = true })
                            if (state.account?.student?.status == StudentStatus.LEFT) {
                                DropdownMenuItem(text = { Text("Re-activate student") }, onClick = { menu = false; vm.reactivate() })
                            } else {
                                DropdownMenuItem(text = { Text("Mark as left (stop fees)") }, onClick = { menu = false; vm.markLeft() })
                            }
                            DropdownMenuItem(text = { Text("Delete student") }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        val account = state.account
        if (state.loading) { SkeletonList(modifier = Modifier.padding(padding)); return@Scaffold }
        if (account == null) {
            EmptyState(Icons.Filled.History, "Student not found", "This student may have been deleted.", Modifier.padding(padding))
            return@Scaffold
        }
        val student = account.student
        val alloc = state.allocation

        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            // ---------------------------------------------------------------- header
            item {
                ElevatedCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InitialsAvatar(student.name, size = 56.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(student.name, style = MaterialTheme.typography.titleLarge)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    account.batch?.let { StatusPill(it.batchCode, Finance.advance) }
                                    Text("Roll ${student.rollNumber.toString().padStart(2, '0')}", style = MaterialTheme.typography.bodyMedium)
                                    if (student.status == StudentStatus.LEFT) StatusPill("LEFT", Finance.neutral)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Guardian", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    listOf(student.guardianName, Phone.pretty(student.guardianPhone)).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            IconButton(onClick = { Share.call(context, student.guardianPhone) }) { Icon(Icons.Filled.Call, "Call guardian") }
                        }

                        // Ref code: what parents write in bKash/Nagad "Reference".
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                    Text("Payment reference", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    Text(student.refCode, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                }
                                IconButton(onClick = { Share.copy(context, "Ref code", student.refCode) }) { Icon(Icons.Filled.ContentCopy, "Copy ref code") }
                                Box {
                                    IconButton(onClick = { shareMenu = true }) { Icon(Icons.Filled.Share, "Share payment instructions") }
                                    DropdownMenu(shareMenu, { shareMenu = false }) {
                                        DropdownMenuItem(text = { Text("Send by SMS") }, onClick = { shareMenu = false; vm.sendInstructionsSms { actions.message(it, null, null) } })
                                        DropdownMenuItem(text = { Text("Send on WhatsApp") }, onClick = {
                                            shareMenu = false; scope.launch { Share.whatsApp(context, student.guardianPhone, vm.instructionsText()) }
                                        })
                                        DropdownMenuItem(text = { Text("Copy text") }, onClick = {
                                            shareMenu = false; scope.launch { Share.copy(context, "Instructions", vm.instructionsText()) }
                                        })
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { scope.launch { Share.whatsApp(context, student.guardianPhone, vm.instructionsText()) } },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(8.dp)); Text("Share payment instructions")
                        }

                        // Balance
                        Spacer(Modifier.height(14.dp))
                        if (alloc != null) {
                            val (label, amount, tone) = when {
                                alloc.duePaisa > 0 -> Triple("Current due", alloc.duePaisa, Finance.overdue)
                                alloc.advancePaisa > 0 -> Triple("Advance paid", alloc.advancePaisa, Finance.advance)
                                else -> Triple("All dues cleared", 0L, Finance.paid)
                            }
                            Surface(color = tone.container, shape = MaterialTheme.shapes.medium) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.labelLarge, color = tone.content)
                                        Text(Money.format(amount), style = MoneyStyles.large, color = tone.content)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Charged ${Money.format(alloc.totalChargedPaisa)}", style = MaterialTheme.typography.bodySmall)
                                        Text("Paid ${Money.format(alloc.totalCreditPaisa)}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            BigActionButton(
                                text = if (alloc.duePaisa > 0) "Collect ${Money.format(alloc.duePaisa)}" else "Collect advance",
                                onClick = { actions.collect(student.id, null) },
                                container = Finance.paid.content,
                                content = MaterialTheme.colorScheme.surface,
                                icon = Icons.Filled.CheckCircle,
                            )
                        }
                    }
                }
            }

            // ---------------------------------------------------------------- month matrix
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Months", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.shiftYear(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
                    Text(state.yearLabel, style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { vm.shiftYear(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
                }
                val listState = rememberLazyListState()
                val currentIndex = state.months.indexOfFirst { it.month == Periods.current() }
                LaunchedEffect(state.yearOffset, currentIndex) { if (currentIndex > 2) listState.scrollToItem(currentIndex - 2) }
                LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.months, key = { it.month.toString() }) { cell ->
                        MonthPill(cell, isCurrent = cell.month == Periods.current(), onClick = { monthOpen = cell.month })
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Legend("Paid", Finance.paid.content); Legend("Partial", Finance.partial.content)
                    Legend("Unpaid", Finance.overdue.content); Legend("Advance", Finance.advance.content)
                }
            }

            // ---------------------------------------------------------------- ledger timeline
            item { SectionHeader("Ledger", Modifier.padding(horizontal = 16.dp)) }
            if (state.ledger.isEmpty()) {
                item { EmptyState(Icons.Filled.History, "No history yet", "Fees appear here as they accrue each month, with every payment against them.") }
            }
            items(state.ledger, key = { it.key }) { e ->
                LedgerRow(e, isLast = e == state.ledger.last()) {
                    if (e.type == LedgerType.PAYMENT) actions.openTransaction(e.sourceId)
                    else account.liveFees.firstOrNull { it.id == e.sourceId }?.let { monthOpen = Periods.parse(it.period) }
                }
            }
        }

        monthOpen?.let { ym ->
            MonthSheet(
                month = ym,
                cell = state.months.firstOrNull { it.month == ym },
                charges = alloc?.charges?.filter { it.charge.period == Periods.key(ym) }.orEmpty(),
                clearThroughPaisa = vm.amountToClearThrough(ym),
                onDismiss = { monthOpen = null },
                onCollect = { amount -> monthOpen = null; actions.collect(student.id, amount) },
                onWaive = { id, amount, reason -> vm.waive(id, amount, reason) },
                onDelete = { id -> vm.deleteCharge(id) },
            )
        }
        if (addCharge) {
            AddChargeDialog(onDismiss = { addCharge = false }) { title, amount, month ->
                addCharge = false
                vm.addCharge(title, amount, month) { actions.message(it, null, null) }
            }
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete ${student.name}?") },
                text = { Text("Only students without payments can be deleted. Students with history should be marked as left instead.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        vm.delete(onDone = onBack, onError = { actions.message(it, null, null) })
                    }) { Text("Delete", color = Finance.overdue.content) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun MonthPill(cell: MonthCell, isCurrent: Boolean, onClick: () -> Unit) {
    val tone = Finance.forMonth(cell.status)
    val label = when (cell.status) {
        MonthStatus.PAID -> "PAID"; MonthStatus.PARTIAL -> "PARTIAL"; MonthStatus.UNPAID -> "UNPAID"
        MonthStatus.ADVANCE -> "ADVANCE"; MonthStatus.WAIVED -> "WAIVED"; MonthStatus.UPCOMING -> "UPCOMING"
        MonthStatus.NO_FEE -> "—"; MonthStatus.NOT_ENROLLED -> "N/A"
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = tone.container,
        border = if (isCurrent) BorderStroke(2.dp, tone.content) else null,
        modifier = Modifier.width(78.dp).heightIn(min = 88.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Periods.shortLabel(cell.month), style = MaterialTheme.typography.titleSmall)
            Text(cell.month.year.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = tone.content, maxLines = 1)
            if (cell.status == MonthStatus.PARTIAL || cell.status == MonthStatus.UNPAID) {
                Text(Money.format(cell.remainingPaisa), style = MoneyStyles.small, color = tone.content, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Legend(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LedgerRow(e: LedgerEntry, isLast: Boolean, onClick: () -> Unit) {
    val tone = when {
        e.voided -> Finance.neutral
        e.type == LedgerType.CHARGE -> Finance.overdue
        e.type == LedgerType.PAYMENT -> Finance.paid
        else -> Finance.advance
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp)) {
        Box(Modifier.width(24.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            if (!isLast) Box(Modifier.padding(top = 18.dp).width(2.dp).height(56.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Box(Modifier.padding(top = 14.dp).size(12.dp).background(tone.content, CircleShape))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                e.title, style = MaterialTheme.typography.titleSmall,
                textDecoration = if (e.voided) TextDecoration.LineThrough else null,
            )
            if (e.subtitle.isNotBlank()) {
                Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(Periods.formatDateTime(e.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.End) {
            val amount = if (e.debitPaisa > 0) "+" + Money.format(e.debitPaisa) else "−" + Money.format(e.creditPaisa)
            Text(amount, style = MoneyStyles.medium, color = tone.content, textDecoration = if (e.voided) TextDecoration.LineThrough else null)
            val bal = e.balanceAfterPaisa
            Text(
                when { bal > 0 -> "Due ${Money.format(bal)}"; bal < 0 -> "Adv ${Money.format(-bal)}"; else -> "Settled" },
                style = MaterialTheme.typography.labelSmall,
                color = when { bal > 0 -> Finance.overdue.content; bal < 0 -> Finance.advance.content; else -> Finance.paid.content },
            )
        }
    }
}
