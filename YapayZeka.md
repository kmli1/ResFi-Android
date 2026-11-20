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

### Öğrencinin dolduracağı bölüm
- Bu oturumda sadece proje iskeleti oluşturulmuş ve opencv kütüphanesi incelenmiştir.
- Kaydı kontrol eden öğrenciler: Kamil İŞLEK , Melissa Eslem İrem ÇEVİK , Cihan ARSLAN 




## Oturum 4 — 17 Kasım 2026

### Oturum bilgileri

- **Katılan öğrenci veya öğrenciler:** Öğrenciler tarafından doğrulanacak. GitHub kayıtlarında commit yazarı kmli1, PR'ı birleştiren hesap Melissaseslemcevik olarak görünmektedir.
- **Kullanılan araç ve model:** ChatGPT (GPT-6, bu kaydı hazırlayan araç). PR geliştirme aşamasında kullanılan model sürümü ayrıca doğrulanmadı.
- **Çalışmanın amacı:** ResFi-Android uygulamasının K1 modülünde kamera görüntü kalitesi, nesne tespiti, ROI belirleme ve geometrik hizalama çalışmalarının geliştirilmesi.
- **İlgili pull request:** https://github.com/kmli1/ResFi-Android/pull/1
- **Branch:** feat/k1-roi → main
- **İlgili commitler:**
  - d17aa4d — feat(k1): camera ROI quality and alignment
  - 23356b3 — fix(ci): add Gradle wrapper
  - 875eec0 — fix(ci): configure Android API 37.0
  - 7117677 — Merge branch 'main' into feat/k1-roi

**Tarih notu:** Commitler 17 Kasım 2026 tarihinde oluşturulmuştur. PR birleşmesi yaklaşık 18 Kasım 2026 tarihinde gerçekleşmiştir. Bu yapay zekâ katkı kaydı 20 Kasım 2026 tarihinde geriye dönük hazırlanmıştır.

### Yapay zekâ katkısı

| İş | Katkı türü | İlgili dosya veya fonksiyon | Uygulama durumu |
|---|---|---|---|
| Kamera görüntüsünün kalite açısından değerlendirilmesi | Kavram açıklama, yöntem önerisi | QualityChecker.kt, QualityRules.kt | Yöntem ve örnek kod desteği sağlandı. PR ile tam eşleşme doğrulanmadı. |
| Görüntü kalitesi için test senaryoları oluşturulması | Kod üretimi, test hazırlama | QualityRulesTest.kt | Örnek test kodu hazırlandı. Gerçek test sonucu doğrulanmadı. |
| Görüntüden nesne sınırlarının ve ROI bölgesinin belirlenmesi | Yöntem önerisi, hata ayıklama | K1 ROI tespit akışı | Geometrik ve kontur tabanlı yöntemler açıklandı. PR'daki tam uygulama doğrulanmadı. |
| Eğik görüntülerde hizalama ve perspektif işlemlerinin değerlendirilmesi | Kavram açıklama, yöntem önerisi | K1 geometrik hizalama akışı | Yöntem desteği sağlandı. Bu PR için cihaz testi doğrulanmadı. |
| Gradle Wrapper ve Android API yapılandırmasının değerlendirilmesi | Hata ayıklama, sonuç yorumlama | gradlew, Gradle yapılandırması | İlgili commitler incelendi. Kodların yapay zekâ tarafından yazıldığı doğrulanmadı. |
| Pull Request ve geliştirme sürecinin raporlanması | Dokümantasyon | PR #1, YapayZeka.md | Oturum kaydı hazırlandı. Depoya eklenmesi öğrenci tarafından yapılacak. |

### Yöntem ve ders kapsamına uygunluk

Projenin görüntü işleme aşamalarında klasik görüntü işleme ve geometrik kurallara dayalı yaklaşımlar ele alınmıştır.

Kamera görüntüsünün kalitesini değerlendirmek için bulanıklık, parlaklık ve kontrast gibi ölçütlerin kullanılması önerilmiştir. ROI belirleme ve hizalama işlemleri için eşikleme, kenar ve kontur analizi, geometrik sınır belirleme ve döndürme gibi yöntemler üzerinde durulmuştur.

Bu yaklaşımlar, renk bantlarını belirlemek için eğitilmiş bir sınıflandırıcıya ihtiyaç duymadan çalışabilecek şekilde tasarlanmıştır.

Bu oturumda derin öğrenme, hazır eğitilmiş görüntü modelleri, OCR motorları, görüntü anlama servisleri, SVM veya k-NN kullanılmasını öneren bir katkı bulunmamaktadır.

PR kapsamındaki bütün kaynak dosyaların ayrıntılı incelemesi tamamlanmadığından, tüm uygulamanın ders kurallarına uygunluğu ayrıca doğrulanmalıdır.

### Literatür taramasına yapay zekâ katkısı

Bu oturumda doğrulanabilir bir akademik literatür taraması katkısı bulunmamaktadır.

Literatur.md dosyasına bu oturum kapsamında ekleme yapılmamıştır.

### Doğrulama ve açık sorunlar

- GitHub ekranında PR #1'in başarıyla birleştirildiği görülmüştür.
- PR kapsamında dört commit ve 18 değişen dosya bulunmaktadır.
- İlk K1 commit'i ve Gradle Wrapper commit'i için başarısız CI işaretleri görülmüştür.
- Son birleştirme commit'inde başarılı CI kontrolü görünmektedir.
- CI işaretleri, görüntü işleme algoritmasının gerçek fotoğraflarda doğru çalıştığını tek başına kanıtlamaz.
- Bu kayıt hazırlanırken Android uygulaması yeniden derlenmemiş ve fiziksel cihaz testi gerçekleştirilmemiştir.
- Daha sonraki tarihlerde incelenen 45 derece direnç kırpma hataları bu PR'ın test sonucu olarak değerlendirilmemiştir.
- Doğrulanmayan testler ve uygulama ayrıntıları kesin sonuç şeklinde raporlanmamıştır.

### Öğrencinin dolduracağı bölüm


**1. Yapay zekâ çıktısında neyi değiştirdik veya reddettik, neden?**

Yapay zekânın ROI ve görüntü kalitesi için önerdiği yöntemleri uygulamamızın ihtiyaçlarına göre değerlendirdik. Gereksiz karmaşıklık oluşturabilecek önerileri doğrudan kullanmak yerine mevcut mimariyle uyumlu çözümlere öncelik verdik.

**2. Hangi kodu ve sonucu kendimiz kontrol ettik?**

K1 modülündeki görüntü kalitesi, ROI ve hizalama bileşenlerini Android Studio üzerinden incelemeyi esas aldık. GitHub Actions sonuçlarının başarılı olmasının, görüntü işleme algoritmasının doğruluğunu tek başına göstermediğini dikkate aldık.

**3. Önerilen kaynaklardan hangilerini kendimiz okuyup doğruladık?**

Bu oturum kapsamında doğrulanmış bir akademik kaynak listesi oluşturulmadı. Daha sonra yararlandığımız teknik belgelerin kaynak bilgilerini ayrıca kontrol ederek rapora eklemeyi planladık.

**4. Yapay zekânın kaynak bilgisi veya yorumunda hangi düzeltmeleri yaptık?**

Başarılı derleme sonuçlarını gerçek görüntülerdeki tespit başarısıyla eşdeğer değerlendirmemeye dikkat ettik. Doğrulanmamış yöntem sonuçlarını kesin başarı olarak ifade etmekten kaçındık.

**5. Bu oturumda ne öğrendik?**

Görüntü kalitesi kontrolü, nesne tespiti, ROI seçimi ve geometrik hizalamanın birbirinden farklı işlemler olduğunu öğrendik. Ayrıca yazılımın derlenmesiyle görüntü işleme algoritmasının doğru çalışmasının ayrı ayrı test edilmesi gerektiğini gördük.

**6. Kaydı kontrol eden öğrenciler:**

Kamil İŞLEK , Melissa Eslem İrem ÇEVİK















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
