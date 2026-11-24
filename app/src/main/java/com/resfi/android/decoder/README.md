# K3 okuma yönü ve dört bant çözümlemesi

## Klasörün amacı

Geometrik doğrulamayı elektriksel renk kodundan ayırır. Doğrulanmış bantları iki yönde değerlendirir, seçilebilen yön için direnç ve tolerans hesaplar.

## Dosya ve sınıf açıklamaları

| Dosya ve sınıf | Önemli fonksiyonlar, girdi ve çıktı |
|---|---|
| [`ResFiGeometryDecoder.kt`](ResFiGeometryDecoder.kt) · `ResFiGeometryDecoder` | `decode(roi, bands)` bir `GeometryDecoder` uygulamasıdır. `BandGeometryValidator.validate` sonucunu okur. `Invalid` nedenini doğrudan `ReadResult.Rejected` yapar. `Valid` için `BandSource` ve boşluk oranlarına göre yön yöntemini seçer. |
| [`ResistorDecoder.kt`](ResistorDecoder.kt) · `ResistorDecoder` | `decodeWithDirection` izdüşüm renklerini, uç boşluk oranlarını ve eşiği alır. `decodePhysical` fiziksel bant renklerini ve isteğe bağlı boşluk yönünü alır. İkisi de `evaluateSingleDirection` ile doğrudan/ters sıraları sınar. `evaluateSingleDirection` elektriksel tabloları kullanıp `ReadResult` döndürür. |

## Algoritmaların çalışma mantığı

### Elektriksel değerlendirme

| Renk | İlk iki basamak | Çarpan | Desteklenen tolerans |
|---|---:|---:|---:|
| `BLACK` | 0 | 1 | |
| `BROWN` | 1 | 10 | %1 |
| `RED` | 2 | 100 | %2 |
| `ORANGE` | 3 | 1.000 | |
| `YELLOW` | 4 | 10.000 | |
| `GREEN` | 5 | 100.000 | |
| `BLUE` | 6 | 1.000.000 | |
| `VIOLET` | 7 | 10.000.000 | |
| `GRAY` | 8 | 100.000.000 | |
| `WHITE` | 9 | 1.000.000.000 | |
| `GOLD` | | 0,1 | %5 |
| `SILVER` | | 0,01 | %10 |

`evaluateSingleDirection` dört renk ister. İlk basamak sıfır olamaz. İkinci basamak ve çarpan karşılıkları bulunmalıdır. `GREEN`, `BLUE`, `VIOLET` ve `GRAY` toleransları tanınan fakat desteklenmeyen kümedir. Diğer eşleşmeyen toleranslar geçersizdir. `R = (10 × d1 + d2) × çarpan` sonucu pozitif ve sonlu olmalıdır. Örneğin sarı–mor–kırmızı–altın sırası `47 × 100 = 4700 Ω` ve `%5` üretir.

### Yön kararları

- **İzdüşüm.** Yalnız bir yön kabul edilirse o seçilir. İkisi kabul edilirse `fark = sağBoşluk − solBoşluk` alınır. Varsayılan `gapAsymmetryThreshold=0.02`. Fark eşikten büyükse soldan sağa, negatif eşiğin altındaysa sağdan sola, arada veya sınırda ise `DIRECTION_AMBIGUOUS`. İkisi reddedilmişse en az bir `UNSUPPORTED_CODE` bu nedeni korur, aksi halde `INVALID_CODE` döner.
- **Fiziksel yüzey.** Ara boşluk da ROI genişliğine bölünür. Sağ boşluk soldan `0.02`'den fazla büyük ve `sağ ≥ 1.5 × max(sol, ara)` ise aday yön soldan sağadır. Simetrik kural sağdan sola adayını verir, diğer durumda yön ipucu `null`. `decodePhysical` kabul edilen ve `UNSUPPORTED_CODE` olan yönleri uygulanabilir sayar. Uygulanabilir yön yoksa doğrudan sonucun nedeni döner. Boşluk ipucu varsa onunla uyumlu sonuç seçilir, uyum yoksa yön belirsizdir. İpucu yokken yalnız tek uygulanabilir yön seçilir.

## Modüller arası veri akışı

Girişler [`contracts`](../contracts/README.md) kaynaklıdır. [`geometry`](../geometry/README.md) gözlem listesi ile sağ/sol boşluk oranını sağlar. Çıktı Compose ekranına veya [`ResFiPipeline`](../pipeline/README.md) çağıranına gider. Görüntü pikseli K3'te örneklenmez.

## Hata durumları ve sınırlamalar

`BAND_COUNT` yanlış renk sayısı veya K3 geometri retlerinden, `COLOR_AMBIGUOUS` tekilleşmemiş adaylardan gelir. Geçersiz basamak/çarpan/tolerans `INVALID_CODE`, tanınan ama hesaplanmayan tolerans `UNSUPPORTED_CODE`, seçilemeyen yön `DIRECTION_AMBIGUOUS` döndürür. Hesap dört bantla sınırlıdır.

## Akış şeması

### Geometriden yön sonucuna

```mermaid
flowchart TD
    A(["Başlangıç · decode"]) --> B["BandGeometryValidator.validate"]
    B --> C{"GeometryOutcome.Valid mı?"}
    C -->|Hayır| R["ReadResult.Rejected · geometri nedeni"]
    C -->|Evet| D{"PHYSICAL_SURFACE mı?"}
    D -->|Evet| E["Uç ve ara boşlukla spacingDirection"]
    D -->|Hayır| F["decodeWithDirection"]
    E --> G["decodePhysical"]
    F --> H["İki yönü evaluateSingleDirection ile sına"]
    G --> H
    H --> I{"Yön ve kod kabul edildi mi?"}
    I -->|Evet| K["Accepted · sıralı renkler ve değer"]
    I -->|Hayır| L["Rejected · yön veya kod nedeni"]
    R --> Z(["Bitiş"])
    K --> Z
    L --> Z
```

### Tek yönde elektriksel değerlendirme

```mermaid
flowchart TD
    A(["Başlangıç · evaluateSingleDirection"]) --> B{"Tam dört renk mi?"}
    B -->|Hayır| R["BAND_COUNT"]
    B -->|Evet| C{"Basamaklar ve çarpan geçerli mi?"}
    C -->|Hayır| I["INVALID_CODE"]
    C -->|Evet| D{"Tolerans tablosunda mı?"}
    D -->|Evet| E["Direnç = iki basamak çarpı çarpan"]
    D -->|Hayır| U{"Desteklenmeyen tolerans kümesinde mi?"}
    U -->|Evet| V["UNSUPPORTED_CODE"]
    U -->|Hayır| I
    E --> F{"Direnç pozitif ve sonlu mu?"}
    F -->|Hayır| I
    F -->|Evet| G["ReadResult.Accepted"]
    V --> Z(["Bitiş"])
    R --> Z
    I --> Z
    G --> Z
```
