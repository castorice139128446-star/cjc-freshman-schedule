package com.xingheyuzhuan.shiguangschedule.ui.settings.notification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.title_course_notification_settings
import shiguangschedule.shared.generated.resources.toast_holidays_update_success
import shiguangschedule.shared.generated.resources.toast_update_failed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    onBack: () -> Unit,
    viewModel: NotificationSettingsViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val holidaySuccessText = stringResource(Res.string.toast_holidays_update_success)
    val holidayFailedTemplate = stringResource(Res.string.toast_update_failed)
        .replace("%1\$s", "%s")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.title_course_notification_settings),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(vectorResource(Res.drawable.arrow_back_24px), contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
        ) {
            item {
                PlatformGeneralSettingsSection(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
            item {
                AdvancedSettingsCard(
                    uiState = uiState,
                    onUpdateHolidays = {
                        viewModel.updateHolidays { result ->
                            result.fold(
                                onSuccess = { ToastManager.show(holidaySuccessText) },
                                onFailure = { e ->
                                    ToastManager.show(
                                        holidayFailedTemplate.replace(
                                            "%s",
                                            e.message ?: "未知错误"
                                        )
                                    )
                                }
                            )
                        }
                    },
                    onClearSkippedDates = { viewModel.showDialog(NotificationDialogType.ClearConfirmation) },
                    onViewSkippedDates = { viewModel.showDialog(NotificationDialogType.ViewSkippedDates) }
                )
            }
        }
    }

    PlatformNotificationDialogDispatcher(
        uiState = uiState,
        viewModel = viewModel
    )
}

expect @Composable
fun PlatformGeneralSettingsSection(
    uiState: NotificationSettingsUiState,
    viewModel: NotificationSettingsViewModel
)

expect @Composable
fun PlatformNotificationDialogDispatcher(
    uiState: NotificationSettingsUiState,
    viewModel: NotificationSettingsViewModel
)
