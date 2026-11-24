# Gradle Wrapper dağıtım girişleri

## Klasörün amacı

Geliştirme makineleri ve CI için Gradle sürümünü ve indirme davranışını kaynak kontrolünde tanımlar. Wrapper JAR'ı çalıştırılabilir dağıtım başlatıcısıdır.

## Dosya ve sınıf açıklamaları

| Dosya | Sorumluluk |
|---|---|
| [`gradle-wrapper.properties`](gradle-wrapper.properties) | Gradle `gradle-9.4.1-bin.zip` dağıtım URL'si, indirme süresi sınırı, URL doğrulaması ve önbellek yerleri. |
| [`gradle-wrapper.jar`](gradle-wrapper.jar) | Gradle Wrapper ikili başlatıcısı. Uygulamanın Kotlin kaynak kodu bu JAR'dan gelmez. |

## Algoritmaların çalışma mantığı

`distributionUrl` Gradle hizmetinden 9.4.1 bin dağıtımını seçer. `distributionBase` ve `zipStoreBase` `GRADLE_USER_HOME`, `distributionPath` ve `zipStorePath` `wrapper/dists` değerindedir. `networkTimeout=10000` ve `validateDistributionUrl=true` tanımlıdır. Gradle kurulumu yerelde hazırsa önbellekle başlar. Gerektiğinde belirtilen dağıtımı indirir ve hazırlar.

## Modüller arası veri akışı

[`gradlew`](../../gradlew) veya [`gradlew.bat`](../../gradlew.bat) Wrapper JAR'a görevi aktarır. Dağıtım başlatıldıktan sonra [`settings.gradle.kts`](../../settings.gradle.kts) kök ve uygulama modülünü yükler. [`android.yml`](../../.github/workflows/android.yml) Linux başlatıcısını iki Gradle görevi için kullanır.

## Hata durumları ve sınırlamalar

Yerel dağıtım yoksa ağ erişimi, geçerli indirme konumu ve açılabilir Gradle paketi gerekir. Buradaki süre sınırı dağıtım indirmesini ilgilendirir. Android SDK veya uygulama bağımlılıklarının sürümleri başka Gradle dosyalarındadır.

## Akış şeması

```mermaid
flowchart TD
    A(["Wrapper başlatıcısı ve görev argümanları"]) --> B["gradle-wrapper.jar ve gradle-wrapper.properties"]
    B --> C{"9.4.1 dağıtımı önbellekte hazır mı?"}
    C -->|Evet| D["Yerel Gradle dağıtımını al"]
    C -->|Hayır| E["URL doğrulaması ve süre sınırı ile bin dağıtımını indir"]
    E --> F{"Dağıtım hazırlanabildi mi?"}
    F -->|Hayır| X["Wrapper başlatma hatası"]
    F -->|Evet| D
    D --> G["Gradle görev argümanlarını işle"]
    G --> Z(["Gradle çalışması devralır"])
    X --> Y(["Wrapper başarısız sonlanır"])
```
