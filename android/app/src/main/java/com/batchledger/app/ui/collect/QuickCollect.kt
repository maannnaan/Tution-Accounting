package com.batchledger.app.ui.collect

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.data.repository.quickStatus
import com.batchledger.app.ui.components.DueBadge
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.InitialsAvatar
import com.batchledger.app.ui.components.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class QuickSearchViewModel @Inject constructor(
    students: StudentRepository,
) : ViewModel() {
    val query = MutableStateFlow("")

    /** Empty query shows the biggest dues first: the most likely person standing in front of you. */
    val results: StateFlow<List<StudentBalanceRow>> = query
        .debounce(120)
        .flatMapLatest { q ->
            if (q.isBlank()) students.observeDefaulters(null).map { it.take(8) } else students.search(q)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun QuickCollectSheet(
    vm: QuickSearchViewModel,
    onDismiss: () -> Unit,
    onPick: (studentId: String) -> Unit,
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
                placeholder = { Text("Name, ref code (M10-04), roll or phone") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Close, "Clear") }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )
            if (query.isBlank() && results.isNotEmpty()) {
                SectionHeader("Highest dues", Modifier.padding(horizontal = 16.dp))
            }
            if (results.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.PersonSearch,
                    title = if (query.isBlank()) "Nobody owes anything" else "No student found",
                    message = if (query.isBlank()) "Search any student to collect an advance." else "Try the ref code, roll number or guardian's phone.",
                )
            }
            LazyColumn(Modifier.weight(1f)) {
                items(results, key = { it.student.id }) { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(row.student.id) }
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InitialsAvatar(row.student.name, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.student.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${row.student.refCode} · Roll ${row.student.rollNumber} · ${row.batchName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        DueBadge(row.balancePaisa, row.quickStatus())
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = { onPick(row.student.id) }, modifier = Modifier.heightIn(min = 40.dp)) { Text("Collect") }
                    }
                }
            }
        }
    }
}
