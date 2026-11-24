# Android kaynakları

## Klasörün amacı

İşletim sisteminin XML kaynak kimlikleri üzerinden uygulama yapılandırmasını bulduğu üretim kaynak dizinidir. Buradaki alt dizin kamera paylaşım yolunu sağlar.

## Dosya ve sınıf açıklamaları

[`file_paths.xml`](xml/file_paths.xml) bir `paths` ve bir `cache-path` içerir. `name=camera_images` URI'deki mantıksal köktür, `path=camera/` ise uygulamanın `cacheDir` içindeki fiziksel alt dizindir. Manifest `@xml/file_paths` kaynak kimliğini `FileProvider` meta verisine bağlar. Ekran bileşenleri [`MainActivity.kt`](../java/com/resfi/android/MainActivity.kt) içindeki Compose fonksiyonlarıyla çizilir.

## Algoritmaların çalışma mantığı

Android kaynak derlemesi dosya adından `xml/file_paths` kimliğini üretir. Çalışma zamanında sağlayıcı önbelleğin `camera/` alt yolunda bir dosya için `content://` URI oluşturur. `MainActivity` önce `File(context.cacheDir, "camera")` dizinini hazırlar ve `File.createTempFile` ile `resfi_` ön ekli `.jpg` oluşturur. `FileProvider.getUriForFile` yolu manifestteki `${applicationId}.fileprovider` yetkisiyle eşleştirir. Hedef URI `pendingPhotoUri` durumunda tutulur ve `TakePicture` çağrısına verilir.

## Modüller arası veri akışı

[Manifest](../AndroidManifest.xml) kaynak adını, `MainActivity` dosya konumu ve sağlayıcı yetkisini, [XML](xml/file_paths.xml) paylaşılabilir önbellek alt yolunu tanımlar.

## Hata durumları ve sınırlamalar

Yanlış kaynak başvurusu paketleme aşamasını, yetki veya dosya yolu uyumsuzluğu ise `FileProvider.getUriForFile` çağrısını etkiler. Alt dizin oluşturulamazsa `check` başarısız olur. URI üretimi veya çekim başlatması hata verirse `runCatching` bekleyen URI'yi temizler ve ekrana mesaj taşır. Kamera iptalinde çekim işlenmez.

`res/xml` dosyaları Android kaynak derlemesine girdiği için bu alt dizinin açıklaması doğrudan `res` README'sinde tutulur. [Android kaynak birleştiricisi](https://android.googlesource.com/platform/tools/base/+/master/sdk-common/src/main/java/com/android/ide/common/res2/ResourceSet.java#370)

## Akış şeması

### Kaynağın manifest ile bağlantısı

```mermaid
flowchart TD
    A(["Başlangıç · Android kaynak işleme"]) --> B["res/xml/file_paths.xml"]
    B --> C["Manifest meta verisi · @xml/file_paths"]
    C --> D{"Sağlayıcı yolu çözüldü mü?"}
    D -->|Hayır| E["Kamera URI oluşturma hatası"]
    D -->|Evet| F["FileProvider.getUriForFile"]
    F --> G["TakePicture hedefi"]
    E --> H(["Bitiş"])
    G --> H
```

### JPEG hedefi ve kamera çağrısı

```mermaid
flowchart TD
    A(["Başlangıç · kamera çekimi"]) --> B["cacheDir/camera ve geçici JPEG"]
    B --> C{"Dosya hazır mı?"}
    C -->|Hayır| E["Kamera açılamadı mesajı"]
    C -->|Evet| D["FileProvider.getUriForFile · camera_images"]
    D --> F{"URI üretildi mi?"}
    F -->|Hayır| E
    F -->|Evet| G["TakePicture URI ile çağrılır"]
    E --> H(["Bitiş"])
    G --> H
```
