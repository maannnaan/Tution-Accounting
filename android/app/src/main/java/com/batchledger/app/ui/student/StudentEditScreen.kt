package com.batchledger.app.ui.student

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.theme.Finance
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun StudentEditScreen(
    onBack: () -> Unit,
    onSaved: (id: String, isNew: Boolean) -> Unit,
    vm: StudentEditViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    var batchMenu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(if (s.isNew) "Add student" else "Edit student") },
            )
        },
    ) { padding ->
        if (s.loading) { SkeletonList(modifier = Modifier.padding(padding)); return@Scaffold }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (s.batches.isEmpty()) {
                Text("Create a batch first (Batches tab).", color = MaterialTheme.colorScheme.error)
            }
            ExposedDropdownMenuBox(expanded = batchMenu, onExpandedChange = { batchMenu = it }) {
                OutlinedTextField(
                    value = s.batch?.let { "${it.batchCode} · ${it.name}" }.orEmpty(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Batch") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(batchMenu) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                )
                ExposedDropdownMenu(expanded = batchMenu, onDismissRequest = { batchMenu = false }) {
                    s.batches.forEach { b ->
                        DropdownMenuItem(text = { Text("${b.batchCode} · ${b.name}") }, onClick = { batchMenu = false; vm.setBatch(b.id) })
                    }
                }
            }
            OutlinedTextField(
                s.name, { v -> vm.update { it.copy(name = v) } }, label = { Text("Student name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    s.rollText, { v -> vm.update { it.copy(rollText = v.filter(Char::isDigit).take(4)) } },
                    label = { Text("Roll") }, placeholder = { Text(s.suggestedRoll.toString()) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.4f),
                )
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(0.6f)) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text("Ref code for bKash/Nagad", style = MaterialTheme.typography.labelSmall)
                        Text(s.refPreview, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
            OutlinedTextField(
                s.guardianName, { v -> vm.update { it.copy(guardianName = v) } }, label = { Text("Guardian name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
            )
            val phoneOk = s.guardianPhone.isBlank() || Phone.isValid(s.guardianPhone)
            OutlinedTextField(
                s.guardianPhone, { v -> vm.update { it.copy(guardianPhone = v.take(16)) } }, label = { Text("Guardian mobile (gets SMS)") },
                placeholder = { Text("01XXXXXXXXX") }, singleLine = true, isError = !phoneOk,
                supportingText = { if (!phoneOk) Text("Enter an 11-digit Bangladeshi mobile number") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                s.studentPhone, { v -> vm.update { it.copy(studentPhone = v.take(16)) } }, label = { Text("Student mobile (optional)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Event, null)
                Text("  Admission: ${Periods.formatDate(s.admissionDate)}", modifier = Modifier.weight(1f))
            }
            OutlinedTextField(
                s.discountText, { v -> vm.update { it.copy(discountText = v.filter { c -> c.isDigit() || c == '.' }.take(9)) } },
                label = { Text("Discount per month (optional)") }, prefix = { Text("৳ ") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Applied to every new month's fee") },
            )
            OutlinedTextField(s.notes, { v -> vm.update { it.copy(notes = v) } }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            if (!s.isNew && s.batch != null) {
                Text(
                    "Changing batch or roll changes the ref code. Tell the guardian the new code.",
                    style = MaterialTheme.typography.bodySmall, color = Finance.partial.content,
                )
            }
            s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            BigActionButton(if (s.isNew) "Add student" else "Save", { vm.save(onSaved) }, loading = s.saving, enabled = s.batches.isNotEmpty())
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = s.admissionDate.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        vm.update { it.copy(admissionDate = d) }
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

