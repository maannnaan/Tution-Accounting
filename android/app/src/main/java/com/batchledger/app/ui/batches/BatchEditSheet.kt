package com.batchledger.app.ui.batches

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.batchledger.app.core.Periods
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.sms.RefCodes
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.theme.MoneyStyles
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Bangladeshi week: Saturday first. */
val BD_WEEK = listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

fun scheduleLabel(days: Set<DayOfWeek>, start: LocalTime?, end: LocalTime?): String {
    val d = BD_WEEK.filter { it in days }.joinToString(" ") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
    val t = listOfNotNull(start?.format(timeFmt), end?.format(timeFmt)).joinToString("–")
    return listOf(d, t).filter { it.isNotBlank() }.joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchEditSheet(
    form: BatchFormState,
    onChange: ((BatchFormState) -> BatchFormState) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pickTime by remember { mutableStateOf<String?>(null) } // "start" | "end"

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(),
        ) {
            Text(if (form.id == null) "New batch" else "Edit batch", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.code,
                    onValueChange = { v -> onChange { it.copy(code = v.uppercase().take(10)) } },
                    label = { Text("Code") },
                    placeholder = { Text("M10") },
                    enabled = !form.codeLocked,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.weight(0.4f),
                    supportingText = { Text(if (form.codeLocked) "Locked" else "Ref: ${RefCodes.build(form.code.ifBlank { "M10" }, 4)}") },
                )
                OutlinedTextField(
                    value = form.name,
                    onValueChange = { v -> onChange { it.copy(name = v) } },
                    label = { Text("Batch name") },
                    placeholder = { Text("Math · Class 10") },
                    singleLine = true,
                    modifier = Modifier.weight(0.6f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(form.subject, { v -> onChange { it.copy(subject = v) } }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(form.classLevel, { v -> onChange { it.copy(classLevel = v) } }, label = { Text("Class") }, singleLine = true, modifier = Modifier.weight(1f))
            }

            Spacer(Modifier.height(12.dp))
            Text("Class days", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BD_WEEK.forEach { d ->
                    FilterChip(
                        selected = d in form.days,
                        onClick = { onChange { f -> f.copy(days = if (d in f.days) f.days - d else f.days + d) } },
                        label = { Text(d.name.take(3).lowercase().replaceFirstChar(Char::uppercase)) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlinedButton(onClick = { pickTime = "start" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Schedule, null); Text("  " + (form.start?.format(timeFmt) ?: "Start time"))
                }
                OutlinedButton(onClick = { pickTime = "end" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Schedule, null); Text("  " + (form.end?.format(timeFmt) ?: "End time"))
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Fee model", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                FeeModel.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = form.feeModel == m,
                        onClick = { onChange { it.copy(feeModel = m) } },
                        shape = SegmentedButtonDefaults.itemShape(i, FeeModel.entries.size),
                    ) { Text(when (m) { FeeModel.MONTHLY -> "Monthly"; FeeModel.COURSE_LUMP_SUM -> "Course"; FeeModel.PER_CLASS -> "Per class" }) }
                }
            }
            OutlinedTextField(
                value = form.feeText,
                onValueChange = { v -> onChange { it.copy(feeText = v.filter { c -> c.isDigit() || c == '.' }.take(9)) } },
                label = {
                    Text(when (form.feeModel) { FeeModel.MONTHLY -> "Monthly fee"; FeeModel.COURSE_LUMP_SUM -> "Total course fee"; FeeModel.PER_CLASS -> "Fee per class" })
                },
                prefix = { Text("৳ ") },
                textStyle = MoneyStyles.medium,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (form.feeModel == FeeModel.MONTHLY) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Billing starts", style = MaterialTheme.typography.labelLarge)
                        Text("Fees accrue monthly from here (or from admission, if later)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onChange { it.copy(sessionStart = it.sessionStart.minusMonths(1)) } }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                    Text(Periods.label(form.sessionStart), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { onChange { it.copy(sessionStart = it.sessionStart.plusMonths(1)) } }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
                }
            }
            form.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            BigActionButton(if (form.id == null) "Create batch" else "Save changes", onSave, loading = form.saving)
            Spacer(Modifier.height(16.dp))
        }
    }

    pickTime?.let { which ->
        val initial = (if (which == "start") form.start else form.end) ?: LocalTime.of(if (which == "start") 16 else 17, 0)
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { pickTime = null },
            confirmButton = {
                TextButton(onClick = {
                    val t = LocalTime.of(state.hour, state.minute)
                    onChange { if (which == "start") it.copy(start = t) else it.copy(end = t) }
                    pickTime = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickTime = null }) { Text("Cancel") } },
            text = { TimePicker(state) },
        )
    }
}
