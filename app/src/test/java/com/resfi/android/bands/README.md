# Fiziksel yüzeyin sentetik piksel testleri

## Klasörün amacı

`ResistorBandSurface` ile metal bacak geometrisi için saf Kotlin regresyon örnekleri sağlar. Geometri, renk ve belirsizlik beklentileri bilinen piksel dizilerinden çıkarılır. Üretim kamerası ve OpenCV başlangıcı Android test kaynak kümesinde ele alınır.

## Dosya ve sınıf açıklamaları

[`ResistorBandSurfaceTest.kt`](ResistorBandSurfaceTest.kt) içindeki `ResistorBandSurfaceTest`, `Stripe` ve `image` ile temel 300×100 ARGB yaması kurar. `analyze` gerektiğinde görüntüyü yatay çevirip yöntemi ve eski önerileri üretim doğrulayıcısına gönderir. `tiltedFixture` eğimli eksen, görünür bacak, desenli zemin ve değişken aydınlatmayla ayrı örnekler üretir.

| Senaryo | Doğrulama |
|---|---|
| Dört eski kutu | Gövde 30..269, fiziksel x aralıkları ve uç turuncu aday. |
| Bağımsız iki piksellik beşinci şerit | Beş aralığın tamamı tutulur. |
| Aynalanan sentetik 10 kΩ | Beklenen x konumları ayna kuralıyla taşınır. İlk üç fiziksel renk tekil kalır, metal seçilebilir adaydır. Metalin doğrulandığı test adımında değer 10.000 Ω, %5 ve yön karşılaştırılır. |
| Kesik gövde ve doygun yansıma | Kesikte dört konum renk vermez. Doygun şeritte aralık ve sayı korunur, kuvvetli yansıma şeridinde renk boş olabilir. |
| Bulanıklık ve monoton gölge | Bulanık bant merkezleri en çok üç piksel sapar. Tek yönlü gölge adımı ek aralık üretmez. |
| Dar dikey kırpma | Üst/alt arka plan kalışıyla şeritler beklenen aralıklarda bulunur. |
| Eğim, desen ve uç bacaklar | 438×116 ve 488×144 sentetik örnekler HSV ve Lab ile doğrudan ve ayna yönlerinde sınanır. Bant sayısı, merkez farkı ≤ 3 piksel ve tanımlı pigment adayları doğrulanır. |
| Tek parlak bacak | Gövde olarak kabul edilmez. |

## Algoritmaların çalışma mantığı

Testler gerçek aralığı bitmap dışı veri olarak taşır. Yatay aynada beklenen yarı açık x sınırları `[w − bitiş, w − başlangıç)` olur. Fiziksel bant kanıtı, boya rengi sonucu ve elektriksel değer ayrı assertion'lara bağlanır. Renk örneğini değiştiren parlama, bulanıklık ve gölge sentetik piksel dönüşümleriyle üretilir.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Aktarılan veri |
|---|---|---|---|
| `ResistorBandSurfaceTest.kt` | [`ResistorBandSurface.kt`](../../../../../../main/java/com/resfi/android/bands/ResistorBandSurface.kt) | Üretim sınır ve renk doğrulaması | ARGB dizisi, boyut, renk yöntemi, taslaklar |
| `ResistorBandSurfaceTest.kt` | [`ResistorDecoder.kt`](../../../../../../main/java/com/resfi/android/decoder/ResistorDecoder.kt) | Metal doğrulaması sonrası yön ve değer | Tekilleşmiş renk sırası |

## Hata durumları ve sınırlamalar

Bu testler kendi ürettikleri görüntülerin geometrisini bilir. Gerçek çekim doğruluk yüzdesi üretmezler. Kamera fotoğrafı ve yerel OpenCV katılımı [`androidTest`](../../../../../../androidTest/README.md) kapsamındadır. Bir sonuç tablodaki beklenen sayıya, aralığa veya renge uymazsa assertion başarısız olur.

## Akış şeması

```mermaid
flowchart TD
    A(["ResistorBandSurfaceTest"]) --> B["image veya tiltedFixture ile ARGB ve referans şeritler"]
    B --> C{"Yatay ayna senaryosu mu?"}
    C -->|Evet| D["Diziyi ve x beklentisini yansıt"]
    C -->|Hayır| E["Verilen x beklentisini koru"]
    D --> F["ResistorBandSurface.analyze"]
    E --> F
    F --> G["Aralık, renk veya boş sonuç assertion'ları"]
    G --> H{"Senaryonun beklentisi sağlandı mı?"}
    H -->|Evet| I["Başarılı birim testi"]
    H -->|Hayır| J["JUnit farkı"]
    I --> Z(["Test sonu"])
    J --> Z
```
