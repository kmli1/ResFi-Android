Bu dosyadaki oturum kayıtları yapay zekâ yardımıyla hazırlanır. Her kayıt, yalnızca belirtilen oturumun erişilebilir bağlamını kapsar. Öğrenciler kayıtları kontrol etmekten, kaynakları doğrulamaktan ve teslim edilen çalışmanın tamamını açıklayabilmekten sorumludur.

## Oturum 1 — 11 Kasım 2026

### Oturum bilgileri
- Katılan öğrenci veya öğrenciler: Öğrenci tarafından doldurulacak.
- Kullanılan araç ve biliniyorsa model: ChatGPT / GPT-6.
- Çalışmanın amacı: ResFi Android için ortak başlangıç kod iskeleti, veri sözleşmeleri, ekip kuralları ve kurulum planı.
- İlgili uygulama commit'i veya pull request: Öğrenci tarafından sonradan eklenecek.

### Yapay zekâ katkısı
| İş | Katkı türü | İlgili dosya veya fonksiyon | Uygulama durumu |
|---|---|---|---|
| Kotlin/Compose başlangıç yapılandırması | Kod üretimi | Gradle, MainActivity.kt | ZIP içinde kaynak dosya oluşturuldu; Android'de test edilmedi |
| Kamera önizleme ve galeri seçimi | Kod üretimi | CameraPreview.kt, MainActivity.kt | ZIP içinde kaynak dosya oluşturuldu; cihazda doğrulanmadı |
| OpenCV yükleme kontrolü | Yöntem önerisi ve kod üretimi | MainActivity.kt | ZIP içinde kaynak dosya oluşturuldu; cihazda doğrulanmadı |
| Modül sınırları ve ortak Kotlin sözleşmeleri | Tasarım, test hazırlama | Contracts.kt, ContractsTest.kt | ZIP içinde oluşturuldu; testler çalıştırılmadı |
| Ekip işbirliği ve veri planı | Dokümantasyon | docs/, data/README.md | ZIP içinde oluşturuldu; öğrenci onayı bekliyor |

### Yöntem ve ders kapsamına uygunluk
- Kamera/galeri girişinin ardından klasik görüntü işleme için ROI, kontur, HSV/Lab ve geometrik kurallar planlandı.
- Çalışma zamanında derin öğrenme, eğitilmiş nesne tanıma, OCR, SVM veya k-NN eklenmedi.
- Yüklenen proje sadece iskelet, sınıf sözleşmeleri ve örnek UI içerir; tanıma doğruluğu ileri sürülmedi.

### Literatür taramasına yapay zekâ katkısı
- Android geliştirme belgeleri ile OpenCV paket dağıtımı araştırıldı; uygulama bağımlılık sürümlerine dayanak oluşturuldu.
- Akademik direnç tanıma makalelerinin kaynak doğrulaması bu oturumda yapılmadı; `Literatur.md` boş şablon olarak hazırlandı.

### Doğrulama ve açık sorunlar
- ZIP içeriğinin dosya yapısı otomatik olarak kontrol edilebilir; Android SDK, Gradle derleme ve telefon testi bu oturumda yapılmadı.
- Gradle Sync, kamera izinleri, OpenCV native yükleme ve testler ekip bilgisayarlarında doğrulanacak.
- Etiketli fotoğraflar, akademik literatür ve görüntü işleme modülleri henüz üretilmedi.
- Gerekirse sürüm/kurulum uyumsuzlukları gerçek hata kayıtlarına göre düzeltilecek.

### Öğrencinin dolduracağı bölüm
- Yapay zekâ çıktısında neyi değiştirdik veya reddettik, neden?
- Hangi kodu ve sonucu kendimiz kontrol ettik?
- Önerilen kaynaklardan hangilerini kendimiz okuyup doğruladık?
- Yapay zekânın kaynak bilgisi veya yorumunda hangi düzeltmeleri yaptık?
- Bu oturumda ne öğrendik?
- Kaydı kontrol eden öğrenciler:

## Oturum [Oturum Numarası] - 17.11.2026
### Oturum bilgileri
- Katılan öğrenci veya öğrenciler: Melissa (K2)
- Kullanılan araç ve biliniyorsa model: Gemini
- Çalışmanın amacı: K2 modülü kapsamında klasik görüntü işleme yöntemleriyle renk bant tespiti (`ProjectionBandAnalyzer`) ve HSV / CIE Lab renk sınıflandırma (`ColorClassifier`) bileşenlerinin geliştirilmesi ve birim testlerinin doğrulanması.
- İlgili uygulama commit'i veya pull request: [öğrenci sonradan ekleyecek]

### Yapay zekâ katkısı
| İş | Katkı türü | İlgili dosya veya fonksiyon | Uygulama durumu |
|---|---|---|---|
| Proje kurulumu ve Gradle Wrapper entegrasyonu | Hata ayıklama | `gradlew`, `gradlew.bat`, `gradle-wrapper.jar` | Dosyaya uygulandı ve test edildi |
| HSV kural tabanlı ve CIE Lab renk uzayı mesafe sınıflandırıcısı | Kod üretimi, yöntem önerisi | `colors/ColorClassifier.kt` (`classifyWithHsv`, `classifyWithLab`) | Dosyaya uygulandı ve test edildi |
| 1D Lab renk farkı izdüşüm profili ile bant tespiti | Kod üretimi, yöntem önerisi | `bands/ProjectionBandAnalyzer.kt` (`analyze`) | Dosyaya uygulandı |
| JVM birim testi için saf matematiksel renk dönüşümü ve test senaryosu | Hata ayıklama, test hazırlama | `BandAnalyzerTest.kt` | Dosyaya uygulandı ve test edildi (`BUILD SUCCESSFUL`) |

### Yöntem ve ders kapsamına uygunluk
- Kullanılan yöntemler: Gaussian bulanıklaştırma, CIE Lab renk uzayı dönüşümü, arka plan medyan kestirimi, 1D dikey izdüşüm profili (projection profile), adaptif tepe eşikleme ve HSV / CIE Lab renk sınıflandırması.
- Ders kapsamına uygunluk: Hiçbir derin öğrenme modeli, hazır nesne tanıma/OCR servisi, SVM veya k-NN sınıflandırıcısı kullanılmamıştır[cite: 1]. Tamamen klasik görüntü işleme ve geometrik/renk eşik kuralları uygulanmıştır[cite: 1].

### Literatür taramasına yapay zekâ katkısı
Bu oturumda literatür taramasına katkı sağlanmadı[cite: 11].

### Doğrulama ve açık sorunlar
- `.\gradlew.bat :app:testDebugUnitTest` komutu çalıştırılmış ve tüm birim testleri (`BUILD SUCCESSFUL`) geçmiştir.
- İlk sürümde `ColorClassifier` içinde OpenCV `Mat` kullanıldığı için JVM testinde `java.lang.UnsatisfiedLinkError` hatası alınmış, renk dönüşümleri saf matematiksel fonksiyonlara geçirilerek çözülmüştür.
- `ProjectionBandAnalyzer` sınıfının gerçek telefon kamerasından gelen 60 fotoğraflık veri seti ve K1'in `NormalizedRoi` çıktılarıyla saha testi henüz yapılmamıştır[cite: 12].

### Öğrencinin dolduracağı bölüm
- Yapay zekâ çıktısında neyi değiştirdik veya reddettik, neden?
- Hangi kodu ve sonucu kendimiz kontrol ettik?
- Önerilen kaynaklardan hangilerini kendimiz okuyup doğruladık?
- Yapay zekânın kaynak bilgisi veya yorumunda hangi düzeltmeleri yaptık?
- Bu oturumda ne öğrendik?
- Kaydı kontrol eden öğrenciler: