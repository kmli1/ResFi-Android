# GitHub inceleme ve sürekli entegrasyon

## Klasörün amacı

PR açıklamasının ortak alanları ve Android CI iş akışı burada bulunur. Böylece kod, test kanıtı ve inceleme süreci GitHub üzerindeki değişikliklerle ilişkilendirilebilir.

## Dosya ve sınıf açıklamaları

| Dosya veya dizin | Girdi, iş ve çıktı |
|---|---|
| [`pull_request_template.md`](pull_request_template.md) | Issue bağlantısı, değişen modül, gerekçe, ekran/çıktı kanıtı, birim test ve derleme onayları, cihaz bilgisi, inceleyen üye ile AI kaydı için alanlar. |
| [`workflows/`](workflows/README.md) | `android.yml` aracılığıyla `main` dalına push ve PR'da otomatik JVM testi ve debug APK derlemesi. |

## Algoritmaların çalışma mantığı

PR şablonunu geliştirici doldurur ve başka ekip üyesi kaynakla test kanıtını karşılaştırır. İş akışı uygun dal olayından çalışma ağacını alır, Java 17 ve Android SDK kurar, Gradle görevlerini sırasıyla çalıştırır. CI sonucu PR incelemesinin ayrı bir girdisidir.

## Modüller arası veri akışı

| Kaynak | Hedef | Veri |
|---|---|---|
| `pull_request_template.md` | [`TEAM_RULES.md`](../docs/TEAM_RULES.md), [`YapayZeka.md`](../YapayZeka.md) | PR kapsamı, inceleyen, doğrulama ve oturum kaydı |
| [`android.yml`](workflows/android.yml) | [`app`](../app/README.md), [JVM testleri](../app/src/test/README.md) | `main` olayı → Gradle durumları |

## Hata durumları ve sınırlamalar

PR alanları elle doldurulur. Şablon gerçek cihaz testi, test çıktısı ve kaynak inceleme kaydı için alan sağlar. CI yapılandırması bağlı Android cihaz testi içermez.

## Akış şeması

```mermaid
flowchart TD
    A(["GitHub değişiklik olayı"]) --> B{"main hedefli PR mı?"}
    B -->|Evet| C["PR şablonunda Issue, değişiklik ve kanıtı belgele"]
    B -->|Hayır| D{"main dalına push mu?"}
    D -->|Hayır| O["Android CI bu olayda çalışmaz"]
    D -->|Evet| E["android.yml işini çalıştır"]
    C --> E
    E --> F{"Birim test ve debug derleme başarılı mı?"}
    F -->|Evet| G["Başarılı CI durumu"]
    F -->|Hayır| X["Başarısız iş ve adım logu"]
    G --> Z(["GitHub durumu görünür"])
    X --> Z
    O --> Z
```
