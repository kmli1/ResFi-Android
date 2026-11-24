# ResFi Android

## Klasörün amacı

ResFi, galeriden seçilen ya da sistem kamerasıyla çekilen tek fotoğraftan dört bantlı direnç kodu okuyan Kotlin ve Jetpack Compose uygulamasıdır. **Kart** modu renk şeritli kâğıt kartın tamamını normalize eder. **Gerçek direnç** modu fiziksel gövdeyi hizalar ve gövde yüzeyinden şerit kanıtı çıkarır. İki yol ortak veri sözleşmeleri üzerinden direnç değerini Ω ve toleransı yüzde olarak hesaplar.

## Dosya ve sınıf açıklamaları

| Dosya veya klasör | Sorumluluk |
|---|---|
| [`settings.gradle.kts`](settings.gradle.kts) | Kök adını `ResFi-Android` yapar, `:app` modülünü açar, eklenti ve bağımlılık depolarını merkezileştirir. |
| [`build.gradle.kts`](build.gradle.kts) | AGP `9.2.1` ve Kotlin/Compose eklentisi `2.3.21` sürümlerini bildirir. Uygulama modülü AGP'nin yerleşik Kotlin desteğini kullanır. |
| [`gradle.properties`](gradle.properties) | JVM için 2 GiB yığın, UTF-8, AndroidX, Gradle paralel çalışma, yapı önbelleği ve paralel senkronizasyon ayarları. |
| [`gradlew`](gradlew), [`gradlew.bat`](gradlew.bat), [`gradle/`](gradle/README.md) | Linux/macOS ve Windows başlatıcıları ile Gradle `9.4.1` wrapper dosyaları. |
| [`app/`](app/README.md) | Android uygulaması, manifest, Kotlin paketleri ve JVM/cihaz testleri. |
| [`data/`](data/README.md) | Kart deney planı ve etiket CSV şablonu. |
| [`docs/`](docs/README.md), [`.github/`](.github/README.md) | Ekip ve entegrasyon belgeleri, PR şablonu ve Android CI. |
| [`Literatur.md`](Literatur.md), [`Rapor.md`](Rapor.md), [`YapayZeka.md`](YapayZeka.md) | Literatür planı, dönem raporu taslağı ve yapay zekâ oturum kayıtları. |
| [`results/`](results/.gitkeep) | Deney çıktıları için ayrılmış yer tutucu. Depoda ölçüm sonucu bulunmaz. |
| [`.gitignore`](.gitignore) | Yerel SDK yolu, IDE/Gradle verileri, derleme çıktıları ve paketleri Git kapsamından çıkarır. |

## Algoritmaların çalışma mantığı

### Kurulum ve çalıştırma

Depo kökünü Android Studio ile açıp Gradle senkronizasyonu yapın. `app` modülü Android API 37 ile derlenir, API 36'yı hedefler ve API 26'dan itibaren çalışır. Java kaynak ve hedef uyumluluğu 17, CI JDK'sı Temurin 17'dir. Derleme yapılandırmasında Compose BOM `2026.09.00`, CameraX `1.6.2` ve OpenCV Android AAR `4.14.0` seçilidir. Kök yapılandırmayı ve sürüm değişikliklerini ayrı PR'da inceleyin.

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Son komut bir bağlı cihaz veya emülatör gerektirir. Linux/macOS aynı görevler için `./gradlew` kullanır. `app/build/outputs/apk/debug/` debug APK konumudur. Android Studio'da `app` çalıştırılır. Başlangıçta kart modu ve HSV yöntemi seçilidir. Kamera izni yalnızca kamera akışı için istenir. Galeri yolu `GetContent` ile çalışır.

### K1, K2 ve K3

1. `MainActivity.onCreate` OpenCV'yi başlatır. Sistem çekiminde `TakePicture` bir `FileProvider` URI'sine JPEG yazar. Galeri veya kamera URI'si `decodeSmallPreview` içinde en uzun kenarı 1200 sınırına inene kadar ikinin kuvvetleriyle örneklenir ve desteklenen EXIF dönüşü uygulanır.
2. K1 kartta `CardFullFrameRoiExtractor.extract` ile renk, kenar ve doku maskelerinden kart adayını seçip perspektif dönüşümü uygular. Gerçek dirençte `ResistorSmallObjectRetry.extract` temel gövde tespiti ve eksen hizalamasını, gerekirse yeniden denemeleri çalıştırır. Başarılı çıktı `ResistorSmartRoiRefiner.refine` ile incelenir.
3. Modun kalite ölçücüsü ROI üzerinde keskinlik, karanlık ve parlama oranını üretir. `QualityRules.evaluate` uyarıları ekranda gösterilir. Geçerli hizalı ROI K2 aşamasına geçer.
4. K2 kartta `ProjectionBandAnalyzer.analyze` ile orta şeridin CIE Lab sütun profilini tarar. Gerçek dirençte `ResistorBandAnalyzerV4.analyze` eski aday önerilerini yüzey denetimiyle birleştirir. Metal bacaklar güvenilir olduğunda eksen boyunca şeride dik piksel örnekleri alınır. HSV veya Lab yöntemi renk adaylarını etkiler. Renk yöntemi değişimi mevcut ROI'den K2'yi yeniden başlatır.
5. K3 `BandGeometryValidator.validate` ile bant aralıklarını ve renk tekilliğini denetler. Kullanıcı mevcut adaylardan birini seçtiyse yalnız K3'e giden kopyanın aday kümesi değiştirilir. `ResFiGeometryDecoder.decode` kaynak ve boşluk kanıtına göre yön yolunu seçer. `ResistorDecoder` geçerli sırada `(10 × d1 + d2) × çarpan` formülünü uygular ve tolerans eşlemesini yapar.

## Modüller arası veri akışı

| Üreten | Tüketen | Veri |
|---|---|---|
| [`MainActivity.kt`](app/src/main/java/com/resfi/android/MainActivity.kt) | [K1 ROI](app/src/main/java/com/resfi/android/roi/README.md) | `FrameInput` ve seçilen `InputMode` |
| K1 | [K2 bant ve renk](app/src/main/java/com/resfi/android/bands/README.md) | `RoiOutcome.Found` içindeki `NormalizedRoi` |
| K2 | [K3 geometri ve çözümleme](app/src/main/java/com/resfi/android/decoder/README.md) | Aynı ROI ve sol başlangıcı dahil, sağ bitişi hariç `BandObservation` aralıkları |
| K3 | Compose sonuç ekranı | Yön, sıralı renkler, Ω ve tolerans içeren `ReadResult.Accepted` veya neden içeren `Rejected` |

Sözleşmeler [`contracts/`](app/src/main/java/com/resfi/android/contracts/README.md) altında. [`ResFiPipeline`](app/src/main/java/com/resfi/android/pipeline/README.md) enjekte edilen K1–K3 uygulamalarını tek fonksiyonda zincirleyebilen ayrı yardımcıdır. Ana ekran, canlı akışı üç `LaunchedEffect` bloğunda yönetir.

### Ekip ve ders kapsamı

K1 kamera, ROI ve Android entegrasyonunu, K2 bant konumu ve rengi, K3 geometri, yön, kod ve değerlendirmeyi üstlenir. Ortak sözleşme değişiklikleri için [ekip kurallarında](docs/TEAM_RULES.md) belirtilen üç üye incelemesi uygulanır. Başlangıç dal örnekleri `feat/k1-roi`, `feat/k2-bands` ve `feat/k3-geometry` olarak belgelenir. Katkı, güncel `main` üzerinden PR ile ilerler. [Aşama 0 listesi](docs/DAY0_CHECKLIST.md) eski kurulumun kaydıdır. Bu depoda wrapper dosyaları hazırdır.

Ders kart deneyi 10 farklı dört bantlı kartı altı koşulda çekmeyi, geliştirme için 7 kart ve 42 görüntüyü, final test için 3 kart ve 18 görüntüyü ayırmayı öngörür. İlk 10 gerçek çekimle etiketleme planı, en az 5 kaynak ve bunların en az 3'ünün akademik olması, en az iki yöntem/parametre karşılaştırması ve ışık/açı koşulları kayıt altına alınır. Bunlar [deney planı](data/README.md) ve [rapor taslağında](Rapor.md) tanımlanan çalışma hedefleridir. Ders, renk tanımayı klasik yöntemlerle sınırlar ve derin öğrenme, OCR, SVM ile k-NN yöntemlerini kapsam dışında tutar. Ekip üyeleri kendi görüntü işleme katkısını ve PR incelemesini belgeler. Anlamlı AI oturumları [`YapayZeka.md`](YapayZeka.md) içinde kayıt altına alınır.

## Hata durumları ve sınırlamalar

OpenCV başlatması veya fotoğraf açma başarısızsa analiz başlamaz. K1 ret nedeninde K2 bekler. K2 boş listede K3 çağrısını başlatmaz, birden çok renk adayını belirsiz bırakabilir. Geçersiz geometri, yön belirsizliği ve desteklenmeyen kodlar sayısal sonuç yerine neden döndürür. `ruleScore` yönteme ait 0–1 kural puanıdır. Yalnız dört bantlı kodlar çözülür. `MetricsEvaluator` etiketli sonuç listesini değerlendirir ve uygulama ekranından çağrılan bir deney işi değildir. Fotoğraf, etiket ve sonuç kapsamı [veri README'sinde](data/README.md) belirtilir.

## Akış şeması

```mermaid
flowchart TD
    START(["Başlangıç"]) --> OPEN["MainActivity.onCreate · OpenCVLoader.initLocal"]
    OPEN --> SOURCE{"Fotoğraf kaynağı kamera mı?"}
    SOURCE -->|Evet| PERM{"Kamera izni var mı?"}
    PERM -->|Evet| CAP["TakePicture · FileProvider URI"]
    PERM -->|Hayır| REQ["RequestPermission"]
    REQ --> GRANT{"İzin verildi mi?"}
    GRANT -->|Evet| CAP
    GRANT -->|Hayır| STOP["Kamera mesajı · galeri seçilebilir"]
    SOURCE -->|Hayır| GAL["GetContent · fotoğraf URI"]
    CAP --> TAKEN{"Çekim tamamlandı ve URI var mı?"}
    TAKEN -->|Hayır| CANCEL["Çekim iptal mesajı"]
    TAKEN -->|Evet| DECODE["decodeSmallPreview · örnekleme ve EXIF"]
    GAL --> PICKED{"Galeri URI döndürdü mü?"}
    PICKED -->|Evet| DECODE
    PICKED -->|Hayır| END
    DECODE --> READY{"Bitmap ve OpenCV hazır mı?"}
    READY -->|Hayır| INERR["Fotoğraf açma veya OpenCV mesajı"]
    READY -->|Evet| MODE{"InputMode CARD mı?"}
    MODE -->|Evet| CARD["CardFullFrameRoiExtractor.extract"]
    MODE -->|Hayır| RES["ResistorSmallObjectRetry.extract"]
    RES --> RFOUND{"Gövde bulundu mu?"}
    RFOUND -->|Evet| REF["ResistorSmartRoiRefiner.refine"]
    RFOUND -->|Hayır| ERR["K1 ret nedeni ve ekran mesajı"]
    CARD --> CFOUND{"Kart normalize edildi mi?"}
    CFOUND -->|Evet| CQUAL["QualityChecker.measure · QualityRules.evaluate"]
    CFOUND -->|Hayır| ERR
    REF --> RQUAL["ResistorQualityChecker.measure · QualityRules.evaluate"]
    CQUAL --> PROJ["ProjectionBandAnalyzer.analyze"]
    RQUAL --> SURF["ResistorBandAnalyzerV4.analyze"]
    PROJ --> HAS{"Bant adayı var mı?"}
    SURF --> HAS
    HAS -->|Hayır| WAIT["K2 mesajı · K3 bekler"]
    HAS -->|Evet| OVERRIDE["Varsa seçili adayla K3 için bant kopyası"]
    OVERRIDE --> DEC["ResFiGeometryDecoder.decode"]
    DEC --> GEO{"BandGeometryValidator geçerli mi?"}
    GEO -->|Hayır| REJECT["ReadResult.Rejected"]
    GEO -->|Evet| DIRECTION["ResistorDecoder · yön ve dört bant tablosu"]
    DIRECTION --> VALID{"Elektriksel okuma kabul edildi mi?"}
    VALID -->|Evet| OK["orderedColors · yön · Ω · tolerans"]
    VALID -->|Hayır| REJECT
    OK --> UI["Compose sonuç ekranı"]
    REJECT --> UI
    STOP --> END(["Analiz bu girdide biter"])
    CANCEL --> END
    INERR --> END
    WAIT --> END
    ERR --> END
    UI --> END
```
