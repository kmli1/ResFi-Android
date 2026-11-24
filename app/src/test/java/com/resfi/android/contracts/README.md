# Veri sözleşmesi ve renk adayları testleri

## Klasörün amacı

Sözleşmenin geçersiz aralığı reddettiğini, birden fazla rengi koruduğunu ve kabul/ret tiplerinin uygun veri taşıdığını doğrular. Klasör aynı zamanda görüntü katmanından bağımsız bir renk sınıflandırma kontrolünü içerir.

## Dosya ve sınıf açıklamaları

| Dosya ve sınıf | Girdi, fonksiyon ve beklenti |
|---|---|
| [`ContractsTest.kt`](ContractsTest.kt) · `ContractsTest` | `bandRangeMustBePositive` ters x aralığı kurmayı dener ve `runCatching` başarısızlığı bekler. `ambiguousColorCandidatesArePreserved` iki renk adayını sayar. `rejectedReadingCannotClaimResistance` ret nesnesini, `acceptedReadingHasExactlyFourColors` dört renk ve 4700 Ω değerini kontrol eder. |
| [`BandAnalyzerTest.kt`](BandAnalyzerTest.kt) · `BandAnalyzerTest` | `kirmizi ve yesil renkleri klasik yontemlerle dogru aday icerir` testinde HSV ve CIE Lab için BGR örnekleri `ColorClassifier.classifyBgr` çağrısına girer. Son kümelerde beklenen kırmızı ve yeşil aranır. Dosya Kotlin'de `com.resfi.android` paketini bildirir. |

## Algoritmaların çalışma mantığı

`BandObservation` kurucusundaki `require` aralık ihlalini exception olarak işaretler. Test hata sonucunu yakalayıp doğrular. Renk deneyi yöntem başına aday üyeliği kullanır. Adayın tekil olmasını veya skorun belirli bir değer olmasını zorunlu tutmaz.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Aktarılan veri |
|---|---|---|---|
| `ContractsTest.kt` | [`Contracts.kt`](../../../../../../main/java/com/resfi/android/contracts/Contracts.kt) | Kurucu ve sonuç tipini doğrulama | x aralığı, renk kümesi ve okuma sonucu |
| `BandAnalyzerTest.kt` | [`ColorClassifier.kt`](../../../../../../main/java/com/resfi/android/colors/ColorClassifier.kt) | İki sınıflandırıcı yönteminde aday üyeliği | BGR üçlüsü ve `ColorMethod` |

## Hata durumları ve sınırlamalar

Temsilî renk örneğiyle doğrulama yapılır. Dosya adında geçen analiz, burada ROI çıkarımı veya `ProjectionBandAnalyzer.analyze` çağrısı içermez. Sözleşme gereksinimi ya da renk üyeliği sağlanmadığında JUnit hata verir.

## Akış şeması

```mermaid
flowchart TD
    A(["Sözleşme ve renk testleri"]) --> B{"ContractsTest çalışıyor mu?"}
    B -->|Evet| C["BandObservation ve ReadResult oluştur"]
    B -->|Hayır| D["ColorClassifier.classifyBgr ile HSV ve Lab görüşü"]
    C --> E["Exception, renk sayısı veya sonuç tipi beklentisini kontrol et"]
    D --> F["Kırmızı ve yeşil aday üyeliğini kontrol et"]
    E --> G{"Beklenti sağlandı mı?"}
    F --> G
    G -->|Evet| H["JUnit başarılı"]
    G -->|Hayır| I["JUnit assertion hatası"]
    H --> Z(["Test sonu"])
    I --> Z
```
