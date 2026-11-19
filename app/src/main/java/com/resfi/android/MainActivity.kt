package com.resfi.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.media.ExifInterface
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.resfi.android.contracts.*
import com.resfi.android.bands.ProjectionBandAnalyzer
import com.resfi.android.colors.ColorMethod
import com.resfi.android.roi.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import java.io.File

private val Midnight = Color(0xFF091321)
private val NavySurface = Color(0xFF152338)
private val BorderColor = Color(0xFF2A4057)
private val Mint = Color(0xFF67E2CD)
private val TextMuted = Color(0xFFACBDD0)
private val Amber = Color(0xFFFFCC80)

private val ResFiScheme = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF003931),
    secondary = Color(0xFFB3A1FF),
    background = Midnight,
    surface = NavySurface,
    onSurface = Color(0xFFF2F7FC),
    onSurfaceVariant = TextMuted,
    outline = BorderColor,
    error = Color(0xFFFF878C)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val openCvReady = runCatching { OpenCVLoader.initLocal() }
            .getOrDefault(false)
        setContent {
            MaterialTheme(colorScheme = ResFiScheme) {
                ResFiHome(openCvReady)
            }
        }
    }
}

@Composable
private fun ResFiHome(openCvReady: Boolean) {
    val context = LocalContext.current
    var inputMode by remember { mutableStateOf(InputMode.CARD) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var chosenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var galleryMessage by remember { mutableStateOf("Henüz fotoğraf seçilmedi") }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }

    // Tam boyutlu fotoğrafı bir URI'ye kaydeden sistem kamera sözleşmesi.
    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { succeeded ->
        val photoUri = pendingPhotoUri
        pendingPhotoUri = null
        if (succeeded && photoUri != null) {
            chosenBitmap = decodeSmallPreview(context, photoUri)
            galleryMessage = if (chosenBitmap != null) {
                "Kamera fotoğrafı alındı. Analiz hazırlanıyor."
            } else {
                "Fotoğraf çekildi ancak görüntü açılamadı."
            }
        } else {
            galleryMessage = "Fotoğraf çekimi iptal edildi."
        }
    }

    val launchCameraCapture: () -> Unit = {
        runCatching {
            val cameraDir = File(context.cacheDir, "camera")
            check(cameraDir.exists() || cameraDir.mkdirs()) {
                "Kamera klasörü oluşturulamadı"
            }
            val photoFile = File.createTempFile("resfi_", ".jpg", cameraDir)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingPhotoUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure { error ->
            pendingPhotoUri = null
            galleryMessage = "Kamera açılamadı: ${error.message ?: "Bilinmeyen hata"}"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            launchCameraCapture()
        } else {
            galleryMessage = "Kamera izni verilmedi. Galeriyi kullanabilirsin."
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            chosenBitmap = decodeSmallPreview(context, uri)
            galleryMessage = if (chosenBitmap != null) {
                "Fotoğraf yüklendi. Analiz hazırlanıyor."
            } else {
                "Fotoğraf açılamadı. Başka bir dosya seçin."
            }
        }
    }

    var isProcessing by remember { mutableStateOf(false) }
    var roiPreview by remember { mutableStateOf<Bitmap?>(null) }
    var roiBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var alignedPreview by remember { mutableStateOf<Bitmap?>(null) }
    var roiMessage by remember { mutableStateOf("Henüz analiz yapılmadı") }
    var alignmentMessage by remember { mutableStateOf("Henüz hizalama yapılmadı") }
    var qualityMessage by remember { mutableStateOf("Henüz kalite ölçülmedi") }
    var qualityMetrics by remember { mutableStateOf<QualityMetrics?>(null) }
    var qualityReasons by remember {
        mutableStateOf<Set<RejectReason>>(emptySet())
    }

    // K1 hizalamasından gelen ROI, K2'nin BandAnalyzer sözleşmesine aktarılır.
    var alignedRoi by remember { mutableStateOf<NormalizedRoi?>(null) }
    var colorMethod by remember { mutableStateOf(ColorMethod.HSV_RULE_BASED) }
    var bandObservations by remember { mutableStateOf<List<BandObservation>>(emptyList()) }
    var bandPreview by remember { mutableStateOf<Bitmap?>(null) }
    var bandMessage by remember { mutableStateOf("Hizalanmış ROI bekleniyor.") }
    var isBandProcessing by remember { mutableStateOf(false) }
    var bandAnalysisFailed by remember { mutableStateOf(false) }

    // Tek işlem akışı: ROI -> ROI kalite ölçümü -> hizalama.
    // Görüntü değişince önceki sonuçlar temizlenir.
    LaunchedEffect(chosenBitmap, inputMode, openCvReady) {
        roiPreview = null
        roiBitmap = null
        alignedPreview = null
        alignedRoi = null
        roiMessage = "Henüz analiz yapılmadı"
        alignmentMessage = "Henüz hizalama yapılmadı"
        qualityMessage = "Henüz kalite ölçülmedi"
        qualityMetrics = null
        qualityReasons = emptySet()
        isProcessing = false

        val source = chosenBitmap ?: return@LaunchedEffect
        if (!openCvReady) {
            roiMessage = "OpenCV başlatılamadı"
            qualityMessage = "OpenCV gerekli"
            alignmentMessage = "OpenCV gerekli"
            return@LaunchedEffect
        }

        val mode = inputMode
        isProcessing = true
        try {
            val outcome = withContext(Dispatchers.Default) {
                val frame = FrameInput(
                    bitmap = source,
                    frameId = 0L,
                    timestampMs = SystemClock.elapsedRealtime(),
                    mode = mode
                )
                when (mode) {
                    InputMode.CARD -> CardRoiExtractor().extract(frame)
                    InputMode.RESISTOR -> ResistorRoiExtractor().extract(frame)
                }
            }

            val roi = when (outcome) {
                is RoiOutcome.Found -> outcome.roi
                is RoiOutcome.Rejected -> {
                    roiMessage = "Nesne bulunamadı: ${outcome.reason.name}"
                    qualityMessage = "ROI bulunamadı; kalite ölçülmedi."
                    alignmentMessage = "ROI bulunamadı; hizalama yapılmadı."
                    return@LaunchedEffect
                }
            }

            roiBitmap = roi.bitmap
            roiPreview = withContext(Dispatchers.Default) {
                drawRoiOverlay(source, roi.sourceBounds)
            }
            val objectName = if (mode == InputMode.CARD) "Kart" else "Direnç gövdesi"
            roiMessage = "$objectName tespit edildi.  " +
                    "X=${roi.sourceBounds.left}, Y=${roi.sourceBounds.top}, " +
                    "ROI=${roi.bitmap.width} x ${roi.bitmap.height} px"

            // Kaliteyi tüm karede değil ROI üzerinde ölç.
            try {
                val (metrics, reasons) = withContext(Dispatchers.Default) {

                    val m = when (mode) {

                        InputMode.CARD -> {
                            QualityChecker().measure(roi.bitmap)
                        }

                        InputMode.RESISTOR -> {
                            ResistorQualityChecker().measure(roi.bitmap)
                        }
                    }
                    m to QualityRules().evaluate(m)
                }
                qualityMetrics = metrics
                qualityReasons = reasons
                qualityMessage = if (reasons.isEmpty()) {
                    "Geçici kurallara göre uygun"
                } else {
                    "Kalite uyarısı: ${reasons.joinToString { it.name }}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                qualityMessage = "Kalite ölçümü hatası: ${e.message ?: "Bilinmeyen hata"}"
            }

            // Gerçek dirençte ResistorRoiExtractor zaten hizalanmış
            // NormalizedRoi döndürür. İkinci kez döndürmüyoruz.
            try {
                val aligned: Pair<Bitmap, Double>? = withContext(Dispatchers.Default) {
                    when (mode) {
                        InputMode.CARD -> CardPerspectiveNormalizer()
                            .normalize(source)?.let { it.bitmap to it.angleDegrees }
                        InputMode.RESISTOR -> roi.bitmap to roi.rotationDegrees.toDouble()
                    }
                }
                if (aligned == null) {
                    alignmentMessage = "Hizalama yapılamadı: uygun eksen bulunamadı."
                } else {
                    alignedPreview = aligned.first
                    alignmentMessage = "Açı: %.2f°  ·  Boyut: %d x %d px".format(
                        aligned.second, aligned.first.width, aligned.first.height
                    )
                    // Gerçek dirençte ROI zaten yatay: ikinci kez döndürme yapma.
                    // Kartta K1'in perspektif düzeltmesinden gelen görüntüyü kullan.
                    alignedRoi = if (mode == InputMode.RESISTOR) {
                        roi
                    } else {
                        roi.copy(
                            bitmap = aligned.first,
                            rotationDegrees = aligned.second.toFloat()
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                alignmentMessage = "Hizalama hatası: ${e.message ?: "Bilinmeyen hata"}"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            roiMessage = "ROI işlem hatası: ${e.message ?: "Bilinmeyen hata"}"
        } finally {
            isProcessing = false
        }
    }

    // K2'yi yalnızca hizalanmış ROI mevcut olduğunda çalıştır.
    // Renk yöntemi değişince K1 ROI tespiti tekrarlanmaz; yalnızca K2 analiz edilir.
    LaunchedEffect(alignedRoi, colorMethod, openCvReady) {
        bandObservations = emptyList()
        bandPreview = null
        bandMessage = "Hizalanmış ROI bekleniyor."
        bandAnalysisFailed = false
        isBandProcessing = false

        val input = alignedRoi ?: return@LaunchedEffect
        if (!openCvReady) {
            bandMessage = "OpenCV başlatılamadı; bant analizi yapılamıyor."
            return@LaunchedEffect
        }

        isBandProcessing = true
        try {
            val (bands, preview) = withContext(Dispatchers.Default) {
                val candidates = ProjectionBandAnalyzer(colorMethod = colorMethod)
                    .analyze(input)
                val overlay = if (candidates.isEmpty()) null
                else drawBandOverlay(input.bitmap, candidates)
                candidates to overlay
            }
            bandObservations = bands
            bandPreview = preview
            bandMessage = when {
                bands.isEmpty() -> "Bant adayı bulunamadı. Işık, odak ve ROI'yi kontrol edin."
                bands.size == 4 -> "4 bant adayı bulundu. K3 doğrulaması henüz uygulanmadı."
                else -> "${bands.size} bant adayı bulundu. Dört bantlı kod henüz doğrulanmadı."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            bandAnalysisFailed = true
            bandMessage = "K2 bant analizi hatası: ${e.message ?: "Bilinmeyen hata"}"
        } finally {
            isBandProcessing = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0C1D2F), Midnight, Color(0xFF0C1522))
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                color = Mint,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    "RF",
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                    color = Color(0xFF003931),
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "ResFi Android",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text("Görüntü İşleme · K1 + K2", color = TextMuted)
            }
            StatusPill(
                if (openCvReady) "OpenCV aktif" else "OpenCV hata",
                if (openCvReady) Mint else MaterialTheme.colorScheme.error
            )
        }

        Text(
            "Kamera / ROI / hizalama / renk bant analizi",
            color = TextMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        StepCard(
            title = "Analiz ayarları",
            subtitle = "Nesne türünü seç ve fotoğrafı yükle",
            statusText = "GİRİŞ",
            statusColor = MaterialTheme.colorScheme.secondary
        ) {
            Text("Nesne türü", color = TextMuted, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = inputMode == InputMode.CARD,
                    onClick = { inputMode = InputMode.CARD },
                    label = { Text("Kart") }
                )
                FilterChip(
                    selected = inputMode == InputMode.RESISTOR,
                    onClick = { inputMode = InputMode.RESISTOR },
                    label = { Text("Gerçek direnç") }
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { galleryLauncher.launch("image/*") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Galeriden fotoğraf seç")
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (hasCameraPermission) {
                        launchCameraCapture()
                    } else {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Kamerayla fotoğraf çek")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Kamera ayrı bir çekim ekranında açılır. " +
                        "Fotoğrafı onaylayınca otomatik olarak analiz edilir.",
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Text(galleryMessage, color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }

        if (chosenBitmap == null) {
            StepCard(
                title = "Analize hazır",
                subtitle = "Fotoğraf seçtiğinde sonuçlar burada görünecek",
                statusText = "BEKLİYOR",
                statusColor = TextMuted
            ) {
                Text(
                    "K1-01 Kalite → K1-02 Tespit → K1-03 ROI → " +
                            "K1-07 Hizalama → K2 Bant ve renk analizi",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            StepCard(
                title = "Orijinal görüntü",
                subtitle = if (inputMode == InputMode.CARD) "Kart modu" else "Gerçek direnç modu",
                statusText = "YÜKLENDİ",
                statusColor = Mint
            ) {
                PreviewImage(chosenBitmap!!)
            }

            if (isProcessing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("Görüntü işleniyor...", color = TextMuted)
            }

            // Ekrandaki ilk analiz kartı K1-01; arka planda
            // ROI önce bulunur, kalite ROI üzerinde ölçülür.
            StepCard(
                title = "K1-01 · Görüntü kalitesi",
                subtitle = "Tespit edilen ROI üzerinde ölçüm",
                statusText = when {
                    qualityMetrics == null -> "BEKLİYOR"
                    qualityReasons.isEmpty() -> "UYGUN*"
                    else -> "UYARI"
                },
                statusColor = when {
                    qualityMetrics == null -> TextMuted
                    qualityReasons.isEmpty() -> Mint
                    else -> Amber
                }
            ) {
                Text(qualityMessage, color = if (qualityReasons.isEmpty()) TextMuted else Amber)
                qualityMetrics?.let { m ->
                    Spacer(Modifier.height(10.dp))
                    MetricRow("Keskinlik", "%.2f".format(m.blurVariance))
                    MetricRow("Koyu piksel", "%.2f%%".format(m.darkFraction * 100))
                    MetricRow("Çok parlak piksel", "%.2f%%".format(m.glareFraction * 100))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "* Kalite eşikleri deneysel; sonuç bir doğruluk garantisi değildir.",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            StepCard(
                title = "K1-02 · Nesne tespiti",
                subtitle = "Kart veya direnç gövdesinin sınırları",
                statusText = if (roiPreview != null) "BULUNDU" else "BEKLİYOR",
                statusColor = if (roiPreview != null) Mint else TextMuted
            ) {
                Text(roiMessage, color = TextMuted)
                roiPreview?.let {
                    Spacer(Modifier.height(10.dp))
                    PreviewImage(it)
                }
            }

            StepCard(
                title = "K1-03 · Kırpılmış ROI",
                subtitle = "Arka planın büyük bölümü çıkarılmış görüntü",
                statusText = if (roiBitmap != null) "HAZIR" else "BEKLİYOR",
                statusColor = if (roiBitmap != null) Mint else TextMuted
            ) {
                roiBitmap?.let {
                    PreviewImage(it)
                    Spacer(Modifier.height(8.dp))
                    Text("${it.width} × ${it.height} px", color = TextMuted)
                    if (inputMode == InputMode.RESISTOR) {
                        Text(
                            "Gerçek direnç ROI'si çıkarıcıda hizalanmış olabilir.",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } ?: Text("ROI çıktısı bekleniyor", color = TextMuted)
            }

            StepCard(
                title = "K1-07 · Yatay hizalama",
                subtitle = "Bant analizi için yönü düzenlenen görüntü",
                statusText = if (alignedPreview != null) "HAZIR" else "BEKLİYOR",
                statusColor = if (alignedPreview != null) Mint else TextMuted
            ) {
                Text(alignmentMessage, color = TextMuted)
                alignedPreview?.let {
                    Spacer(Modifier.height(10.dp))
                    PreviewImage(it)
                }
            }

            StepCard(
                title = "K2 · Bant ve renk analizi",
                subtitle = "Hizalanmış ROI üzerinde 1D izdüşüm ve kural tabanlı renk sınıflandırma",
                statusText = when {
                    isBandProcessing -> "İŞLENİYOR"
                    bandAnalysisFailed -> "HATA"
                    bandObservations.isNotEmpty() -> "ADAYLAR"
                    alignedRoi == null -> "BEKLİYOR"
                    else -> "SONUÇ YOK"
                },
                statusColor = when {
                    bandAnalysisFailed -> MaterialTheme.colorScheme.error
                    bandObservations.isNotEmpty() -> Mint
                    else -> TextMuted
                }
            ) {
                Text("Renk sınıflandırma yöntemi", color = TextMuted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = colorMethod == ColorMethod.HSV_RULE_BASED,
                        onClick = { colorMethod = ColorMethod.HSV_RULE_BASED },
                        label = { Text("HSV") }
                    )
                    FilterChip(
                        selected = colorMethod == ColorMethod.LAB_DISTANCE_BASED,
                        onClick = { colorMethod = ColorMethod.LAB_DISTANCE_BASED },
                        label = { Text("CIE Lab") }
                    )
                }
                if (isBandProcessing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    bandMessage,
                    color = if (bandAnalysisFailed) MaterialTheme.colorScheme.error else TextMuted
                )
                bandPreview?.let { preview ->
                    Spacer(Modifier.height(10.dp))
                    PreviewImage(preview)
                }
                bandObservations.forEachIndexed { index, band ->
                    Spacer(Modifier.height(8.dp))
                    val colorNames = if (band.colorCandidates.isEmpty()) {
                        "Belirsiz"
                    } else {
                        band.colorCandidates.sortedBy { it.ordinal }.joinToString(" / ") { it.turkishName() }
                    }
                    Text("Bant ${index + 1} · $colorNames", fontWeight = FontWeight.SemiBold)
                    Text(
                        "x=[${band.xStart}, ${band.xEndExclusive}) px  ·  " +
                                "Kural skoru: %.2f".format(band.ruleScore),
                        color = TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (bandObservations.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Aday renkler kesin sınıflandırma değildir; kural skoru " +
                                "olasılık belirtmez. Yön / dört bant doğrulaması ve " +
                                "ohm hesabı K3 ile eklenecek.",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Text(
            "K1 → K2 bağlı   •   K3 yön / kod doğrulama ve direnç hesabı bekleniyor",
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepCard(
    title: String,
    subtitle: String,
    statusText: String,
    statusColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(subtitle, color = TextMuted, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(statusText, statusColor)
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun StatusPill(text: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.13f),
        shape = RoundedCornerShape(30.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PreviewImage(bitmap: Bitmap) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(205.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A1524)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Analiz görüntüsü",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(8.dp)
        )
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextMuted)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

private fun decodeSmallPreview(context: Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 1200 ||
        bounds.outHeight / sampleSize > 1200) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return@runCatching null

    // Kamera uygulamalarının EXIF yön bilgisini uygula.
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val angle = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }

    if (angle == 0f) decoded else {
        val matrix = Matrix().apply { postRotate(angle) }
        val rotated = Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height, matrix, true
        )
        if (rotated !== decoded) decoded.recycle()
        rotated
    }
}.getOrNull()

private fun drawRoiOverlay(bitmap: Bitmap, bounds: Rect): Bitmap {
    val output = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        ?: error("Bitmap kopyalanamadı")
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = (minOf(bitmap.width, bitmap.height) * 0.008f)
            .coerceAtLeast(3f)
    }
    Canvas(output).drawRect(bounds, paint)
    return output
}

/** K2 görüntüsünde bant aralıklarını işaretler; orijinal ROI bitmap'ini değiştirmez. */
private fun drawBandOverlay(bitmap: Bitmap, bands: List<BandObservation>): Bitmap {
    val output = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        ?: error("Bant önizlemesi kopyalanamadı")
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(103, 226, 205)
        style = Paint.Style.STROKE
        strokeWidth = (bitmap.width * 0.006f).coerceAtLeast(2f)
    }
    bands.forEach { band ->
        val left = band.xStart.coerceIn(0, output.width).toFloat()
        val right = band.xEndExclusive.coerceIn(0, output.width).toFloat()
        if (right > left) {
            canvas.drawRect(left, 0f, right, output.height.toFloat() - 1f, paint)
        }
    }
    return output
}

/** K2 sınıflandırıcı sözleşmesindeki enum etiketleri yalnızca kullanıcı arayüzünde çevrilir. */
private fun ResistorColor.turkishName(): String = when (this) {
    ResistorColor.BLACK -> "Siyah"
    ResistorColor.BROWN -> "Kahverengi"
    ResistorColor.RED -> "Kırmızı"
    ResistorColor.ORANGE -> "Turuncu"
    ResistorColor.YELLOW -> "Sarı"
    ResistorColor.GREEN -> "Yeşil"
    ResistorColor.BLUE -> "Mavi"
    ResistorColor.VIOLET -> "Mor"
    ResistorColor.GRAY -> "Gri"
    ResistorColor.WHITE -> "Beyaz"
    ResistorColor.GOLD -> "Altın"
    ResistorColor.SILVER -> "Gümüş"
}
