package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CameraLabViewModel
import com.example.ui.screens.ArchitectureGuideScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.FrameSourceLabTheme
import kotlinx.coroutines.launch

private enum class LabTab {
    STUDIO,
    GUIDE,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FrameSourceLabTheme(darkTheme = true) {
                FrameSourceLabApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrameSourceLabApp(
    viewModel: CameraLabViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(LabTab.STUDIO) }

    // Back gesture from Guide tab returns cleanly to Studio tab
    BackHandler(enabled = currentTab != LabTab.STUDIO) {
        currentTab = LabTab.STUDIO
    }

    // Zero-permission Android Photo Picker: immediately copy bytes into cacheDir on Dispatchers.IO
    // while temporary read permission is active. Never touch uri.path or takePersistableUriPermission.
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val appContext = context.applicationContext
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val targetFile = java.io.File(
                        appContext.cacheDir,
                        CameraLabViewModel.CACHED_IMAGE_FILENAME,
                    )
                    val tempFile = java.io.File(
                        appContext.cacheDir,
                        "${CameraLabViewModel.CACHED_IMAGE_FILENAME}.tmp",
                    )
                    val inputStream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("ContentResolver returned null InputStream")

                    val bytesCopied: Long = inputStream.use { input ->
                        java.io.FileOutputStream(tempFile).use { output ->
                            val count = input.copyTo(output)
                            output.flush()
                            count
                        }
                    }
                    if (bytesCopied <= 0L) {
                        throw IllegalStateException("Selected photo produced 0 bytes")
                    }
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }

                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        viewModel.onTestImageFileCached(
                            file = targetFile,
                            displayLabel = "Photo Picker Image",
                        )
                    }
                } catch (e: Throwable) {
                    val detail = "${e.javaClass.simpleName}: ${e.message ?: "no details"}"
                    android.util.Log.e("MainActivity", "Failed to copy picked photo: $detail", e)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        viewModel.onTestImageCopyFailed(e)
                    }
                }
            }
        }
    }

    // Runtime Camera permission flow (only required for Live Camera mode)
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
        if (!granted) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    "Camera permission denied. Use Mock Test Image in debug mode.",
                )
            }
        }
    }

    // Optional notification permission launcher (Android 13+) for the floating overlay foreground notice
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.toggleFloatingOverlay()
    }

    // Refresh overlay permission whenever user returns from Android Settings
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshOverlayPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Check current camera permission state & attach mock lifecycle on start
    LaunchedEffect(lifecycleOwner) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onCameraPermissionResult(granted)
        viewModel.attachMockLifecycle(lifecycleOwner)
        viewModel.refreshOverlayPermission()
    }

    // Show transient feedback messages from ViewModel
    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeFeedbackMessage()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (BuildConfig.DEBUG) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (BuildConfig.DEBUG) {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    },
                                ),
                            ) {
                                Text(
                                    text = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (BuildConfig.DEBUG) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    },
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = currentTab == LabTab.STUDIO,
                            onClick = { currentTab = LabTab.STUDIO },
                            icon = {
                                Icon(
                                    imageVector = if (currentTab == LabTab.STUDIO) {
                                        Icons.Rounded.Videocam
                                    } else {
                                        Icons.Outlined.Videocam
                                    },
                                    contentDescription = stringResource(R.string.tab_studio),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_studio)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            modifier = Modifier.testTag("tab_studio"),
                        )
                        NavigationBarItem(
                            selected = currentTab == LabTab.GUIDE,
                            onClick = { currentTab = LabTab.GUIDE },
                            icon = {
                                Icon(
                                    imageVector = if (currentTab == LabTab.GUIDE) {
                                        Icons.AutoMirrored.Rounded.MenuBook
                                    } else {
                                        Icons.AutoMirrored.Outlined.MenuBook
                                    },
                                    contentDescription = stringResource(R.string.tab_architecture),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_architecture)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            modifier = Modifier.testTag("tab_guide"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        NavigationRailItem(
                            selected = currentTab == LabTab.STUDIO,
                            onClick = { currentTab = LabTab.STUDIO },
                            icon = {
                                Icon(
                                    imageVector = if (currentTab == LabTab.STUDIO) {
                                        Icons.Rounded.Videocam
                                    } else {
                                        Icons.Outlined.Videocam
                                    },
                                    contentDescription = stringResource(R.string.tab_studio),
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_studio)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("tab_studio"),
                        )
                        NavigationRailItem(
                            selected = currentTab == LabTab.GUIDE,
                            onClick = { currentTab = LabTab.GUIDE },
                            icon = {
                                Icon(
                                    imageVector = if (currentTab == LabTab.GUIDE) {
                                        Icons.AutoMirrored.Rounded.MenuBook
                                    } else {
                                        Icons.AutoMirrored.Outlined.MenuBook
                                    },
                                    contentDescription = stringResource(R.string.tab_architecture),
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_architecture)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("tab_guide"),
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        LabTab.STUDIO -> StudioScreen(
                            uiState = uiState,
                            lifecycleOwner = lifecycleOwner,
                            onModeSelected = viewModel::setMode,
                            onAttachLiveSurface = viewModel::attachLivePreview,
                            onRequestCameraPermission = {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onSelectTestImage = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                            onLoadSampleChart = viewModel::loadBundledTestChart,
                            onClearMockImage = viewModel::clearSelectedImage,
                            onToggleMockStreaming = viewModel::toggleMockStreaming,
                            onTargetFpsSelected = viewModel::setMockTargetFps,
                            onToggleGrid = viewModel::toggleGridOverlay,
                            onResetMetrics = viewModel::resetMetrics,
                            onGrantOverlayPermission = viewModel::openOverlayPermissionSettings,
                            onToggleFloatingOverlay = {
                                if (!uiState.isOverlayRunning &&
                                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    )
                                } else {
                                    viewModel.toggleFloatingOverlay()
                                }
                            },
                            onOverlayOpacityChange = viewModel::setOverlayOpacity,
                            onOverlayWidthSelected = viewModel::setOverlayWidthDp,
                        )

                        LabTab.GUIDE -> ArchitectureGuideScreen(
                            onSnippetCopied = { msg ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
