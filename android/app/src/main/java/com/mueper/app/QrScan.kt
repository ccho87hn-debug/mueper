package com.mueper.app

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/** mueper://connect?url=<인코딩된 주소>&token=<토큰>  →  (주소, 토큰). 형식이 틀리면 null. */
fun parseMueperQr(raw: String): Pair<String, String>? {
    val u = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return null
    if (u.scheme != "mueper" || u.host != "connect") return null
    val url = u.getQueryParameter("url")?.takeIf { it.isNotBlank() } ?: return null
    val token = u.getQueryParameter("token")?.takeIf { it.isNotBlank() } ?: return null
    return url to token
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun QrScanScreen(onScanned: (url: String, token: String) -> Unit, onClose: () -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    var message by remember { mutableStateOf("서버에서 만든 QR을 비춰 주세요") }
    var bad by remember { mutableStateOf(false) }

    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
        )
    }
    DisposableEffect(Unit) { onDispose { scanner.close(); executor.shutdown() } }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val view = PreviewView(ctx)
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    var done = false
                    var lastBad = 0L
                    analysis.setAnalyzer(executor) { proxy ->
                        val media = proxy.image
                        if (media == null || done) { proxy.close(); return@setAnalyzer }
                        scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                            .addOnSuccessListener { codes ->
                                val raw = codes.firstOrNull()?.rawValue ?: return@addOnSuccessListener
                                val parsed = parseMueperQr(raw)
                                if (parsed != null && !done) {
                                    done = true
                                    activity.runOnUiThread { onScanned(parsed.first, parsed.second) }
                                } else if (parsed == null && System.currentTimeMillis() - lastBad > 1500) {
                                    lastBad = System.currentTimeMillis()
                                    activity.runOnUiThread { message = "Mueper QR이 아니에요"; bad = true }
                                }
                            }
                            .addOnCompleteListener { proxy.close() }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(activity, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }, ContextCompat.getMainExecutor(ctx))
                view
            },
        )
        Column(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(message, color = if (bad) Color(0xFFFA2D48) else Color.White)
            TextButton(onClose, Modifier.heightIn(min = 48.dp)) { Text("닫기", color = Color.White) }
        }
    }
}

