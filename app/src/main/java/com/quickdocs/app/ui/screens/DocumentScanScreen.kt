package com.quickdocs.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quickdocs.app.data.scan.ScanStorageTarget
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.theme.Amber
import com.quickdocs.app.ui.theme.Graphite
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import com.quickdocs.app.ui.viewmodel.DocumentScanUiState
import com.quickdocs.app.ui.viewmodel.DocumentScanViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScanScreen(
    state: DocumentScanUiState,
    viewModel: DocumentScanViewModel,
    onBackClick: () -> Unit,
    onSavedDocument: (Long) -> Unit,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    title = {
                        val titleText = when {
                            state.isCropMode -> "Crop Page ${state.selectedPageIndex + 1}"
                            state.isRotateMode -> "Rotate / Tilt Page ${state.selectedPageIndex + 1}"
                            state.isReviewMode -> "Review Scan (${state.pages.size} page${if (state.pages.size == 1) "" else "s"})"
                            state.retakePageIndex != null -> "Retake Page ${state.retakePageIndex + 1}"
                            else -> "Scan Document"
                        }
                        Text(titleText)
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = QuickDocsTheme.colors.subtleBorder,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            if (!state.errorMessage.isNullOrBlank()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    InfoBanner(
                        text = state.errorMessage,
                        actionLabel = "Dismiss",
                        onAction = viewModel::dismissError,
                    )
                }
            }

            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = QuickDocsTheme.colors.accent,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Camera access is needed to scan physical documents offline.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Grant Camera Permission")
                    }
                }
                return@Scaffold
            }

            if (state.isReviewMode && state.pages.isNotEmpty()) {
                ScanReviewContent(
                    state = state,
                    viewModel = viewModel,
                    onSavedDocument = onSavedDocument,
                )
            } else {
                CameraCaptureContent(
                    state = state,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
private fun CameraCaptureContent(
    state: DocumentScanUiState,
    viewModel: DocumentScanViewModel,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val previewView = remember { PreviewView(context) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(state.isFlashOn, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(state.isFlashOn)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            val provider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@Runnable
            val preview = Preview.Builder().build().apply {
                surfaceProvider = previewView.surfaceProvider
            }
            runCatching {
                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                )
                boundCamera = camera
                if (camera.cameraInfo.hasFlashUnit()) {
                    camera.cameraControl.enableTorch(state.isFlashOn)
                }
            }.onFailure { err ->
                viewModel.onCaptureFailed(err.message ?: "Unable to start camera.")
            }
        }
        cameraProviderFuture.addListener(listener, executor)
        onDispose {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(false)
                cameraProviderFuture.get().unbindAll()
            }
            boundCamera = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() ?: true
        if (hasFlash) {
            OutlinedButton(
                onClick = viewModel::toggleFlash,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.isFlashOn) Amber else Color.White.copy(alpha = 0.65f),
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .background(Graphite.copy(alpha = 0.80f), RoundedCornerShape(20.dp)),
            ) {
                Icon(
                    imageVector = if (state.isFlashOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = if (state.isFlashOn) "Turn flash off" else "Turn flash on",
                    tint = if (state.isFlashOn) Amber else Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (state.isFlashOn) "Flash On" else "Flash Off",
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Graphite.copy(alpha = 0.82f))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (state.retakePageIndex != null) {
                    "Retaking page ${state.retakePageIndex + 1}"
                } else {
                    "Pages captured: ${state.pages.size}"
                },
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.pages.isNotEmpty() && state.retakePageIndex == null) {
                    OutlinedButton(
                        onClick = viewModel::openReviewMode,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                    ) {
                        Text("Review (${state.pages.size})", color = Color.White)
                    }
                } else {
                    Spacer(modifier = Modifier.width(88.dp))
                }

                Button(
                    onClick = {
                        if (state.isCapturing) return@Button
                        viewModel.setCapturing(true)
                        val dest = viewModel.createCaptureDestination()
                        val options = ImageCapture.OutputFileOptions.Builder(dest).build()
                        imageCapture.takePicture(
                            options,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    viewModel.onPageCaptured(dest)
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    dest.delete()
                                    viewModel.onCaptureFailed(exception.message ?: "Capture failed.")
                                }
                            },
                        )
                    },
                    colors = QuickDocsDefaults.primaryButtonColors(),
                    shape = CircleShape,
                    modifier = Modifier.size(72.dp),
                    enabled = !state.isCapturing,
                ) {
                    if (state.isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Capture page")
                    }
                }

                if (state.pages.isNotEmpty()) {
                    Button(
                        onClick = viewModel::openReviewMode,
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Done")
                    }
                } else {
                    Spacer(modifier = Modifier.width(88.dp))
                }
            }
        }
    }
}

@Composable
private fun ScanReviewContent(
    state: DocumentScanUiState,
    viewModel: DocumentScanViewModel,
    onSavedDocument: (Long) -> Unit,
) {
    val activePage = state.pages.getOrNull(state.selectedPageIndex)
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    var cropLeft by remember(activePage?.id, state.isCropMode) { mutableFloatStateOf(0.05f) }
    var cropTop by remember(activePage?.id, state.isCropMode) { mutableFloatStateOf(0.05f) }
    var cropRight by remember(activePage?.id, state.isCropMode) { mutableFloatStateOf(0.95f) }
    var cropBottom by remember(activePage?.id, state.isCropMode) { mutableFloatStateOf(0.95f) }
    var baseQuarterDegrees by remember(activePage?.id, state.isRotateMode) { mutableFloatStateOf(0f) }
    var tiltDegrees by remember(activePage?.id, state.isRotateMode) { mutableFloatStateOf(0f) }
    val previewRotation = if (state.isRotateMode) baseQuarterDegrees + tiltDegrees else 0f

    LaunchedEffect(activePage?.id, activePage?.version) {
        bitmap?.recycle()
        bitmap = if (activePage != null) {
            viewModel.loadPreviewBitmap(activePage.file)
        } else {
            null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            bitmap?.recycle()
            bitmap = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.pages.forEachIndexed { index, page ->
                val isSelected = index == state.selectedPageIndex
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.selectPage(index) },
                    label = { Text("Page ${index + 1}") },
                    colors = QuickDocsDefaults.filterChipColors(),
                    border = QuickDocsDefaults.filterChipBorder(isSelected),
                )
            }
            OutlinedButton(
                onClick = viewModel::addAnotherPage,
                colors = QuickDocsDefaults.secondaryButtonColors(),
                border = QuickDocsDefaults.secondaryButtonBorder(),
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(Icons.Default.AddAPhoto, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Page")
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Graphite),
            shape = RoundedCornerShape(10.dp),
            border = QuickDocsDefaults.cardBorder(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.3f, 3f)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(ratio, matchHeightConstraintsFirst = true),
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Scanned page ${state.selectedPageIndex + 1}",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = previewRotation },
                        )
                        if (state.isCropMode) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val leftPx = cropLeft * size.width
                                val topPx = cropTop * size.height
                                val rightPx = cropRight * size.width
                                val bottomPx = cropBottom * size.height
                                drawRect(
                                    color = Amber,
                                    topLeft = Offset(leftPx, topPx),
                                    size = Size(
                                        (rightPx - leftPx).coerceAtLeast(10f),
                                        (bottomPx - topPx).coerceAtLeast(10f),
                                    ),
                                    style = Stroke(width = 4f),
                                )
                            }
                        }
                    }
                } else {
                    CircularProgressIndicator(color = Amber)
                }
            }
        }

        if (state.isCropMode) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = QuickDocsDefaults.cardColors(),
                border = QuickDocsDefaults.cardBorder(),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Adjust Crop Borders", style = MaterialTheme.typography.titleMedium)
                    CropSliderRow("Left", cropLeft, 0f, (cropRight - 0.15f).coerceAtLeast(0.05f)) { cropLeft = it }
                    CropSliderRow("Right", cropRight, (cropLeft + 0.15f).coerceAtMost(0.95f), 1f) { cropRight = it }
                    CropSliderRow("Top", cropTop, 0f, (cropBottom - 0.15f).coerceAtLeast(0.05f)) { cropTop = it }
                    CropSliderRow("Bottom", cropBottom, (cropTop + 0.15f).coerceAtMost(0.95f), 1f) { cropBottom = it }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.toggleCropMode(false) },
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                viewModel.applyCrop(RectF(cropLeft, cropTop, cropRight, cropBottom))
                            },
                            colors = QuickDocsDefaults.primaryButtonColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Apply Crop", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        } else if (state.isRotateMode) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = QuickDocsDefaults.cardColors(),
                border = QuickDocsDefaults.cardBorder(),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Rotate & Adjust Tilt (${String.format(Locale.US, "%+.1f", previewRotation)}°)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { baseQuarterDegrees -= 90f },
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("-90°", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { baseQuarterDegrees += 90f },
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("+90°", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                baseQuarterDegrees = 0f
                                tiltDegrees = 0f
                            },
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Reset", maxLines = 1, softWrap = false)
                        }
                    }
                    CropSliderRow("Tilt", tiltDegrees, -15f, 15f) { tiltDegrees = it }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.toggleRotateMode(false) },
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { viewModel.applyRotation(previewRotation) },
                            colors = QuickDocsDefaults.primaryButtonColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Apply Rotation", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = viewModel::retakeSelectedPage,
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retake", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { viewModel.toggleRotateMode(true) },
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rotate / Tilt", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { viewModel.toggleCropMode(true) },
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Crop", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = viewModel::removeSelectedPage,
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(10.dp),
            colors = QuickDocsDefaults.cardColors(),
            border = QuickDocsDefaults.cardBorder(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Save & Index", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.documentName,
                    onValueChange = viewModel::onDocumentNameChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.inputFieldColors(),
                    label = { Text("Document name (optional)") },
                    placeholder = { Text("e.g. Phone_Purchase_Bill") },
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Save Location",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ScanStorageTarget.entries.forEach { target ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = state.storageTarget == target,
                            onClick = { viewModel.onStorageTargetChange(target) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = Amber,
                                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                        Text(
                            text = target.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.saveAndIndex(onSavedDocument) },
                    enabled = !state.isSaving,
                    colors = QuickDocsDefaults.primaryButtonColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Saving PDF & Queueing OCR...")
                    } else {
                        Text("Save & Index (${state.pages.size} page${if (state.pages.size == 1) "" else "s"})")
                    }
                }
            }
        }
    }
}

@Composable
private fun CropSliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(56.dp),
        )
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValueChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = Amber,
                activeTrackColor = Amber,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}
