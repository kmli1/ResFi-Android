# Android enstrümantasyon testleri

## Klasörün amacı

Üretim ROI, bant ve decoder sınıflarını Android `Bitmap` ve yerel OpenCV ile çalıştırır. Android emülatör veya fiziksel cihazdaki test süreci `AndroidJUnitRunner` ile başlar. Sentetik entegrasyon ve isteğe bağlı fotoğraf tekrar oynatma farklı girdiler kullanır.

## Dosya ve sınıf açıklamaları

| Dizin veya yapılandırma | Sorumluluk |
|---|---|
| [`java/com/resfi/android/`](java/com/resfi/android/README.md) | Test girişlerinin haritası ve verinin çalışma ortamı. |
| [`java/com/resfi/android/bands/`](java/com/resfi/android/bands/README.md) | `ResistorOpenCvTest.kt` ve `ResistorPhotoReplayTest.kt` ile uygulamanın K1–K3 sınıfları. |
| [`build.gradle.kts`](../../build.gradle.kts) | `testInstrumentationRunner` değeri, JUnit 4.13.2 ve `androidx.test:runner:1.7.0`. |

## Algoritmaların çalışma mantığı

Testler `OpenCVLoader.initLocal` dönüşünü doğrular. Sentetik örnekler uygulamaya test kodundan sağlanır. Fotoğraf tekrar oynatma `resistorPhotoIds` verilmişse cihazın MediaStore girdilerinden fotoğraf baytlarını alır. Bağlı cihaz bulunan proje kökünden Windows için çalıştırma örneği şöyledir.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Fotoğraf kimliği ve beklenen renk sırası biçimi için [tekrar oynatma ayrıntıları](java/com/resfi/android/bands/README.md) kullanılır.

## Modüller arası veri akışı

| Kaynak | Hedef | Aktarılan veri |
|---|---|---|
| Gradle ve `AndroidJUnitRunner` | Enstrümantasyon sınıfları | Test seçimi ve argümanlar |
| Sentetik üretici veya MediaStore | [Üretim K1–K3](../main/java/com/resfi/android/README.md) | Bitmap, `NormalizedRoi` ve bant gözlemleri |
| Tekrar oynatma | Logcat ve uygulamanın harici dosya dizini | ROI, turkuaz kutulu teşhis PNG'si, K3 sonucu |

## Hata durumları ve sınırlamalar

Cihaz bağlantısı veya yerel OpenCV başlatması gereken testler bu ortama bağımlıdır. Kimlik argümanı yoksa tekrar oynatma JUnit varsayımıyla atlanır. Varsayılan [CI iş akışı](../../../.github/workflows/android.yml) JVM testini ve APK derlemesini çalıştırır.

## Akış şeması

```mermaid
flowchart TD
    A(["Bağlı Android cihaz testi"]) --> B["Gradle AndroidJUnitRunner test paketini çalıştırır"]
    B --> C{"Runner çalışabildi mi?"}
    C -->|Hayır| X["Cihaz veya kurulum hatası"]
    C -->|Evet| D["Sentetik ResistorOpenCvTest ve fotoğraf test seçimi"]
    D --> E{"resistorPhotoIds sağlandı mı?"}
    E -->|Hayır| F["Fotoğraf testi varsayım ile atlanır"]
    E -->|Evet| G["ResistorPhotoReplayTest.replayPhotos"]
    D --> H["OpenCV ile sentetik entegrasyon"]
    F --> J["JUnit sonuçları"]
    G --> J
    H --> J
    J --> Z(["Görev sonucu"])
    X --> Z
```
