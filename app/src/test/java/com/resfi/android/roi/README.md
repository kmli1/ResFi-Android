# Kalite kurallarının birim testi

## Klasörün amacı

`QualityRules.evaluate` fonksiyonunun ürettiği uyarılara sayısal örneklerle güvence verir. ROI görüntü tespiti ve Laplasyen ölçümü üretimde ayrı sınıflarda bulunur.

## Dosya ve sınıf açıklamaları

[`QualityRulesTest.kt`](QualityRulesTest.kt) içinde `QualityRulesTest` varsayılan kuralları ve beş JUnit fonksiyonunu sunar.

| Test | `QualityMetrics(blurVariance, darkFraction, glareFraction)` | Beklenti |
|---|---|---|
| `goodImageShouldPass` | `(150, 0.10, 0.02)` | Boş küme |
| `blurryImageShouldBeRejected` | `(20, 0.10, 0.02)` | `BLUR` üyeliği |
| `darkImageShouldBeRejected` | `(150, 0.75, 0.02)` | `UNDEREXPOSED` üyeliği |
| `glareImageShouldBeRejected` | `(150, 0.10, 0.35)` | `GLARE` üyeliği |
| `multipleProblemsShouldBeDetected` | `(15, 0.70, 0.30)` | Üç ayrı neden |

## Algoritmaların çalışma mantığı

Üretim kuralı varyans < 80, karanlık oranı > 0.45 ve parlama oranı > 0.15 eşiklerini bağımsız işler. Testler güvenli örnek, tek ihlal ve eşzamanlı üç ihlal için sonuç kümesini kontrol eder.

## Modüller arası veri akışı

`QualityRulesTest.kt`, [`QualityRules.kt`](../../../../../../main/java/com/resfi/android/roi/QualityRules.kt) içindeki `QualityMetrics` ve `QualityRules` ile [`Contracts.kt`](../../../../../../main/java/com/resfi/android/contracts/Contracts.kt) içindeki `RejectReason` değerlerini alır. Çıktıyı JUnit doğrular. Pikselden metrik üretimi için [ROI dokümantasyonu](../../../../../../main/java/com/resfi/android/roi/README.md) bulunur.

## Hata durumları ve sınırlamalar

Test girdileri sonlu ve tanımlı aralıktadır. Metrik doğrulamasının exception sınırları, piksel örnekleme ve sahne kalitesi bu beş senaryoda çalıştırılmaz. Beklenen küme elemanı yoksa veya küme boyutu yanlışsa assertion başarısız olur.

## Akış şeması

```mermaid
flowchart TD
    A(["QualityRulesTest"]) --> B["Üç sayıyla QualityMetrics oluştur"]
    B --> C["QualityRules.evaluate"]
    C --> D{"Örnek en az bir eşik ihlal ediyor mu?"}
    D -->|Evet| E["Beklenen neden üyeliğini veya üç neden sayısını doğrula"]
    D -->|Hayır| F["Boş neden kümesini doğrula"]
    E --> G{"Assertion başarılı mı?"}
    F --> G
    G -->|Evet| H["JUnit başarılı"]
    G -->|Hayır| I["JUnit hata sonucu"]
    H --> Z(["Test sonu"])
    I --> Z
```
