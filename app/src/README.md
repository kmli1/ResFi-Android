# Uygulama kaynak kümeleri

## Klasörün amacı

`src` üretim kodu ile testleri Gradle kaynak kümelerine ayırır. Kümeler aynı uygulamanın farklı derleme ve çalışma ortamlarına hizmet eder.

## Dosya ve sınıf açıklamaları

| Kaynak kümesi | İçerik ve çıktı |
|---|---|
| [`main/`](main/README.md) | Başlatıcı, manifest, kaynak XML'i ve üretim Kotlin paketleri. APK'ya girer. |
| [`test/`](test/README.md) | Kotlin/JUnit sözleşme, renk, kalite, kod çözme ve piksel yüzeyi testleri. Yerel JVM görevi çalıştırır. |
| [`androidTest/`](androidTest/README.md) | Bitmap/OpenCV entegrasyonu ve isteğe bağlı MediaStore fotoğraf tekrar oynatma testi. Android koşucusuyla çalışır. |

## Algoritmaların çalışma mantığı

Her kaynak kümesi kendi derleme girdisini sağlar. `main` fotoğrafı K1–K3 aşamalarına verir. JVM testleri sentetik piksel dizisi veya veri modelleri üzerinden kuralları çağırır. Android testleri gerçek `Bitmap` ve yerel OpenCV ile üretim sınıflarını çağırır.

## Modüller arası veri akışı

Kümeleri [modül yapılandırması](../build.gradle.kts) derler. Test girdileri ve doğrulama yöntemleri ilgili README'lerde, giriş ve veri sözleşmeleri [üretim paketinde](main/java/com/resfi/android/README.md) açıklanır.

## Hata durumları ve sınırlamalar

`test` ve `androidTest` birbirinin çalışma ortamını karşılamaz. Fotoğraf tekrar oynatma için MediaStore kimlikleri test parametresi olarak sağlanır. Android testinde cihaz ve OpenCV başlatması gerekir.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · :app görevi"]) --> B{"Test görevi mi?"}
    B -->|Hayır| C["main · manifest, kaynaklar ve Kotlin"]
    B -->|Evet| D{"Bağlı cihaz görevi mi?"}
    D -->|Hayır| E["test · JUnit ve JVM"]
    D -->|Evet| F["androidTest · AndroidJUnitRunner"]
    F --> G{"Cihaz ve OpenCV hazır mı?"}
    G -->|Hayır| X["Cihaz testi başarısız"]
    G -->|Evet| H["Bitmap ve OpenCV testleri"]
    C --> I["Uygulama paketi"]
    E --> J["JUnit sonuçları"]
    H --> J
    I --> K(["Bitiş"])
    J --> K
    X --> K
```
