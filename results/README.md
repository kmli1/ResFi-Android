# Kart Modu Testleri

Bu arşiv, ResFi kart modunda renk bantları, nominal direnç değerleri ve görüntüleme koşulları değişen girdilerle yürütülen seçili fonksiyonel testlerin PDF raporlarını içerir. İnceleme, her PDF’deki orijinal görüntüyü ve varsa kırpılmış kart bölgesini (ROI) K2 bant analizi ve K3 direnç hesabıyla birlikte ele alır.

## Testlerin amacı

- Kart üzerindeki renk bantlarının tespitini ve renk sınıflandırmasını incelemek.
- Uygulamanın hesapladığı değeri, kartta görülebilen bantlardan çıkarılan nominal değerle karşılaştırmak.
- Farklı görüntüleme koşullarında uygulama davranışını gözlemlemek ve analiz raporlarını belgelemek.

## Test ortamları ve koşulları

Görüntülerde açık ve koyu düz yüzeyler, dokulu kumaş, kart kenarında gölgeler ve bazı yüzeylerde parlaklık geçişleri görülür. Kartın kadrajdaki büyüklüğü ve yönü de değişir. Çekim mesafesi, kamera modeli, pozlama, beyaz dengesi ve fiziksel ışık şiddeti raporlardan doğrulanamadı. Aydınlatma etiketleri, PDF önizlemelerinin **nitel görsel değerlendirmesine** dayanır. Koyu arka plan tek başına karanlık çekim sayılmadı.

| Klasör etiketi | Görsel ölçüt |
| --- | --- |
| `bright` | Kart açık ve parlak görünüyor. |
| `normal` | Görünür kart bölgesinde baskın gölge veya belirgin bir parlaklık farkı görülmüyor. |
| `dark` | Kart ve çevresi görece loş görünüyor. |
| `shadow` | Kart üzerinde veya kenarında belirgin gölge görülüyor. |
| `uneven_lighting` | Kartta veya çevresinde yönlü parlaklık farkı görülüyor. |
| `unknown_lighting` | Fiziksel çekim aydınlatması güvenle çıkarılamıyor. |

## Test arşivi

Arşivde **36 PDF** ve görsel bant kodundan belirlenen **10 nominal değer** bulunur. 910 kΩ örneğinin girdisi bir sayısal çizimdir. Bir iç mekân görüntüsünde kart veya ROI belirlenemedi.

```text
results/
├── README.md
└── card_mode/
    ├── 100_ohm/
    │   └── normal/ (2 PDF)
    ├── 330_ohm/
    │   └── normal/ (1 PDF)
    ├── 560_ohm/
    │   ├── normal/ (4 PDF)
    │   └── shadow/ (2 PDF)
    ├── 680_ohm/
    │   ├── normal/ (1 PDF)
    │   └── shadow/ (1 PDF)
    ├── 1_kohm/
    │   ├── dark/ (1 PDF)
    │   └── normal/ (3 PDF)
    ├── 4_7_kohm/
    │   ├── normal/ (1 PDF)
    │   └── uneven_lighting/ (1 PDF)
    ├── 5_6_kohm/
    │   ├── dark/ (2 PDF)
    │   ├── normal/ (3 PDF)
    │   ├── shadow/ (3 PDF)
    │   └── uneven_lighting/ (2 PDF)
    ├── 10_kohm/
    │   └── normal/ (4 PDF)
    ├── 22_kohm/
    │   ├── bright/ (1 PDF)
    │   └── uneven_lighting/ (2 PDF)
    ├── 910_kohm/
    │   └── unknown_lighting/ (1 PDF)
    └── unknown_resistance/
        └── unknown_lighting/ (1 PDF)
```

## Test raporları

Nominal değerler, kartta görülebilen bantların renk kodundan çıkarıldı. Okunan değer K3 çıktısıdır.

### 100 Ω

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_011 | 100 Ω | 100 Ω | Dengeli | [PDF](./card_mode/100_ohm/normal/TEST_011_100ohm_normal.pdf) |
| TEST_018 | 100 Ω | 100 Ω | Dengeli | [PDF](./card_mode/100_ohm/normal/TEST_018_100ohm_normal.pdf) |

### 330 Ω

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_020 | 330 Ω | 330 Ω | Dengeli | [PDF](./card_mode/330_ohm/normal/TEST_020_330ohm_normal.pdf) |

### 560 Ω

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_006 | 560 Ω | 560 Ω | Dengeli | [PDF](./card_mode/560_ohm/normal/TEST_006_560ohm_normal.pdf) |
| TEST_014 | 560 Ω | 560 Ω | Dengeli | [PDF](./card_mode/560_ohm/normal/TEST_014_560ohm_normal.pdf) |
| TEST_015 | 560 Ω | 560 Ω | Dengeli | [PDF](./card_mode/560_ohm/normal/TEST_015_560ohm_normal.pdf) |
| TEST_019 | 560 Ω | 560 Ω | Dengeli | [PDF](./card_mode/560_ohm/normal/TEST_019_560ohm_normal.pdf) |
| TEST_027 | 560 Ω | 560 Ω | Gölgeli | [PDF](./card_mode/560_ohm/shadow/TEST_027_560ohm_shadow.pdf) |
| TEST_028 | 560 Ω | 560 Ω | Gölgeli | [PDF](./card_mode/560_ohm/shadow/TEST_028_560ohm_shadow.pdf) |

### 680 Ω

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_005 | 680 Ω | 680 Ω | Gölgeli | [PDF](./card_mode/680_ohm/shadow/TEST_005_680ohm_shadow.pdf) |
| TEST_012 | 680 Ω | 680 Ω | Dengeli | [PDF](./card_mode/680_ohm/normal/TEST_012_680ohm_normal.pdf) |

### 1 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_001 | 1 kΩ | Okuma reddedildi | Karanlık | [PDF](./card_mode/1_kohm/dark/TEST_001_1kohm_dark.pdf) |
| TEST_013 | 1 kΩ | 1 kΩ | Dengeli | [PDF](./card_mode/1_kohm/normal/TEST_013_1kohm_normal.pdf) |
| TEST_016 | 1 kΩ | 1 kΩ | Dengeli | [PDF](./card_mode/1_kohm/normal/TEST_016_1kohm_normal.pdf) |
| TEST_017 | 1 kΩ | 1 kΩ | Dengeli | [PDF](./card_mode/1_kohm/normal/TEST_017_1kohm_normal.pdf) |

### 4,7 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_022 | 4,7 kΩ | 4,7 kΩ | Düzensiz aydınlatma | [PDF](./card_mode/4_7_kohm/uneven_lighting/TEST_022_4_7kohm_uneven_lighting.pdf) |
| TEST_034 | 4,7 kΩ | 4,7 kΩ | Dengeli | [PDF](./card_mode/4_7_kohm/normal/TEST_034_4_7kohm_normal.pdf) |

### 5,6 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_004 | 5,6 kΩ | 5,6 kΩ | Gölgeli | [PDF](./card_mode/5_6_kohm/shadow/TEST_004_5_6kohm_shadow.pdf) |
| TEST_009 | 5,6 kΩ | 5,6 kΩ | Dengeli | [PDF](./card_mode/5_6_kohm/normal/TEST_009_5_6kohm_normal.pdf) |
| TEST_021 | 5,6 kΩ | 5,6 kΩ | Dengeli | [PDF](./card_mode/5_6_kohm/normal/TEST_021_5_6kohm_normal.pdf) |
| TEST_024 | 5,6 kΩ | 5,6 kΩ | Düzensiz aydınlatma | [PDF](./card_mode/5_6_kohm/uneven_lighting/TEST_024_5_6kohm_uneven_lighting.pdf) |
| TEST_026 | 5,6 kΩ | 5,6 kΩ | Düzensiz aydınlatma | [PDF](./card_mode/5_6_kohm/uneven_lighting/TEST_026_5_6kohm_uneven_lighting.pdf) |
| TEST_029 | 5,6 kΩ | 5,6 kΩ | Karanlık | [PDF](./card_mode/5_6_kohm/dark/TEST_029_5_6kohm_dark.pdf) |
| TEST_030 | 5,6 kΩ | 5,6 kΩ | Karanlık | [PDF](./card_mode/5_6_kohm/dark/TEST_030_5_6kohm_dark.pdf) |
| TEST_031 | 5,6 kΩ | 5,6 kΩ | Gölgeli | [PDF](./card_mode/5_6_kohm/shadow/TEST_031_5_6kohm_shadow.pdf) |
| TEST_032 | 5,6 kΩ | 5,6 kΩ | Gölgeli | [PDF](./card_mode/5_6_kohm/shadow/TEST_032_5_6kohm_shadow.pdf) |
| TEST_033 | 5,6 kΩ | 5,6 kΩ | Dengeli | [PDF](./card_mode/5_6_kohm/normal/TEST_033_5_6kohm_normal.pdf) |

### 10 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_002 | 10 kΩ | 10 kΩ | Dengeli | [PDF](./card_mode/10_kohm/normal/TEST_002_10kohm_normal.pdf) |
| TEST_003 | 10 kΩ | 10 kΩ | Dengeli | [PDF](./card_mode/10_kohm/normal/TEST_003_10kohm_normal.pdf) |
| TEST_023 | 10 kΩ | 10 kΩ | Dengeli | [PDF](./card_mode/10_kohm/normal/TEST_023_10kohm_normal.pdf) |
| TEST_035 | 10 kΩ | 10 kΩ | Dengeli | [PDF](./card_mode/10_kohm/normal/TEST_035_10kohm_normal.pdf) |

### 22 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_007 | 22 kΩ | 22 kΩ | Düzensiz aydınlatma | [PDF](./card_mode/22_kohm/uneven_lighting/TEST_007_22kohm_uneven_lighting.pdf) |
| TEST_008 | 22 kΩ | 22 kΩ | Düzensiz aydınlatma | [PDF](./card_mode/22_kohm/uneven_lighting/TEST_008_22kohm_uneven_lighting.pdf) |
| TEST_025 | 22 kΩ | 22 kΩ | Aydınlık | [PDF](./card_mode/22_kohm/bright/TEST_025_22kohm_bright.pdf) |

### 910 kΩ

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_010 | 910 kΩ | 910 kΩ | Belirlenemedi | [PDF](./card_mode/910_kohm/unknown_lighting/TEST_010_910kohm_unknown_lighting.pdf) |

### Nominal değeri belirlenemeyen rapor

| Test ID | Nominal Direnç Değeri | Okunan Direnç Değeri | Ortam Koşulu | PDF Raporu |
| --- | --- | --- | --- | --- |
| TEST_036 | Belirlenemedi | Sonuç yok | Belirlenemedi | [PDF](./card_mode/unknown_resistance/unknown_lighting/TEST_036_unknown_unknown_lighting.pdf) |

### Dosya eşleştirmesi ve bant gözlemleri

Kart bantları tolerans bandı sonda olacak şekilde verilmiştir. K2 sütunu rapordan okunabilen adayları görüntü sırasıyla gösterir. K3 doğrulaması ve varsa kullanıcı seçimi PDF’de ayrıca görülebilir. Okunabilen test saatleri 9 Aralık 2026 tarihli PDF başlıklarından alınmıştır. Tire, alanın güvenle okunamadığını veya raporda bulunmadığını gösterir.

| Test ID | Orijinal dosya adı | Test saati | Görünen kart bantları | K2 bant adayları | Arka plan veya girdi |
| --- | --- | --- | --- | --- | --- |
| TEST_001 | `ResFi_2026-12-09_13-42-39-175.pdf` | — | Kahverengi / Siyah / Kırmızı / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Kırmızı; Bant 4 Kahverengi / Altın | koyu, düz |
| TEST_002 | `ResFi_2026-12-09_13-48-25-438.pdf` | 13:48:10 | Kahverengi / Siyah / Turuncu / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Turuncu; Bant 4 Altın | koyu, dokulu |
| TEST_003 | `ResFi_2026-12-09_14-11-28-027.pdf` | 14:11:07 | Kahverengi / Siyah / Turuncu / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Turuncu; Bant 4 Altın | koyu, dokulu |
| TEST_004 | `ResFi_2026-12-09_14-12-16-677.pdf` | — | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın (kullanıcı seçimi) | koyu, dokulu |
| TEST_005 | `ResFi_2026-12-09_14-15-52-803.pdf` | 14:15:34 | Mavi / Gri / Kahverengi / Altın | Bant 1 Mavi; Bant 2 Gri (kullanıcı seçimi); Bant 3 Kahverengi (kullanıcı seçimi); Bant 4 Altın Altın | koyu, dokulu |
| TEST_006 | `ResFi_2026-12-09_14-16-21-611.pdf` | 14:16:07 | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kahverengi; Bant 4 Altın | koyu, dokulu |
| TEST_007 | `ResFi_2026-12-09_14-25-44-687.pdf` | 14:25:21 | Kırmızı / Kırmızı / Turuncu / Altın | Bant 1 Kırmızı; Bant 2 Kırmızı; Bant 3 Turuncu; Bant 4 Altın | açık, kırışık yüzey |
| TEST_008 | `ResFi_2026-12-09_14-25-47-108.pdf` | — | Kırmızı / Kırmızı / Turuncu / Altın | Bant 1 Altın; Bant 2 Altın; Bant 3 Turuncu; Bant 4 Kırmızı; Bant 5 Kırmızı | koyu, düz |
| TEST_009 | `ResFi_2026-12-09_14-27-34-719.pdf` | — | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Siyah; Bant 2 Yeşil; Bant 3 Mavi; Bant 4 Kırmızı; Bant 5 Altın (kullanıcı seçimi); Bant 6 Siyah Altın | koyu, kıvrımlı kumaş |
| TEST_010 | `ResFi_2026-12-09_14-30-28-127.pdf` | 14:30:25 | Beyaz / Kahverengi / Sarı / Kırmızı | Bant 1 Beyaz; Bant 2 Kahverengi; Bant 3 Sarı; Bant 4 Kırmızı | beyaz zeminli sayısal çizim |
| TEST_011 | `ResFi_2026-12-09_14-31-36-023.pdf` | 14:30:32 | Kahverengi / Siyah / Kahverengi / Altın | Bant 1 Gri / Gümüş; Bant 3 Siyah; Bant 4 Kahverengi; Bant 5 Altın (kullanıcı seçimi) | koyu, kıvrımlı kumaş |
| TEST_012 | `ResFi_2026-12-09_14-34-02-484.pdf` | 14:33:30 | Mavi / Gri / Kahverengi / Altın | Bant 1 Altın; Bant 2 Kahverengi; Bant 3 Gri; Bant 4 Mavi | koyu, kıvrımlı kumaş |
| TEST_013 | `ResFi_2026-12-09_14-38-17-206.pdf` | 14:37:50 | Kahverengi / Siyah / Kırmızı / Altın | Bant 1 Altın; Bant 2 Kırmızı; Bant 3 Siyah; Bant 4 Kahverengi | koyu, kıvrımlı kumaş |
| TEST_014 | `ResFi_2026-12-09_14-39-44-898 (1).pdf` | — | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Gümüş; Bant 3 Mavi; Bant 4 Kahverengi (kullanıcı seçimi); Bant 5 Altın; Bant 6 Siyah | koyu, kıvrımlı kumaş |
| TEST_015 | `ResFi_2026-12-09_14-39-44-898.pdf` | — | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Gümüş; Bant 3 Mavi; Bant 4 Kahverengi (kullanıcı seçimi); Bant 5 Altın; Bant 6 Siyah | koyu, kıvrımlı kumaş |
| TEST_016 | `ResFi_2026-12-09_15-10-28-766.pdf` | — | Kahverengi / Siyah / Kırmızı / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Kırmızı; Bant 4 Altın | koyu mavi dokulu kumaş |
| TEST_017 | `ResFi_2026-12-09_15-10-41-709.pdf` | — | Kahverengi / Siyah / Kırmızı / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Kırmızı; Bant 4 Altın | koyu mavi dokulu kumaş |
| TEST_018 | `ResFi_2026-12-09_15-11-40-948.pdf` | — | Kahverengi / Siyah / Kahverengi / Altın | Bant 1 Gümüş; Bant 2 Altın; Bant 3 Kahverengi; Bant 4 Siyah; Bant 5 Kahverengi; Bant 6 Gümüş | koyu mavi dokulu kumaş |
| TEST_019 | `ResFi_2026-12-09_15-13-32-454.pdf` | — | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Altın; Bant 2 Kahverengi; Bant 3 Mavi (kullanıcı seçimi); Bant 4 Yeşil | koyu mavi dokulu kumaş |
| TEST_020 | `ResFi_2026-12-09_15-14-54-503.pdf` | — | Turuncu / Turuncu / Kahverengi / Altın | Bant 1 Gümüş; Bant 2 Altın; Bant 3 Kahverengi; Bant 4 Turuncu (kullanıcı seçimi); Bant 5 Turuncu (kullanıcı seçimi); Bant 6 Gri Kırmızı Turuncu Altın | koyu mavi dokulu kumaş |
| TEST_021 | `ResFi_2026-12-09_15-21-52-212.pdf` | — | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Gümüş; Bant 3 Mavi; Bant 4 Kırmızı; Bant 5 Altın (kullanıcı seçimi); Bant 6 Siyah Altın | koyu mavi dokulu kumaş |
| TEST_022 | `ResFi_2026-12-09_15-23-45-733.pdf` | — | Sarı / Mor / Kırmızı / Altın | Bant 1 Siyah; Bant 2 Sarı (kullanıcı seçimi); Bant 3 Mor; Bant 4 Kırmızı; Bant 5 Altın | koyu, düz |
| TEST_023 | `ResFi_2026-12-09_15-23-55-297.pdf` | 15:23:34 | Kahverengi / Siyah / Turuncu / Altın | Bant 1 Kahverengi; Bant 2 Siyah; Bant 3 Turuncu (kullanıcı seçimi); Bant 4 Altın Turuncu | koyu mavi dokulu kumaş |
| TEST_024 | `ResFi_2026-12-09_15-24-28-544.pdf` | 15:24:14 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Altın; Bant 2 Kırmızı; Bant 3 Mavi; Bant 4 Yeşil | koyu, düz |
| TEST_025 | `ResFi_2026-12-09_15-24-46-336.pdf` | — | Kırmızı / Kırmızı / Turuncu / Altın | Bant 1 Kırmızı; Bant 3 Turuncu; Bant 4 Altın | koyu mavi dokulu kumaş |
| TEST_026 | `ResFi_2026-12-09_15-25-04-004.pdf` | 15:24:51 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın | koyu, düz |
| TEST_027 | `ResFi_2026-12-09_15-25-17-579 (1).pdf` | — | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Yeşil; Bant 3 Kahverengi; Bant 4 Altın (kullanıcı seçimi) | koyu mavi dokulu kumaş |
| TEST_028 | `ResFi_2026-12-09_15-25-17-579.pdf` | — | Yeşil / Mavi / Kahverengi / Altın | Bant 1 Yeşil; Bant 3 Kahverengi; Bant 4 Altın (kullanıcı seçimi) | koyu mavi dokulu kumaş |
| TEST_029 | `ResFi_2026-12-09_15-25-47-705 (1).pdf` | 15:25:29 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın (kullanıcı seçimi); Bant 5 Gri / Beyaz / Gümüş | koyu, düz |
| TEST_030 | `ResFi_2026-12-09_15-25-47-705.pdf` | 15:25:29 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın (kullanıcı seçimi); Bant 5 Gri / Beyaz / Gümüş | koyu, düz |
| TEST_031 | `ResFi_2026-12-09_15-27-21-715.pdf` | 15:27:08 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Altın; Bant 2 Kırmızı; Bant 3 Mavi; Bant 4 Yeşil | açık, düz |
| TEST_032 | `ResFi_2026-12-09_15-27-48-215.pdf` | 15:27:36 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın | açık, düz |
| TEST_033 | `ResFi_2026-12-09_15-29-12-179.pdf` | 15:28:58 | Yeşil / Mavi / Kırmızı / Altın | Bant 1 Yeşil; Bant 2 Mavi; Bant 3 Kırmızı; Bant 4 Altın | açık, düz |
| TEST_034 | `ResFi_2026-12-09_15-31-01-334.pdf` | 15:30:47 | Sarı / Mor / Kırmızı / Altın | Bant 1 Sarı; Bant 2 Mor; Bant 3 Kırmızı; Bant 4 Altın | açık, düz |
| TEST_035 | `ResFi_2026-12-09_15-33-52-860.pdf` | 15:33:39 | Kahverengi / Siyah / Turuncu / Altın | Bant 1 Altın; Bant 2 Turuncu; Bant 3 Siyah; Bant 4 Kahverengi | açık, düz |
| TEST_036 | `ResFi_2026-12-09_15-39-54-028.pdf` | — | — | — | iç mekân görüntüsü |

## Genel değerlendirme

Sayısal sonuç üreten raporlarda K3 çıktısı, kartta görülen bantlardan çıkarılan nominal değerle uyumluydu. Bazı raporlarda K2 ek bant adayları veya birden fazla renk seçeneği gösterdi. Bazı sonuçlar kullanıcı seçimiyle tamamlandı. TEST_001’de renk belirsizliği nedeniyle okuma reddedildi. TEST_036’da ROI ve direnç sonucu oluşmadı.

Görüntü işleme sonuçları aydınlatma, kamera sensörü, otomatik beyaz dengesi, pozlama, kontrast, gölgeler, yansımalar, çekim açısı ve görüntü kalitesine duyarlı olabilir. Raporlar bu etkenlerin ayrı ayrı etkisini ölçmeye elverişli değildir.

## Değerlendirmenin kapsamı ve sınırlamaları

Arşiv ağırlıklı olarak başarılı, seçili örneklerden oluşur. Tüm denemelerin sistematik kaydı bulunmadığı ve bazı PDF’ler aynı raporun ayrı dosyaları olduğundan, dosya sayısı bağımsız deneme sayısı olarak yorumlanmamalıdır. Bu arşiv genel başarı, doğruluk veya hata oranını hesaplamak, HSV ile CIELAB arasında istatistiksel karşılaştırma yapmak ya da uygulamanın tüm koşullardaki performansı hakkında genelleme yapmak için kullanılmaz.
