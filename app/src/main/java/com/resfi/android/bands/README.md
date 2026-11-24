# Bant konumu, yüzey kanıtı ve renk örnekleme

## Klasörün amacı

K2, hizalanmış `NormalizedRoi` üzerinde x bant aralıklarını ve renk adaylarını çıkarır. Kart yolu doğrudan sütun izdüşümü kullanır. Fiziksel direnç yolu aynı izdüşümü başka taslaklarla birlikte aday konumu için kullanır ve sonuçları gerçek gövde yüzeyinde yeniden ölçer. x aralıkları `[xStart, xEndExclusive)` biçiminde görüntüde soldan sağa raporlanır. Elektriksel okuma yönü [K3](../decoder/README.md) tarafından belirlenir.

## Dosya ve sınıf açıklamaları

| Dosya ve tipler | Önemli fonksiyonlar, girdi ve çıktı |
|---|---|
| [`ProjectionBandAnalyzer.kt`](ProjectionBandAnalyzer.kt) · `ProjectionBandAnalyzer`, `BodySpan` | `analyze` bitmapten Lab sütun profili kurar. `estimateBrightnessGain` parlaklık düzeltmesini, `detectBodySpan` ve `detectBodyFromEdgeColors` gövde aralığını, `estimateSubstrateLab` ve `estimateSubstrateBgr` yüzey referanslarını hesaplar. `adaptiveBandThreshold` ile `extractBandIntervals` x aralıklarını çıkarır. `keepInterval` kenar filtrelemesini, `selectColorMatch` özgün ve düzeltilmiş örneklerin renk uzlaşmasını yapar. Küçük giriş veya kuvvetsiz profil boş liste döndürür. |
| [`ResistorBandAnalyzer.kt`](ResistorBandAnalyzer.kt) · `ResistorBandAnalyzer`, `Span` | `analyze` izdüşüm taslağına sıcak yüzey ve parlaklık kontrastından gövde sınırı uygular. `detectWarmBody`, `detectContrastBody` ve `chooseBody` gövdeyi daraltabilir. `findWeakEndBand` ancak üç iç aday varken bir uç metal adayını kanıtla eklemeyi dener. Sonuç V4'e öneri sağlar. |
| [`ResistorBandAnalyzerV4.kt`](ResistorBandAnalyzerV4.kt) · `ResistorBandAnalyzerV4`, `Proposal`, `LegacyProposals` ve dört dahili denetleyici | `propose` V3'ten başlayıp `analyzeV41` ile geometrik olarak makul bir taslak arar. `ResistorCenterLabFallback.enhance` gerektiğinde iki Lab profilini dener. `ResistorColorEvidenceVerifier.verify` ayrı yükseklik oylarını, `LocalBandCheck.review` komşu renk ve beşli taslakları, `ResistorSurfaceCheck.review` sütun yüzeyi ve sıcak renk aramasını işler. `analyze` bütün öneri aralıklarını ve varsa yüzey ipucunu fiziksel doğrulayıcıya verir. Çıktı yalnız doğrulayıcının `BandObservation` listesidir. |
| [`ResistorBandSurface.kt`](ResistorBandSurface.kt) · `ResistorBandSurface`, `Result`, `Hint`, `Surface`, `Stripe`, `Rgb`, `Texture` | `analyze` ARGB piksel dizisi, boyutlar, öneri listesi ve isteğe bağlı Lab ipucundan `Result(body, bands)` döner. `outlinedSurface` ve `findSurface` bacak geometrisi bulunmadığında gövde siluetini bulur. `findEdges`, yerel `verify`, `measureTexture`, `classify` ve `pigmentEvidence` sırasıyla sınırı, fiziksel şeridi, dokuyu ve renk adayını ölçer. Kısa giriş veya yok gövde boş liste üretir. |
| [`ResistorLeadSurface.kt`](ResistorLeadSurface.kt) · `ResistorLeadSurface`, `Geometry`, `Ridge`, `Axis`, `Fit`, `Edge` | `estimate` iki yandaki metal bacak sırtlarını ve üst/alt omuz sınırını arar. `fitAxis` karşılıklı gözlemlerden ortak eksen seçer. `Geometry.center(x)` sütun merkezini verir. Yetersiz veya tutarsız iki yan kanıtında `null` dönülür, yüzey çıkarımı piksel siluetine geçer. |

## Algoritmaların çalışma mantığı

### Kart ve taslakların Lab izdüşümü

1. `ProjectionBandAnalyzer.analyze` için minimum 20×16'dır. RGBA → BGR, 5×5 Gauss ve y ekseninde %25–75 örnekleme uygulanır. Merkez x %20–80 bölgesinin en büyük ortalama BGR kanalı `V` ise kazanç `clamp(175 / max(45, V), 1, 2.2)` olur. Kazançlı görüntü OpenCV Lab'e çevrilir ve sütun ortalaması alınır. Uzaklık `sqrt((0.6 ΔL)² + (1.2 Δa)² + (1.2 Δb)²)`.
2. `detectBodySpan` her sütunu y %10 ve %90'a göre ölçer, küçük uzaklığı yedi sütunluk hareketli ortalamaya verir. P70 < 18 veya P70 − P4 < 12 ise bu yol bırakılır. Eşik `max(12, P4 + 0.35 × (P70 − P4))`. %12 genişlik veya en az dört piksele kadar boşluk doldurulur. Adayın merkez sütunu kapsaması, iki yanda `max(4, ⌊0.008w⌋)` boşluk bırakması ve sütunlarının en az %55'inin eşik üstü olması gerekir. `analyze` bu yolu ancak aralık toplam genişliğin en az %55'i ise kullanır. Yedek yol kenar şeritlerinin Lab medyanlarını orta %22–78 ile karşılaştırır ve fark ≥ 26, üst/alt kenar uyumu < 22, art arda üç sütunda `max(16, 0.38 × fark)` üstü değişim arar. Yedek gövde en az %48 genişlikte ve merkezden geçmelidir.
3. Yüzey Lab medyanı gövde en az %60 genişse küçük bir iç payla gövdeden, diğer durumda x %15–85'ten gelir. Her sütunun yüzeyden farkı `[1, 2, 1] / 4` çekirdeğiyle yumuşatılır. Tepe < 9 ise liste boştur. Bant eşiği `max(9, P20 + max(6, (P90 − P20) × clamp(0.45 × profileThresholdRatio, 0.12, 0.24)))`, varsayılan oran 0.35'tir. Aralık genişliği `max(2, ⌊0.015w⌋)` ile `max(minWidth, ⌊0.25w⌋)` arasındadır. Gövde ile en az %45 kesişen aralık tutulur. Dışarıda kalan adayın renk medyanı ilgili kenardan 20'den fazla farklıysa o da tutulabilir.
4. Renk için x yönünde çeyrek iç pay (en az bir piksel) bırakılır, Lab karşıtlığı yüksek sütunların yaklaşık %60'ı seçilir. Özgün ve kazançlı BGR ortalamaları sınıflandırılır. Yüzey BGR tahmini, Lab referansına uzaklığı < 13 olan ve bant aralıklarına üç pikselden yakın olmayan en az altı sütundan gelir. Doku, özgün kesitte üç BGR standart sapmasının ortalamasıdır. Kazanç < 1.05, siyah adayın kanal yayılımı < 14 veya kahverengi/siyah/metal tek aday skoru ≥ 0.78 gibi koşullarda özgün sonuç korunur. İki sonuç ortak renge sahipse düzeltilmiş skor 0.10'dan fazla iyileştiğinde kullanılır. Çelişen kümeler birleşir, skor en küçük skorun 0.75 katıdır. Aday boş değilse gözlem skoru `clamp(0.8 × skor + 0.2, 0, 1)` olur.

### Gerçek dirençte taslak üretimi

| Aşama | Gerçekte uygulanan karar |
|---|---|
| `ResistorBandAnalyzer.analyze` | Dörtten fazla izdüşüm adayı varsa ilk süzgeç `max(2, ⌊0.008w⌋)` piksel kenar temaslı kutuları çıkarır. w < 100, h < 30 veya dört özgün adayın tamamı `max(3, ⌊0.015w⌋)` iç payda ise taslağı doğrudan döndürür. Sıcak yüzeyde y %34–66 satırlarının çoğunda H 12–45, S 10–180, V ≥ 65 aranır. Kontrast yedeği merkez tepe kanal ortalaması ≥ 85 ve üst/alt referanstan fark ≥ 23 ister. İç gövde kenar payı `max(8, ⌊0.04w⌋)`. Aday merkezinin içeride olması ve genişliğinin en az %65'inin kesişmesi gerekir. |
| `findWeakEndBand` | Üç iç aday kalırsa y %30–70'te Lab farkı ve doku profili kurar. Bilinen bantları `max(5, ⌊0.015w⌋)` payla örnekten ayırır. En az %25 temiz gövde, `max(16, P55 + 7)` profil eşiği, `max(5, ⌊0.018w⌋)` ile `max(minBandWidth + 1, ⌊0.16w⌋)` arası bant, uç konum, Lab doku farkı ≥ 9 ve BGR dokusu ≥ 14 aranır. Altın/gümüş kanıtı olan aday tekse eklenir. |
| `analyzeV41` ve `plausibleFour` | Makul dört taslak doğrudan sonraki adıma gider. w < 100 veya h < 40 ise ek izdüşüm denenmez. Aksi halde tam ROI eşik oranları 0.24, 0.40, 0.58, y %20–80 merkezi, fazla adayda %5.5 yan kesit ve şüpheli kenar kesitleri kullanılır. Bir kutu `max(2, round(0.01w))` kenar payına temas ederse veya 0.18w'den genişse şüphelidir. Makul dörtte her genişlik ≥ `max(2, round(0.009w))`, aday renkleri dolu, örtüşme daha dar bandın en çok %20'si ve komşu merkez farkı ≥ 0.025w olmalıdır. Uçlardan en az birinde altın, gümüş, kahverengi veya kırmızı adayı olmalıdır. |
| `quality` ve `samePositions` | Taslak puanı `0.84 × ortalamaSkor + 0.035 × tekilSayısı + kapsamaBonusu − kenarCezası`. Kapsama %20–90 ise bonus 0.05, aralık uçta bir piksele değerse ceza 0.14. En iyi puan, ilk taslak dörtten fazlaysa ≥ 0.74, diğer durumda ≥ 0.77 olur. En az iki taslak merkezlerde `max(4, 0.035w)` yakın olmalı veya en iyi taslak 0.13 önde olmalıdır. Başarısızlıkta kenarı şüpheli adaylardan arındırılmış başlangıç listesi kullanılır. |
| `ResistorCenterLabFallback.enhance` | `isStableFour` en az 60 px genişlikte dört dolu aday, genişlik `max(3, round(0.009w))` ile 0.18w arası, uç payı `max(2, round(0.01w))` ve örtüşme en çok 0.005w ister. Kararlı taslak veya 90×32 altı ROI Lab denemelerini atlar. `detectByBodyMaskProfile` üst ve alt dış satırlara göre ağırlıklı Lab farkı ≥ 16.5 olan ve orta bölgeyi geçen en az `max(6, round(0.16h))` yüksekliği arar. Gövde içi sütun medyanı ve doku ile `clamp(P30 + 8.5, 17.5, 31)` eşikli profil kurar. Güvenilir örneklerle aralıklar çıkınca sayı dört olmasa da `Hint` ile gövde üstü, altı ve aralıkları bildirilir. `detectByCenterLabProfile` y %37–63 medyanından ayrı profil kurar, üçgensel yumuşatıp `clamp(P30 + 9, 18, 26)` eşikler. Taslağı değiştirmek için her iki yolda dört makul aralık ve en az üç renkli aday gerekir. |
| `ResistorColorEvidenceVerifier.verify` | 60×30 ve üstünde, ana örneğe ek y %28–40, %43–56 ve %59–71 medyanlarını ölçer. İki satır grubunun aynı oyu uzlaşmadır. Güçlü pigment kanıtında tekil seçim yapılabilir, belirsizlikte eski adaylar ile yeni görüşler birleştirilir. Değişen taslak skorunu tekilde en çok 0.78, çokluda 0.55 tutar. |
| `LocalBandCheck.review` | Dört kutunun en az ikisi tekil kahverengiyse üç yükseklikte iki yerel komşuya göre düz ve karanlık adayları karşılaştırır. Beşte iç aday ancak tekil şüpheliyse çıkarılabilir. İncelenen aday genişliği diğerlerinin tipik genişliğinin ≤ %70'i, diğerlerinin kontrast tabanı ≥ 30, aday ortanca kontrastı `min(38, 0.55 × taban)` altında ve en zayıf satır < 20 olmalıdır. Renk kuşkusu puanı en çok 0.55 yapabilir. |
| `ResistorSurfaceCheck.review` | 64×20 ve üzerinde sütun gövde yüksekliğinin P90'ı ile `max(8, ⌊0.46 × P90⌋)` örnek sınırı kurar. Taslakların iç örneklerini ve gerektiğinde komşu yüzey kesişimini kullanır. Sıcak taslak taraması üç satırın ikisinde `R > 1.65G`, `R > 1.65B`, `R − G > 47` ve komşulardan fark ister. Ek taslak bulunduğunda tekil zayıf kutu çıkarılabilir. Bu renk odaklı arama son fiziksel aramadan ayrıdır. |

`propose` başlangıç, kurtarma, yerel denetim ve son taslakların birleşiminde aynı x çiftini bir kez tutar. Önceki aşamada çıkarılan bir x aralığı bu birleşimde yeniden sınanabilir. Fiziksel sonuçta yer alması için yüzey kanıtı gerekir. Taslak renk adayları nihai bant rengini belirlemez.

### Fiziksel yüzeyi bulma

- `ResistorLeadSurface.estimate` minimum 64×22 ister. Metal sırt için maksimum RGB ≥ 85, minimum/maksimum ≥ 0.64 ve komşu y seviyelerine göre pozitif gri karşıtlık kullanılır. Komşu uzaklığı `round(0.09h)` (3–10 piksel). Dış x bölgeleri %7–33 ve %67–93, örnek adımı `max(1, round(w / 72))`. `fitAxis` karşılıklı sırt çiftlerinden eğim mutlak ≤ 0.31, sapma ≤ `max(2.5, 0.035h)`, her yanda en az dört ve gözlemlerin %42'si kadar destek arar. Destek toplamında bir sırt en çok 45 puan verir. Kazanan noktalarla en küçük kareler doğrusu hesaplanır, beş sütunluk komşuluğun üçünde karşıtlık > 10 olan yerler bacak desteği olur.
- Bacak iç uçları taranırken boşluk payı `max(4, round(0.11h))`, iki bacak arasındaki açıklık en az `max(18, ⌊h/2⌋)` ve en çok 0.72w. Üst/alt omuz, fark pencereleri üzerinde ağırlıklı gri ve renk bileşenlerinin normu ile aranır. Eksen uzaklığı sınırları `max(7, ⌊0.095h⌋)` ile `⌊0.52h⌋`. İki omuz uzaklığı arasındaki fark toplamın %23'ünü, kalınlık bacak açıklığının %78'ini geçemez. Kenarların her biri ≥ 10, toplam ≥ 26 olmalıdır. İkisi de ≥ 24 ise omuz aramasında kalınlığın %42'si yatay yayılım ve %14'ü dikey sapma payı kullanılır. Son gövde kalınlıktan kısa veya 0.80w'den genişse reddedilir.
- Bacak ekseni bulunamazsa `findSurface` her x için üst/alt arka planla iki renk uzaklığı > 12 olan en uzun dikey koşuyu çıkarır. Sıkı koşu, havuzlanmış arka plana uzaklığı > 16 olan koşunun %72'sinden azsa ve ikinci koşu merkezle kesişip yüksekliğin %90'ından küçükse ikinci kabul edilebilir. Sütun yüksekliği alt sınırı `max(7, round(0.53 × P85))`. Kısa boşluklar `max(3, round(0.11w))` içinde, uç merkez farkı ≤ 0.20 × P85 ve yükseklik farkı ≤ 0.35 × P85 ise doğrusal tamamlanır. Alanı en büyük sürekli siluet genişliği en az `max(18, ⌊w/7⌋)` olmalıdır. `outlinedSurface`, Lab ipucu RGB siluetinden 1.35 kat daha geniş ve onun sütunlarının en az %70'ini kapsıyorsa geçerli üst/alt sınırları ±14 sütun medyanıyla alır.

### Fiziksel bant sınırı ve renk

1. Sütun ölçüleri beş yüzey seviyesinde alınır (0.22, 0.36, 0.50, 0.64, 0.78), her pikselin y komşuluğu üçlü medyandır. Bacak ekseninde x eğime göre düzeltilir ve örnek yarıçapı en yakın yüzey uzaklığının %68'idir. RGB uzaklığı `sqrt((0.75 ΔY)² + (0.65 Δ(R−G))² + (0.55 Δ(G−B))²)`, `Y = 0.299R + 0.587G + 0.114B`. Yüzey referansı her satırın uzaklığı < 10 olan en yoğun renk kümesinin medyanıdır.
2. `findEdges`, iki yandaki pencerelerin satırlar arası ortanca karşıtlığını pencere genişliğinin kareköküne, yumuşak aramada dördüncü dereceden köküne böler. Keskin arama adımı `clamp(round(0.008 × gövdeGenişliği), 1, 4)`, tepe alt sınırı 9'dur. `verify` genişliği 2 piksel ile gövdenin yuvarlanmış %24'ü arasında ve iki sınırdaki yükseklik sıçraması en çok %35 olan aralıkları ölçer. İki yanda da gövdeyle fark ≥ 11, bant içinin satır seramiğinden farkı ≥ 10, farkların toplamı eksi iki komşu arasındaki fark ≥ `min(8, 0.55 × küçükFark)` olmalı. Keskin durumda iki sınır geçişi ≥ 9, merkezle iç sınırlar arasındaki fark ≤ `max(11, 0.65 × küçükFark)`. Beş satırın en az üçü kanıt vermelidir.
3. Önce gövdenin her yerindeki komşu keskin tepe çiftleri sınanır. Seramiğe farkı ≥ 15 olan en az üç satırın sürekli aralığı, örtüşen kısa parçaların alan ve hizasından geçerse yeniden sınanabilir. Önceki öneriler, en yakın kenarlara bant genişliğinin dörtte biri veya adım kadar yaklaşınca denenir. Ardından `2 × adım + 3` pencereli yumuşak kenarlar ve varsa Lab aralıkları sınanır. Sırada aralarında 1..adım boşluk bulunan iki parça en az dört satırda çekirdekler arası uzaklık < 7 ve ara pikselin seramikten farkı > 10 ise birleştirilip yeniden doğrulanabilir.
4. `classify` iç çeyrekler arasında medyan alır. `peak ≥ 247` ve kanal yayılımı < 22 olan kuvvetli nötr yansımaları örnekten çıkarır. Pencerede geçerli örneklerin yarıdan fazla olması gerekir. İki yandan üçer pencere seramik referansını sınar. Komşular arası uzaklık < 18 ise ortanca kullanılır. Tek uygun yan varsa satır seramiğine uzaklık < 16 aranır. En az üç satırın uygun okuması gerekir. Kanallar `q_c = (bant_c + 4) / (seramik_c + 4)` ile yerel bağlama oranlanır.
5. `measureTexture` genişliği ≥ 6 şeritte iç ve iki yandaki pencerelerde `|Y − ortalama(dört komşu Y)|` ölçümünün P85'ini alır. En az 16 örnek gerekir. Üç sıcak satır (R ≥ 80, R ≥ G − 8, G − B ≥ 20 ve `(G−B)/max(1,R−B)` 0.43–1.06) ile çekirdek doku ≥ 5 ve yanların en yükseğinin en az iki katı + 1 ise altın tekilleşir. Gri/gümüş için dört nötr satır, maksimum kanal 65–200, yayılım maksimumun en çok %20'si, parlaklık seramiğin %84'ünden düşük ve yayılım farkı ≥ 22 aranır. Doku < 4, en yüksek göreli parlaklık < 0.89 ve satırlar arası fark < 0.20 ise gri, diğer durumda gri/gümüş adaydır.
6. `pigmentEvidence` siyah için kanal tepesi ≤ 75, en yüksek `q` < 0.40 ve `q` yayılımı < 0.13 ister. Kahverengide R 55–178, R − G > 19, iç oran 0.13–0.55, `q_R` 0.37–0.80 ve `q_R − q_G > 0.09`, `q_R − q_B > 0.055` aranır. Kırmızıda R − G > 70, iç oran 0–0.16 ve kırmızının iki göreli üstünlüğü > 0.25 gerekir. Yeşilde `G > 1.10R`, `G > 1.24B`, `q_G − q_R > 0.16` ve `q_G − q_B > 0.13`. Morda `min(R,B) − G > max(10, 0.16 × peak)` ve `q_R − q_G > 0.08`, `q_B − q_G > 0.14`. Mavide `B > 1.15G`, `R ≤ G + 0.20 × (B − G)`, `q_B − q_R > 0.20` ve `q_B − q_G > 0.14`. Sarıda `R − B > 90`, `G − B > 45`, `R ≥ G − 8`, iç oran 0.74–1.04 ve `q_G − q_B > 0.25` aranır. Tek renk kanıtı en az üç satırda ve okumaların en az %75'inde aynıysa döner.
7. Diğer durumda seçili [HSV veya CIE Lab sınıflandırıcısı](../colors/README.md) satır başına görüş verir. Oransal koyulaşma 0.50–0.86 ve oran yayılımı < 0.08 gölgeyle uyumlu sayılıp o satırda oy vermez. Siyah/kahverengi veya kırmızı/turuncu çiftlerinde göreli kanal düşüşü ve iç ton birlikte tutarlıysa ayrım yapılır. Sınırdaki ölçümler iki rengi taşıyabilir. Metal adayının tek kaldığı yedek görüşte altına sarı, gümüşe gri eklenir. Birleşim tek rengse en az dört satırın aynı görüşü gerekir.
8. Gövde ROI'nin ilk veya son sütununa değerse konum çıktısı korunur, renk kümeleri boş kalır. Gövde tamken omuz yakınında kalan renksiz şerit, en az üç satırda aynı seramiğin 0.65–1.35 arası gölgesiyle 10'dan az uzaklıktaysa atılır. Kalanlar `PHYSICAL_SURFACE` ile işaretlenir. Skor `min(kontrast / 45, 0.85)` tekil renkte, en çok 0.55 çokluda, renksizse sıfırdır.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Aktarılan veri |
|---|---|---|---|
| [`MainActivity.kt`](../MainActivity.kt) | `ProjectionBandAnalyzer.kt`, `ResistorBandAnalyzerV4.kt` | Mod ve seçili renk yöntemi | `NormalizedRoi`, `ColorMethod` |
| `ResistorBandAnalyzerV4.kt` | `ResistorBandSurface.kt` | Taslak aralıkları ve bağımsız siluet ipucu | ARGB `IntArray`, boyut, `LegacyProposals.all`, `Hint?` |
| `ResistorBandSurface.kt` | `ResistorLeadSurface.kt`, [`ColorClassifier.kt`](../colors/ColorClassifier.kt) | İki bacakla geometri ve bağlamsal renk | `Geometry?`, BGR örneği, seramik BGR |
| K2 gözlemleri | [`BandGeometryValidator.kt`](../geometry/BandGeometryValidator.kt), [`ResFiGeometryDecoder.kt`](../decoder/ResFiGeometryDecoder.kt) | Sayı, konum, renk tekilliği ve iki yönlü çözümleme | `List<BandObservation>`, doğrulanmış geometri veya `RejectReason` |

[V4 ve yüzeyin testleri](../../../../../../androidTest/java/com/resfi/android/bands/README.md) Kotlin/OpenCV girişini, [JVM yüzey testleri](../../../../../../test/java/com/resfi/android/bands/README.md) piksel düzeyindeki saf Kotlin doğrulamasını çalıştırır.

## Hata durumları ve sınırlamalar

Geometrik olarak makul dört kutu bir taslak koşuludur. Nihai fiziksel yol dört olunca taramayı bitirmez. Aynı nedenle gerçek bir beşli K2'den çıkabilir ve K3'te `BAND_COUNT` alır. Tek karede metal yüzeyin ışık tepkisi belirsiz kalabilir. Gövdeye yapışan gölge, bulanık veya kesik uç, zeminle eşleşen seramik ve eksik bacak desteği kanıtı azaltır. Renklerin boş ya da çoklu kalması K3'te `COLOR_AMBIGUOUS` nedenine yol açabilir. Taslak alternatifi analiz istisnaları yerel olarak yakalar. OpenCV Mat ve alt bölge nesneleri ilgili `finally` bloklarında bırakılır. Yeniden örnekleme, tekrarlanan renk uzayı dönüşümleri ve yumuşak pencere taraması K2'nin başlıca hesaplama işleridir.

## Akış şeması

### Kart izdüşümünde aralık ve renk

```mermaid
flowchart TD
    A(["Kart ROI"]) --> B{"Bitmap en az 20 x 16 mı?"}
    B -->|Hayır| X["Boş gözlem listesi"]
    B -->|Evet| C["Gauss, parlaklık kazancı ve Lab sütunları"]
    C --> D["detectBodySpan veya detectBodyFromEdgeColors"]
    D --> E["estimateSubstrateLab ve profil"]
    E --> F{"Sinyal tepesi en az 9 mu?"}
    F -->|Hayır| X
    F -->|Evet| G["adaptiveBandThreshold ve extractBandIntervals"]
    G --> H["keepInterval ve bant içi BGR"]
    H --> J["selectColorMatch"]
    J --> Y["Projection BandObservation listesi"]
    X --> Z(["K2 sonucu"])
    Y --> Z
```

### Fiziksel yolun taslak ve son ölçüm ayrımı

```mermaid
flowchart TD
    A(["Gerçek direnç ROI ve ColorMethod"]) --> B["ResistorBandAnalyzerV4.propose"]
    B --> C["ResistorBandAnalyzer.analyze ve analyzeV41"]
    C --> D{"isStableFour doğru mu?"}
    D -->|Evet| E["Mevcut taslağı kullan"]
    D -->|Hayır| F["enhance ile uygun Lab profillerini dene"]
    E --> G["ResistorColorEvidenceVerifier.verify"]
    F --> G
    G --> H["LocalBandCheck.review ve ResistorSurfaceCheck.review"]
    H --> I["Öneri aralıkları birleşimi ve Hint"]
    I --> J["ResistorBandSurface.analyze"]
    J --> K{"Ölçülebilir gövde var mı?"}
    K -->|Hayır| L["Boş gözlemler"]
    K -->|Evet| M["Fiziksel bant konumları ve renk kümeleri"]
    L --> Z(["K3 için K2 sonucu"])
    M --> Z
```

### Fiziksel yüzey ve renk kanıtı

```mermaid
flowchart TD
    A(["ARGB pikselleri ve öneriler"]) --> B["ResistorLeadSurface.estimate"]
    B --> C{"İki bacak ve omuz geometrisi var mı?"}
    C -->|Evet| D["Eğimli eksene göre yüzey"]
    C -->|Hayır| E["findSurface ve uygun Lab siluet ipucu"]
    D --> F{"Üzerinde örnek alınan gövde var mı?"}
    E --> F
    F -->|Hayır| X["Result ve boş bantlar"]
    F -->|Evet| G["Beş yüzey satırı ve findEdges"]
    G --> H["Keskin, seramik, taslak, yumuşak ve Lab aralıklarını verify ile sına"]
    H --> I["Parçaları kanıtla birleştir"]
    I --> J{"Gövde x sınırlarına değiyor mu?"}
    J -->|Evet| K["Konumları boş renk kümesiyle üret"]
    J -->|Hayır| L["measureTexture ve classify"]
    L --> M["Renksiz seramik omzu süz ve renk adaylarını taşı"]
    K --> Y["PHYSICAL_SURFACE gözlemleri"]
    M --> Y
    X --> Z(["Fiziksel K2 sonucu"])
    Y --> Z
```
