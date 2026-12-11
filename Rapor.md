# ResFi Android — Dönem proje raporu

## Özet

ResFi Android, kamera veya galeriden alınan tek bir fotoğraftan dört bantlı direnç kodunu okuyan Kotlin ve OpenCV uygulamasıdır. Temel ders çalışması, bilinen renk dizilerini taşıyan kâğıt kartlar üzerinde ilgi bölgesi tespiti, bant konumu, renk sınıflandırması ve kod çözümünü incelemektir. Fiziksel direnç modu, silindirik gövde, metal bacak, gölge ve parlama gibi farklı görüntü koşulları içeren ayrı bir geliştirme çalışmasıdır.

Uygulama her iki modda kabul edilen bir okumadan renk sırası, yön, Ω cinsinden direnç ve yüzde tolerans üretir. Yetersiz kanıt, anlamlı bir ret nedeni veya çözümlenmemiş sonuç olarak sunulur. Bu rapor kaynakta uygulanan yöntemleri, otomatik doğrulamayı, kullanıcı gözlemlerini ve planlanan etiketli deneyin ölçütlerini kapsar. Kart moduna ait 36 PDF, seçili fonksiyonel testleri belgeler. Bu arşivden genel doğruluk oranı hesaplanmamıştır.

## 1. Problem ve hedef

Kart üzerindeki dört renk bandını bulmak tek başına yeterli değildir. Dört kutu doğru şeritlere oturmalı, renkler doğru sıraya konmalı ve seçilen yön elektriksel kodla uyumlu olmalıdır. Yanlış bant veya renk bazen geçerli görünen başka bir direnç değerine dönüşebilir. Bu nedenle doğru okumalarla birlikte yanlış kabul, ret ve çalıştırma hataları ayrı izlenir.

| Kapsam | Hedef | Başarı kanıtı |
|---|---|---|
| Kart modu, temel ders hedefi | Perspektifi düzeltilmiş kartta dört bantlı kodu çözmek | Kart kimliği bazında ayrılmış gerçek fotoğraflarda etiketle eşleşen sıralı renkler, Ω ve tolerans |
| Fiziksel direnç, ek çalışma | Gövdeyi ve uçlarını korumak, şeritleri yerel yüzeyden doğrulamak | Temiz ROI, fiziksel şeritlerle eşleşen x aralıkları, renk adayları ve beklenen K3 sonucu |
| Belirsizlik ve negatif örnekler | Kanıtı eksik görüntülerde yanlış değer verme riskini ölçmek | Ret nedenleri, pozitiflerde yanlış kabul ve negatiflerde yanlış kabul oranı |

## 2. Sistem mimarisi ve yöntem

### 2.1. Fotoğraf girişi ve veri sözleşmesi

`MainActivity` sistem kamerası için `TakePicture` ve `FileProvider`, galeri için `GetContent` kullanır. `decodeSmallPreview` görüntüyü ikinin kuvvetleriyle örnekler ve desteklenen EXIF dönüşünü uygular. Uygulama Kotlin, Jetpack Compose ve OpenCV Android AAR ile çalışır. Mod seçimi K1, K2 ve K3'te kullanılacak yolu belirler. K2'nin HSV veya CIE Lab seçimi, mevcut ROI üzerinde yeniden analiz başlatır.

K1'in `NormalizedRoi` nesnesi hizalanmış bitmap'i, kaynak görüntü koordinatlarındaki sınırı ve açıyı taşır. K2'nin `BandObservation` aralığı bu hizalanmış görüntüde `[xStart, xEndExclusive)` biçimindedir. `ruleScore` 0–1 aralığında bir kural puanıdır. K3, konum ve renk kanıtını değerlendirerek `ReadResult.Accepted` veya `ReadResult.Rejected` döndürür. Kalite uyarıları arayüzde gösterilir ve geçerli bir ROI varsa K2 sürdürülebilir. [Sistem akışı](README.md) · [Kotlin sözleşmeleri](app/src/main/java/com/resfi/android/contracts/README.md)

```mermaid
flowchart TD
    A["Kamera veya galeri fotoğrafı"] --> B["decodeSmallPreview"]
    B --> C{"Kart modu mu?"}
    C -->|Evet| D["CardFullFrameRoiExtractor.extract"]
    C -->|Hayır| E["ResistorSmallObjectRetry.extract ve başarılıysa refine"]
    D --> F{"ROI bulundu mu?"}
    E --> F
    F -->|Hayır| G["K1 ret veya işlem mesajı"]
    F -->|Evet| H["QualityRules.evaluate ve ROI önizlemesi"]
    H --> I{"Kart modu mu?"}
    I -->|Evet| J["ProjectionBandAnalyzer.analyze"]
    I -->|Hayır| K["ResistorBandAnalyzerV4.analyze"]
    J --> L{"Bant gözlemi var mı?"}
    K --> L
    L -->|Hayır| M["K2 mesajı"]
    L -->|Evet| N["ResFiGeometryDecoder.decode"]
    N --> O{"Okuma kabul edildi mi?"}
    O -->|Evet| P["Renk sırası, yön, Ω ve tolerans"]
    O -->|Hayır| Q["K3 ret nedeni"]
```

### 2.2. K1 — İlgi bölgesi, hizalama ve kalite

| Mod | Yöntem | Seçim gerekçesi ve hata olasılığı |
|---|---|---|
| Kart | `CardFullFrameRoiExtractor` beyaz, krem, sıcak yüzey, düşük yerel varyans ve Canny maskelerinden dış konturlar çıkarır. Alan, en-boy oranı, dikdörtgensellik ve maske desteğiyle en iyi dörtgeni seçer. Köşeler kaynak ölçeğine taşınır ve homografi uygulanır. | Birden fazla maske, açık renk kartın farklı aydınlatmalarda aday olmasını sağlar. Dört köşeli perspektif düzeltmesi bantların sütunlar boyunca karşılaştırılabilmesini destekler. Kartla benzer zemin, eksik köşe veya güçlü perspektifte geçerli aday kaybolabilir. |
| Fiziksel direnç | `ResistorBodyDetector` köşe örneklerinden Lab zemin tahmini yapar, morfoloji ve kontur geometrisiyle gövde arar. `ResistorRoiExtractor` kırpmayı genişletir ve `ResistorAxisAligner` Otsu, kontur ve uzun eksenle hizalar. Son yan kırpma, ölçülen özne sınırının dışına bırakılan payla sınırlıdır. | Gövde açısının yataya alınması K2'nin x yönünde tarama yapmasını sağlar. Fazla kırpma uç bandı çıkarabilir. `ResistorSmallObjectRetry` uygun K1 retlerinde merkez kırpmalarını ve tam kare küçük gövde aramasını dener. Bulunan ROI, yalnız uygun geometri varsa `ResistorSmartRoiRefiner` ile iyileştirilir. |

Keskinlik, gri görüntüde Laplasyen yanıtının varyansıyla ölçülür. Gri değeri en çok 50 olan pikseller karanlık, 245'in üzerindekiler parlama oranına girer. Varsayılan kalite uyarıları varyans 80'in altında, karanlık oranı %45'in üzerinde veya parlama oranı %15'in üzerinde oluşur. Fiziksel dirençte yeterli boyuttaki ROI'nin merkezi, pozlama oranlarını ölçmek için kullanılır. [K1 ayrıntıları ve eşikler](app/src/main/java/com/resfi/android/roi/README.md)

### 2.3. K2 — Bant konumu ve renk

**Kartta sütun izdüşümü.** `ProjectionBandAnalyzer` 5×5 Gauss yumuşatması ve parlaklık kazancı sonrası ROI'nin y ekseninde %25–75 arasından Lab sütun ortalamaları alır. Sütun ile kart yüzeyi referansı arasındaki uzaklık `sqrt((0.6 ΔL)^2 + (1.2 Δa)^2 + (1.2 Δb)^2)` ile hesaplanır. Yumuşatılmış sinyal, P20 tabanı ile P90 güçlü sinyali arasındaki farka göre eşiklenir. Aralıklar, genişlik ve yüzey desteğiyle süzülür. Bant içinden seçilen özgün ve kazanç uygulanmış BGR örnekleri sınıflandırılır. Çelişen sonuçlar aday kümesi olarak taşınabilir.

**Fiziksel dirençte yerel yüzey.** `ResistorBandAnalyzerV4` izdüşüm ve Lab profillerinden taslak aralıklar alır. Nihai `ResistorBandSurface` önce iki metal bacak ve omuzla eksen kurmayı dener, yeterli geometri yoksa RGB silueti ve uygun Lab ipucunu değerlendirir. Her x için ölçülen gövdeye göre beş yükseklikte örnek alır. Bir aralığın merkezinin iki komşudan ayrılması, kenar kanıtı ve en az üç satırda tutarlılık aranır. Gövdenin tamamı tarandığı için dört taslak varken de uçta yeni şerit bulunabilir. Birleşme yalnız yakın parçaların pigment ve aradaki yüzey kanıtı uygun olduğunda denenir. Fiziksel olarak desteklenen beşinci şerit korunur.

**Renk yöntemleri.** HSV, renk tonu, doygunluk ve değer bileşenlerine açık eşikler uygular. CIE Lab yöntemi, örneğin sabit direnç renk referanslarına ağırlıklı uzaklığını puanlar. Her iki yöntemde yerel gövde rengiyle karşılaştırma ve belirsiz aday kümeleri kullanılabilir. Fiziksel yüzey önce satırlar arası pigment ve malzeme kanıtına bakar, gerektiğinde seçili renk yönteminden görüş alır. Dolayısıyla fiziksel HSV–Lab karşılaştırmasında bazı örneklerde aynı erken pigment kararı beklenebilir. Nötr doygun yansıma örnekleri çıkarılır. Altını tekil kabul eden doku dalı, en az üç sıcak satır ile bant içi dokunun iki yanındaki seramiğe göre güçlü olmasını ister. [Bant analizi](app/src/main/java/com/resfi/android/bands/README.md) · [Renk sınıflandırması](app/src/main/java/com/resfi/android/colors/README.md)

### 2.4. K3 — Geometri, yön ve elektriksel hesap

`BandGeometryValidator` aralıkları x konumuna göre sıralar ve genişlik, kenar payı ve örtüşmeyi denetler. Fiziksel gözlem varsa ham listede tam dört fiziksel bant gerekir. Böylece dar ama gerçek bir beşinci bandı atarak başka bir kod okuma riski azaltılır. Dört aralığın her birinde tek renk kalması gerekir. Arayüzde kullanıcı seçim yaparsa yalnız ilgili gözlemin mevcut aday kümesinden seçebilir. Otomatik ve kullanıcı seçimiyle üretilen sonuçlar deneyde farklı sütunlarda kaydedilir.

Kod iki yönde değerlendirilir. Kartta geçerli iki yön arasındaki karar, soldaki ve sağdaki bant boşluklarının farkından yararlanır. Fiziksel yolda güçlü boşluk ipucu, farkın ROI genişliğinin %2'sini aşmasını ve büyük uç aralığının diğer uç ile orta aralığın en büyüğünün en az 1,5 katı olmasını ister. Kod veya yön çözülemezse `BAND_COUNT`, `COLOR_AMBIGUOUS`, `DIRECTION_AMBIGUOUS`, `INVALID_CODE` veya `UNSUPPORTED_CODE` gibi nedenler tanıyı destekler.

İlk iki renk `d1` ve `d2` basamaklarını, üçüncüsü çarpanı, dördüncüsü toleransı belirler. Formül `R = (10 × d1 + d2) × çarpan` biçimindedir. Fiziksel olarak doğrulanmış örnekte kahverengi–siyah–turuncu–altın dizisi `(10 × 1 + 0) × 1000 = 10.000 Ω` ve `±%5` üretir. Yatay aynada görüntüdeki renk sırası tersine döner, elektriksel sıra aynı kalır. Bu örnek, herhangi bir çekimin otomatik başarı kaydı yerine referans sağlar. [Geometri](app/src/main/java/com/resfi/android/geometry/README.md) · [Decoder ve renk tabloları](app/src/main/java/com/resfi/android/decoder/README.md)

## 3. Veri ve deney tasarımı

### 3.1. Kart veri seti

Ders hedefi, yön işaretli 10 farklı dört bantlı kartın her birini altı çekim koşulunda fotoğraflamaktır. Toplam 60 pozitif görüntünün 42'si yedi geliştirme kartından, 18'i üç final kartından gelir. Bölme `card_id` ile yapılır. Aynı kartın benzer görüntüleri tek kümede kalır. Final kartları eşik ayarında kullanılmaz ve ayrı çekim oturumunda kaydedilir. Başlangıç hedefi 10 gerçek çekimle etiket ve çekim protokolünü denemektir.

Her kare için kimlik, oturum, ışık, açı ve zemin yazılır. Dört renk elektriksel okuma sırasıyla etiketlenir. Beklenen Ω ve tolerans hesaplanır, ikinci ekip üyesi `reviewed_by` alanıyla doğrular. Boş sahne, kart dışı renkli nesne ve geçerli dört bant içermeyen örnekler ayrı negatif kümede saklanır. [Veri planı](data/README.md) · [CSV etiket şablonu](data/labels-template.csv)

### 3.2. Eşleştirilmiş HSV–Lab deneyi

| Deney bileşeni | Uygulama |
|---|---|
| Yöntem karşılaştırması | Her görüntünün aynı hizalanmış ROI'si iki renk yöntemiyle çalıştırılır. Aynı görüntü kimliği iki sonuç satırını eşler. |
| Koşul karşılaştırması | Işık ve çekim açısı etiketlenir. Aynı kartın kontrollü çekimleri karşılaştırılır. Merkez dışı konum, gölge veya desenli arka plan ek koşul olarak ayrı kaydedilebilir. |
| Sonuç kaydı | K1 sonucu ve ROI boyutu, K2 x aralıkları ve renk kümeleri, K3 yönü, Ω, tolerans ve ret nedeni kaydedilir. Kullanıcı seçimi ayrı sütundur. |
| Final değerlendirme | Ayar geliştirme kümesinde tamamlanır. Final kümesinde iki yöntem aynı fotoğraflarla çalıştırılır, ham sayılar ve oranlar her yöntem ve koşul için gösterilir. |
| Fiziksel direnç doğrulaması | Temiz fotoğraf ve varsa K1 ROI'si kullanılır. 10 kΩ referansı ile aynası, kaçan uç bant örnekleri ve daha önce doğru çalışan doğrulanmış örnekler ayrı izlenir. Etiketlenmemiş bir fotoğrafta x konumu incelenebilir. |

Teşhis için K2 kutuları kaynak bitmap'in kopyasına çizilir. Ekran görüntüsündeki turkuaz kenarlar bant örneğine karışabileceğinden deney girdisi özgün görüntü ya da temiz ROI olmalıdır. Fotoğraf tekrarı, `ResistorPhotoReplayTest` üzerinden Android `Bitmap` ve OpenCV kullanır. MediaStore kimliklerini alır, temiz ROI ile işaretli kopyaları ayrı PNG olarak yazar ve iki yöntemin sonuçlarını `ResFiPhotoReplay` loguna kaydeder. [Android test ve fotoğraf tekrarı](app/src/androidTest/java/com/resfi/android/bands/README.md)

## 4. Ölçütler ve doğrulama durumu

### 4.1. Sayısal değerlendirme

`MetricsEvaluator` pozitif örnekleri doğru kabul (`C`), yanlış kabul (`W`), ret (`R`) ve işleme hatası (`E`) olarak sayar. `N = C + W + R + E`. Doğru kabul için renklerin elektriksel sırası birebir eşleşmeli ve Ω ile tolerans farklarının her biri `0.001` altında olmalıdır. Negatif örneklerde hatasız bir `Accepted` yanlış kabuldür. Payda sıfırsa ilgili oran `null` olur.

| Ölçüt | Formül | Okuma |
|---|---|---|
| Tam kod doğruluğu | `C/N` | Tüm pozitif görüntüler içinde eksiksiz doğru okumalar |
| Yanlış kabul oranı | `W/N` | Pozitif görüntülerde üretilen yanlış sonuçların oranı |
| Ret oranı | `R/N` | Sonucu gerekçeli olarak reddedilen pozitifler |
| İşleme hatası oranı | `E/N` | Ham hata sayısından rapor aşamasında türetilebilir |
| Kapsama | `(C+W)/N` | Uygulamanın sayısal sonuç verdiği pozitiflerin oranı |
| Kabul edilenlerde doğruluk | `C/(C+W)` | Verilen sayısal sonuçlar içinde doğru olanlar |
| Negatif yanlış kabul | `Negatif yanlış kabul / negatif toplam` | Geçerli hedef içermeyen kareden değer üretme sıklığı |

Değerlendirici `EvaluationSample` listesi alır. Uygulama arayüzünde veya CSV üzerinden otomatik deney yürütme hattı bulunmadığı için eşleştirilmiş kayıtların bu listeye dönüştürülmesi deney adımıdır. [Değerlendirme kaynak kodu ve kararları](app/src/main/java/com/resfi/android/evaluation/README.md)

### 4.2. Mevcut kanıt

| Kanıt düzeyi | Kapsam | Durum |
|---|---|---|
| Android debug derleme | `:app:assembleDebug` | Rapor güncellemesi sırasında Gradle görevi başarıyla tamamlandı. |
| JVM birim testi | `:app:testDebugUnitTest` | Rapor güncellemesi sırasında Gradle görevi başarıyla tamamlandı. |
| Sentetik Android/OpenCV | `ResistorOpenCvTest` içinde K1 uç koruması, aynalanmış referans, kaçan uç aday, ince beşinci bant, metal belirsizliği ve pigmentli tolerans | Senaryolar kaynakta tanımlı. Bu rapor güncellemesinde cihazda koşturulmadı. |
| Cihaz fotoğrafı | `ResistorPhotoReplayTest` ile özgün MediaStore kareleri | Tekrar mekanizması mevcut. Etiketli koşum çıktısı bu rapora eklenmedi. |
| Kart modu fonksiyonel rapor arşivi | Görünür bantlardan belirlenen 10 nominal değer ve nominal değeri belirsiz bir girdi | 36 PDF incelendi. Test bazındaki gözlemler Bölüm 4.3’te özetlenmiştir. |
| Gerçek kart final deneyi | 18 ayrılmış fotoğrafta HSV ve Lab karşılaştırması | Ölçüm bekliyor. Depoda doldurulmuş etiket veya sonuç bulunmuyor. |
| Gerçek direnç kullanıcı gözlemi | Kamera ve emülatörde bazı görüntülerde eksik/fazla bant ile hatalı renk bildirimi | Nitel gözlem. Fotoğraf başına temiz ROI, etiket ve K3 kaydı olmadan oran hesaplanamaz. |

**Sentetik test beklentisi.** 10 kΩ referansında girdi yönü doğrudan ve ters çalıştırılır. Metal adayının belirsiz kalması otomatik okumada `COLOR_AMBIGUOUS` beklentisidir. Testin altını doğrulayıp tekilleştirmesinden sonra 10.000 Ω ve %5 beklenir. Ayrı bir sentetik testte iki piksellik gerçek beşinci şerit fiziksel gözlem olarak korunur ve K3'te `BAND_COUNT` beklenir. Bu beklentiler fotoğraf setindeki doğruluk yüzdesini temsil etmez. [JVM senaryoları](app/src/test/README.md) · [Android/OpenCV senaryoları](app/src/androidTest/java/com/resfi/android/bands/README.md)

### 4.3. Kart modu fonksiyonel test sonuçları

Arşivdeki 36 PDF’nin kaynak ve ROI görüntüleri, K2 bant adayları ve K3 çıktıları incelendi. Nominal değer kart görselindeki bant kodundan belirlendi, okunan değer ise K3 çıktısından alındı. Aşağıdaki sayılar PDF dosyalarının dağılımını gösterir. [Test arşivi ve rapor bağlantıları](results/README.md)

| Nominal değer | PDF sayısı | K3 çıktısı |
|---|---:|---|
| 100 Ω | 2 | 100 Ω |
| 330 Ω | 1 | 330 Ω |
| 560 Ω | 6 | 560 Ω |
| 680 Ω | 2 | 680 Ω |
| 1 kΩ | 4 | Üç PDF’de 1 kΩ, bir PDF’de renk belirsizliği nedeniyle ret |
| 4,7 kΩ | 2 | 4,7 kΩ |
| 5,6 kΩ | 10 | 5,6 kΩ |
| 10 kΩ | 4 | 10 kΩ |
| 22 kΩ | 3 | 22 kΩ |
| 910 kΩ | 1 | 910 kΩ, girdi sayısal çizim |
| Belirlenemedi | 1 | Kart bölgesi ve direnç sonucu oluşmadı |

Sayısal sonuç üreten PDF’lerde K3 değeri görsel bant koduyla uyumluydu. Bazı raporlarda K2 ek bant ya da birden fazla renk adayı gösterdi ve bazı okumalar kullanıcı seçimiyle tamamlandı. Arşivde açık ve koyu arka planlar, dokulu yüzeyler, gölgeler ve düzensiz aydınlatma görüldü. Aydınlatma sınıfları görsel değerlendirmeye dayanır. Işık şiddeti, çekim mesafesi ve kamera modeli doğrulanamadı.

Arşiv seçili örnekleri ve yinelenen rapor dosyalarını içerir. PDF sayısı bağımsız deneme sayısını göstermez. Bu arşivden başarı, doğruluk veya hata oranı çıkarılamaz ve HSV ile CIE Lab arasında istatistiksel karşılaştırma yapılamaz.

## 5. Hata analizi ve sınırlılıklar

| Gözlenen belirti | İncelenecek kanıt | Yorum sınırı |
|---|---|---|
| `NO_OBJECT` veya uçların kesilmesi | Kaynak görüntü, ilk kutu, hizalı ROI, son açı, gövdenin iki ucunun görünürlüğü | Gövde K2'ye tam ulaşıyorsa hata incelemesi bant konumu ve renge kaydırılır. |
| Dört kutu görünmesine rağmen yanlış yerde bant | Temiz ROI üzerinde referans aralıklar ve K2 `[başlangıç, bitiş)` aralıkları | Aday sayısı, fiziksel eşleşmeyi tek başına göstermez. |
| Eksik uç şeridi veya fazla aday | Uç seramik bölgesi, satırlar arası kenar kanıtı ve iki yan kontrastı | Kaybolan fiziksel şerit, gölge veya aynı şeridin iki parçaya ayrılması ayrı etiketlenir. |
| Siyah–kahverengi, kırmızı–turuncu veya altın karışması | Bant çekirdeği, komşu seramik, farklı yükseklikler, parlama ve aday kümeleri | Renk metrikleri için fiziksel etiket gerekir. Altın belirsizliğinde ret veya aday seçimi kaydedilir. |
| Geçerli fakat yanlış Ω ya da yön | Görüntü sırası, bant boşlukları, seçilen elektriksel sıra ve doğrulanmış referans | Pozitif örnekte yanlış kabul olarak sayılır. |

`minGapRatio` yapılandırmada tanımlıdır, geçerli geometri denetimi ise negatif örtüşme karşılaştırmasını kullanır. Ayrıca alternatif `CardPerspectiveNormalizer` çağrısındaki `insetRatio=0.15` yanındaki yüzde yorumuyla uyuşmaz. Ana kart yolu ayrı `CardFullFrameRoiExtractor` üzerinden çalışır. Bunlar kaynak incelemesinde kaydedilen noktalardır. Kart final veri seti, fiziksel cihazlar arası değişkenlik ve uzun çalışma süresi performansı için ayrı ölçüm gerekir. [Geometri kaynak kodu](app/src/main/java/com/resfi/android/geometry/BandGeometryValidator.kt) · [Alternatif kart hizalaması](app/src/main/java/com/resfi/android/roi/CardPerspectiveNormalizer.kt)

## 6. Bireysel katkı ve çalışma kayıtları

| Alan | Teknik sorumluluk | Mevcut kayıt |
|---|---|---|
| K1 | Android fotoğraf girişi, kart ve fiziksel ROI, hizalama ve entegrasyon | Öğrenci kaydında kart perspektifi için PR #3 ve fiziksel ROI için PR #5 yer alıyor. |
| K2 | Bant aralığı, HSV/Lab, fiziksel yüzey ve renk belirsizliği | Oturum kayıtlarında renk dönüşümü ve birim test çalışması bulunuyor. Kişisel PR eşlemesi öğrenci tarafından kesinleştirilecek. |
| K3 | Bant geometrisi, yön, elektriksel kod ve metrikler | Kaynak ve testler mevcut. Katkı sahibi, PR kimliği ve inceleyen kişi öğrenci tarafından doldurulacak. |

PR ve gözlem ayrıntıları öğrenci kayıtlarına dayanıyor. Bireysel teslim için isimler, özgün değişiklikler, inceleyen kişi ve test kanıtı ilgili katkı satırına eklenmelidir. [Ekip kuralları](docs/TEAM_RULES.md) · [Oturum kayıtları](YapayZeka.md)

## 7. Yöntem kaynakları

1. Nobuyuki Otsu, 1979. *A Threshold Selection Method from Gray-Level Histograms*. Gri histogramından eşik seçimi, fiziksel ROI eksen hizalamasında kullanılan Otsu adımının temelidir. [IEEE](https://ieeexplore.ieee.org/abstract/document/4310076/authors)
2. John Canny, 1986. *A Computational Approach to Edge Detection*. Kenar tespiti çalışması, kart ROI'sinin Canny destekli aday koluna yöntem temeli sağlar. [IEEE](https://ieeexplore.ieee.org/abstract/document/4767851/authors)
3. Satoshi Suzuki ve Keiichi Abe, 1985. *Topological Structural Analysis of Digitized Binary Images by Border Following*. İkili görüntüde dış sınırların çıkarılmasının temelini açıklar. ResFi'de konturların karta veya gövdeye ait olup olmadığı ayrıca geometrik kurallarla değerlendirilir. [Makale](https://www2.ipcku.kansai-u.ac.jp/`yasumuro/M_InfoMedia/paper/Suzuki85.pdf)
4. OpenCV, *Color conversions*. HSV ve CIE Lab dönüşümlerinin kanal, ölçek ve renk modeli tanımlarını açıklar. Renk sınıflarının eşikleri ve referans noktaları ResFi kaynak kodunda tanımlıdır. [OpenCV](https://docs.opencv.org/4.x/de/d25/imgproc_color_conversions.html)
5. OpenCV, *Geometric Image Transformations*. Homografi ve afin dönüşüm arayüzleri, düz kartın perspektif düzeltmesi ile direnç gövdesinin eksen hizalamasındaki farklı işlemleri açıklar. [OpenCV](https://docs.opencv.org/4.x/da/d54/group__imgproc__transform.html)

Bu kaynaklar rapordaki yöntemlerin dayanağını açıklar. Öğrencilerin kaynak okuma ve literatür karşılaştırma kaydı ayrı tutulur. [Literatür kayıt şablonu](Literatur.md)

## 8. Sonuç

Kart ve fiziksel direnç için ayrı K1–K2 yolları aynı dört bant sözleşmesiyle K3'e bağlanıyor. Uygulama konum, renk ve yön belirsizliğini ölçülebilir ara çıktılarla taşıyor. Kart modu PDF arşivi, farklı bant kodlarında nominal değerle uyumlu okumaların yanı sıra renk belirsizliği nedeniyle reddedilen ve kart bölgesi oluşmayan girdileri de belgeliyor. Bir sonraki deneysel ölçüt, kart final kümesinde aynı fotoğrafların HSV ve Lab ile eşleştirilmiş karşılaştırmasıdır. Fiziksel direnç için bağımsız etiketli örneklem, temiz ROI ve bant aralıklarıyla eksik şerit, yanlış renk ve yanlış kabulün hangi aşamada oluştuğunu gösterecektir.
