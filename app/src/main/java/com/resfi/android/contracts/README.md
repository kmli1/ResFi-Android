# Ortak Kotlin sözleşmeleri

## Klasörün amacı

Aşamalara sabit giriş, çıkış, koordinat ve hata dili sağlar. Üreticilerin kullandığı görüntü işleme tekniği bu arayüzlerin arkasında kalır.

## Dosya ve sınıf açıklamaları

### [`Contracts.kt`](Contracts.kt)

| Tür | İçerik ve değişmezler |
|---|---|
| `FrameInput` | Android `Bitmap`, `frameId`, `timestampMs` ve varsayılan `InputMode.CARD`. Kimlik ve zaman sıfır veya pozitiftir. Zamanın oturum içinde monoton olması çağıranın sözleşmesidir. |
| `NormalizedRoi` | K2'nin kullandığı `bitmap`, giriş karesindeki `sourceBounds: Rect`, sonlu `rotationDegrees` ve negatif olmayan `frameId`. |
| `BandObservation` | Dolu `candidateId`, dahil `xStart`, hariç `xEndExclusive`, `Set<ResistorColor>`, sonlu `ruleScore` ve varsayılan `BandSource.PROJECTION`. Başlangıç negatif olamaz ve bitiş başlangıçtan büyüktür. |
| `RoiOutcome` | `Found(NormalizedRoi)` veya `Rejected(RejectReason)` mühürlü arayüzü. |
| `ReadResult` | `Accepted` içinde dört sıralı renk, `ReadDirection`, sonlu ve negatif olmayan `resistanceOhm` ile `tolerancePercent`. `Rejected` yalnız neden taşır. |
| `InputMode`, `BandSource`, `ReadDirection` | `CARD/RESISTOR`, `PROJECTION/PHYSICAL_SURFACE` ve `LEFT_TO_RIGHT/RIGHT_TO_LEFT`. |
| `ResistorColor` | `BLACK`, `BROWN`, `RED`, `ORANGE`, `YELLOW`, `GREEN`, `BLUE`, `VIOLET`, `GRAY`, `WHITE`, `GOLD`, `SILVER` makine etiketlerini taşır. |
| `RejectReason` | `NO_OBJECT`, `MULTIPLE_OBJECTS`, `BLUR`, `UNDEREXPOSED`, `GLARE`, `BAND_COUNT`, `COLOR_AMBIGUOUS`, `DIRECTION_AMBIGUOUS`, `INVALID_CODE`, `UNSUPPORTED_CODE`. |
| `RoiExtractor`, `BandAnalyzer`, `GeometryDecoder` | Sırasıyla `extract(frame)`, `analyze(roi)`, `decode(roi, bands)` tek metotlu Kotlin arayüzleri. |

## Algoritmaların çalışma mantığı

K1, normalize edilmiş görüntüyü üretir ve orijinal `Rect` koordinatlarını ayrı tutar. K2 aralığı normalize edilmiş bitmap'in x eksenine göre tanımlar. Dolu olmayan veya birden çok renk içeren küme belirsizlik taşır. `ruleScore` 0–1 aralığında bir kural puanıdır. Dört renk şartı kabul sonucuna aittir, K2 liste boyutu serbesttir.

## Modüller arası veri akışı

Üreticiler [`roi`](../roi/README.md), [`bands`](../bands/README.md) ve [`decoder`](../decoder/README.md). Tüketiciler [ana ekran](../MainActivity.kt), [pipeline](../pipeline/README.md), [geometri](../geometry/README.md) ve [değerlendirme](../evaluation/README.md) katmanlarıdır. Türkçe renk eşlemesi ekran tarafındadır.

## Hata durumları ve sınırlamalar

`require` ile doğrulanan alanlar geçersizse kurucu `IllegalArgumentException` üretir. Bant sınırının ROI genişliğini aşıp aşmadığı ve renk/yön geçerliliği K3'te değerlendirilir. `Rect` ve `Bitmap` Android türleridir. Akış tipi için bitmap sahipliği stratejisi kaynak yorumunda geleceğe bırakılmıştır.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · FrameInput"]) --> B["RoiExtractor.extract"]
    B --> C{"RoiOutcome.Found mı?"}
    C -->|Hayır| R["RoiOutcome.Rejected · neden"]
    C -->|Evet| D["NormalizedRoi → BandAnalyzer.analyze"]
    D --> E["List of BandObservation · aralık ve aday kümesi"]
    E --> F["GeometryDecoder.decode"]
    F --> G{"ReadResult.Accepted mı?"}
    G -->|Evet| H["Dört sıralı renk, yön, Ω ve tolerans"]
    G -->|Hayır| I["ReadResult.Rejected · neden"]
    H --> Z(["Bitiş"])
    I --> Z
    R --> Z
```
