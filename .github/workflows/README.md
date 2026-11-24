# Android CI çalışma adımları

## Klasörün amacı

GitHub Actions üzerinde uygulama modülünün test ve debug derlemesini otomatik çalıştırır. İş akışı, tek bir `build` işi ile yapılandırılmıştır.

## Dosya ve sınıf açıklamaları

[`android.yml`](android.yml) iş akışı `Android CI` adını taşır. `main` dalına `push` ve hedefi `main` olan `pull_request` olaylarında `ubuntu-latest` üzerinde çalışır. `build` işi şu adımları sırayla içerir.

| Adım | Girdi ve çıktı |
|---|---|
| Checkout repository | `actions/checkout@v4` ile olayın çalışma ağacı. |
| Setup Java 17 | `actions/setup-java@v4`, Temurin, Java 17. |
| Setup Gradle | `gradle/actions/setup-gradle@v4`. |
| Setup Android SDK | `android-actions/setup-android@v4`. |
| Install Android SDK packages | `sdkmanager` ile `platforms;android-37.0` ve `build-tools;36.0.0`. |
| Grant Gradle execution permission | Linux çalışma ağacında `chmod +x ./gradlew`. |
| Run unit tests | `./gradlew :app:testDebugUnitTest --stacktrace`. |
| Build debug APK | `./gradlew :app:assembleDebug --stacktrace`. |

## Algoritmaların çalışma mantığı

CI adımları sırasıyla yürür. SDK ve Wrapper hazır olduğunda JVM testi çalışır. Test veya bir hazırlık komutu başarısız olursa sonraki normal adımlar çalışmaz. Derleme başarılı ise runner'da debug APK oluşturulur.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki ve veri |
|---|---|---|
| `android.yml` | [`gradlew`](../../gradlew) ve [Wrapper ayarı](../../gradle/wrapper/gradle-wrapper.properties) | Sabit Gradle ile iki modül görevi. |
| `android.yml` | [`app/build.gradle.kts`](../../app/build.gradle.kts) ve [JVM testleri](../../app/src/test/README.md) | Derleme/SDK yapılandırması, Kotlin testleri, APK ve Gradle durumu. |

## Hata durumları ve sınırlamalar

Sürüm, SDK kurulumu veya bağımlılık çözümlemesi hatası ilgili adımda görünür. Test ve derleme hatalarında `--stacktrace` çıktısı alınır. Akış dosyası APK'yı GitHub artifact olarak yükleyen adım ya da Android cihaz testi içermez.

## Akış şeması

```mermaid
flowchart TD
    A(["main push veya pull_request"]) --> B["Checkout ve Temurin 17"]
    B --> C["Gradle, Android SDK ve chmod"]
    C --> D{"Kurulum adımları tamamlandı mı?"}
    D -->|Hayır| X["Kurulum hatası"]
    D -->|Evet| E["testDebugUnitTest"]
    E --> F{"JVM testi başarılı mı?"}
    F -->|Hayır| Y["Test hatası ve stacktrace"]
    F -->|Evet| G["assembleDebug"]
    G --> H{"APK derlendi mi?"}
    H -->|Hayır| J["Derleme hatası ve stacktrace"]
    H -->|Evet| K["Runner üzerinde debug APK"]
    X --> Z(["CI sonucu"])
    Y --> Z
    J --> Z
    K --> Z
```
