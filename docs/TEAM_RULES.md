# Ekip çalışma kuralları

| Alan | Kişi 1 | Kişi 2 | Kişi 3 |
|---|---|---|---|
| İsim | Öğrenci dolduracak | Öğrenci dolduracak | Öğrenci dolduracak |
| GitHub kullanıcı adı | Doldurulacak | Doldurulacak | Doldurulacak |
| Ana görev | Android/ROI/entegrasyon | Bant/HSV/Lab | Geometri/yön/kod |
| Ana PR inceleyici | K2 | K3 | K1 |

1. Herkes aynı repo, kendi GitHub hesabı ve kısa ömürlü branch kullanır.
2. Hiç kimse başkasına ait klasöre habersiz düzenleme yapmaz.
3. `contracts/`, `build.gradle.kts`, `AndroidManifest.xml` gibi ortak dosyalarda değişiklik önce Issue ile konuşulur.
4. PR başlığında görev kodu; açıklamada ekran görüntüsü/ara çıktı ve test sonucu bulunur.
5. Bir PR en az bir **başka öğrenci** tarafından gerçekten incelenir.
6. `main` derlenebilir tutulur; başarısız testli veya eksik bağlantılı PR birleştirilmez.
7. Tek PR'da mümkünse yalnız tek mantıksal görev bulunur; üç kişinin haftalık çalışmasını son gün birleştirmeyin.
8. Sözleşme değişimlerinde üç üyenin onayı aranır; K2/K3'e haber vermeden K1 API değiştirmez.
9. Her PR'dan önce güncel main'i alın ve yeniden test edin.
10. Görüntü işleme başarı ölçümleri yalnız gerçek etiketli veri üstünde hesaplanır.
11. AI kullanım kayıtları ortak `YapayZeka.md` dosyasında tutulur, başkalarının oturumlarını silmeyin.

## İlk görev dalları

- K1: `feat/k1-roi`
- K2: `feat/k2-bands`
- K3: `feat/k3-geometry`

## Entegrasyon protokolü

K1 ROI -> K2 bant ve renk -> K3 geometri/decoder -> K1 pipeline UI.
K2 ve K3 kendi test örnekleriyle geliştirme yaparken diğer modülleri beklemez.
Her modül ayrı PR'da birleşir. Sonra K1 yalnız `pipeline/` üzerinden çağrıları bağlar.
