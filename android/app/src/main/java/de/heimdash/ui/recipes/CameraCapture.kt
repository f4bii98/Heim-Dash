package de.heimdash.ui.recipes

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import de.heimdash.R
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import de.heimdash.identity.FaceIdentity
import de.heimdash.ui.components.pressable

/**
 * Vollbild-Kamera für ein einzelnes Foto: Kochbuchseite oder das fertige Gericht. Nimmt die Rückkamera,
 * falls vorhanden. Das Foto bleibt im Speicher, bis [onPhoto] es übernimmt.
 */
@Composable
fun CameraCapture(title: String, hint: String, onPhoto: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    if (allowed) DisposableEffect(lifecycle) {
        // Die Gesichtserkennung gibt die Kamera ab, solange hier fotografiert wird.
        val faces = FaceIdentity.of(context)
        faces.holdCamera(true)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        future.addListener({
            runCatching {
                val p = future.get()
                provider = p
                val selector = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                p.unbindAll()
                p.bindToLifecycle(lifecycle, selector, preview, capture)
            }.onFailure { problem = AppText.get(R.string.rec_cam_unavailable) }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { provider?.unbind(preview, capture) }
            faces.holdCamera(false)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (allowed) AndroidView({ previewView }, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.TopCenter).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(problem ?: if (allowed) hint else stringResource(R.string.rec_cam_needed), fontSize = 17.sp, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 40.dp, start = 40.dp, end = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(stringResource(R.string.rec_cancel), color = Color.White, filled = false, onClick = onCancel)
            Box(
                Modifier.size(92.dp).clip(CircleShape).border(5.dp, Color.White, CircleShape).padding(9.dp).clip(CircleShape)
                    .background(if (busy || !allowed) Color.White.copy(alpha = 0.3f) else Color.White)
                    .pressable(pressedScale = 0.9f) {
                        if (busy || !allowed) return@pressable
                        busy = true
                        capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bitmap = runCatching { image.upright() }.getOrNull()
                                image.close()
                                busy = false
                                if (bitmap != null) onPhoto(bitmap) else problem = AppText.get(R.string.rec_photo_failed2)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                busy = false
                                problem = AppText.get(R.string.rec_photo_failed2)
                            }
                        })
                    },
            )
            Spacer(Modifier.size(120.dp, 1.dp))
        }
        if (busy) Text(
            stringResource(R.string.rec_moment), Modifier.align(Alignment.Center).clip(SquircleShape(20.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(20.dp),
            fontSize = 20.sp, color = Color.White,
        )
    }
}

private fun ImageProxy.upright(): Bitmap {
    val raw = toBitmap()
    val degrees = imageInfo.rotationDegrees
    if (degrees == 0) return raw
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
}
