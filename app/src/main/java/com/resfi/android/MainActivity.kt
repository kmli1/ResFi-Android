package com.resfi.android

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.resfi.android.camera.CameraPreview
import org.opencv.android.OpenCVLoader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Stage 0: check loading only. Image recognition is NOT implemented.
        val openCvReady = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
        setContent {
            MaterialTheme { HomeScreen(openCvReady) }
        }
    }
}

@Composable
private fun HomeScreen(openCvReady: Boolean) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPermission = it
    }
    var chosenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var galleryMessage by remember { mutableStateOf("Henüz fotoğraf seçilmedi") }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            // A small preview only. Processing large images off-main comes in K1's module.
            chosenBitmap = decodeSmallPreview(context, uri)
            galleryMessage = if (chosenBitmap != null) "Galeri görüntüsü alındı" else "Görüntü açılamadı"
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("ResFi Android", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Aşama 0 — Ortak başlangıç", style = MaterialTheme.typography.titleMedium)
        Text(if (openCvReady) "OpenCV: yüklendi" else "OpenCV: başlatılamadı")
        Spacer(Modifier.height(12.dp))
        if (hasCameraPermission) {
            Text("Canlı kamera önizlemesi (henüz analiz yok)")
            CameraPreview(Modifier.fillMaxWidth().height(260.dp))
        } else {
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                Text("Kamera izni ver")
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { galleryLauncher.launch("image/*") }) {
            Text("Galeriden fotoğraf seç")
        }
        Text(galleryMessage)
        chosenBitmap?.let {
            Spacer(Modifier.height(8.dp))
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "Seçilen örnek fotoğraf",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(210.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("Direnç değeri: henüz hesaplanmıyor", style = MaterialTheme.typography.bodyLarge)
        Text("K1: ROI • K2: bant/renk • K3: geometri/kod. Modüller henüz bağlı değil.")
    }
}

private fun decodeSmallPreview(context: android.content.Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 1200 || bounds.outHeight / sampleSize > 1200) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}.getOrNull()
