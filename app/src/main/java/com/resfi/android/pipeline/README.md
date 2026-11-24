# Enjekte edilebilir K1–K3 zinciri

## Klasörün amacı

Arayüzlerle verilmiş ROI çıkarıcı, bant analizcisi ve çözümleyiciyi tek çağrıda zincirler. Entegrasyon senaryolarında aynı veri sözleşmeleriyle bileşen değiştirmeye olanak verir.

## Dosya ve sınıf açıklamaları

[`ResFiPipeline.kt`](ResFiPipeline.kt) bir `ResFiPipeline` sınıfı içerir. Kurucu üç uygulama alır. `analyze(frame: FrameInput): ReadResult` ROI sonucunu bir `when` ile ayırır.

## Algoritmaların çalışma mantığı

İlk `roiExtractor.extract(frame)` çağrılır. Ret ise neden `ReadResult.Rejected` içine taşınır. `Found` ise aynı ROI önce `bandAnalyzer.analyze`, ardından gözlemlerle birlikte `geometryDecoder.decode` çağrısına verilir.

## Modüller arası veri akışı

[Sözleşmeler](../contracts/README.md) girdi ve tipi belirler. Üç uygulama çağıran tarafından sağlanır. [Ana ekran](../README.md) eşdeğer aşamaları önizleme, kalite ve manuel seçim gereksinimleri için doğrudan çağırır.

## Hata durumları ve sınırlamalar

Zincir istisnaları yakalamaz. Boş bant listesi dahil K2 çıktısını çözümleyiciye iletir. Mod seçme, kalite ölçümü ve ekran durumu çağırana aittir.

## Akış şeması

```mermaid
flowchart TD
    A(["Başlangıç · analyze ve FrameInput"]) --> B["roiExtractor.extract"]
    B --> C{"RoiOutcome.Rejected mı?"}
    C -->|Evet| D["ReadResult.Rejected · aynı neden"]
    C -->|Hayır| E["bandAnalyzer.analyze · roi"]
    E --> F["geometryDecoder.decode · roi ve bands"]
    F --> G["ReadResult"]
    D --> H(["Bitiş"])
    G --> H
```
