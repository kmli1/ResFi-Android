# Etiketli örnek değerlendirmesi

## Klasörün amacı

Fotoğraf analizi sonuçlarını beklenen etiketlerle karşılaştırır. Kabul, yanlış kabul, ret, hata ve negatif yanlış kabul ayrı ölçülür.

## Dosya ve sınıf açıklamaları

[`MetricsEvaluator.kt`](MetricsEvaluator.kt) üç tür içerir.

- `EvaluationSample` kimlik, pozitif bayrağı, isteğe bağlı beklenen sıralı renkler, Ω ve tolerans, `predicted: ReadResult?` ve varsayılan `hadProcessingError=false` taşır.
- `EvaluationSummary` pozitif ve negatif toplamlar, ham sayaçlar ve payda mevcut olduğunda oranları taşır.
- `MetricsEvaluator.evaluate(samples)` örnek listesini işler, tek bir `EvaluationSummary` üretir.

## Algoritmaların çalışma mantığı

| Grup veya durum | Sayaç ve karar |
|---|---|
| Pozitif ve `hadProcessingError` veya `predicted=null` | Hata `E` |
| Pozitif ve `ReadResult.Rejected` | Ret `R` |
| Pozitif ve `Accepted` | Renk sırası birebir eşit ve hem Ω hem tolerans mutlak farkı `1e-3`'ten küçükse doğru `C`, aksi halde yanlış kabul `W`. Üç referans alanının da dolu olması gerekir. |
| Negatif | İşleme hatası işaretli olmayan `Accepted` yanlış kabuldür. |

Pozitif toplam `N` için doğruluk `C/N`, yanlış kabul `W/N`, ret `R/N`, kapsama `(C+W)/N`. Kabul edilenlerde doğruluk `C/(C+W)`. Negatif yanlış kabul oranı yanlış kabul sayısı bölü tüm negatif örnek sayısıdır.

## Modüller arası veri akışı

`ReadResult` [sözleşme](../contracts/README.md) tipidir. [`GeometryDecoderTest.kt`](../../../../../../test/java/com/resfi/android/GeometryDecoderTest.kt) kabul yokken `acceptedAccuracy=null` durumunu sınar. [Veri planı](../../../../../../../../data/README.md) referansların hazırlanmasını açıklar. Değerlendiriciye liste çağıran tarafından sağlanır.

## Hata durumları ve sınırlamalar

`N=0`, `C+W=0` veya negatif sayısı sıfır olduğunda ilgili oran `null` kalır. Pozitif etiket eksikliği bir kabul için doğru eşleşme oluşturmaz. Sınıf fotoğraf/CSV okumaz, tekrarlı kimlikleri birleştirmez ve sonuç dosyası yazmaz. Ekran işleyişi ayrı bir çağrı zinciridir.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · evaluate(samples)"]) --> B{"Örnek pozitif mi?"}
    B -->|Hayır| F{"Hatasız Accepted mı?"}
    F -->|Evet| N["Negatif yanlış kabulü artır"]
    F -->|Hayır| M["Negatif toplamda kal"]
    B -->|Evet| C{"İşleme hatası veya null tahmin mi?"}
    C -->|Evet| E["E sayacı"]
    C -->|Hayır| D{"ReadResult.Accepted mı?"}
    D -->|Hayır| R["R sayacı"]
    D -->|Evet| G{"Renk, Ω ve tolerans eşleşiyor mu?"}
    G -->|Evet| P["C sayacı"]
    G -->|Hayır| W["W sayacı"]
    E --> S["Sayaçlardan oranları hesapla veya null bırak"]
    P --> S
    W --> S
    R --> S
    N --> S
    M --> S
    S --> Z(["EvaluationSummary"])
```
