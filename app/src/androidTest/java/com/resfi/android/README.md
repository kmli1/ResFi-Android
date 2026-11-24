# Cihaz üzerindeki test paketi

## Klasörün amacı

Bu paket ağacı enstrümantasyonun üretim koduyla aynı ad alanını kullanır. Test sınıfları `bands` alt paketindedir. Cihazda uygulamanın analiz fonksiyonları doğrudan çağrılır.

## Dosya ve sınıf açıklamaları

| Başlangıç sınıfı | Girdi ve çıktı |
|---|---|
| [`ResistorOpenCvTest.kt`](bands/ResistorOpenCvTest.kt) · `ResistorOpenCvTest` | Sabit geometrili sentetik `Bitmap` girdisiyle `comparesOldAndNewOnSyntheticRois` ve `k1KeepsBothEndsOfTheAlignedBody`. Beklenen K1 görünürlüğü, x koordinatları ve K3 sonucu JUnit ile kontrol edilir. |
| [`ResistorPhotoReplayTest.kt`](bands/ResistorPhotoReplayTest.kt) · `ResistorPhotoReplayTest` | `replayPhotos` MediaStore kimlikleri ve isteğe bağlı doğrulanmış renklerle çalışır. K1/K2/K3 bilgisi, PNG ve isteğe bağlı renk assertion'ı üretir. |

## Algoritmaların çalışma mantığı

Sentetik entegrasyon aynı girdi üzerinde V4 taslağı ve fiziksel sonucu kaydeder. Tekrar oynatma gerçek fotoğrafı örnekleyip EXIF'e göre döndürür ve aynı ROI üzerinde iki renk yöntemiyle analiz yürütür. [Test uygulamalarının ayrıntıları](bands/README.md) girdi ve kısıtları ayrı açıklar.

## Modüller arası veri akışı

`AndroidJUnitRunner` [`app/build.gradle.kts`](../../../../../../build.gradle.kts) ile seçilir. [ROI](../../../../../main/java/com/resfi/android/roi/README.md), [bant](../../../../../main/java/com/resfi/android/bands/README.md) ve [decoder](../../../../../main/java/com/resfi/android/decoder/README.md) üretim paketleri Android test sürecine bağlanır. Arada Compose ekranı veya kamera kullanıcı etkileşimi yoktur.

## Hata durumları ve sınırlamalar

Fotoğraf tekrarı için geçerli MediaStore girdisi gerekir. Beklenen anotasyon yoksa ölçüm teşhis çıktısıdır. Sentetik test, sabit referansla hesap düzeyinde doğrulama yapar. Çözümlemenin gerçek çekimlerdeki performansı fotoğraf örneklemine bağlıdır.

## Akış şeması

```mermaid
flowchart TD
    A(["Android test paketi çağrısı"]) --> B{"Sentetik test seçili mi?"}
    B -->|Evet| C["ResistorOpenCvTest ile bilinen Bitmap"]
    B -->|Hayır| D["ResistorPhotoReplayTest ve MediaStore kimliği"]
    C --> E["Üretim sınıflarını Android ortamında çağır"]
    D --> E
    E --> F{"Senaryoda assertion var mı?"}
    F -->|Evet| G["Gözlemi beklenen referansla karşılaştır"]
    F -->|Hayır| H["Teşhis logu ve fotoğraf PNG'leri"]
    G --> I{"Beklenen veriyle eşleşiyor mu?"}
    I -->|Evet| J["JUnit başarılı"]
    I -->|Hayır| K["JUnit hata ve fark"]
    H --> Z(["Cihaz sonucu"])
    J --> Z
    K --> Z
```
