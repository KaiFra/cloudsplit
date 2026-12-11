package de.flkaiser.cloudsplit.ui.join

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.link.ProjectLink
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * Full screen camera that scans QR codes until it finds a project link: the `cospend://` link of Cospend's and
 * Cloudsplit's share dialogs, or a web share link. Needs the camera permission.
 */
@Composable
fun QrScannerDialog(onScanned: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnScanned by rememberUpdatedState(onScanned)
    var done by remember { mutableStateOf(false) }
    // Set when the last code read wasn't a project link; cleared after a while.
    var wrongCode by remember { mutableStateOf<String?>(null) }
    var hasTorch by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        }
    }
    DisposableEffect(controller, lifecycleOwner) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        controller.setImageAnalysisAnalyzer(analysisExecutor, QrAnalyzer { text ->
            mainExecutor.execute {
                if (done) return@execute
                if (ProjectLink.parse(text) != null || ProjectLink.parseAccountLink(text) != null) {
                    done = true
                    currentOnScanned(text)
                } else {
                    wrongCode = text
                }
            }
        })
        controller.bindToLifecycle(lifecycleOwner)
        controller.initializationFuture.addListener(
            { hasTorch = controller.cameraInfo?.hasFlashUnit() == true },
            mainExecutor,
        )
        onDispose {
            controller.unbind()
            controller.clearImageAnalysisAnalyzer()
            analysisExecutor.shutdown()
        }
    }
    LaunchedEffect(wrongCode) {
        if (wrongCode != null) {
            delay(3.seconds)
            wrongCode = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { viewContext ->
                    PreviewView(viewContext).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        // A TextureView, so the preview stays below the overlay in the dialog window.
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        this.controller = controller
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Viewfinder: only a hint where to hold the code, the whole picture is scanned.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(260.dp)
                    .border(3.dp, Color.White, RoundedCornerShape(24.dp)),
            )
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    val buttonColors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.5f),
                        contentColor = Color.White,
                    )
                    IconButton(onClick = onDismiss, colors = buttonColors) {
                        Icon(Icons.Filled.Close, stringResource(R.string.action_close))
                    }
                    Box(Modifier.weight(1f))
                    if (hasTorch) {
                        IconButton(
                            onClick = {
                                torchOn = !torchOn
                                controller.enableTorch(torchOn)
                            },
                            colors = buttonColors,
                        ) {
                            Icon(
                                if (torchOn) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                                stringResource(if (torchOn) R.string.scan_torch_off else R.string.scan_torch_on),
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f))
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(
                        stringResource(if (wrongCode != null) R.string.scan_wrong_code else R.string.scan_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/** Reads QR codes from the brightness plane of camera frames; calls [onCode] on the analysis thread. */
private class QrAnalyzer(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
    private var buffer = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use {
            val plane = it.planes[0]
            val rowStride = plane.rowStride
            val size = rowStride * it.height
            if (buffer.size != size) buffer = ByteArray(size)
            val data = plane.buffer.apply { rewind() }
            // The last row may be shorter than the row stride; the rest of the buffer stays unused.
            data.get(buffer, 0, minOf(data.remaining(), size))
            val source = PlanarYUVLuminanceSource(buffer, rowStride, it.height, 0, 0, it.width, it.height, false)
            val text = try {
                reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
            } catch (_: ReaderException) {
                null
            } finally {
                reader.reset()
            }
            if (text != null) onCode(text)
        }
    }
}
