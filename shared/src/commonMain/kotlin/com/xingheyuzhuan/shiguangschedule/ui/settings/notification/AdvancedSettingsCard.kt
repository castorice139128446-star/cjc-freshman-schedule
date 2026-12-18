package com.xingheyuzhuan.shiguangschedule.ui.settings.notification

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.item_clear_skipped_dates
import shiguangschedule.shared.generated.resources.item_update_holiday_info
import shiguangschedule.shared.generated.resources.item_view_skipped_dates
import shiguangschedule.shared.generated.resources.section_title_skip_dates
import shiguangschedule.shared.generated.resources.skipped_dates_count_format
import shiguangschedule.shared.generated.resources.skipped_dates_none

@Composable
fun AdvancedSettingsCard(
    uiState: NotificationSettingsUiState,
    onUpdateHolidays: () -> Unit,
    onClearSkippedDates: () -> Unit,
    onViewSkippedDates: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.section_title_skip_dates),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 1.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingItemRow(
                    title = stringResource(Res.string.item_update_holiday_info),
                    onClick = onUpdateHolidays,
                    trailing = {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
                SettingItemRow(
                    title = stringResource(Res.string.item_view_skipped_dates),
                    currentValue = if (uiState.skippedDates.isNotEmpty()) {
                        stringResource(Res.string.skipped_dates_count_format, uiState.skippedDates.size)
                    } else {
                        stringResource(Res.string.skipped_dates_none)
                    },
                    onClick = onViewSkippedDates
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
                SettingItemRow(
                    title = stringResource(Res.string.item_clear_skipped_dates),
                    onClick = onClearSkippedDates
                )
            }
        }
    }
}
