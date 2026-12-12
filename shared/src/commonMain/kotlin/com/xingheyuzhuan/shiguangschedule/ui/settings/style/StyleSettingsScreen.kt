package com.xingheyuzhuan.shiguangschedule.ui.settings.style

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.tool.FileManagerCallbacks
import com.xingheyuzhuan.shiguangschedule.tool.rememberFileManager
import com.xingheyuzhuan.shiguangschedule.ui.components.AdvancedColorPicker
import com.xingheyuzhuan.shiguangschedule.ui.components.ColorPickerConfig
import com.xingheyuzhuan.shiguangschedule.ui.components.ImageCropper
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkAccentInk
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkAccentPrimary
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkAccentSoft
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkCanvasBackground
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkCardSurface
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkHairlineBorder
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkInkPrimary
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkInkSecondary
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkOnAccentPrimary
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkOutlineMuted
import com.xingheyuzhuan.shiguangschedule.ui.theme.DarkSurfaceSubtle
import com.xingheyuzhuan.shiguangschedule.ui.theme.DefaultThemeColor
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightAccentInk
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightAccentSoft
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightCanvasBackground
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightCardSurface
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightHairlineBorder
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightInkPrimary
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightInkSecondary
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightOutlineMuted
import com.xingheyuzhuan.shiguangschedule.ui.theme.LightSurfaceSubtle
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.dialog_reset_message
import shiguangschedule.shared.generated.resources.dialog_reset_title

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleSettingsScreen(
    onBack: () -> Unit,
    viewModel: StyleSettingsViewModel = koinViewModel()
) {
    val styleState by viewModel.styleState.collectAsStateWithLifecycle()
    val demoUiState by viewModel.demoUiState.collectAsStateWithLifecycle()

    val containerSize = LocalWindowInfo.current.containerSize
    val isLandscape = containerSize.width > containerSize.height

    var showColorPicker by remember { mutableStateOf(false) }
    var isDarkTarget by remember { mutableStateOf(false) }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var showResetDialog by remember { mutableStateOf(false) }

    // 提升分页和色池选择状态，旋转/横屏不丢失，并让「配色」页切深浅色池时同步切换顶部预览主题
    val appIsDark = LocalIsDarkTheme.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingDarkPool by rememberSaveable(appIsDark) { mutableStateOf(appIsDark) }
    val previewDark = if (selectedTab == 0) editingDarkPool else appIsDark

    val sheetState = rememberModalBottomSheetState()

    var loadedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var showCropper by remember { mutableStateOf(false) }

    val fileManager = rememberFileManager(
        callbacks = FileManagerCallbacks(
            onImagePicked = { bitmap ->
                if (bitmap != null) {
                    loadedBitmap = bitmap
                    showCropper = true
                }
            }
        )
    )

    if (showCropper && loadedBitmap != null) {
        val screenAspectRatio = if (containerSize.height > 0) {
            containerSize.width.toFloat() / containerSize.height.toFloat()
        } else {
            1f
        }

        ImageCropper(
            imageBitmap = loadedBitmap,
            aspectRatio = screenAspectRatio,
            onCropConfirmed = { bytes ->
                viewModel.saveCroppedWallpaper(bytes)
                showCropper = false
                loadedBitmap = null
            },
            onDismiss = {
                showCropper = false
                loadedBitmap = null
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(Res.string.dialog_reset_title)) },
            text = { Text(stringResource(Res.string.dialog_reset_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resetStyleSettings()
                    showResetDialog = false
                }) {
                    Text(stringResource(Res.string.action_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "外观与配色",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            vectorResource(Res.drawable.arrow_back_24px),
                            contentDescription = stringResource(Res.string.a11y_back)
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showResetDialog = true }) {
                        Text(
                            text = "重置",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        styleState?.let { currentStyle ->
            val contentModifier = Modifier.padding(paddingValues).fillMaxSize()

            val previewContent = @Composable { modifier: Modifier ->
                val density = LocalDensity.current
                val windowWidthDp = with(density) { containerSize.width.toDp() }
                val baseScheme = MaterialTheme.colorScheme
                val previewScheme = remember(previewDark, appIsDark, baseScheme) {
                    if (previewDark == appIsDark) {
                        baseScheme
                    } else if (previewDark) {
                        baseScheme.copy(
                            primary = DarkAccentPrimary,
                            onPrimary = DarkOnAccentPrimary,
                            primaryContainer = DarkAccentSoft,
                            onPrimaryContainer = DarkAccentInk,
                            background = DarkCanvasBackground,
                            onBackground = DarkInkPrimary,
                            surface = DarkCanvasBackground,
                            onSurface = DarkInkPrimary,
                            surfaceVariant = DarkSurfaceSubtle,
                            onSurfaceVariant = DarkInkSecondary,
                            surfaceContainerLowest = DarkCardSurface,
                            outline = DarkOutlineMuted,
                            outlineVariant = DarkHairlineBorder
                        )
                    } else {
                        baseScheme.copy(
                            primary = DefaultThemeColor,
                            onPrimary = Color.White,
                            primaryContainer = LightAccentSoft,
                            onPrimaryContainer = LightAccentInk,
                            background = LightCanvasBackground,
                            onBackground = LightInkPrimary,
                            surface = LightCanvasBackground,
                            onSurface = LightInkPrimary,
                            surfaceVariant = LightSurfaceSubtle,
                            onSurfaceVariant = LightInkSecondary,
                            surfaceContainerLowest = LightCardSurface,
                            outline = LightOutlineMuted,
                            outlineVariant = LightHairlineBorder
                        )
                    }
                }
                CompositionLocalProvider(LocalIsDarkTheme provides previewDark) {
                    MaterialTheme(colorScheme = previewScheme) {
                        Box(
                            modifier = modifier
                                .background(MaterialTheme.colorScheme.background)
                                .horizontalScroll(rememberScrollState())
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent()
                                        }
                                    }
                                }
                        ) {
                            Box(modifier = Modifier.requiredWidth(windowWidthDp)) {
                                ScheduleGridContent(currentStyle, demoUiState)
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(modifier = contentModifier) {
                    previewContent(Modifier.fillMaxHeight().weight(0.42f))
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.58f)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        SettingsListContent(
                            currentStyle = currentStyle,
                            viewModel = viewModel,
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            editingDarkPool = editingDarkPool,
                            onEditingDarkPoolChange = { editingDarkPool = it },
                            onWallpaperClick = { fileManager.pickImage() }
                        ) { isDark, idx ->
                            isDarkTarget = isDark
                            selectedColorIndex = idx
                            showColorPicker = true
                        }
                    }
                }
            } else {
                Column(modifier = contentModifier) {
                    previewContent(Modifier.fillMaxWidth().weight(0.39f))
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.61f)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        SettingsListContent(
                            currentStyle = currentStyle,
                            viewModel = viewModel,
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            editingDarkPool = editingDarkPool,
                            onEditingDarkPoolChange = { editingDarkPool = it },
                            onWallpaperClick = { fileManager.pickImage() }
                        ) { isDark, idx ->
                            isDarkTarget = isDark
                            selectedColorIndex = idx
                            showColorPicker = true
                        }
                    }
                }
            }

            if (showColorPicker) {
                ModalBottomSheet(onDismissRequest = { showColorPicker = false }, sheetState = sheetState) {
                    key(isDarkTarget, selectedColorIndex) {
                        val initialColor = styleState?.courseColorMaps?.getOrNull(selectedColorIndex)?.let { pair ->
                            if (isDarkTarget) pair.dark else pair.light
                        } ?: Color.Gray

                        var currentColorInPicker by remember { mutableStateOf(initialColor) }

                        AdvancedColorPicker(
                            initialColor = initialColor,
                            config = ColorPickerConfig(showAlpha = false),
                            onColorChanged = { newColor ->
                                currentColorInPicker = newColor
                                viewModel.updatePrimaryColor(selectedColorIndex, newColor, isDarkTarget)
                            },
                            previewContent = {
                                ColorPreviewBox(currentColorInPicker, !isDarkTarget)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }
            }
        } ?: Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}
