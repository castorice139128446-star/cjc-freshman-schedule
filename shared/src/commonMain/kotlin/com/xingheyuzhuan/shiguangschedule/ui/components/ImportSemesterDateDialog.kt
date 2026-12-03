package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.repository.ImportSemesterSetup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import shiguangschedule.shared.generated.resources.*
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSemesterDateDialog(setup: ImportSemesterSetup = koinInject()) {
    val pending by setup.pending.collectAsState()
    val request = pending ?: return
    val scope = rememberCoroutineScope()
    key(request) {
        // Material date picker encodes calendar dates as UTC midnight, independent of device zone.
        val initialDate = request.startDate ?: Clock.System.todayIn(TimeZone.currentSystemDefault())
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = initialDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        )
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        DatePickerDialog(
            onDismissRequest = { if (!saving) setup.dismiss(request) },
            confirmButton = {
                TextButton(
                    enabled = !saving && picker.selectedDateMillis != null,
                    onClick = {
                        val millis = picker.selectedDateMillis ?: return@TextButton
                        saving = true
                        failed = false
                        scope.launch {
                            try {
                                val date = Instant.fromEpochMilliseconds(millis)
                                    .toLocalDateTime(TimeZone.UTC).date
                                setup.confirm(request, date)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                saving = false
                            }
                        }
                    }
                ) { Text(stringResource(Res.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { setup.dismiss(request) }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
        ) {
            DatePicker(
                state = picker,
                title = {
                    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                        Text(stringResource(Res.string.import_semester_title))
                        Text(
                            stringResource(Res.string.import_semester_description, request.tableName),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        if (failed) Text(
                            stringResource(Res.string.import_semester_save_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    }
}
