# Android üretim kaynak kümesi

## Klasörün amacı

Başlatma sözleşmesi, işletim sistemi bileşenleri, APK kaynakları ve fotoğraf analizi kodu burada birleşir.

## Dosya ve sınıf açıklamaları

| Dosya veya alan | Rol |
|---|---|
| [`AndroidManifest.xml`](AndroidManifest.xml) | `CAMERA` iznini bildirir. `android.hardware.camera` isteğe bağlıdır. `MainActivity` başlatıcıdır ve `exported=true`. Uygulama etiketi `ResFi Android`, tema `Theme.Material.Light.NoActionBar`, yedek `allowBackup=false`. |
| [`res/`](res/README.md) | Kamera JPEG'leri için `FileProvider` yolu. |
| [`java/com/resfi/android/`](java/com/resfi/android/README.md) | Compose ekranı ve K1–K3 Kotlin paketleri. |

## Algoritmaların çalışma mantığı

`FileProvider` manifestte `${applicationId}.fileprovider` yetkisiyle tanımlanır. `exported=false` ve `grantUriPermissions=true` ayarlarıyla URI bazlı erişim verir. `android.support.FILE_PROVIDER_PATHS` meta verisiyle `@xml/file_paths` kaynağı yüklenir. `MAIN` ve `LAUNCHER` filtresi `MainActivity.onCreate` girişini başlatır.

## Modüller arası veri akışı

Manifest ve XML [Gradle modülüne](../../build.gradle.kts) paketleme girdisi, `MainActivity` ise kamera hedef URI'si ve analiz başlangıcı sağlar. Galeri girişi `GetContent`, çekim girişi `TakePicture` sözleşmesidir.

## Hata durumları ve sınırlamalar

Kamera özelliğinin isteğe bağlı olması, seçili cihazda çalışır durumda bir kamera uygulaması bulunduğunu garanti etmez. `MainActivity` kamera izni reddi, kamera başlatma hatası ve açılmayan görüntü için ekran mesajı üretir.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · APK açılışı"]) --> B["AndroidManifest.xml · MAIN ve LAUNCHER"]
    B --> C["MainActivity.onCreate ve Compose"]
    C --> D{"Kamera seçildi mi?"}
    D -->|Hayır| E["GetContent · galeri URI"]
    D -->|Evet| F{"Kamera izni sağlandı mı?"}
    F -->|Hayır| G["İzin mesajı"]
    F -->|Evet| H["FileProvider · @xml/file_paths"]
    H --> I{"Çekim URI oluşturuldu mu?"}
    I -->|Hayır| J["Kamera hatası"]
    I -->|Evet| K["TakePicture · JPEG"]
    K --> L["decodeSmallPreview"]
    E --> L
    G --> M(["Bitiş"])
    J --> M
    L --> M
```
