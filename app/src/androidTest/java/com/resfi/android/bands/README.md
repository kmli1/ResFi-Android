# OpenCV entegrasyonu ve fotoğraf tekrar oynatma

## Klasörün amacı

Gerçek Android/OpenCV girişleri üzerinden K1, fiziksel K2 ve K3 arasındaki ilişkiyi ölçer. Sabit aralıkları bilinen sentetik bitmap ve cihazdaki özgün fotoğrafla iki ayrı doğrulama çalıştırılabilir.

## Dosya ve sınıf açıklamaları

### `ResistorOpenCvTest.kt`

[`ResistorOpenCvTest.kt`](ResistorOpenCvTest.kt) içindeki `ResistorOpenCvTest`, `Stripe`, `bitmap`, `compare` ve `describe` yardımcılarını kullanır. `bitmap` 300×100 ARGB üzerine gövde, bacak, zemin, gölgeleme ve isteğe bağlı metal parıltısı çizer. `compare`, aynı `NormalizedRoi` için `ResistorBandAnalyzerV4.propose(roi).reviewed` ile `analyze(roi)` aralıklarını, adayları ve decoder sonuçlarını `ResFiSyntheticTest` altında kaydeder.

- `comparesOldAndNewOnSyntheticRois` HSV ve Lab için doğrudan ve yatay aynalanmış kahverengi–siyah–turuncu–altın referansı, sağ uçtaki turuncu, iki piksellik beşinci bant ve pigmentsel tolerans örnekleri üretir. Her sentetik ROI için fiziksel x aralıklarını tam eşitlikle doğrular.
- Altın belirsizliği referans testinde önce `COLOR_AMBIGUOUS` beklenir. Test altını açıkça doğrulayıp tekilleştirdiğinde 10.000 Ω, %5 ve beklenen yön doğrulanır. Kahverengi toleranslı pigmentsel örnekte 10.000 Ω, %1 beklenir.
- Beş gerçek aday `BAND_COUNT` verir. Aynı gözlemler taslak `PROJECTION` kaynağıyla işaretlendiğinde varsayılan kart K3 dar adayı süzer ve 10.000 Ω verir. Bu, kart K3'ün geometri kontrolünü sentetik olarak kapsar.
- `k1KeepsBothEndsOfTheAlignedBody` iki sentetik karede `ResistorSmallObjectRetry.extract` ve `ResistorSmartRoiRefiner.refine` çalıştırır. İlk şeritten türetilen ofset ve ROI genişliği, kaynak gövde aralığı `[30,270)` sınırlarının içinde kaldığını doğrular. Dört x aralığı kaynak şeritlerin ofsetle taşınmış aralığıyla eşleşmelidir.

### `ResistorPhotoReplayTest.kt`

[`ResistorPhotoReplayTest.kt`](ResistorPhotoReplayTest.kt) içindeki `ResistorPhotoReplayTest.replayPhotos` cihazın MediaStore görsellerini `resistorPhotoIds` üzerinden sırayla okur. `loadPhoto` önce boyutu öğrenir, `inSampleSize` ikinin kuvvetleriyle büyütülerek tahmini kenarlar en çok 1200 olur ve EXIF 90°, 180°, 270° dönüşlerini uygular. `savePng` temiz ROI ve tanılama bindirmelerini yazar. Beklenen `orderedColors` sağlanırsa her renk yönteminin sonucu JUnit sonucu olur.

## Algoritmaların çalışma mantığı

1. Sentetik testte yatay ayna aralığı `[300 − bitiş, 300 − başlangıç)` olarak hesaplanır. Fiziksel geometri ayarı iki testte de `GeometryConfig(minWidthRatio = 0.009, edgeMarginRatio = 0.0)` olur. Sentetik karşılaştırmadaki `old` logu bugünkü V4'ün `reviewed` taslağıdır. Ayrı eski uygulama paketi çalıştırılmaz.
2. Fotoğraf testinde `resistorPhotoIds` virgülle ayrılmış pozitif, benzersizleştirilmiş MediaStore kimlikleridir. Kod `content://media/external/images/media/<id>` baytlarını `UiAutomation` üzerinden okur. İsteğe bağlı `resistorPhotoColors`, örneğin `29:BROWN+BLACK+ORANGE+GOLD` biçiminde, kimlik başına dört okunma sırası rengini taşıyabilir. Birden çok anotasyon virgülle ayrılır. Örnek kimlikler yalnız biçimi gösterir.
3. `FrameInput` içinde `RESISTOR` modu, fotoğraf kimliğinden `frameId` ve sıfır zaman damgası kullanılır. `ResistorSmallObjectRetry.extract` reddederse K1 nedeni loglanır ve anotasyon varsa uyuşmazlığa eklenir. Bulunan ROI `ResistorSmartRoiRefiner.refine` ile işlenir ve `<id>-roi.png` yazılır.
4. `ColorMethod.entries` üzerinden HSV ve CIE Lab için `ResistorBandAnalyzerV4.analyze` ve `ResFiGeometryDecoder.decode` çalışır. Kutu çizimi analiz bitiminde ayrı kopyaya yapılır. `<id>-<yöntem>.png` ve temiz ROI, hedef uygulamanın `getExternalFilesDir("resistor-replay-output")` dizinine yazılır. `ResFiPhotoReplay` logu girdi/ROI boyutu, açı, x aralıkları, renk kümeleri ve K3 sonucunu verir. Anotasyon varsa `ReadResult.Accepted.orderedColors` ile kıyaslanır.

Bağlı cihaz ve geçerli MediaStore kimliği ile testin Gradle üzerinden seçilmesi örneği şöyledir.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest `
  '-Pandroid.testInstrumentationRunnerArguments.class=com.resfi.android.bands.ResistorPhotoReplayTest' `
  '-Pandroid.testInstrumentationRunnerArguments.resistorPhotoIds=29' `
  '-Pandroid.testInstrumentationRunnerArguments.resistorPhotoColors=29:BROWN+BLACK+ORANGE+GOLD'
```

## Modüller arası veri akışı

| Kaynak | Hedef | Veri |
|---|---|---|
| `ResistorOpenCvTest.kt` ve `ResistorPhotoReplayTest.kt` | [`ResistorSmallObjectRetry.kt`](../../../../../../main/java/com/resfi/android/roi/ResistorSmallObjectRetry.kt), [`ResistorSmartRoiRefiner.kt`](../../../../../../main/java/com/resfi/android/roi/ResistorSmartRoiRefiner.kt) | `FrameInput` → `RoiOutcome` ve `NormalizedRoi` |
| İki test sınıfı | [`ResistorBandAnalyzerV4.kt`](../../../../../../main/java/com/resfi/android/bands/ResistorBandAnalyzerV4.kt) ve [`ResFiGeometryDecoder.kt`](../../../../../../main/java/com/resfi/android/decoder/ResFiGeometryDecoder.kt) | `Bitmap`, `ColorMethod`, `BandObservation` ve `ReadResult` |
| `ResistorPhotoReplayTest.kt` | Cihaz MediaStore, Logcat ve harici test çıktısı | Fotoğraf baytları, temiz ve işaretli PNG, test logu |

## Hata durumları ve sınırlamalar

`resistorPhotoIds` hiç sağlanmazsa JUnit varsayımı testi atlar. Geçersiz kimlik, renk enum'u, okunamayan fotoğraf, PNG yazma veya OpenCV başlangıç hatası testi başarısız kılabilir. Etiketsiz fotoğraf yalnız tanılama çıktısı verir. Etiketli fotoğrafta ret veya farklı `orderedColors` assertion hatası üretir. Yön sonucu logda yer alır. Tekrar oynatma kodu, uygulama kamerasını, Compose adımlarını veya kart ROI'sini çalıştırmaz. Sentetik test aralıkları ve örnek değerler, gerçek çekimlerdeki doğruluk oranı yerine geçmez.

## Akış şeması

### Sentetik OpenCV karşılaştırması

```mermaid
flowchart TD
    A(["ResistorOpenCvTest"]) --> B["OpenCVLoader.initLocal"]
    B --> C{"OpenCV hazır mı?"}
    C -->|Hayır| X["JUnit başarısız"]
    C -->|Evet| D["bitmap ile referans x aralıkları ve Bitmap"]
    D --> E{"K1 testi mi?"}
    E -->|Evet| F["extract ve refine ile iki gövde ucunu denetle"]
    E -->|Hayır| G["Sentetik NormalizedRoi"]
    F --> H["propose.reviewed ve analyze ile karşılaştır"]
    G --> H
    H --> I["decode, Logcat ve senaryo assertion'ı"]
    I --> J{"Beklenti sağlandı mı?"}
    J -->|Evet| Y["JUnit başarılı"]
    J -->|Hayır| X
    X --> Z(["Sentetik test sonu"])
    Y --> Z
```

### MediaStore fotoğrafının tekrar analizi

```mermaid
flowchart TD
    A(["ResistorPhotoReplayTest.replayPhotos"]) --> B{"resistorPhotoIds var mı?"}
    B -->|Hayır| X["JUnit varsayımı testi atlar"]
    B -->|Evet| C["MediaStore baytları ve loadPhoto"]
    C --> D["ResistorSmallObjectRetry.extract"]
    D --> E{"ROI bulundu mu?"}
    E -->|Hayır| F["K1 nedeni ve varsa etiket uyuşmazlığı"]
    E -->|Evet| G["refine ve temiz ROI PNG"]
    G --> H["HSV ve Lab için analyze, kutu PNG ve decode"]
    H --> I{"Anotasyon var mı?"}
    I -->|Hayır| J["Logcat tanılama sonucu"]
    I -->|Evet| K["orderedColors için uyuşmazlığı kaydet"]
    F --> L{"Bütün fotoğraflarda uyuşmazlık kümesi boş mu?"}
    J --> L
    K --> L
    L -->|Evet| M["JUnit başarılı"]
    L -->|Hayır| N["JUnit hata ve uyuşmazlıklar"]
    X --> Z(["Fotoğraf testi sonu"])
    M --> Z
    N --> Z
```
