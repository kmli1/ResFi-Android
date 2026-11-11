# Entegrasyon denetimleri

Aşama 0: `contracts/` sabitlenir, herkes aynı paketi derleyebilir.

Aşama 1 (erken entegrasyon): K1 örnek `NormalizedRoi` üretir; K2'nin band analizine verilir.
Aşama 2: K2 çıktısı K3'e geçer; K3 kabul/ret döndürür.
Aşama 3: K1 akışı Android UI'ya bağlar, test verisinde uçtan uca tekrar çalıştırır.

**Hata halinde:**
- Derleme hatası: ortak sözleşme ve Gradle sürümleri kontrol edilir.
- Renk/konum uyumsuzluğu: `BandObservation` kontratında x aralığı ve renk enum'u incelenir.
- Kabul/ret uyumsuzluğu: `ReadResult` kullanılır; sayı uydurulmaz.
- Git çakışması: `git status`, ilgili iki üyenin ortak çözümü, yeniden test, yeni push.
- Gerekiyorsa `git merge --abort` ile tamamlanmamış merge geri alınır.

## PR öncesi kontrol

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
git status
git diff --check
```

Sadece `git diff --check` davranış testi değildir. Gerçek test çıktısını PR'a yazın.
