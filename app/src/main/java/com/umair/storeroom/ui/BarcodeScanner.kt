package com.umair.storeroom.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

/**
 * Full-screen camera view that reads barcodes until the caller closes it.
 *
 * Every barcode read is passed to [onBarcode] (null when the barcode was
 * seen but had no readable value). The caller decides whether it is a valid
 * label and shows [message] here when it is not, so the keeper can try again
 * without leaving the camera.
 */
@Composable
fun ScannerDialog(
    message: String?,
    onBarcode: (String?) -> Unit,
    onCameraFailed: () -> Unit,
    onClose: () -> Unit,
) {
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            CameraBarcodeReader(
                torchOn = torchOn,
                onBarcode = onBarcode,
                onReady = { hasTorch = it },
                onCameraFailed = onCameraFailed,
                modifier = Modifier.fillMaxSize(),
            )
            // Aiming frame: a wide box suits the 1D barcodes on shelf labels.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.8f)
                    .height(160.dp)
                    .border(3.dp, Color.White, RoundedCornerShape(12.dp)),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (message == null) MaterialTheme.colorScheme.surface
                    else MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        message ?: "Point the camera at the barcode on the shelf label.",
                        Modifier.fillMaxWidth().padding(16.dp),
                        color = if (message == null) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hasTorch) {
                        OutlinedButton(
                            onClick = { torchOn = !torchOn },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (torchOn) "Light off" else "Light on", color = Color.White) }
                    }
                    Button(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun CameraBarcodeReader(
    torchOn: Boolean,
    onBarcode: (String?) -> Unit,
    onReady: (hasTorch: Boolean) -> Unit,
    onCameraFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBarcode by rememberUpdatedState(onBarcode)
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnFailed by rememberUpdatedState(onCameraFailed)
    val controller = remember { LifecycleCameraController(context) }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        // All formats, so a wrong barcode (e.g. on a product) is read and
        // reported, instead of the camera silently ignoring it.
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build(),
        )
        controller.setImageAnalysisAnalyzer(
            mainExecutor,
            MlKitAnalyzer(listOf(scanner), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, mainExecutor) { result ->
                val barcodes = result.getValue(scanner)
                if (!barcodes.isNullOrEmpty()) currentOnBarcode(barcodes.first().rawValue)
            },
        )
        controller.initializationFuture.addListener({
            try {
                controller.initializationFuture.get()
                if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    if (controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        currentOnFailed()
                    }
                }
            } catch (e: Exception) {
                currentOnFailed()
            }
        }, mainExecutor)
        // The torch state is first published once a camera is open, which is
        // also when we can ask whether it has a light.
        val torchObserver = Observer<Int> {
            currentOnReady(controller.cameraInfo?.hasFlashUnit() == true)
        }
        controller.torchState.observe(lifecycleOwner, torchObserver)
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.torchState.removeObserver(torchObserver)
            controller.unbind()
            controller.clearImageAnalysisAnalyzer()
            scanner.close()
        }
    }

    LaunchedEffect(torchOn) { controller.enableTorch(torchOn) }

    AndroidView(
        factory = { PreviewView(it).apply { this.controller = controller } },
        modifier = modifier,
    )
}
