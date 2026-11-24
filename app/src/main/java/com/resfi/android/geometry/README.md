# K3 bant geometrisi doğrulaması

## Klasörün amacı

K2'nin x aralıklarının aynı ROI içinde dört kullanılabilir bant oluşturup oluşturmadığını denetler. Sıra ve uç boşluğu bilgilerini çözümleyiciye aktarır.

## Dosya ve sınıf açıklamaları

[`BandGeometryValidator.kt`](BandGeometryValidator.kt) üç tür tanımlar. `GeometryConfig` eşikleri taşır. `GeometryOutcome.Valid` sıralı bantları, tekil renkleri ve iki uç boşluğunu içerir. `Invalid` yalnız ret nedeni taşır. `BandGeometryValidator.validate(roi, rawBands)` ROI genişliğini payda alır ve geometri sonucunu üretir.

| Ayar | Varsayılan kart yolu | `MainActivity` gerçek direnç yolu |
|---|---:|---:|
| `minWidthRatio` | 0.015 | 0.009 |
| `maxWidthRatio` | 0.25 | 0.25 |
| `maxOverlapRatio` | 0.20 | 0.20 |
| `minGapRatio` | 0.005 | 0.005 |
| `edgeMarginRatio` | 0.01 | 0.0 |

## Algoritmaların çalışma mantığı

1. ROI genişliği pozitif olmalıdır ve liste dolu olmalıdır. Listede bir `PHYSICAL_SURFACE` gözlemi varsa **ham listede tam dört** gözlem ve hepsinde bu kaynak şarttır.
2. `xStart` ile sırala. `widthRatio = (xEndExclusive − xStart) / ROI genişliği`. Sınırların ilk/son oranı kenar payının içinde ve genişlik oranı kapsayıcı aralıkta olmalıdır.
3. Örtüşme `max(0, önceki bitiş − yeni başlangıç) / min(iki bant genişliği)`. Eşiği aşan iki adaydan yüksek `ruleScore` olan kalır. Eşitlikte önceki kalır.
4. Filtre sonrası tam dört aday gerekir. Fiziksel modda özgün sıralı adayların herhangi bir örtüşmesi ayrıca reddedilir. Ardışık `gapRatio = (sonraki başlangıç − önceki bitiş) / ROI genişliği` değeri `-maxOverlapRatio` altındaysa ret oluşur.
5. Her gözlemde tek renk gerekir. Sol boşluk ilk ve ikinci, sağ boşluk üçüncü ve dördüncü arasındadır.

## Modüller arası veri akışı

`BandObservation` ve `NormalizedRoi` [sözleşmelerden](../contracts/README.md) gelir. [`ResFiGeometryDecoder.decode`](../decoder/ResFiGeometryDecoder.kt) geçerli geometriyi yön hesabına, ret nedenini `ReadResult.Rejected` içine aktarır.

## Hata durumları ve sınırlamalar

Genişlik, sayı veya örtüşme sorunu `BAND_COUNT`, sıfır veya birden çok renk `COLOR_AMBIGUOUS` üretir. `minGapRatio` sınıf alanı olarak tanımlıdır ve `validate` tarafından okunmaz. Kod pozitif alt boşluk eşiği yerine negatif `maxOverlapRatio` karşılaştırması yapar. Geçerlilik elektriksel doğruluğu göstermez, çözümleyici ayrıca kodu inceler.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · ROI ve gözlemler"]) --> B{"Genişlik pozitif ve liste dolu mu?"}
    B -->|Hayır| R["Invalid BAND_COUNT"]
    B -->|Evet| C{"Fiziksel gözlem var mı?"}
    C -->|Evet| D{"Ham dört gözlem ve tek kaynak mı?"}
    C -->|Hayır| E["Sırala ve geometri filtresi uygula"]
    D -->|Hayır| R
    D -->|Evet| E
    E --> F{"Dört bant ve örtüşme denetimi geçerli mi?"}
    F -->|Hayır| R
    F -->|Evet| G{"Her bantta tek renk mi?"}
    G -->|Hayır| I["Invalid COLOR_AMBIGUOUS"]
    G -->|Evet| H["Valid · sıralı renkler ve uç boşlukları"]
    H --> Z(["Bitiş"])
    I --> Z
    R --> Z
```
