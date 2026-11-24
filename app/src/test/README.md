# JVM birim testleri

## Klasörün amacı

`test` kaynak kümesi, direnç çözümleme kuralları, veri sözleşmeleri ve saf Kotlin yüzey ölçümünü Android cihaz gerektirmeden sınar. Testler JUnit 4 ile Gradle'ın `testDebugUnitTest` görevi altında derlenir ve çalıştırılır.

## Dosya ve sınıf açıklamaları

| Dizin | İçerik |
|---|---|
| [`java/com/resfi/android/`](java/com/resfi/android/README.md) | `GeometryDecoderTest.kt` ve test paketlerinin giriş haritası. |
| [`bands/`](java/com/resfi/android/bands/README.md) | Saf Kotlin piksel dizileriyle fiziksel bant geometrisi ve renk koşulları. |
| [`contracts/`](java/com/resfi/android/contracts/README.md) | Sözleşme nesneleri ve BGR renk adayları. |
| [`roi/`](java/com/resfi/android/roi/README.md) | Sayısal kalite kuralları. |

## Algoritmaların çalışma mantığı

`app/build.gradle.kts` JUnit 4.13.2'yi `testImplementation` olarak ekler. Test kodu sabit renk adayları, `QualityMetrics` ya da sentetik ARGB dizileri üretir. Beklenen aralıkları, sonuç tiplerini ve sayısal değerleri assertion ile karşılaştırır. Geliştirme makinesinin proje kökünden Windows için çalıştırma örneği şöyledir.

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Aktarılan veri |
|---|---|---|---|
| [`build.gradle.kts`](../../build.gradle.kts) | `test` source set | JUnit sınıf yolunu ve derlemeyi kurar | Kotlin test sınıfları |
| [`GeometryDecoderTest.kt`](java/com/resfi/android/GeometryDecoderTest.kt) ve alt paketler | [Üretim sınıfları](../main/java/com/resfi/android/README.md) | Sınıfları JUnit içinde doğrudan çağırır | Sentetik ARGB, renk adayları, ölçüm değerleri |
| [`android.yml`](../../../.github/workflows/android.yml) | `testDebugUnitTest` | CI ünitesi | JUnit/Gradle sonucu |

## Hata durumları ve sınırlamalar

JUnit doğrulama uyuşmazlığı test hatasıdır. Geçersiz veri ile beklenen ret veya exception ayrıca test edilebilir. Bu kaynak kümesinin kapsadığı girdiler tekrarlanabilir sayısal örneklerdir. Android `Bitmap`, yerel OpenCV ve MediaStore fotoğraf yolu için [cihaz testleri](../androidTest/README.md) bulunur.

## Akış şeması

```mermaid
flowchart TD
    A(["JVM test görevi"]) --> B["Gradle testDebugUnitTest ile test ve üretim Kotlin kodunu derle"]
    B --> C{"Test sınıfları derlendi mi?"}
    C -->|Hayır| X["Gradle derleme hatası"]
    C -->|Evet| D["JUnit sentetik girdi ve paket testlerini çalıştırır"]
    D --> E{"Beklenen koşullar sağlandı mı?"}
    E -->|Evet| F["Başarılı JVM test sonucu"]
    E -->|Hayır| G["Başarısız assertion ve test adı"]
    X --> Z(["Görev sonucu"])
    F --> Z
    G --> Z
```
