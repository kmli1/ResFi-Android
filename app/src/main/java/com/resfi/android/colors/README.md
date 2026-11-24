# HSV ve CIE Lab renk sınıflandırması

## Klasörün amacı

K2'nin sağladığı BGR örneğini direnç renk adaylarına dönüştürür. HSV eşikleri ve CIE Lab referans mesafesi aynı aday kümesi sözleşmesini kullanır.

## Dosya ve sınıf açıklamaları

[`ColorClassifier.kt`](ColorClassifier.kt) içinde `ColorMethod` iki yöntem sunar. `ColorMatchResult` olası `ResistorColor` kümesini ve en iyi kural skorunu taşır. `ColorClassifier` varsayılan olarak `HSV_RULE_BASED` ve `ambiguityThreshold=0.15` ile kurulur.

- `classifyBgr(b, g, r)` bağlamsız giriş için `classifyBandBgr` çağırır. `classifyBandBgr` 0–255 BGR kanalları, isteğe bağlı `substrateBgr` ve varsayılan `textureStdDev=0` alır.
- `classifyWithHsv` ve `classifyWithLab` ilk adayları üretir. `resolveAmbiguousColors` seçili yönteme bakılmaksızın ilk sonucu, ham örneği ve gövde bağlamını birlikte değerlendirir.
- `bgrToOpenCvHsv` ve `bgrToOpenCvLab` dönüşümleri Kotlin matematiğiyle yapılır. `selectCandidates` en iyi puana farkı en çok `ambiguityThreshold` olanları tutar.

## Algoritmaların çalışma mantığı

### HSV yöntemi

`R,G,B` önce `[0,1]` aralığına alınır. `S = 255 × (max−min)/max` ve `V = 255 × max`. `max=0` veya ton farkı sıfırsa ilgili değer sıfırdır. Ton, en büyük kanalın dalından derece cinsinden hesaplanır, negatifse 360 eklenip ikiye bölünür. Kod kayan noktalı OpenCV ölçeğinde çalışır. Kromatik tablo için genel kapı `S≥40` ve `V≥38`.

| Renk | Başlangıç koşulu | Aday skoru |
|---|---|---|
| Siyah | `V<52` veya `V<80` ve `S<90` | `clamp(1−V/100, 0.55, 1)` |
| Gri | `S<45`, `V 48..185` | `(1−S/45)×0.85` |
| Beyaz | `S<45`, `V>185` | `clamp((V−185)/70, 0.5, 1)` |
| Gümüş | `S<45`, `V 140..210` | `(1−S/45)×0.70` |
| Kırmızı | `redDist=min(abs(H),abs(180−H))≤10` | `clamp(1−redDist/12, 0.3, 1)` |
| Kahverengi | `H 5..23`, `V<180`, `S≤205` | `clamp(0.52+0.20×clamp01(1−abs(H−13)/15)+0.12×clamp01((170−V)/170), 0, 0.90)` |
| Turuncu | `H 8..20`, `V≥100` | `clamp(1−abs(H−14)/8, 0.3, 1)` |
| Altın | `H 16..30`, `S 38..245`, `V≥48` | `clamp01(0.33+0.33×clamp01(1−abs(H−23)/14)+0.15×clamp01(1−abs(S−135)/240))` |
| Sarı | `H 21..36`, `S≥62`, `V≥55` | `clamp01(0.35+0.42×clamp01(1−abs(H−29)/13)+0.12×clamp01((S−55)/180))` |
| Yeşil, mavi, mor | Sırasıyla `H 36..85`, `86..130`, `131..165` | `clamp(1−abs(H−merkez)/yarıçap, 0.3, 1)`. Merkezler `60`, `110`, `145` ve yarıçaplar `26`, `24`, `20`. |

### CIE Lab yöntemi

`bgrToOpenCvLab` sRGB'yi `0.04045` eşiğiyle doğrusallaştırır. Üst dal `((v+0.055)/1.055)^2.4`, alt dal `v/12.92`. Doğrusal kanallar `lr,lg,lb` için `X = (0.4124564lr + 0.3575761lg + 0.1804375lb) / 0.95047`, `Y = (0.2126729lr + 0.7151522lg + 0.0721750lb) / 1.00000`, `Z = (0.0193339lr + 0.1191920lg + 0.9503041lb) / 1.08883` olur. CIE dönüşümünde `t>0.008856` için küpkök, altında `7.787t + 16/116` uygulanır. `L*=116fy−16`, `a*=500(fx−fy)`, `b*=200(fy−fz)`. Çıktı `L*×255/100`, `a*+128`, `b*+128` ve kanal sınırı `0..255`.

| Renk | Referans (L, a, b) | Renk | Referans (L, a, b) |
|---|---|---|---|
| Siyah | `25,128,128` | Yeşil | `135,80,160` |
| Kahverengi | `75,145,150` | Mavi | `105,135,75` |
| Kırmızı | `115,185,165` | Mor | `95,165,95` |
| Turuncu | `160,168,185` | Gri | `130,128,128` |
| Sarı | `215,120,200` | Beyaz | `235,128,128` |
| Altın | `175,138,175` | Gümüş | `185,128,128` |

Uzaklık `sqrt((wL×ΔL)^2 + (1.2×Δa)^2 + (1.2×Δb)^2)`. Akromatik referanslar siyah/gri/beyaz/gümüş için `wL=0.60`, diğerlerinde örnek `L<150` ise `0.30`, değilse `0.45`. `d<75` olanlara `clamp01(1−d/75)` puanı verilir.

### Bağlama dayalı son karar

Geçerli gövde BGR'si için ağırlıklı Lab farkında `L` ağırlığı `0.65`. Fark `9` altındaysa boş aday döner. `bgDrop` gövde tepe değeri eksi örnek tepe değeridir ve gövde yoksa sıfırdır.

1. `V≤45` veya `V≤65` ve `S≤120` ya da `bgDrop≥100` koşulu siyahı seçer. İkinci dalda `V≤65` her iki alt koşul için de geçerlidir.
2. Kahverengi `H 5..23`, `V 48..178`, `L≤182`, `S 40..205` ve gövde yokluğu ya da `bgDrop≥25` ister. Ayrıca başlangıçta kahverengi veya yalnız kahverengi/kırmızı/turuncu/altın ailesinden çoklu aday bulunmalıdır.
3. Koyu/doygun altın dalı `H 18..31`, `S≥208`, `V 95..210`, `bgDrop≥20` ve başlangıçta altın ya da tek kahverengi ile çalışır. Sıcak aile çatışmasında `redDist≤5` ve `S≥110` kırmızı, `H 10..20`, `S≥180`, `V≥130` turuncu verir.
4. Tam sarı/altın çiftinde `H 16..32`, doku `≥24` ve düşüş `≥18` altın verir. `H 21..36`, `S≥165`, `V≥195`, doku `<16` sarı verir. Kalan durumda `H 16..32`, `V≤180`, `S≤190` altın verir.
5. Tam mavi/mor çiftinde `S≥85` ise `H 90..122` mavi ve `139..164` mor seçilebilir. Akromatik gümüş için `S≤75`, `V 105..248`, gövde farkı `≥22` ve doku `≥20` ile aday ailesi denetlenir. Aynı nötr koşullarda tek gümüşe karşı doku `<12` ise gri/gümüş çifti korunur.

`choose` ilk puanı koruyarak alt sınır uygular. Genel alt sınır `0.82`, siyah dalında `0.90`, belirli altın/gümüş dallarında `0.78`. Hiçbir dal uygulanmazsa ilk sonuç döner.

## Modüller arası veri akışı

Kart [`ProjectionBandAnalyzer`](../bands/ProjectionBandAnalyzer.kt) özgün ve kazançlı BGR örneklerini ayrı sınıflandırır. Fiziksel [`ResistorBandSurface`](../bands/ResistorBandSurface.kt) birkaç satır ve malzeme dokusu birlikte incelendikten sonra renk verir. Ortak sınıflandırıcı fiziksel yolda yedek oy üretmek için de kullanılır. Adaylar [`BandObservation`](../contracts/README.md) içine taşınır.

## Hata durumları ve sınırlamalar

Boş skor kümesi `ColorMatchResult(emptySet(), 0.0)` verir. Birden çok adayın olması meşru çıktıdır. Skor normalize olasılık değildir. BGR dizilimindeki kanal sırası, örnek aydınlatması ve doku ölçümünün türü sonuca etki eder. Ortak sınıflandırıcı bant konumu veya Ω üretmez.

## Akış şeması

### Yöntem seçimi ve bağlamsal sonuç

```mermaid
flowchart TD
    A(["Başlangıç · classifyBandBgr"]) --> B{"Yöntem HSV_RULE_BASED mi?"}
    B -->|Evet| C["bgrToOpenCvHsv ve eşik puanları"]
    B -->|Hayır| D["bgrToOpenCvLab ve prototip uzaklığı"]
    C --> E["selectCandidates · en iyi puana yakın küme"]
    D --> E
    E --> F["resolveAmbiguousColors · gövde ve doku"]
    F --> G{"Gövde farkı 9 altında mı?"}
    G -->|Evet| H["Boş aday ve sıfır skor"]
    G -->|Hayır| I{"Ek renk kuralı devreye girdi mi?"}
    I -->|Evet| J["Düzeltilmiş aday kümesi ve skor"]
    I -->|Hayır| K["İlk aday kümesi ve skor"]
    H --> Z(["Bitiş · ColorMatchResult"])
    J --> Z
    K --> Z
```

### HSV başlangıç adayları

```mermaid
flowchart TD
    A(["BGR örneği"]) --> B["classifyWithHsv ve bgrToOpenCvHsv"]
    B --> C["V ve S ile akromatik adayları puanla"]
    C --> D{"S en az 40 ve V en az 38 mi?"}
    D -->|Evet| E["H ve koşullarıyla kromatik adaylar ekle"]
    D -->|Hayır| F["Akromatik puanlarla devam et"]
    E --> G{"Aday puanı var mı?"}
    F --> G
    G -->|Hayır| H["Boş aday ve sıfır skor"]
    G -->|Evet| I["selectCandidates ile en iyiye en çok 0.15 uzaktaki adaylar"]
    H --> J(["HSV başlangıç sonucu"])
    I --> J
```

### CIE Lab mesafe adayları

```mermaid
flowchart TD
    A(["BGR örneği"]) --> B["bgrToOpenCvLab ve classifyWithLab referansları"]
    B --> C{"Referans akromatik mi?"}
    C -->|Evet| D["L ağırlığı 0.60"]
    C -->|Hayır| E["Örnek L ile 0.30 veya 0.45 ağırlığı"]
    D --> F["Ağırlıklı Lab uzaklığı"]
    E --> F
    F --> G{"75 altında uzaklığı olan renk var mı?"}
    G -->|Evet| H["1 eksi uzaklık bölü 75 puanı ve selectCandidates"]
    G -->|Hayır| I["Boş aday ve sıfır skor"]
    H --> J(["Lab başlangıç sonucu"])
    I --> J
```
