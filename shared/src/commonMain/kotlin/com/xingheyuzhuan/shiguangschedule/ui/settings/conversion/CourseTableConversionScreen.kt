package com.xingheyuzhuan.shiguangschedule.ui.settings.conversion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.di.AppStorage
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolHistoryRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolRepository
import com.xingheyuzhuan.shiguangschedule.tool.FileManagerCallbacks
import com.xingheyuzhuan.shiguangschedule.tool.rememberFileManager
import com.xingheyuzhuan.shiguangschedule.ui.components.ShareDialog
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.resolveSchoolImportDestination
import kotlinx.coroutines.launch
import okio.Buffer
import okio.FileSystem
import okio.SYSTEM
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.a11y_details
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.chevron_right_24px
import shiguangschedule.shared.generated.resources.item_backup_restore
import shiguangschedule.shared.generated.resources.item_export_course_file
import shiguangschedule.shared.generated.resources.item_export_ics_file
import shiguangschedule.shared.generated.resources.item_import_course_file
import shiguangschedule.shared.generated.resources.item_school_system_import
import shiguangschedule.shared.generated.resources.item_sync_to_system_calendar
import shiguangschedule.shared.generated.resources.section_file_conversion
import shiguangschedule.shared.generated.resources.section_school_import
import shiguangschedule.shared.generated.resources.section_sync
import shiguangschedule.shared.generated.resources.snackbar_file_save_canceled
import shiguangschedule.shared.generated.resources.snackbar_file_selection_canceled
import shiguangschedule.shared.generated.resources.title_conversion
import kotlin.time.Clock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseTableConversionScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    viewModel: CourseTableConversionViewModel = koinViewModel(),
    appStorage: AppStorage = koinInject()
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val schoolRepository: SchoolRepository = koinInject()
    val schoolHistoryRepository: SchoolHistoryRepository = koinInject()
    var isOpeningImport by remember { mutableStateOf(false) }

    val snackbarFileSelectionCanceled = stringResource(Res.string.snackbar_file_selection_canceled)
    val snackbarFileSaveCanceled = stringResource(Res.string.snackbar_file_save_canceled)

    var pendingImportTableId by remember { mutableStateOf<String?>(null) }
    var pendingShareFilePath by remember { mutableStateOf<String?>(null) }
    var shareFilePath by remember { mutableStateOf<String?>(null) }
    var shareFileMimeType by remember { mutableStateOf("application/json") }

    val fileManager = rememberFileManager(
        callbacks = FileManagerCallbacks(
            onFileImported = { bytes, _ ->
                val tableId = pendingImportTableId
                if (bytes != null && tableId != null) {
                    val source = Buffer().write(bytes)
                    viewModel.handleFileImport(tableId, source)
                } else if (bytes == null) {
                    coroutineScope.launch { snackbarHostState.showSnackbar(snackbarFileSelectionCanceled) }
                }
                pendingImportTableId = null
            },
            onFileExported = { success ->
                if (success) {
                    shareFilePath = pendingShareFilePath
                } else {
                    pendingShareFilePath = null
                    coroutineScope.launch { snackbarHostState.showSnackbar(snackbarFileSaveCanceled) }
                }
            }
        )
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ConversionEvent.LaunchImportFilePicker -> {
                    pendingImportTableId = event.tableId
                    fileManager.importFile(listOf("json"))
                }
                is ConversionEvent.LaunchExportFileCreator -> {
                    val timestamp = Clock.System.now().toEpochMilliseconds()
                    val fileName = "shiguangschedule_$timestamp.json"
                    val bytes = event.jsonContent.encodeToByteArray()

                    val shareTempDir = appStorage.cacheDir / "share_temp"
                    val tempFilePath = shareTempDir / fileName
                    FileSystem.SYSTEM.createDirectories(shareTempDir)
                    FileSystem.SYSTEM.write(tempFilePath) {
                        write(bytes)
                    }
                    pendingShareFilePath = tempFilePath.toString()
                    shareFileMimeType = "application/json"
                    fileManager.exportFile(fileName, bytes)
                }
                is ConversionEvent.LaunchExportIcsFileCreator -> {
                    val timestamp = Clock.System.now().toEpochMilliseconds()
                    val fileName = "shiguangschedule_$timestamp.ics"
                    val bytes = event.icsContent.encodeToByteArray()
                    val shareTempDir = appStorage.cacheDir / "share_temp"
                    val tempFilePath = shareTempDir / fileName
                    FileSystem.SYSTEM.createDirectories(shareTempDir)
                    FileSystem.SYSTEM.write(tempFilePath) {
                        write(bytes)
                    }
                    pendingShareFilePath = tempFilePath.toString()
                    shareFileMimeType = "text/calendar"

                    fileManager.exportFile(fileName, bytes)
                }
                is ConversionEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(Res.string.title_conversion), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.arrow_back_24px),
                                contentDescription = stringResource(Res.string.a11y_back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                if (uiState.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(2.dp))

            ConversionSectionCard(
                title = stringResource(Res.string.section_school_import),
                highlighted = true
            ) {
                ConversionRow(
                    title = stringResource(Res.string.item_school_system_import),
                    highlighted = true,
                    onClick = {
                        if (isOpeningImport) return@ConversionRow
                        isOpeningImport = true
                        coroutineScope.launch {
                            try {
                                val dest = resolveSchoolImportDestination(
                                    schoolRepository = schoolRepository,
                                    schoolHistoryRepository = schoolHistoryRepository
                                )
                                onNavigate(dest)
                            } finally {
                                isOpeningImport = false
                            }
                        }
                    }
                )
            }

            ConversionSectionCard(title = stringResource(Res.string.section_file_conversion)) {
                ConversionRow(
                    title = stringResource(Res.string.item_import_course_file),
                    onClick = { viewModel.onImportClick() }
                )
                ConversionDivider()
                ConversionRow(
                    title = stringResource(Res.string.item_export_course_file),
                    onClick = { viewModel.onExportClick() }
                )
                ConversionDivider()
                ConversionRow(
                    title = stringResource(Res.string.item_export_ics_file),
                    onClick = { viewModel.onExportIcsClick() }
                )
            }

            ConversionSectionCard(title = stringResource(Res.string.section_sync)) {
                ConversionRow(
                    title = stringResource(Res.string.item_sync_to_system_calendar),
                    onClick = { viewModel.onSyncToCalendarClick() }
                )
                ConversionDivider()
                ConversionRow(
                    title = stringResource(Res.string.item_backup_restore),
                    onClick = { onNavigate(Destination.BackupAndRestore) }
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    ConversionDialogOverlay(
        uiState = uiState,
        onDismiss = { viewModel.dismissDialog() },
        onConfirmImport = { viewModel.onImportTableSelected(it) },
        onConfirmExport = { id, mins -> viewModel.onExportTableSelected(id, mins) }
    )

    shareFilePath?.let { path ->
        ShareDialog(
            filePath = path,
            mimeType = shareFileMimeType,
            onDismiss = {
                shareFilePath = null
                pendingShareFilePath = null
            }
        )
    }
}

@Composable
private fun ConversionSectionCard(
    title: String,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                }
            ),
            shadowElevation = 1.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun ConversionRow(
    title: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = vectorResource(Res.drawable.chevron_right_24px),
            contentDescription = stringResource(Res.string.a11y_details),
            tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ConversionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    )
}
