# Android uygulama modülü

## Klasörün amacı

Tek Android uygulama modülü olan `:app`, Kotlin ve Compose kaynaklarını, Android bildirim ve kaynaklarını, JVM birim testlerini ve cihaz testlerini bir araya getirir.

## Dosya ve sınıf açıklamaları

| Dosya veya alan | Rol |
|---|---|
| [`build.gradle.kts`](build.gradle.kts) | `com.android.application` ve `org.jetbrains.kotlin.plugin.compose` eklentileri, `com.resfi.android` ad alanı ve uygulama kimliği, sürüm `1 / 0.1.0-dev`, SDK, bağımlılık ve test koşucusu ayarları. |
| [`src/`](src/README.md) | `main`, `test` ve `androidTest` kaynak kümeleri. Birincisi APK kodunu, diğerleri ayrı test çıktılarını üretir. |

## Algoritmaların çalışma mantığı

Gradle, kökten gelen eklentileri uygular. `compileSdk` API 37 ve alt API 0, `targetSdk` 36 ve `minSdk` 26'dır. Java 17 kaynak/hedef ayarı ve `buildFeatures.compose` etkindir. Release için `isMinifyEnabled = false`. Compose UI, Foundation, Material3 ve önizleme BOM ile seçilir. Activity Compose `1.13.0` ve Core KTX `1.17.0` kullanılır. CameraX core, camera2, lifecycle ve view `1.6.2` ile, OpenCV `4.14.0` ile bağlanır. Debug UI tooling yalnız debug bağımlılığıdır.

## Modüller arası veri akışı

Kökteki [`settings.gradle.kts`](../settings.gradle.kts) modülü dahil eder. `assembleDebug` manifest ve kaynakları birleştirip Kotlin koduyla APK'ya paketler. `testDebugUnitTest` JUnit `4.13.2` ile JVM testini, `connectedDebugAndroidTest` JUnit ve AndroidX Runner `1.7.0` ile cihaz testini çalıştırır. Manifest ve giriş akışı [`src/main/`](src/main/README.md) altında.

## Hata durumları ve sınırlamalar

Eksik SDK, Gradle dağıtımı veya bağımlılık çözümleme hatası derlemeyi keser. Cihaz testleri bağlı Android ve OpenCV yerel kitaplıklarını gerektirir. CI akışı JVM testini ve debug APK'yi ayrı doğrular.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · Gradle görevi"]) --> B["settings.gradle.kts · :app"]
    B --> C["app/build.gradle.kts · eklentiler ve SDK"]
    C --> D{"SDK ve bağımlılıklar çözüldü mü?"}
    D -->|Hayır| E["Gradle hatası"]
    D -->|Evet| F{"Cihaz testi istendi mi?"}
    F -->|Evet| G["connectedDebugAndroidTest · AndroidJUnitRunner"]
    F -->|Hayır| H["assembleDebug veya testDebugUnitTest"]
    G --> I{"Görev başarılı mı?"}
    H --> I
    I -->|Evet| J["APK veya test sonucu"]
    I -->|Hayır| E
    E --> K(["Bitiş"])
    J --> K
```
