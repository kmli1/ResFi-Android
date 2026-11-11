# ResFi veri seti (henüz çekim yapılmadı)

Ders koşulu: 10 farklı dört bantlı kart; kartta yön için küçük uç işareti.
Her kart 6 gerçek çekim koşulunda fotoğraflanır: toplam 60 görüntü.
Kart kimliğine göre 7 kart geliştirme (42), 3 kart final test (18).
Test kartları ayar sırasında kullanılmaz ve yeni çekim oturumu içermelidir.

- `development/`: geliştirme kartlarının fotoğrafları
- `test/`: final ayrılmış kart fotoğrafları
- `labels-template.csv`: doldurulacak etiket şablonu

Kimin ne zaman hangi koşulda çektiği kaydedilir. Başka ekip üyesi etiketleri denetler.
Aynı kartın benzer kareleri iki kümeye bölünmez.
Pozitif ve yanıltıcı/boş örneklerin deney koşulları ayrı kayıtlanır.
Bu pakette gerçek fotoğraf veya ölçüm bulunmaz.
