# Gradle başlatma yapılandırması

## Klasörün amacı

Projeyi sabit Gradle dağıtımıyla başlatan Wrapper dosyalarını taşır. Modül ve bağımlılık çözümlemesi proje kökündeki Gradle Kotlin DSL dosyalarında tanımlanır.

## Dosya ve sınıf açıklamaları

| Dizin veya dış bağlantı | Sorumluluk |
|---|---|
| [`wrapper/`](wrapper/README.md) | Wrapper JAR'ı ve dağıtım özellik dosyası. |
| [`gradlew`](../gradlew), [`gradlew.bat`](../gradlew.bat) | Linux/macOS ve Windows komut başlangıçları. |
| [`settings.gradle.kts`](../settings.gradle.kts) | Eklentiler için Google, Maven Central ve Gradle Plugin Portal. Bağımlılıklar için Google ve Maven Central. `FAIL_ON_PROJECT_REPOS`. Kök kimliği `ResFi-Android`, modül `:app`. |
| [`build.gradle.kts`](../build.gradle.kts), [`gradle.properties`](../gradle.properties) | Android ve Compose eklenti sürümleri ile proje genelinde Gradle JVM ve AndroidX ayarları. |

## Algoritmaların çalışma mantığı

Kök başlatıcı Wrapper'ı çalıştırır, o da Gradle 9.4.1 bin dağıtımını çözer. Gradle `settings.gradle.kts` üzerinden tek uygulama modülünü ve depo politikasını kurar. `gradle.properties` JVM'e 2048 MB azami yığın ve UTF-8 dosya kodlaması verir. AndroidX, paralel görevler, önbellek ve paralel senkronizasyon etkindir. Modül görevi bağımlılıkları [`app/build.gradle.kts`](../app/build.gradle.kts) içinden alır.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Veri |
|---|---|---|---|
| Wrapper başlatıcısı | `wrapper/gradle-wrapper.jar` | Java başlangıcı | Gradle görev argümanları |
| `wrapper/gradle-wrapper.properties` | Wrapper JAR ve araç dağıtımı | Sabit sürüm ve önbellek yolu | Dağıtım URL'si ve süre sınırı |
| `settings.gradle.kts` | [Uygulama modülü](../app/README.md) | Dahil edilen Gradle projesi | Depolar, eklentiler, `:app` |

## Hata durumları ve sınırlamalar

Wrapper için uygun Java ortamı ve yerelde olmayan Gradle dağıtımına erişim gerekir. Modülün ayrıca Android SDK'sı ve Maven bağımlılıkları gerekir. Depo tanımını modül içinde eklemek `FAIL_ON_PROJECT_REPOS` politikasına takılır. Uygulama paketinin Android yapılandırması `app/` belgesindedir.

## Akış şeması

```mermaid
flowchart TD
    A(["Gradle görevi istenir"]) --> B["İşletim sistemindeki Wrapper başlatıcısı"]
    B --> C["wrapper dosyalarıyla sabit Gradle 9.4.1 dağıtımını çöz"]
    C --> D{"Gradle başlatılabildi mi?"}
    D -->|Hayır| X["Java, önbellek veya ağ hatası"]
    D -->|Evet| E["settings.gradle.kts ile :app ve depoları yükle"]
    E --> F{"Görev yapılandırması geçerli mi?"}
    F -->|Hayır| Y["Eklenti, depo veya modül hatası"]
    F -->|Evet| G["Gradle görevi, test veya APK çıktısı"]
    X --> Z(["Gradle sonucu"])
    Y --> Z
    G --> Z
```
