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
