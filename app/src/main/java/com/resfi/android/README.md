# ResFi Android üretim paketi

## Klasörün amacı

Compose ana ekranı, kamera girişi, K1 ROI üretimi, K2 bant ve renk analizi, K3 geometri ve çözümleme bu paket ağacında bulunur. Modlar arasındaki ayrımı ana ekran yapar.

## Dosya ve sınıf açıklamaları

### [`MainActivity.kt`](MainActivity.kt)

- `MainActivity.onCreate` bir `ComponentActivity` başlatıcısıdır. `OpenCVLoader.initLocal` sonucunu `runCatching` ile Boole değere çevirir, `MaterialTheme` altında `ResFiHome` oluşturur.
- `ResFiHome` fotoğraf, mod, ROI, kalite, bant ve sonuç durumlarını `remember` ile tutar. Kamera izni `RequestPermission`, JPEG hedefi `TakePicture`, galeri URI'si `GetContent` aracılığıyla alınır. `FileProvider` hedef dosyayı `cacheDir/camera` altında paylaşır.
- `decodeSmallPreview` URI'yi önce sınır bilgisi için açar. Genişlik veya yükseklik örnekleme katsayısına bölündüğünde 1200'ü aşıyorsa `inSampleSize` değerini iki katına çıkarır. Ardından bitmap'i çözer ve EXIF `90°, 180°, 270°` yönlerini `Matrix` ile uygular. Döndürülmüş kopya üretilirse önceki bitmap `recycle` ile bırakılır.
- `drawRoiOverlay` orijinal karede `sourceBounds` bölgesini, `drawBandOverlay` hizalı ROI'de bant aralıklarını kopya üzerinde çizerek gösterir. Çizim için kullanılan kopya, K1 ve K2'nin işlediği piksel dizisini korur.
- `StepCard`, `StatusPill`, `PreviewImage`, `MetricRow`, `AlgorithmStep`, `BandColorCircle`, `turkishName` ve `uiColor` sunum katmanıdır. `ResistorCalculationExplanation` ve `bandDigit`, `bandMultiplier`, `bandTolerance`, `bandRoleName`, `bandColorRoleDetail` kabul edilmiş hesabı anlatır. `rejectReasonExplanation` nedenleri Türkçeleştirir, `formatElectricalNumber` sayısal gösterimi biçimlendirir.

### Alt paketler

| Paket | Dosya ve algoritma ayrıntıları |
|---|---|
| [`camera`](camera/README.md) | Ayrı CameraX önizleme bileşeni |
| [`roi`](roi/README.md) | Kart ve gerçek direnç ROI'leri, hizalama ve kalite |
| [`bands`](bands/README.md), [`colors`](colors/README.md) | Sütun profili, fiziksel yüzey ve renk adayları |
| [`contracts`](contracts/README.md) | Paylaşılan modeller, koordinatlar ve arayüzler |
| [`geometry`](geometry/README.md), [`decoder`](decoder/README.md) | Bant doğrulama, yön ve elektriksel kod |
| [`pipeline`](pipeline/README.md), [`evaluation`](evaluation/README.md) | Enjekte edilebilir zincir ve etiketli örnek değerlendirme |

## Algoritmaların çalışma mantığı

`ResFiHome` üç `LaunchedEffect` bloğuyla ilerler. Birinci blok yeni fotoğraf, mod veya OpenCV durumu değişince önceki K1 sonuçlarını temizler ve `FrameInput` üretir. Çıkarıcılar kartta `CardFullFrameRoiExtractor`, gerçek dirençte `ResistorSmallObjectRetry` ve başarılıysa `ResistorSmartRoiRefiner` olur. Kalite ve hizalama önizlemesi aynı ROI'den çıkar. İşlem `Dispatchers.Default` üzerinde yürür.

İkinci blok hizalı ROI, mod, yöntem veya OpenCV durumu değişince bantları, manuel seçimleri ve eski sonucu sıfırlar. Kart için `ProjectionBandAnalyzer`, gerçek direnç için `ResistorBandAnalyzerV4` kullanılır. Üçüncü blok seçim veya gözlem değiştiğinde, seçim banttaki olası renklerden biriyse `band.copy` ile yalnız çözümleyiciye giden kümeyi tekilleştirir. Kart varsayılan geometriyi, gerçek direnç `minWidthRatio=0.009`, `maxWidthRatio=0.25`, `maxOverlapRatio=0.20`, `minGapRatio=0.005`, `edgeMarginRatio=0.0` yapılandırmasını kullanır. `minGapRatio` yapılandırma alanının fiilen nasıl kullanıldığı [geometri belgesinde](geometry/README.md) belirtilir.

## Modüller arası veri akışı

| Kaynak | Çağrılan paket | Aktarılan veri |
|---|---|---|
| `ResFiHome` | `roi` | `FrameInput` ve mod |
| `roi` | `bands` | `NormalizedRoi` |
| `bands` | `colors` | BGR örnekleri, varsa gövde rengi ve doku |
| `ResFiHome` | `decoder` ve `geometry` | ROI ve kopyalanmış ya da özgün bant gözlemleri |
| `decoder` | `ResFiHome` | `ReadResult` |

`CameraPreview` ve `ResFiPipeline` bağımsız çağrılabilir bileşenlerdir. Güncel ana ekran, sistem fotoğraf sözleşmeleri ve doğrudan K1/K2/K3 çağrıları üzerinden çalışır. `MetricsEvaluator` etiketli veri değerlendirme yardımcısı olarak kullanılır.

## Hata durumları ve sınırlamalar

Kamera iptali ve açılamayan URI mesaj üretir. Galeri seçimi iptal edilirse mevcut durum korunur. K1 ret halinde hizalı ROI kurulmaz. Kalite ölçüm istisnası ayrı mesajdır ve geçerli ROI varsa sonraki analiz denenir. K2 boşsa K3 için bekleme sürer. K2 ve K3 istisnaları kendi durumlarında görünür. Özel olarak yakalanan `CancellationException` yeniden fırlatılır. Durumun `remember` kullanması, işlem durumunun kalıcı depolamadan yüklenmediği anlamına gelir.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · seçili fotoğraf ve mod"]) --> B{"OpenCV ve Bitmap hazır mı?"}
    B -->|Hayır| N["Kaynak veya OpenCV mesajı"]
    B -->|Evet| C["Birinci LaunchedEffect · K1 ve ölçüm"]
    C --> D{"RoiOutcome.Found mı?"}
    D -->|Hayır| E["ROI ret mesajı"]
    D -->|Evet| F["alignedRoi · ikinci LaunchedEffect"]
    F --> G{"Kart modu mu?"}
    G -->|Evet| H["ProjectionBandAnalyzer"]
    G -->|Hayır| I["ResistorBandAnalyzerV4"]
    H --> J{"Bant listesi dolu mu?"}
    I --> J
    J -->|Hayır| K["K2 mesajı ve K3 bekleme"]
    J -->|Evet| L["Üçüncü LaunchedEffect · manuel aday kopyası"]
    L --> M["ResFiGeometryDecoder ve Compose sonucu"]
    E --> Z(["Bitiş"])
    K --> Z
    M --> Z
    N --> Z
```
