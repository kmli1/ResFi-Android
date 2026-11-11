# ResFi Android — Ortak veri sözleşmesi (v0.1 taslak)

Kaynak: `app/src/main/java/com/resfi/android/contracts/Contracts.kt`.

| Üreten | Arayüz | Tüketen | Anlamı |
|---|---|---|---|
| Kamera/K1 | `FrameInput` | K1 ROI | Bitmap ve monoton kare bilgisi |
| K1 | `RoiOutcome.Found(NormalizedRoi)` veya `Rejected` | K2 / pipeline | Yatay hizalı kırpım veya ret nedeni |
| K2 | `List<BandObservation>` | K3 | Görüntüdeki x koordinatları, renk adayları, kural skoru |
| K3 | `ReadResult.Accepted` veya `Rejected` | UI / K1 | Ohm+tolerans veya neden kodu |

**Sabit anlamlar:**
- Koordinat başlangıcı sol üst; `xStart` dahil, `xEndExclusive` hariç.
- K2 konumları `NormalizedRoi` koordinatında üretir, orijinal kare koordinatında değil.
- Tüm makine renkleri `ResistorColor` enum'u üzerinden; Türkçe renk adları yalnız arayüzde.
- `ruleScore` bir olasılık değil, elle tanımlı yöntemin 0–1 kural puanıdır.
- Renk kanıtı tek aday olmayabilir; 0 veya birden çok aday belirsizliği korur.
- Kabul edilen okumada tam 4 renk, direnç (ohm) ve tolerans bulunur.
- Reddedilen okumada **ohm değeri yoktur**; UI uydurma değer göstermez.
- Kâğıt kartların yön işareti, gerçek dirençte varmış gibi varsayılamaz.
- OpenCV Mat/Bitmap dönüşümleri K1/K2 modüllerinde yapılır; `contracts` sabit kalır.

## Değişiklik prosedürü

1. GitHub Issue'da değişen alanın eski ve yeni biçimini yazın.
2. Etkilenen üreten/tüketen modül sahipleri onaylar; sözleşme için üç üyenin tamamı inceler.
3. `Contracts.kt`, bu belge ve ilgili test aynı PR içinde güncellenir.
4. Android derleme + test sonucu kaydedilir; geçmeyen PR main'e alınmaz.

## Kontrol edilecek eksik kararlar

- Gerçek zamanlı analiz başladığında Bitmap'in bellek sahipliği/yayınlanma ömrü.
- `NormalizedRoi` içindeki boş/maske bilgisi ve görüntü geometrisi genişletmesi.
- İleride kabul edilen okumaya tanı güvenilirliği veya tanısal veri eklenecekse sözleşme sürümü.
