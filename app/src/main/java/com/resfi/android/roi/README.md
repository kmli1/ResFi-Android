# İlgi bölgesi çıkarımı, hizalama ve kalite

## Klasörün amacı

K1, `FrameInput.bitmap` üzerinden bant analizi için normalleştirilmiş bir İlgi Bölgesi (Region of Interest — ROI) üretir. Kart yolunda hedef, basılı bantların bulunduğu düz dörtgendir. Gerçek direnç yolunda hedef, silindirik gövdenin uzun eksenini hizalayan ve uç bantları örneklenebilir bırakan bir kırpmadır. Kalite ölçümü ayrı bir aşamadır ve normalleştirilmiş görüntüyü kullanır.

## Dosya ve sınıf açıklamaları

### Kart geometrisi

| Dosya ve tipler | Girdi, işlem ve çıktı |
|---|---|
| [`CardFullFrameRoiExtractor.kt`](CardFullFrameRoiExtractor.kt) · `CardFullFrameRoiExtractor`, `CardCandidate` | Ana ekranın kart K1 uygulaması. `extract` tam kareyi alır. `fillSmoothSurfaceMask` doku ve parlaklık maskesi çıkarır. `findCandidates` maskeyi kapatıp dış konturları tarar. `fractionInsidePolygon` aday dörtgeninin maske desteğini ölçer. `perspectiveWarp` köşeleri kaynak çözünürlüğünde sıralar, düzleştirir ve iç kırpmayı yapar. Geçerli geometri `RoiOutcome.Found`, eksik aday, başarısız warp veya yakalanan `Exception` `NO_OBJECT` üretir. |
| [`CardBoundsDetector.kt`](CardBoundsDetector.kt) · `CardBoundsDetector`, `Candidate` | `detectCorners` kaynak `Bitmap` üzerinde kenar, arka plandan fark ve açık yüzey kanıtından dört köşe seçer. `findCandidate` alanı, şekli ve konumu puanlar. `detect` köşelerden sınırlı bir Android `Rect` çıkarır. Küçük görüntü veya uygun şekil bulunamaması `null` döndürür. Gerçek direnç çıkarıcısı köşe işlevini yedek olarak kullanır. |
| [`CardPerspectiveNormalizer.kt`](CardPerspectiveNormalizer.kt) · `CardPerspectiveNormalizer`, `Result` | `normalize` `CardBoundsDetector` köşelerini açısal sıralar. `insetQuad` dört noktayı merkeze yaklaştırır, homografi sonucu `Bitmap`, açı ve kaynak sınırlayıcı kutusuyla döner. Tekrarlı köşe, geçersiz en-boy oranı veya uygunsuz boyut `null` üretir. |
| [`CardRoiExtractor.kt`](CardRoiExtractor.kt) · `CardRoiExtractor` | Alternatif kart çıkarıcısında `extract` önce `detect` ile sınırları alır, sonra `normalize` işlemini özgün bitmap üzerinde çağırır. Ayrı `NormalizedRoi` oluştururken ilk tespitin `Rect` değerini kullanır. Geri dönüştürülmüş bitmap, 32 pikselden küçük kenar, eksik sınır veya normlama çıkışı `NO_OBJECT` olur. |

### Fiziksel direnç geometrisi

| Dosya ve tipler | Girdi, işlem ve çıktı |
|---|---|
| [`ResistorBodyDetector.kt`](ResistorBodyDetector.kt) · `ResistorBodyDetector` | `detect` köşe örneklerinden CIE Lab arka plan düzeyi çıkarır, pikselleri eşikler, morfoloji ile maske üretir. Kontur ve siluet sütunlarından kaynak `Rect` döner. Yetersiz görüntü veya geçerli kontur yoksa `null` döner. |
| [`ResistorAxisAligner.kt`](ResistorAxisAligner.kt) · `ResistorAxisAligner`, `Result` | `align` kırpılmış bitmap üzerinde Otsu eşiği, kontur ve minimum alan dikdörtgeniyle gövde açısını bulur. Afin döndürme ve kırpma sonunda bitmap, açı ve son görüntüdeki kapsayıcı `subjectColumns` aralığını döner. Uygun kontur bulunamazsa `null` döner. |
| [`ResistorRoiExtractor.kt`](ResistorRoiExtractor.kt) · `ResistorRoiExtractor` | `extract` birincil gövde aramasını `isValidPrimary` ile, dört köşeli yedeği `detectFallback` ile süzer. Seçilen alanı genişletir, ekseni hizalar ve `subjectColumns` üzerinden sınırlı yatay iç kırpma uygular. `NormalizedRoi.sourceBounds` ilk karedeki genişletilmiş bölgeyi gösterir. Tespit veya hizalama başarısızlığı `NO_OBJECT` döner. |
| [`ResistorSmallObjectRetry.kt`](ResistorSmallObjectRetry.kt) · `ResistorSmallObjectRetry`, `SmallBodyRecoveryExtractor`, `SmallBodyRecoveryDetector`, `Body` | `extract` temel çıkarıcıyı ve gerekirse iki merkez kırpmasını çalıştırır. `candidates` tam karede küçük gövde adayları çıkarır. `transverseChanges` paralel çizgilerde ortak Lab değişimlerini sayar, `sameBody` aynı hedefe ait önerileri birleştirmeye yarar. Tek aday kaynak bitmapten afin örneklenir. Birden fazla ayrı aday `MULTIPLE_OBJECTS` döndürür. |
| [`ResistorSmartRoiRefiner.kt`](ResistorSmartRoiRefiner.kt) · `ResistorSmartRoiRefiner`, `Candidate`, `Refined` | `refine` bulunan ROI’de yeterince kompakt bir gövdenin kalıntı eğimini düzeltmeyi dener. `refineBitmap` Lab uzaklığı ve konturla aday seçer, afin dönüşüm ve sınırlı kırpma yapar. Uygun iyileştirme bulunursa bitmap ve birikimli açı değişir. Çıktı uygunsuzsa başlangıç ROI’si döner. |

### Kalite ölçümü

| Dosya ve tipler | Girdi, işlem ve çıktı |
|---|---|
| [`QualityChecker.kt`](QualityChecker.kt) · `QualityChecker` | `measure` ARGB bitmapten gri düzlem çıkarır. Laplasyen varyansı, karanlık piksel oranı ve parlama oranını `QualityMetrics` olarak döner. Mat nesneleri `finally` içinde bırakılır. |
| [`ResistorQualityChecker.kt`](ResistorQualityChecker.kt) · `ResistorQualityChecker` | `measure` `QualityChecker` ile tam ROI keskinliğini ve uygun boyutta merkez kesitinin pozlama oranlarını birleştirir. Geçersiz bitmap `require` ile reddedilir. |
| [`QualityRules.kt`](QualityRules.kt) · `QualityMetrics`, `QualityRules` | `evaluate` sonlu, negatif olmayan varyans ve 0..1 oranlar ister. Üç ayrı eşik bir `Set<RejectReason>` döndürür, böylece birden fazla uyarı taşınabilir. |

## Algoritmaların çalışma mantığı

### Kart için maske, dörtgen ve perspektif

1. `CardFullFrameRoiExtractor.extract` en az 80×80 giriş ister. Tespit için uzun kenarı en çok 960 piksele alan örneklemesiyle indirir. OpenCV’nin 8 bit HSV ölçeğinde beyaz adaylar H 0–179, V alt sınırı 75 veya 125 ve S üst sınırı 50 veya 80 ile taranır. Krem maskelerde H 8–42, S alt sınırı 8 ve üst sınırı 80 veya 100, V alt sınırı 75 veya 125’tir. Bu maskelerin eliptik kapatma çapı, kısa kenarın 0.018, 0.04, 0.08 veya 0.12 katından türetilir. Sıcak yüzeyde H 16–44, S 15–130 veya 15–150, V ≥ 110 ve çap oranları 0.04, 0.08, 0.12 kullanılır.
2. Düz doku adayı gri görüntüde 7×7 ortalamalarla `E[I²] − E[I]²` hesaplar. Varyans ≤ 9 veya ≤ 16 ve V ≥ 130 istenir. 3×3 açmadan sonra kapatma oranları 0.08 ve 0.11’dir. Ayrı kenar yolu Canny 55/140 kullanır. Beyaz ve sıcak maske birleşimi kenar adayına yüzey desteği verir, kapatma oranları 0.012 ve 0.028’dir.
3. Dış kontur ve döndürülmüş dikdörtgen alanlarının ikisi de karenin %1.5–90’ında olmalıdır. Kısa kenar ≥ 16 piksel, en-boy oranı 1.65–16, dikdörtgensellik `konturAlanı / dikdörtgenAlanı` ≥ 0.52 ve poligon içi maske oranı ≥ 0.18 gerekir. Puan `dikdörtgenAlanı × maskeOranı² × dikdörtgensellik` olup kenar adayında 0.85 ile çarpılır.
4. En yüksek puanın köşeleri ölçekten geri alınır. Açısal sıralamadan sonra en uzun kenarın en az %90’ı olan kenarlardan merkezi en yukarıda, eşitlikte en solda olan seçilir. Karşılıklı kenarlardan büyük ölçüler alınır. Hedef en az 40×12, oran en az 1.65 ve her boyut kaynak ekseninde en çok iki kattır. Homografi doğrusal örnekleme ve beyaz sınırla uygulanır. Yeterli sonuçta her kenarda ilgili boyutun %1.2’si içeri alınır.
5. `CardBoundsDetector` alternatifinde minimum boyut 32×32’dir. Gri 5×5 Gauss ardından Canny 50/140 ve 3×3 kapatma, arka plan için dört köşenin medyanına göre RGB kanallarındaki en büyük mutlak fark > 35 ve beyaz HSV için V ≥ 145, S ≤ 75 kullanılır. Arka plan kapatma çapı kısa kenarın %8’i, 3–61 ile sınırlandırılır. Beyaz kapatma boyutları genişliğin %12’sinden (9–151) ve yüksekliğin %4.5’inden (3–41) türetilir. Kontur alanı %4–90, oran 1.4–8.0 ve dikdörtgensellik 0.45–1.10 olmalıdır. `approxPolyDP` çevrenin %2.5’inde dışbükey, alanı konturun 0.75–1.20 katı olan bir dörtgen arar. Puan alan × dikdörtgensellik × merkez ağırlığı × şekil ağırlığıdır. Merkez ağırlığı `clamp(1 − 0.45 × merkezUzaklığı, 0.60, 1)`, şekil ağırlığı dörtgende 1.5, dikdörtgen yedeğinde 0.75’tir. Geçerli açık yüzey dörtgeni önceliklidir.
6. `CardPerspectiveNormalizer.normalize` köşe çiftlerinde ≥ 2 piksel, en uzun kenarda ≥ 20 piksel ve başlangıç oranında 1.20–15.0 arar. Uzun kenar adayları tepenin %75’ine kadar alınır. Başlangıç çıktı boyutu en az 20×10, en çok eksen başına kaynak boyutunun üç katıdır. `insetQuad` her köşeyi merkeze doğru kısa kenarın 0.15 katı kadar taşır. İçeri almadan sonra minimum boyut yeniden denetlenir. Kod yorumundaki %3.5 ifadesine karşın çağrının sayısal değeri 0.15’tir.

### Gerçek gövde, eksen ve kurtarma

1. `ResistorBodyDetector.detect` en az 64×64 karede köşe yamalarının (kısa kenarın 1/18’i, en az 3 piksel) Lab ortalamalarından arka plan kurar. Piksel farkı en büyük kanal farkıdır. Arka planın OpenCV L değeri > 185 ise eşik 20, diğer durumda 35’tir. Yaklaşık dikey 3×(h/18) açma ve yatay (w/12)×(h/25) kapatma uygular. Kontur alanı %2–80, sınır kutusu en az 0.22w×0.09h, eksen oranı 1.5–10 ve doluluk 0.35–1.10 olur. Alan × doluluk ile en yüksek aday seçilir. Siluet sütununda en az `max(4, ⌊0.40 × kutu yüksekliği⌋)` piksel aranır. Sütun açıklığı 0.20w’den küçükse sınır kutusu korunur. Diğer durumda yatay %2 ve dikey %4 kenar işlemleri 2–8 piksel aralığında uygulanır.
2. `ResistorRoiExtractor.extract` birincil kutuda 12×12 piksel, kareye göre alan 0.008–0.82, genişlik ≥ 0.10w ve yükseklik ≥ 0.07h ister. Yedek köşelerin kısa kenarı en az 2, oranı 1.5–10, sınırlayıcı alan oranı 0.015–0.50 olmalıdır. Yedek merkez her eksende görüntünün %12–88 içindedir. Seçilen kutu her yönde ilgili boyutun %60’ı veya karenin %3’ünden büyük olanıyla genişletilir.
3. `ResistorAxisAligner.align` gri 5×5 Gauss, Otsu ikilileştirme, köşe ortalamaları > 127 ise tersleme, 3×3 eliptik açma ve yaklaşık (w/12)×(h/30) dikdörtgen kapatma uygular. %7–90 alan ve 1.4–12 eksen oranındaki konturlardan en geniş alanı seçer. Uzun kenarın açısı (−90°, 90°] aralığına getirilir. Genişletilmiş tuvalde afin warp doğrusal örnekleme ve sınır tekrarı kullanır. Dönen dikdörtgen çevresinde en az üç piksel veya kısa giriş kenarının %4’ü kadar pay bırakılır. Genişlik ≥ 40 ise çıkarıcının istediği yan trim %15’tir. Sınır, en az 20 piksel görüntü ve ölçülen öznenin dışında dört piksel pay bırakır.
4. `ResistorSmallObjectRetry.extract` tam kare `NO_OBJECT` ve iki giriş kenarı da ≥ 128 ise sırayla %72 ve %56 merkez kırpmalarını dener. İlk başarıda ofsetleri kaynak koordinatlarına ekler. Son kurtarmada köşe medyanına göre Lab en büyük kanal farkı kullanılır. Köşe yaması kısa kenarın 1/24’ü (2–32), eşik L > 185 için 20, diğer durumda 30’dur. 3, 7, 13 piksel eliptik morfoloji ile ayrı adaylar aranır. Kontur alanı 90 piksel² ile görüntünün %80’i arasındadır, eksen ≥ 24, kalınlık ≥ 5, oran 1.6–12 ve doluluk ≥ 0.52’dir. Eksenin orta %84’ü boyunca 12–160 adım, kalınlığın −%18, 0 ve +%18 seviyelerinde taranır. Ardışık Lab farklarının mutlak toplamı ≥ 18 olan değişimler en az iki çizgide bir araya gelmelidir. En az iki değişim gerekir. Sıralamada `doluluk × min(değişim, 8)` kullanılır. Merkez farkı uzun eksende kısa uzunluğun %25’i ve enine küçük kalınlığın %45’i içinde ve eksen benzerliği > 0.94 ise iki öneri aynı gövde sayılır. Tek aday `BitmapShader` ile örneklenir, uzunluk ve kalınlığa her tarafta sırasıyla %4 ve %12, en az iki piksel pay eklenir.
5. `ResistorSmartRoiRefiner.refine` her boyutu ≥ 96 ve oranı ≤ 2.20 olan bulunan ROI’yi değerlendirir. En uzun analiz kenarı 480, Gauss çekirdeği kısa kenarın %8’i (tek sayı, 5–41). Lab renk uzaklığının yuvarlanmış histogramında eşik `max(27, P87)` olur. Kapatma %8.5 (5–41), açma %1.8 (3–9) ile yapılır. Alanı %1–52, oranı 1.70–8.50, kalınlığı ≥ 4, uzunluğu ≥ 0.30 × kısa görüntü kenarı ve merkezi iki eksende %16–84 içindeki en büyük aday kullanılır. Kalıntı açı mutlak 7°’den küçük ve mevcut oran > 1.4 ise ROI korunur. Döndürme sonrası hedef alan eksen uzunluğunun 1.12 ve gövde kalınlığının 1.50 katıdır. Kırpma her eksende hedefin ≥ %85’i, ayrıca en az 48×16, oran ≥ 1.75 ve yükseklik öncekinin %80’inden küçük olmalıdır.

### Laplasyen ve pozlama

`QualityChecker` keskinlikte 64 bit Laplasyen yanıtının standart sapmasının karesini kullanır. Gri değer ≤ 50 ise karanlık, > 245 ise parlama pikselidir. Sayılar toplam piksele bölünür. `ResistorQualityChecker` 80×32 ve üzeri ROI’de `(0.15w, 0.32h)` başlangıçlı `0.70w × 0.36h` merkez kesitini pozlamada kullanır. Daha küçük görselde ölçümlerin tamamı tam ROI’den alınır. Varsayılan `QualityRules` varyans < 80 için `BLUR`, karanlık > 0.45 için `UNDEREXPOSED`, parlama > 0.15 için `GLARE` ekler.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Aktarılan veri |
|---|---|---|---|
| [`MainActivity.kt`](../MainActivity.kt) | `CardFullFrameRoiExtractor.kt` veya `ResistorSmallObjectRetry.kt` | Mod seçimi ve K1 | `FrameInput` → `RoiOutcome` |
| `ResistorRoiExtractor.kt` | `ResistorBodyDetector.kt`, `CardBoundsDetector.kt`, `ResistorAxisAligner.kt` | Tespit, yedek köşe arama ve eksen hizalama | `Bitmap`, `Rect`, köşe noktaları, `ResistorAxisAligner.Result` |
| `CardRoiExtractor.kt` | `CardBoundsDetector.kt`, `CardPerspectiveNormalizer.kt` | Alternatif kart sınırı ve perspektif | `Bitmap` → `Rect`, `CardPerspectiveNormalizer.Result` |
| [`MainActivity.kt`](../MainActivity.kt) | `ResistorSmartRoiRefiner.kt`, kalite dosyaları, [bant analizi](../bands/README.md) | Başarılı K1 sonrası moda göre hazırlık | `NormalizedRoi`, `QualityMetrics`, `Set<RejectReason>`, `BandAnalysisResult` |
| [`ResFiPipeline.kt`](../pipeline/ResFiPipeline.kt) | [`RoiExtractor`](../contracts/Contracts.kt) | K1 uygulaması kurucuyla verilir | `FrameInput` → `RoiOutcome` |

Sonuç ve koordinat sözleşmeleri [`Contracts.kt`](../contracts/Contracts.kt) içindedir. Kaynak sınırları girdi bitmapine aittir. Bant aralıkları döndürülmüş veya perspektifi düzeltilmiş ROI’nin x koordinatlarını kullanır.

## Hata durumları ve sınırlamalar

Zemin rengi köşelerden tahmin edildiği için köşesi nesneyle örtülen veya zemini güçlü desenli görüntüler maske hatasına açıktır. Morfolojik adaylar nispi alan ve boyut eşiklerine tabidir. `MULTIPLE_OBJECTS` küçük gövde kurtarma yolunun bir sonucudur. Birincil çıkarıcı tespit ve hizalamayı `runCatching` ile sarar, küçük gövde kurtarma istisnasında ilk sonucu kullanır ve iyileştirici uygunsuz kırpmada mevcut ROI’ye döner. Ana ekranda kalite nedenleri görüntülenir, K2’ye geçiş K1’in bulunmuş olmasına bağlıdır. Kalite ölçüsü fiziksel bandın konumunu veya rengini belirlemez.

## Akış şeması

### K1 mod ayrımı

```mermaid
flowchart TD
    A(["K1 başlar"]) --> I["FrameInput ve tarama modu"]
    I --> B{"Kart modu mu?"}
    B -->|Evet| C["CardFullFrameRoiExtractor.extract"]
    B -->|Hayır| D["ResistorSmallObjectRetry.extract"]
    D --> E{"RoiOutcome.Found var mı?"}
    E -->|Evet| F["ResistorSmartRoiRefiner.refine"]
    E -->|Hayır| R["NO_OBJECT veya MULTIPLE_OBJECTS"]
    C --> G{"Perspektif ROI hazır mı?"}
    G -->|Hayır| H["NO_OBJECT"]
    G -->|Evet| J["QualityChecker.measure"]
    F --> K["ResistorQualityChecker.measure"]
    J --> Q["QualityRules.evaluate"]
    K --> Q
    Q --> X["NormalizedRoi ve kalite uyarıları"]
    X --> O(["K2'ye geç"])
    R --> N(["K1 sonlanır"])
    H --> N
```

### Kartta tam kareden homografiye

```mermaid
flowchart TD
    A(["Kart bitmap"]) --> B{"İki kenar da en az 80 piksel mi?"}
    B -->|Hayır| H["NO_OBJECT"]
    B -->|Evet| C["HSV, düz doku ve Canny maskeleri"]
    C --> D["findCandidates ve fractionInsidePolygon"]
    D --> E{"Puanlanabilir dörtgen var mı?"}
    E -->|Hayır| H
    E -->|Evet| F["En iyi köşeleri kaynak ölçeğine taşı"]
    F --> G["perspectiveWarp ve iç kırpma"]
    G --> K{"Warp geçerli mi?"}
    K -->|Evet| L["RoiOutcome.Found"]
    K -->|Hayır| H
    H --> Z(["K1 sonucu"])
    L --> Z
```

### Fiziksel dirençte eksen ve küçük nesne yedeği

```mermaid
flowchart TD
    A(["Fiziksel direnç karesi"]) --> B["ResistorBodyDetector.detect"]
    B --> C{"Birincil Rect geçerli mi?"}
    C -->|Evet| D["Kutuyu genişlet ve kırp"]
    C -->|Hayır| E["detectFallback ve kart köşeleri"]
    E --> F{"Yedek geometri geçerli mi?"}
    F -->|Evet| D
    F -->|Hayır| R["Temel sonuç NO_OBJECT"]
    D --> G["ResistorAxisAligner.align"]
    G --> H{"Hizalama var mı?"}
    H -->|Evet| J["subjectColumns ile sınırlı trim"]
    H -->|Hayır| R
    R --> K{"Kare en az 128 x 128 mi?"}
    K -->|Hayır| X["İlk NO_OBJECT"]
    K -->|Evet| L["Yüzde 72 ve 56 merkez denemeleri"]
    L --> M{"Merkezde başarı var mı?"}
    M -->|Evet| N["sourceBounds ofsetini ekle"]
    M -->|Hayır| P["SmallBodyRecoveryExtractor.extract"]
    P --> Q{"Tek küçük gövde var mı?"}
    Q -->|Evet| S["BitmapShader ile hizalanmış ROI"]
    Q -->|Hayır| T["NO_OBJECT veya MULTIPLE_OBJECTS"]
    J --> Y["Bulunan ROI"]
    N --> Y
    S --> Y
    Y --> Z(["K1 sonucu"])
    T --> Z
    X --> Z
```

### Kalite ölçümü ve uyarı üretimi

```mermaid
flowchart TD
    A(["Hizalanan ROI"]) --> B["QualityChecker.measure ve gri Laplasyen"]
    B --> C{"Fiziksel ROI en az 80 x 32 mi?"}
    C -->|Evet| D["ResistorQualityChecker.measure merkez pozlaması"]
    C -->|Hayır| E["Tam ROI pozlaması"]
    D --> F["QualityRules.evaluate"]
    E --> F
    F --> G{"Herhangi bir eşik aşıldı mı?"}
    G -->|Evet| H["BLUR, UNDEREXPOSED veya GLARE kümesi"]
    G -->|Hayır| I["Boş uyarı kümesi"]
    H --> Z(["Kalite sonucu"])
    I --> Z
```
