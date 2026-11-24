# Kart veri seti planı ve etiketler

## Klasörün amacı

Ders kapsamındaki kart veri setinin kayıt biçimi ve deney ayrımını tanımlar. Veri hazırlama işlemi ekip tarafından yürütülür. Bu dizinde etiket şablonu ve yer tutucu klasörler bulunur.

## Dosya ve sınıf açıklamaları

| Dosya veya klasör | İçerik |
|---|---|
| [`labels-template.csv`](labels-template.csv) | Başlık satırı olan CSV etiket şablonu. Kimlik ve ayrım sütunları `image_id`, `card_id`, `split`, `session_id`. Çekim koşulları `lighting`, `angle`, `background`. Referans `band1`–`band4`, `expected_ohm`, `expected_tolerance_percent`. İkinci kişi denetimi `reviewed_by`. |
| [`development/`](development/.gitkeep) | Geliştirme kartlarına ayrılmış depo konumu. Şu anda yer tutucu içerir. |
| [`test/`](test/.gitkeep) | Final kartlarına ayrılmış depo konumu. Şu anda yer tutucu içerir. |

## Algoritmaların çalışma mantığı

Ders planı yön işaretli 10 farklı dört bantlı kartın altı gerçek çekim koşulunda çekilmesini öngörür. Toplam hedef 60 karedir. Ayrım kart kimliğiyle yapılır. Yedi kartın 42 görüntüsü geliştirmeye, üç kartın 18 görüntüsü final teste ayrılır. Aynı kartın benzer kareleri birlikte kalır. Final kartları ayar sırasında kullanılmaz ve ayrı çekim oturumu içerir. Kim, ne zaman ve hangi koşulda çekti kaydedilir. Başka bir ekip üyesi referans etiketleri denetler. Pozitif çekimler ve yanıltıcı/boş negatif örnekler deney kayıtlarında ayrılır.

## Modüller arası veri akışı

Bu CSV takımın referans hazırlama şablonudur. [`MetricsEvaluator.kt`](../app/src/main/java/com/resfi/android/evaluation/MetricsEvaluator.kt) çağıran tarafından üretilen `EvaluationSample` listesini ve `ReadResult` tahminlerini alır. Fotoğrafın uygulamaya verilmesi kullanıcı arayüzü veya [cihaz tekrar oynatma testi](../app/src/androidTest/java/com/resfi/android/bands/README.md) üzerinden gerçekleşir. CSV satırlarından değerlendirme nesnesi üretimi için depoda otomatik okuyucu bulunmaz.

## Hata durumları ve sınırlamalar

Şablonda gerçek ölçüm ya da fotoğraf satırı bulunmadığından burada bir doğruluk sonucu hesaplanamaz. Fiziksel direnç cihaz anlık görüntüleri ve kart veri planı farklı referans kaynaklarıdır. Kart kimliğinin iki ayrımda kullanılması, eksik bant etiketi veya yanlış değer, elle yapılan doğrulamada düzeltilir. Pozitif örneğin eksik referans alanları değerlendiricide doğru kabul üretmez.

## Akış şeması

```mermaid
flowchart TD
    A(["Kart ve çekim koşullarını seç"]) --> B["Altı koşul, image_id, card_id ve session_id"]
    B --> C{"Kart geliştirme kümesine mi ayrıldı?"}
    C -->|Evet| D["development ve split etiketi"]
    C -->|Hayır| E["test ve ayrı çekim oturumu"]
    D --> F["labels-template.csv alanlarını doldur"]
    E --> F
    F --> G{"Bant, değer ve ayrım ikinci kişiyle doğrulandı mı?"}
    G -->|Hayır| H["Etiketi veya ayrımı düzelt"]
    H --> F
    G -->|Evet| I["Doğrulanmış etiket ve koşul kaydı"]
    I --> J(["Manuel veri hazırlığı biter"])
```
