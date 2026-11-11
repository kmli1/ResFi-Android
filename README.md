# ResFi Android — Aşama 0 / Ortak başlangıç

**Durum: başlangıç paketi.** Kamera önizlemesi, galeriden küçük önizleme, OpenCV yükleme
kontrolü, ortak Kotlin sözleşmeleri ve sözleşme testleri için kaynak kod hazırlanmıştır.
Direnç görüntüsünü tanıyan ROI/bant/renk/yön algoritmaları **henüz yazılmadı**.
Bu ortamda Android SDK/Gradle ile derleme yapılmadı; ilk gerçek senkronizasyon ve cihaz
çalıştırması ekip tarafından doğrulanmalıdır.

## 1) Android Studio'da projeyi oluşturup bu dosyaları yerleştirin

- Android Studio > New Project > **Empty Activity** (Jetpack Compose), proje adı `ResFi-Android`,
  paket adı `com.resfi.android`, dil Kotlin, min SDK **26**.
- Proje bir kez oluşturulduktan sonra Android Studio'yu veya projeyi kapatın.
- Bu ZIP içindeki `ResFi-Android/` klasörünün **içeriğini** Android Studio'nun oluşturduğu
  proje kök klasörüne kopyalayın; aynı adlı dosyaları değiştirin.
- Android Studio'nun oluşturduğu `gradlew`, `gradlew.bat` ve `gradle/wrapper/gradle-wrapper.jar`
  dosyalarını **silmeden bırakın**. Paket bu üç yürütücü dosyayı içermez.
- `gradle/wrapper/gradle-wrapper.properties` dosyası Gradle **9.4.1** için ayarlanmıştır.
- Android Studio > SDK Manager'dan **Android API 37** SDK'sını ve JDK 17'yi doğrulayın.
- Android Studio'da **Sync Project with Gradle Files** yapın.
- Gradle senkronizasyonu başarılıysa `Build > Make Project`, ardından bir Android telefonla **Run**.

### Windows PowerShell test komutları

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

Beklenen: uygulama açılır, kamera izni sorulur, kamera önizlemesi gösterilir,
OpenCV durumu belirtilir, galeriden fotoğraf seçilip küçük önizlemesi açılır.
**Beklenmeyen:** otomatik direnç okuma — bu Aşama 0'da uygulanmadı.

## 2) Teknoloji sürümleri (11 Kasım 2026 için sabitlendi)

| Bileşen | Seçilen sürüm |
|---|---|
| Android Gradle Plugin | 9.2.1 |
| Gradle | 9.4.1 |
| Compose Compiler / Kotlin | 2.3.21 |
| Compile SDK | 37 |
| Target SDK | 36 |
| Min SDK | 26 |
| Compose BOM | 2026.09.00 |
| CameraX | 1.6.2 |
| OpenCV resmi Android AAR | 4.14.0 |

Sürümler birbiriyle uyum hedefiyle seçilmiştir; bu ortamda Android build doğrulanmamıştır.
Yükseltmeler tüm ekipçe ve ayrı PR üzerinden yapılmalıdır.

## 3) Modül sınırları

| Kişi | Kendi klasörleri | Modül çıktısı |
|---|---|---|
| K1 | `camera/`, `roi/`, `pipeline/`, `MainActivity.kt` | `RoiOutcome` |
| K2 | `bands/`, `colors/` | `List<BandObservation>` |
| K3 | `geometry/`, `decoder/`, `evaluation/` | `ReadResult` |
| Ortak | `contracts/` | Versiyonlanan arayüz sözleşmesi |

K2, örnek normalize edilmiş ROI görüntüleriyle; K3, örnek `BandObservation` listeleriyle
bağımsız çalışabilir. K1 akışı sonradan bağlar. **Contracts değişikliği için üç üye onayı** gerekir.

## 4) GitHub başlangıcı

Yeni boş bir ortak GitHub deposu açın: `ResFi-Android` (henüz otomatik oluşturulmadı).
GitHub kullanıcı adlarını `docs/TEAM_RULES.md` içine yazın. K1 ilk bootstrap PR'ını açar;
K2/K3 dosyaları inceleyip gerçek kontrol yapmadan onay vermez.

```powershell
git init
git branch -M main
git add .
git commit -m "chore: bootstrap ResFi Android contracts and camera shell"
# GitHub'da yeni boş repo açtıktan sonra gerçek adresi kullanın:
git remote add origin https://github.com/KULLANICI/ResFi-Android.git
git push -u origin main
```

İlk commit dışındaki işlerde `main` üzerinde doğrudan geliştirme yapılmaz.
Her üye güncel main'den `feat/k1-roi`, `feat/k2-bands`, `feat/k3-geometry` dallarını açar.

## 5) Akademik ders sınırları

- 10 **farklı** dört bantlı kart × 6 koşul = 60 gerçek fotoğraf.
- Kartların 7'si geliştirme (42 fotoğraf), 3'ü son test (18 fotoğraf), kartlar birbirine karışmaz.
- İlk etapta **10 gerçek başlangıç fotoğrafı**, etiket örneği ve çekim planı.
- En az 5 kaynak, bunların en az 3'ü akademik.
- En az 2 yöntem/parametre karşılaştırması; en az iki zorlayıcı koşul (ışık + açı).
- Renk tanımada derin öğrenme, OCR, SVM ve k-NN kullanılmaz.
- Her kişi en az bir görüntü işleme bileşeni ve incelenmiş PR sunar.
- `YapayZeka.md` her anlamlı AI oturumunda güncellenir; gerçekten test edilmeyen başarı ilan edilmez.

Devam için: `docs/DAY0_CHECKLIST.md`, `docs/CONTRACTS.md`, `docs/TEAM_RULES.md`.
