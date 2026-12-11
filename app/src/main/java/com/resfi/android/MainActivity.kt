package com.resfi.android

import com.resfi.android.bands.ResistorBandAnalyzerV4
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
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.resfi.android.contracts.*
import com.resfi.android.bands.ProjectionBandAnalyzer
import com.resfi.android.colors.ColorMethod
import com.resfi.android.decoder.ResFiGeometryDecoder
import com.resfi.android.geometry.BandGeometryValidator
import com.resfi.android.geometry.GeometryConfig
import com.resfi.android.roi.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import java.io.File
import java.text.NumberFormat
import java.util.Locale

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
    var reportSourceUri by remember { mutableStateOf<Uri?>(null) }
    var reportWidth by remember { mutableIntStateOf(0) }

    // Tam boyutlu fotoğrafı bir URI'ye kaydeden sistem kamera sözleşmesi.
    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { succeeded ->
        val photoUri = pendingPhotoUri
        pendingPhotoUri = null
        if (succeeded && photoUri != null) {
            chosenBitmap = decodeSmallPreview(context, photoUri)
            reportSourceUri = photoUri.takeIf { chosenBitmap != null }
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
            reportSourceUri = uri.takeIf { chosenBitmap != null }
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
    val analyzedAt = remember(chosenBitmap, inputMode, colorMethod) { System.currentTimeMillis() }

    // K3 sonuclari: K2'nin urettiği BandObservation listesi ile hesaplanir.
    var readResult by remember { mutableStateOf<ReadResult?>(null) }
    var decoderError by remember { mutableStateOf<String?>(null) }
    // Manuel secimler otomatik renk adaylarini degistirmez; sadece K3 girisini etkiler.
    var manualColorOverrides by remember {
        mutableStateOf<Map<String, ResistorColor>>(emptyMap())
    }
    // Sunum aciklamalari yalnizca UI'dir; goruntu isleme veya K3 kararini degistirmez.
    var showAlgorithmDetails by remember { mutableStateOf(true) }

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
                    InputMode.CARD -> CardFullFrameRoiExtractor().extract(frame)
                    InputMode.RESISTOR -> {
                        // Mevcut K1 tespiti korunur; refiner yalnizca emin oldugunda ROI'yi iyilestirir.
                        val base = ResistorSmallObjectRetry().extract(frame)
                        when (base) {
                            is RoiOutcome.Found -> RoiOutcome.Found(
                                ResistorSmartRoiRefiner().refine(base.roi)
                            )
                            is RoiOutcome.Rejected -> base
                        }
                    }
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
                        InputMode.CARD -> roi.bitmap to roi.rotationDegrees.toDouble()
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
    LaunchedEffect(alignedRoi, inputMode, colorMethod, openCvReady) {
        bandObservations = emptyList()
        bandPreview = null
        bandMessage = "Hizalanmış ROI bekleniyor."
        bandAnalysisFailed = false
        isBandProcessing = false
        manualColorOverrides = emptyMap()
        readResult = null
        decoderError = null

        val input = alignedRoi ?: return@LaunchedEffect
        if (!openCvReady) {
            bandMessage = "OpenCV başlatılamadı; bant analizi yapılamıyor."
            return@LaunchedEffect
        }

        isBandProcessing = true
        try {
            val (bands, preview) = withContext(Dispatchers.Default) {
                // Kart modu: Mevcut K2 algoritmasini aynen kullan.
                // Gercek direnc modu: Govde siniri ve zayif bant kontrollerini uygula.
                val candidates = when (inputMode) {
                    InputMode.CARD -> ProjectionBandAnalyzer(colorMethod = colorMethod)
                        .analyze(input)
                    InputMode.RESISTOR -> ResistorBandAnalyzerV4(colorMethod = colorMethod)
                        .analyze(input)
                }
                val overlay = if (candidates.isEmpty()) null
                else drawBandOverlay(input.bitmap, candidates)
                candidates to overlay
            }
            bandObservations = bands
            bandPreview = preview
            bandMessage = when {
                bands.isEmpty() -> "Bant adayı bulunamadı. Işık, odak ve ROI'yi kontrol edin."
                bands.size == 4 -> "4 bant adayı bulundu. K3 doğrulamasına iletildi."
                else -> "${bands.size} bant adayı bulundu. K3 yalnızca 4 bantlı kodları kabul eder."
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

    // Otomatik K2 sonucunu veya kullanicinin sectigi belirsiz renkleri
    // K3'e aktar. K2 bandinin sinirlari ve kural skoru degistirilmez.
    LaunchedEffect(alignedRoi, inputMode, bandObservations, manualColorOverrides, openCvReady) {
        readResult = null
        decoderError = null
        val input = alignedRoi ?: return@LaunchedEffect
        if (!openCvReady || bandObservations.isEmpty()) return@LaunchedEffect

        val resolvedBands = bandObservations.map { band ->
            val manual = manualColorOverrides[band.candidateId]
            if (manual != null && manual in band.colorCandidates) {
                band.copy(colorCandidates = setOf(manual))
            } else {
                band
            }
        }
        try {
            readResult = withContext(Dispatchers.Default) {
                when (inputMode) {
                    // Kart modu icin mevcut K3 kurallari aynen korunur.
                    InputMode.CARD ->
                        ResFiGeometryDecoder().decode(input, resolvedBands)

                    // Direncin ucunda kalan ince gercek bantlari, kartlara
                    // uygulanan kenar payi nedeniyle otomatik silmeyelim.
                    // Bant sayisi 4'e zorlanmaz, renk belirsizligi korunur.
                    InputMode.RESISTOR ->
                        ResFiGeometryDecoder(
                            validator = BandGeometryValidator(
                                GeometryConfig(
                                    minWidthRatio = 0.009,
                                    maxWidthRatio = 0.25,
                                    maxOverlapRatio = 0.20,
                                    minGapRatio = 0.005,
                                    edgeMarginRatio = 0.0
                                )
                            )
                        ).decode(input, resolvedBands).also { result ->
                            android.util.Log.d(
                                "ResFiResistorK3",
                                "ROIWidth=${input.bitmap.width} " +
                                        "bands=${resolvedBands.map { it.xStart to it.xEndExclusive }} " +
                                        "result=$result"
                            )
                        }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            decoderError = "K3 doğrulama hatası: ${e.message ?: "Bilinmeyen hata"}"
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
            .onSizeChanged { reportWidth = it.width }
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
                Text("Görüntü İşleme · K1 + K2 + K3", color = TextMuted)
            }
            StatusPill(
                if (openCvReady) "OpenCV aktif" else "OpenCV hata",
                if (openCvReady) Mint else MaterialTheme.colorScheme.error
            )
        }

        Text(
            "Kamera / ROI / hizalama / renk bant analizi / direnç hesabı",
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
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Algoritma adımlarını göster",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = showAlgorithmDetails,
                    onCheckedChange = { showAlgorithmDetails = it }
                )
            }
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
                            "K1-07 Hizalama → K2 Bant analizi → K3 Direnç hesabı",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            // Rapor oluşturulurken aynı analiz sonucunun kartları kullanılır.
            val selectColorMethod: (ColorMethod) -> Unit = { colorMethod = it }
            val selectBandColor: (String, ResistorColor) -> Unit = { id, color ->
                manualColorOverrides = manualColorOverrides + (id to color)
            }
            val resetBandColor: (String) -> Unit = { id ->
                manualColorOverrides = manualColorOverrides - id
            }
            val chosenBitmap = checkNotNull(chosenBitmap)
            val inputMode = inputMode
            val qualityMetrics = qualityMetrics
            val qualityReasons = qualityReasons
            val qualityMessage = qualityMessage
            val roiPreview = roiPreview
            val roiMessage = roiMessage
            val roiBitmap = roiBitmap
            val alignedPreview = alignedPreview
            val alignmentMessage = alignmentMessage
            val alignedRoi = alignedRoi
            val showAlgorithmDetails = showAlgorithmDetails
            val isBandProcessing = isBandProcessing
            val bandAnalysisFailed = bandAnalysisFailed
            val bandObservations = bandObservations
            val colorMethod = colorMethod
            val bandMessage = bandMessage
            val bandPreview = bandPreview
            val manualColorOverrides = manualColorOverrides
            val readResult = readResult
            val decoderError = decoderError
            val sections = listOf(
                reportSection(
                    id = "orijinal",
                    title = "Orijinal görüntü",
                    subtitle = if (inputMode == InputMode.CARD) "Kart modu" else "Gerçek direnç modu",
                    statusText = "YÜKLENDİ",
                    statusColor = Mint
                ) {
                    PreviewImage(chosenBitmap)
                },

                // Ekrandaki ilk analiz kartı K1-01; arka planda
                // ROI önce bulunur, kalite ROI üzerinde ölçülür.
                reportSection(
                    id = "goruntu-kalitesi",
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
                },

                reportSection(
                    id = "nesne-tespiti",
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
                },

                reportSection(
                    id = "roi",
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
                },

                reportSection(
                    id = "hizalama",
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
                    if (showAlgorithmDetails) {
                        Spacer(Modifier.height(12.dp))
                        Text("K1 · Görüntüden ROI'ye", fontWeight = FontWeight.SemiBold)
                        AlgorithmStep("1", "Fotoğraf", "Orijinal görüntü: ${chosenBitmap.width} x ${chosenBitmap.height} px")
                        AlgorithmStep(
                            "2", "Nesne sınırları",
                            if (roiBitmap != null)
                                "Nesne seçildi. Kaynak sınır: ${alignedRoi?.sourceBounds ?: "hizalama bekleniyor"}"
                            else "Geçerli kart/direnç ROI'si bulunamadı; renk okumaya geçilmez."
                        )
                        AlgorithmStep(
                            "3", "Kalite kontrolü",
                            if (qualityMetrics != null)
                                "Keskinlik, koyu ve aşırı parlak pikseller ölçüldü. Sonuç: $qualityMessage"
                            else "ROI bulunana kadar ölçüm yapılmaz."
                        )
                        AlgorithmStep(
                            "4", "Kırpma / hizalama",
                            if (alignedPreview != null)
                                "$alignmentMessage. Hizalanmış ROI K2'ye aktarıldı."
                            else "Hizalanmış ROI henüz hazır değil."
                        )
                        Text(
                            if (inputMode == InputMode.CARD)
                                "Kart modunda krem/beyaz yüzey için kural tabanlı kontur ve geometri adayları değerlendirilir; seçilen dörtgen perspektif olarak düzeltilir."
                            else "Gerçek direnç modunda gövde tespit edilip ROI kırpılır ve ekseni hizalanır.",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },

                reportSection(
                    id = "bant-ve-renk",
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
                            onClick = { selectColorMethod(ColorMethod.HSV_RULE_BASED) },
                            label = { Text("HSV") }
                        )
                        FilterChip(
                            selected = colorMethod == ColorMethod.LAB_DISTANCE_BASED,
                            onClick = { selectColorMethod(ColorMethod.LAB_DISTANCE_BASED) },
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
                    if (showAlgorithmDetails) {
                        Spacer(Modifier.height(12.dp))
                        Text("K2 · Bandın rengine nasıl karar verilir?", fontWeight = FontWeight.SemiBold)
                        AlgorithmStep("1", "Yatay ROI", "K1'in hizaladığı görüntü kullanılır.")
                        AlgorithmStep("2", "Bant konumu", "1D renk izdüşümü ile x başlangıç/bitiş aralıkları çıkarılır.")
                        AlgorithmStep("3", "Renk adayı", "Seçilen HSV veya CIE Lab kuralları ve bant-zemin farkı değerlendirilir.")
                        AlgorithmStep("4", "Belirsizlik", "Birden fazla aday varsa renk zorla seçilmez; seçim kullanıcıya bırakılır.")
                        if (readResult !is ReadResult.Accepted) {
                            Text(
                                "Aşağıdaki bant görevleri soldan sağa okuma varsayımıdır. Kesin yönü K3 belirler.",
                                color = Amber,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    // Bantlari sadece gosterimde konuma gore sirala; K2'nin hesaplama cikisina dokunma.
                    bandObservations.sortedBy { it.xStart }.forEachIndexed { index, band ->
                        Spacer(Modifier.height(8.dp))
                        val colorNames = if (band.colorCandidates.isEmpty()) {
                            "Belirsiz"
                        } else {
                            band.colorCandidates.sortedBy { it.ordinal }.joinToString(" / ") { it.turkishName() }
                        }
                        val manualChoice = manualColorOverrides[band.candidateId]
                        val titleColor = manualChoice?.turkishName() ?: colorNames
                        Text(
                            "Bant ${index + 1} · $titleColor" +
                                    if (manualChoice != null) " (kullanıcı seçimi)" else "",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "x=[${band.xStart}, ${band.xEndExclusive}) px  ·  " +
                                    "Kural skoru: %.2f".format(band.ruleScore),
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (showAlgorithmDetails) {
                            val shownColor = manualChoice ?: band.colorCandidates.singleOrNull()
                            val confirmed = readResult as? ReadResult.Accepted
                            val roleIndex = when {
                                bandObservations.size != 4 -> -1
                                confirmed?.direction == ReadDirection.RIGHT_TO_LEFT -> 3 - index
                                else -> index
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BandColorCircle(shownColor)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${bandRoleName(roleIndex)}: ${bandColorRoleDetail(shownColor, roleIndex)}",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        when {
                                            shownColor == null -> "Renk adayı belirsiz: hesaplamadan önce seçim/doğrulama gerekir."
                                            manualChoice != null -> "Renk kullanıcı tarafından seçildi."
                                            else -> "Renk K2 tarafından otomatik seçildi."
                                        },
                                        color = if (manualChoice != null) Amber else TextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        if (band.colorCandidates.size > 1) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Belirsiz renk: lütfen bant rengini seçin.",
                                color = Amber,
                                style = MaterialTheme.typography.bodySmall
                            )
                            BandChoices {
                                band.colorCandidates.sortedBy { it.ordinal }.forEach { color ->
                                    FilterChip(
                                        selected = manualChoice == color,
                                        onClick = { selectBandColor(band.candidateId, color) },
                                        label = { Text(color.turkishName()) }
                                    )
                                }
                                if (manualChoice != null) {
                                    TextButton(
                                        onClick = { resetBandColor(band.candidateId) }
                                    ) { Text("Otomatik") }
                                }
                            }
                        }
                    }
                    if (bandObservations.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Aday renkler kesin sınıflandırma değildir; kural skoru " +
                                    "olasılık belirtmez. K3 sonucu için aşağıdaki doğrulama " +
                                    "ve direnç hesabı bölümüne bakın.",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },

                reportSection(
                    id = "direnc-sonucu",
                    title = "K3 · Geometrik doğrulama ve direnç hesabı",
                    subtitle = "Dört bant, okuma yönü, Ohm değeri ve tolerans",
                    statusText = when {
                        isBandProcessing -> "İŞLENİYOR"
                        decoderError != null -> "HATA"
                        readResult is ReadResult.Accepted && manualColorOverrides.isNotEmpty() ->
                            "KULLANICI SEÇİMİ"
                        readResult is ReadResult.Accepted -> "ONAYLANDI"
                        readResult is ReadResult.Rejected -> "RED"
                        else -> "BEKLİYOR"
                    },
                    statusColor = when {
                        decoderError != null || readResult is ReadResult.Rejected ->
                            MaterialTheme.colorScheme.error
                        readResult is ReadResult.Accepted -> Mint
                        else -> TextMuted
                    }
                ) {
                    when {
                        decoderError != null -> {
                            Text(
                                text = decoderError.orEmpty(),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        readResult is ReadResult.Accepted -> {
                            val result = readResult
                            if (manualColorOverrides.isNotEmpty()) {
                                Text(
                                    "Sonuç, kullanıcının seçtiği renklerle hesaplandı; otomatik doğruluk değildir.",
                                    color = Amber,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Text(
                                text = "Direnç: ${result.resistanceOhm} Ω",
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("Tolerans: ±%${result.tolerancePercent}")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Okuma yönü: " + when (result.direction) {
                                    ReadDirection.LEFT_TO_RIGHT -> "Soldan sağa"
                                    ReadDirection.RIGHT_TO_LEFT -> "Sağdan sola"
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Doğrulanan bantlar: " +
                                        result.orderedColors.joinToString(" – ") { it.turkishName() }
                            )
                            if (showAlgorithmDetails) {
                                Spacer(Modifier.height(14.dp))
                                ResistorCalculationExplanation(result)
                            }
                        }
                        readResult is ReadResult.Rejected -> {
                            val result = readResult
                            Text(
                                text = "Okuma reddedildi: ${result.reason.name}",
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "K2 bant adaylarını ve ROI görüntüsünü kontrol edin.",
                                color = TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (showAlgorithmDetails) {
                                Spacer(Modifier.height(10.dp))
                                Text("K3 karar gerekçesi", fontWeight = FontWeight.SemiBold)
                                Text(
                                    rejectReasonExplanation(result.reason),
                                    color = TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "Doğrulanmamış renklerden ohm değeri üretmiyoruz.",
                                    color = Amber,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        else -> Text(
                            "K2 bant analizi bekleniyor.",
                            color = TextMuted
                        )
                    }
                }
            )
            AnalysisReportButton(
                sections = sections,
                originalUri = reportSourceUri,
                images = listOfNotNull(
                    "analiz-girdisi" to chosenBitmap,
                    roiPreview?.let { "nesne-tespiti" to it },
                    roiBitmap?.let { "roi" to it },
                    alignedPreview?.let { "hizalama" to it },
                    bandPreview?.let { "bant-isaretleri" to it }
                ),
                analyzedAt = analyzedAt,
                screenWidthPx = reportWidth,
                enabled = !isProcessing && !isBandProcessing &&
                    (bandObservations.isEmpty() || readResult != null || decoderError != null)
            )
            sections.forEachIndexed { index, section ->
                key(section.id) { section.content() }
                if (index == 0 && isProcessing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("Görüntü işleniyor...", color = TextMuted)
                }
            }
        }

        Text(
            "K1 → K2 → K3 bağlı · Dört bantlı direnç değerlendirmesi",
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))
    }
}

private fun reportSection(
    id: String,
    title: String,
    subtitle: String,
    statusText: String,
    statusColor: Color,
    content: @Composable ColumnScope.() -> Unit
): AnalysisReportSection = AnalysisReportSection(id, title) {
    StepCard(title, subtitle, statusText, statusColor, content)
}

@Composable
private fun BandChoices(content: @Composable () -> Unit) {
    if (LocalReportCapture.current) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) { content() }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) { content() }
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


/**
 * K1-K2-K3 hesap akisini gorunur kilan sadece sunum fonksiyonlari.
 * Gercek siniflandiriciyi, band konumlarini veya decoder sonucunu degistirmez.
 */
@Composable
private fun AlgorithmStep(number: String, title: String, detail: String) {
    Spacer(Modifier.height(7.dp))
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            color = Color(0xFF0A1524),
            shape = CircleShape,
            border = BorderStroke(1.dp, BorderColor)
        ) {
            Text(
                number,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                color = Mint,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
            Text(detail, color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Siyah dis daire icinde bant rengini gosterir. Bilinmeyen renge '?'. */
@Composable
private fun BandColorCircle(color: ResistorColor?, sizeDp: Int = 37) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.Black)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(color?.uiColor() ?: Color(0xFF303947))
                .border(BorderStroke(1.dp, Color(0xFF506078)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (color == null) {
                Text("?", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun ResistorColor.uiColor(): Color = when (this) {
    ResistorColor.BLACK -> Color(0xFF101010)
    ResistorColor.BROWN -> Color(0xFF854529)
    ResistorColor.RED -> Color(0xFFE43B41)
    ResistorColor.ORANGE -> Color(0xFFFD801E)
    ResistorColor.YELLOW -> Color(0xFFFFD21A)
    ResistorColor.GREEN -> Color(0xFF239E53)
    ResistorColor.BLUE -> Color(0xFF2362D2)
    ResistorColor.VIOLET -> Color(0xFF8A43B0)
    ResistorColor.GRAY -> Color(0xFF818891)
    ResistorColor.WHITE -> Color(0xFFF6F8FC)
    ResistorColor.GOLD -> Color(0xFFD4AC49)
    ResistorColor.SILVER -> Color(0xFFC4CCD3)
}

private fun bandDigit(color: ResistorColor): Int? = when (color) {
    ResistorColor.BLACK -> 0
    ResistorColor.BROWN -> 1
    ResistorColor.RED -> 2
    ResistorColor.ORANGE -> 3
    ResistorColor.YELLOW -> 4
    ResistorColor.GREEN -> 5
    ResistorColor.BLUE -> 6
    ResistorColor.VIOLET -> 7
    ResistorColor.GRAY -> 8
    ResistorColor.WHITE -> 9
    ResistorColor.GOLD, ResistorColor.SILVER -> null
}

private fun bandMultiplier(color: ResistorColor): Double? = when (color) {
    ResistorColor.SILVER -> 0.01
    ResistorColor.GOLD -> 0.1
    ResistorColor.BLACK -> 1.0
    ResistorColor.BROWN -> 10.0
    ResistorColor.RED -> 100.0
    ResistorColor.ORANGE -> 1000.0
    ResistorColor.YELLOW -> 10000.0
    ResistorColor.GREEN -> 100000.0
    ResistorColor.BLUE -> 1000000.0
    ResistorColor.VIOLET -> 10000000.0
    ResistorColor.GRAY -> 100000000.0
    ResistorColor.WHITE -> 1000000000.0
}

/** K3'te su an desteklenen 4-band tolerans tablosunu yansitir. */
private fun bandTolerance(color: ResistorColor): Double? = when (color) {
    ResistorColor.BROWN -> 1.0
    ResistorColor.RED -> 2.0
    ResistorColor.GOLD -> 5.0
    ResistorColor.SILVER -> 10.0
    else -> null
}

private fun bandRoleName(roleIndex: Int): String = when (roleIndex) {
    0 -> "1. rakam"
    1 -> "2. rakam"
    2 -> "Çarpan"
    3 -> "Tolerans"
    else -> "Ek bant adayi"
}

private fun bandColorRoleDetail(color: ResistorColor?, roleIndex: Int): String {
    if (color == null) return "Henüz kesin renk yok"
    return when (roleIndex) {
        0, 1 -> bandDigit(color)?.toString() ?: "Bu renk sayısal rakam olarak geçersiz"
        2 -> bandMultiplier(color)?.let { "x ${formatElectricalNumber(it)}" }
            ?: "Çarpan tanımsız"
        3 -> bandTolerance(color)?.let { "±%${formatElectricalNumber(it)}" }
            ?: "Bu K3 sürümünde tolerans desteği yok"
        else -> "Dört bantlı kod için fazladan aday"
    }
}

/** Sadece gosterim: tekli/ondalik degerler Turkce bicimde yazilir. */
private fun formatElectricalNumber(value: Double): String {
    val formatter = NumberFormat.getNumberInstance(Locale("tr", "TR"))
    formatter.maximumFractionDigits = 6
    formatter.minimumFractionDigits = 0
    formatter.isGroupingUsed = true
    return formatter.format(value)
}

@Composable
private fun ResistorCalculationExplanation(result: ReadResult.Accepted) {
    val colors = result.orderedColors
    if (colors.size != 4) return
    val first = bandDigit(colors[0]) ?: return
    val second = bandDigit(colors[1]) ?: return
    val multiplier = bandMultiplier(colors[2]) ?: return
    val tolerance = bandTolerance(colors[3]) ?: return
    val significant = 10 * first + second
    val ohms = result.resistanceOhm
    val delta = ohms * tolerance / 100.0
    val minOhms = ohms - delta
    val maxOhms = ohms + delta

    Text("K3 · Direnç nasıl hesaplandı?", fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    colors.forEachIndexed { index, color ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BandColorCircle(color, 42)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("${index + 1}. bant · ${color.turkishName()}", fontWeight = FontWeight.Medium)
                Text(
                    "${bandRoleName(index)} = ${bandColorRoleDetail(color, index)}",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Surface(
        color = Color(0xFF0A1524),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text("R = (1. rakam × 10 + 2. rakam) × çarpan", color = TextMuted)
            Spacer(Modifier.height(6.dp))
            Text(
                "R = ($first × 10 + $second) × ${formatElectricalNumber(multiplier)}",
                fontWeight = FontWeight.SemiBold
            )
            Text("R = $significant × ${formatElectricalNumber(multiplier)}")
            Text("R = ${formatElectricalNumber(ohms)} Ω", color = Mint, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Tolerans payı = R × ${formatElectricalNumber(tolerance)} / 100", color = TextMuted)
            Text("= ±${formatElectricalNumber(delta)} Ω")
            Spacer(Modifier.height(5.dp))
            Text("Alt sınır: ${formatElectricalNumber(minOhms)} Ω")
            Text("Üst sınır: ${formatElectricalNumber(maxOhms)} Ω")
            Spacer(Modifier.height(6.dp))
            Text(
                "Bu aralık renk koduna göre nominal toleranstır; gerçek ölçüm değildir.",
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Okuma yönü: ${if (result.direction == ReadDirection.LEFT_TO_RIGHT) "Soldan sağa" else "Sağdan sola"}. " +
                "K3'ün onayladığı sıraya göre hesaplanır.",
        color = TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
}

private fun rejectReasonExplanation(reason: RejectReason): String = when (reason) {
    RejectReason.BAND_COUNT -> "K2 adayları, geometri kontrolünden sonra dört geçerli bant oluşturmadı."
    RejectReason.COLOR_AMBIGUOUS -> "En az bir bandın rengi kesin değil. K2'de renk seçimi yapılabilir."
    RejectReason.DIRECTION_AMBIGUOUS -> "İki okuma yönü de olası; tolerans bandı boşluğundan yön seçilemedi."
    RejectReason.INVALID_CODE -> "Rakam, çarpan veya tolerans konumu desteklenen kodla uyuşmuyor."
    RejectReason.UNSUPPORTED_CODE -> "Kod teknik olarak mümkün fakat K3'ün desteklediği dört bantlı tablo dışında."
    RejectReason.NO_OBJECT -> "İşlenecek nesne ROI'si elde edilemedi."
    RejectReason.MULTIPLE_OBJECTS -> "Birden fazla nesne adayı var."
    RejectReason.BLUR -> "Görüntü yeterince keskin değil."
    RejectReason.UNDEREXPOSED -> "Görüntü çok karanlık."
    RejectReason.GLARE -> "Görüntüde aşırı parlak bölgeler var."
}
