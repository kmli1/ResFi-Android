package com.resfi.android.camera

import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

/** K1-owned camera preview; camera frames are not yet analyzed. */
@Composable
fun CameraPreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val previewView = remember { PreviewView(context) }

    DisposableEffect(activity, previewView) {
        val future = ProcessCameraProvider.getInstance(context)
        var active = true
        future.addListener({
            if (active) {
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(previewView.surfaceProvider)
                    provider.unbindAll()
                    provider.bindToLifecycle(activity, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                }.onFailure { it.printStackTrace() }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            active = false
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }
    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.matchParentSize())
    }
}
