package com.batchledger.app.ui.expenses

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.domain.model.ExpenseCategory
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.util.Share
import com.batchledger.app.ui.util.rememberHaptics
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.RENT -> Icons.Filled.Home
    ExpenseCategory.UTILITIES -> Icons.Filled.Bolt
    ExpenseCategory.PRINTING -> Icons.Filled.Print
    ExpenseCategory.SNACKS -> Icons.Filled.LocalCafe
    ExpenseCategory.SALARY -> Icons.Filled.Badge
    ExpenseCategory.TRANSPORT -> Icons.Filled.DirectionsBus
    ExpenseCategory.MARKETING -> Icons.Filled.Campaign
    ExpenseCategory.OTHER -> Icons.Filled.Category
}

@Composable
fun ExpensesScreen(onOpenReports: () -> Unit, vm: ExpensesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expenses") },
                actions = {
                    IconButton(onClick = onOpenReports) { Icon(Icons.Filled.Insights, "Profit & loss") }
                    IconButton(onClick = { vm.newExpense() }) { Icon(Icons.Filled.Add, "Add expense") }
                },
            )
        },
    ) { padding ->
        if (state.loading) { SkeletonList(modifier = Modifier.padding(padding)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(Periods.label(state.month), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.shiftMonth(1) }, enabled = state.month < Periods.current()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Spent this month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Money.format(state.totalPaisa), style = MoneyStyles.large, color = Finance.partial.content)
                        state.byCategory.forEach { c ->
                            val share = if (state.totalPaisa > 0) c.totalPaisa.toFloat() / state.totalPaisa else 0f
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(c.category.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Row {
                                        Text(c.category.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Text(Money.format(c.totalPaisa), style = MoneyStyles.small)
                                    }
                                    LinearProgressIndicator(
                                        progress = { share },
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(CircleShape),
                                        color = Finance.partial.content,
                                        trackColor = Finance.partial.container,
                                        drawStopIndicator = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text("Quick add", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ExpenseCategory.entries) { c ->
                        AssistChip(
                            onClick = { vm.newExpense(c) },
                            label = { Text(c.label) },
                            leadingIcon = { Icon(c.icon(), null, Modifier.size(18.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp),
                        )
                    }
                }
            }
            if (state.items.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.ReceiptLong,
                        title = "No expenses in ${Periods.label(state.month)}",
                        message = "Log rent, electricity, printing and salaries to see your real profit.",
                        actionLabel = "Add expense",
                        onAction = { vm.newExpense() },
                    )
                }
            }
            val grouped = state.items.groupBy { it.spentOn }
            grouped.forEach { (date, list) ->
                item(key = "h$date") {
                    Text(
                        Periods.formatDate(date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(list, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.edit(e) }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Finance.partial.container), contentAlignment = Alignment.Center) {
                            Icon(e.category.icon(), null, tint = Finance.partial.content)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.category.label, style = MaterialTheme.typography.titleSmall)
                            val sub = listOf(e.paidTo, e.note).filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (e.receiptPhotoPath != null) Icon(Icons.Filled.Image, "Has receipt photo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                        Text(Money.format(e.amountPaisa), style = MoneyStyles.medium)
                    }
                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    form?.let { f ->
        ExpenseSheet(
            form = f, vm = vm,
            onSaved = { actions.message("Expense saved", null, null) },
            onDeleted = { actions.message("Expense deleted", null, null) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseSheet(form: ExpenseFormState, vm: ExpensesViewModel, onSaved: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var pickDate by remember { mutableStateOf(false) }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCamera
        if (ok && path != null) vm.update { it.copy(photoPath = path) } else path?.let { File(it).delete() }
        pendingCamera = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let { vm.attachPhoto(it) }
    }

    ModalBottomSheet(onDismissRequest = vm::dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(),
        ) {
            Text(if (form.id == null) "Add expense" else "Edit expense", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = form.amountText,
                onValueChange = { v -> vm.update { it.copy(amountText = v.filter { c -> c.isDigit() || c == '.' }.take(9)) } },
                prefix = { Text("৳ ", style = MoneyStyles.input) },
                textStyle = MoneyStyles.input,
                label = { Text("Amount") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                ExpenseCategory.entries.forEach { c ->
                    FilterChip(
                        selected = form.category == c,
                        onClick = { vm.update { it.copy(category = c) } },
                        label = { Text(c.label) },
                        leadingIcon = { Icon(c.icon(), null, Modifier.size(18.dp)) },
                    )
                }
            }
            OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) {
                Icon(Icons.Filled.Event, null); Text("  ${Periods.formatDate(form.date)}", modifier = Modifier.weight(1f))
            }
            OutlinedTextField(form.paidTo, { v -> vm.update { it.copy(paidTo = v) } }, label = { Text("Paid to (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(form.note, { v -> vm.update { it.copy(note = v) } }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))

            Text("Receipt photo", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            form.photoPath?.let { path ->
                AsyncImage(
                    model = File(path), contentDescription = "Receipt photo", contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(160.dp).padding(top = 6.dp).clip(MaterialTheme.shapes.medium)
                        .clickable { Share.view(context, File(path), "image/jpeg") },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = {
                    val target = vm.cameraTarget()
                    pendingCamera = target.absolutePath
                    camera.launch(Share.uriFor(context, target))
                }, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.PhotoCamera, null); Text("  Camera") }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.Image, null); Text("  Gallery") }
                if (form.photoPath != null) TextButton(onClick = { vm.update { it.copy(photoPath = null) } }) { Text("Remove") }
            }
            form.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            BigActionButton("Save expense", { vm.save { haptics.confirm(); onSaved() } }, loading = form.saving, enabled = (Money.parseTaka(form.amountText) ?: 0) > 0)
            if (form.id != null) {
                TextButton(onClick = { vm.delete(onDeleted) }, modifier = Modifier.fillMaxWidth()) { Text("Delete expense", color = Finance.overdue.content) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = form.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> vm.update { it.copy(date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) } }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
