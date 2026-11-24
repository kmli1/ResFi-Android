# Elektriksel çözümleme ve metrik birim testleri

## Klasörün amacı

Bu paket, renk sırasından dört bant değerinin hesaplanması, okuma yönünün seçilmesi ve kabul oranı paydasının boş olması gibi merkezi davranışları doğrular. Alt dizinler daha dar sözleşme, ROI kalite ve fiziksel yüzey testlerini taşır.

## Dosya ve sınıf açıklamaları

[`GeometryDecoderTest.kt`](GeometryDecoderTest.kt) içindeki `GeometryDecoderTest`, `ResistorDecoder.decodeWithDirection` ile [değerlendirme katmanını](../../../../../main/java/com/resfi/android/evaluation/README.md) doğrudan çağırır.

| Senaryo | Girdi ve doğrulama |
|---|---|
| Soldan sağa | Sarı, mor, kırmızı, altın sırası 4.700 Ω, %5 ve `LEFT_TO_RIGHT`. |
| Ters yerleşim | Ters sıranın sonucu 1.000 Ω, %5 ve `RIGHT_TO_LEFT`. |
| Eşit uç boşluğu | İki yönde de uygulanabilir renklerde `DIRECTION_AMBIGUOUS`. |
| Eksik ya da fazla bant | Üç veya beş öğeli dizi `BAND_COUNT`. |
| Hiç kabul yok | Bir reddedilen etiketli sonuçtan `rejectedCount=1` ve `acceptedAccuracy=null`. |

Alt dizinler [`bands`](bands/README.md), [`contracts`](contracts/README.md) ve [`roi`](roi/README.md) ek alanları kapsar.

## Algoritmaların çalışma mantığı

Testler belirlenmiş renk dizileri ve uç boşluğu oranlarıyla sonucu yürütür. Elektriksel değerde toleranslı `assertEquals` kullanılır. Reddin tipi ve nedeni ayrı olarak karşılaştırılır. Son test, gerçek fotoğraf yerine beklenen okuma ve `ReadResult.Rejected` ile metrik üretir.

## Modüller arası veri akışı

| Kaynak | Hedef | Aktarılan veri |
|---|---|---|
| `GeometryDecoderTest.kt` | [`ResistorDecoder.kt`](../../../../../main/java/com/resfi/android/decoder/ResistorDecoder.kt) | `List<ResistorColor>`, sağ ve sol boşluk oranı |
| `GeometryDecoderTest.kt` | [`MetricsEvaluator.kt`](../../../../../main/java/com/resfi/android/evaluation/MetricsEvaluator.kt) | Etiketli ölçümler, sonuç ve özet |

## Hata durumları ve sınırlamalar

Test adı geometriyi içerir, burada senaryolar doğrudan renk decoder'ını ve değerlendiriciyi çağırır. Bitmap üzerinde sınır tespiti ve fotoğraf K1/K2 akışı [enstrümantasyon testindedir](../../../../../androidTest/README.md). Beklenen neden veya değer değiştiğinde ilgili assertion testi başarısız kılar.

## Akış şeması

```mermaid
flowchart TD
    A(["GeometryDecoderTest"]) --> B{"Metrik senaryosu mu?"}
    B -->|Evet| C["Tek etiketli ReadResult.Rejected ile MetricsEvaluator.evaluate"]
    B -->|Hayır| D["Renkler ve boşluklarla ResistorDecoder.decodeWithDirection"]
    C --> E["Kabul yoksa acceptedAccuracy null olmalı"]
    D --> F["Yön, ohm ve tolerans ya da RejectReason kontrolü"]
    E --> G{"JUnit beklentisi sağlandı mı?"}
    F --> G
    G -->|Evet| H["Test başarılı"]
    G -->|Hayır| I["Beklenen ve gerçek değer farkı"]
    H --> Z(["Test sonu"])
    I --> Z
```
