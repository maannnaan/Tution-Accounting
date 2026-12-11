package com.batchledger.app.ui.batches

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.data.repository.RosterItem
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.model.StudentStatus
import com.batchledger.app.ui.components.DueBadge
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.forDue
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.Share
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BatchRosterScreen(
    onBack: () -> Unit,
    onOpenStudent: (String) -> Unit,
    onAddStudent: (String) -> Unit,
    onOpenDues: (String) -> Unit,
    vm: BatchRosterViewModel = hiltViewModel(),
    batchesVm: BatchesViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val form by batchesVm.form.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.orEmpty()
            vm.importCsv(text) { r ->
                val tail = if (r.errors.isEmpty()) "" else " · ${r.errors.size} skipped: ${r.errors.first()}"
                actions.message("Imported ${r.added} students$tail", null, null)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        Text(state.batch?.batchCode.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(state.batch?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = { searching = !searching; if (!searching) vm.setQuery("") }) { Icon(Icons.Filled.Search, "Search") }
                    IconButton(onClick = { onOpenDues(vm.batchId) }) { Icon(Icons.Filled.Campaign, "Due reminders") }
                    Box {
                        IconButton(onClick = { exportMenu = true }) { Icon(Icons.Filled.FileDownload, "Export") }
                        DropdownMenu(exportMenu, { exportMenu = false }) {
                            ExportKind.entries.forEach { k ->
                                DropdownMenuItem(text = { Text(k.label) }, onClick = {
                                    exportMenu = false
                                    scope.launch {
                                        vm.export(k)?.let { Share.file(context, it, k.mime, "Share ${state.batch?.batchCode} sheet") }
                                    }
                                })
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit batch") }, onClick = { menu = false; batchesVm.editById(vm.batchId) })
                            DropdownMenuItem(text = { Text("Import students (CSV)") }, onClick = {
                                menu = false
                                importer.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel"))
                            })
                            if (state.batch?.feeModel == FeeModel.PER_CLASS) {
                                DropdownMenuItem(text = { Text("Log a class today") }, onClick = {
                                    menu = false
                                    vm.logClass(1) { n -> actions.message("Class logged for $n students", "Undo") { vm.logClass(-1) {} } }
                                })
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAddStudent(vm.batchId) },
                icon = { Icon(Icons.Filled.PersonAdd, null) },
                text = { Text("Add student") },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.loading) { SkeletonList(); return@Column }

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Students", state.all.count { it.row.student.status == StudentStatus.ACTIVE }.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                Stat("Collected", Money.format(state.collectedPaisa), Finance.paid.content, Modifier.weight(1f))
                Stat("Due", Money.format(state.duePaisa), Finance.overdue.content, Modifier.weight(1f))
            }
            if (searching) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    placeholder = { Text("Name, roll, ref or phone") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { IconButton(onClick = { vm.setQuery(""); searching = false }) { Icon(Icons.Filled.Close, "Close search") } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RosterFilter.entries) { f ->
                    FilterChip(
                        selected = state.filter == f,
                        onClick = { vm.setFilter(f) },
                        label = { Text("${f.label} ${state.count(f)}") },
                        modifier = Modifier.heightIn(min = 40.dp),
                    )
                }
            }
            if (state.all.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.PersonAdd,
                    title = "No students yet",
                    message = "Add students one by one, or import a CSV with columns: name, roll, guardian name, guardian phone.",
                    actionLabel = "Add student",
                    onAction = { onAddStudent(vm.batchId) },
                )
            } else if (state.visible.isEmpty()) {
                EmptyState(icon = Icons.Filled.Search, title = "Nobody here", message = "No student matches this filter.")
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                items(state.visible, key = { it.row.student.id }) { item ->
                    RosterRow(item, onOpen = { onOpenStudent(item.row.student.id) }, onCollect = { actions.collect(item.row.student.id, null) })
                    HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    form?.let { f ->
        BatchEditSheet(f, batchesVm::update, { batchesVm.save { actions.message("Batch saved", null, null) } }, batchesVm::dismiss)
    }
}

@Composable
private fun Stat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MoneyStyles.small, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun RosterRow(item: RosterItem, onOpen: () -> Unit, onCollect: () -> Unit) {
    val s = item.row.student
    val tone = Finance.forDue(item.status)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InitialsAvatar(s.name, size = 44.dp, ring = tone.content)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Roll ${s.rollNumber.toString().padStart(2, '0')} · ${s.refCode}" + if (s.status == StudentStatus.LEFT) " · Left" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.heightIn(min = 4.dp))
            DueBadge(item.row.balancePaisa, item.status)
        }
        if (item.row.balancePaisa > 0 || s.status == StudentStatus.ACTIVE) {
            FilledTonalButton(onClick = onCollect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Collect") }
        }
    }
}
