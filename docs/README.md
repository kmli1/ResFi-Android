# Teknik notlar ve ekip entegrasyonu

## Klasörün amacı

Ekip başlangıç planını, ortak sözleşme kurallarını, aşamalı entegrasyonu ve PR denetimini bir arada tutar. Bu Markdown dosyaları iş akışını anlatır. Yürütülen fotoğraf analizi üretim kaynak kümesindedir.

## Dosya ve sınıf açıklamaları

| Belge | Sorumluluk ve içerik |
|---|---|
| [`CONTRACTS.md`](CONTRACTS.md) | Dört veri modelinin üretici/tüketici haritası, sol üst başlangıç ve yarı açık aralık, renk kümesi, kural skoru ve onay prosedürü. Taslaktır. |
| [`DAY0_CHECKLIST.md`](DAY0_CHECKLIST.md) | 11 Kasım 2026 başlangıç listesi, JDK 17/API 37, Android Studio ve ekip yetkileri, ilk fotoğraf işi, cihaz açılışı ve test kabulü. |
| [`INTEGRATION.md`](INTEGRATION.md) | K1 ROI, K2 bant, K3 okuma ve arayüz bağlantısı için aşamalar. Derleme, sözleşme ve Git çakışması teşhisi ile PR öncesi komutlar. |
| [`TEAM_RULES.md`](TEAM_RULES.md) | K1, K2 ve K3 sahipliği, dal örnekleri, çapraz inceleme, ortak dosya değişikliği, AI kayıt ve ölçüm kuralları. |

## Algoritmaların çalışma mantığı

Belgelenen geliştirme sırası önce sözleşmeyi ortaklaştırır. Ardından K1'den bilinen bir `NormalizedRoi` K2'ye, `BandObservation` listesi K3'e taşınır. K3'ün `ReadResult` kabul/ret tipleri ekran bağlantısına temel olur. Bir arayüz değişikliğinde etkilenen üretici/tüketiciyle Issue üzerinden doğrulanır, sözleşme, test ve belge birlikte incelenir. Ekip planında önce uygulama derlemesi ve birim testlerinin kanıtı, ardından PR incelemesi yer alır.

## Modüller arası veri akışı

| Kaynak | Hedef | İlişki | Veri |
|---|---|---|---|
| `CONTRACTS.md` | [`Contracts.kt`](../app/src/main/java/com/resfi/android/contracts/Contracts.kt) | Sözleşme taslağının üretim kaynağı | `FrameInput`, `RoiOutcome`, `BandObservation`, `ReadResult` |
| `INTEGRATION.md`, `TEAM_RULES.md` | [Ana akış](../app/src/main/java/com/resfi/android/README.md) | Planlanan K1–K3 bağlantısını güncel kodla eşleme | K1–K3 girişleri ve ekran bağlantısı |
| `DAY0_CHECKLIST.md`, `TEAM_RULES.md` | [`YapayZeka.md`](../YapayZeka.md) ve [PR şablonu](../.github/pull_request_template.md) | Çalışma kaydı, test ve kanıt | Ekipçe doldurulan Markdown |

## Hata durumları ve sınırlamalar

`DAY0_CHECKLIST.md` içindeki dört sözleşme testi bir başlangıç kabul maddesidir. Güncel test kapsamı [JVM](../app/src/test/README.md) ve [Android](../app/src/androidTest/README.md) sayfalarındadır. `TEAM_RULES.md` K1'in bağlantıyı yalnız `pipeline/` üzerinden kurmasını planlar. Güncel `MainActivity` üretim K1–K3 sınıflarını doğrudan çağırır. Kod imzaları ve eşikler için ilgili kaynak paketi README'si ve kaynak dosyası geçerlidir.

## Akış şeması

```mermaid
flowchart TD
    A(["Ekip entegrasyonu başlar"]) --> B["CONTRACTS ve Kotlin tiplerini ortaklaştır"]
    B --> C["Örnek NormalizedRoi ile K2'yi çalıştır"]
    C --> D["BandObservation ile K3 kabul veya reti denetle"]
    D --> E["UI bağlantısı ve uçtan uca veri"]
    E --> F{"Derleme ve test kanıtı yeterli mi?"}
    F -->|Hayır| G["INTEGRATION içindeki hata yolunu izle"]
    G --> E
    F -->|Evet| H["PR şablonu ve ekip incelemesi"]
    H --> I{"İnceleme tamamlandı mı?"}
    I -->|Hayır| E
    I -->|Evet| J(["Belgelenen entegrasyon kabulü"])
```
