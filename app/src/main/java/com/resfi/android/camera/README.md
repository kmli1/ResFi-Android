# CameraX önizleme bileşeni

## Klasörün amacı

Arka kamera önizlemesini Compose içine taşımak için kullanılabilen K1 bileşeni. Fotoğraf alma ve analiz için ana ekranın sistem kamera akışı ayrıdır.

## Dosya ve sınıf açıklamaları

### [`CameraPreview.kt`](CameraPreview.kt)

`CameraPreview(modifier)` bir `@Composable` fonksiyondur. `LocalContext` değerini `ComponentActivity` olarak kullanır. `PreviewView` nesnesini `remember` ile saklar. `DisposableEffect` içinde `ProcessCameraProvider.getInstance` gelecek nesnesine ana yürütücüde dinleyici ekler. Dinleyici etkinse `Preview.Builder.build`, `setSurfaceProvider`, `unbindAll` ve `bindToLifecycle` sırasını izler. `AndroidView` bu yüzeyi `Box` içine yerleştirir.

## Algoritmaların çalışma mantığı

Arka kamera `CameraSelector.DEFAULT_BACK_CAMERA` ile seçilir. Kamera kullanım durumu `ComponentActivity` yaşam döngüsüne bağlanır. `onDispose` etkinlik bayrağını kapatır. Provider sonucu hazırsa bağları `unbindAll` ile çözer.

## Modüller arası veri akışı

Girdi `Modifier` ve Android etkinlik bağlamı, çıktı ekrana yerleşen `PreviewView` yüzeyidir. [Ana ekran](../MainActivity.kt) fotoğraf için `TakePicture` kullanır. Bu önizleme fonksiyonundan K1'e `FrameInput` veya `ImageAnalysis` akışı kurulmamıştır.

## Hata durumları ve sınırlamalar

Bağlamın `ComponentActivity` olması beklenir ve dönüşüm doğrudan yapılır. Provider/bağlama istisnaları `runCatching` ile yakalanır ve yığın izi yazılır. Bileşen kendi izin isteme arayüzünü içermez.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · CameraPreview compose edilir"]) --> B["PreviewView ve ProcessCameraProvider"]
    B --> C{"Dinleyici çalıştığında bileşen etkin mi?"}
    C -->|Hayır| Z(["Akış sonlanır"])
    C -->|Evet| D["Preview.Builder ve bindToLifecycle"]
    D --> E{"Bağlama başarılı mı?"}
    E -->|Hayır| F["Yığın izi"]
    E -->|Evet| G["AndroidView üzerinde arka kamera"]
    G --> H["onDispose · etkinliği kapat"]
    H --> I{"Provider hazır mı?"}
    I -->|Evet| J["unbindAll"]
    I -->|Hayır| Z
    J --> Z
    F --> Z
```
