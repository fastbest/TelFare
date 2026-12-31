# TelFare

Telefonu Wi-Fi üzerinden bilgisayar faresi ve klavyesi yapar.

- **Telefon:** `TelFare.apk` (Android 8+)
- **Bilgisayar:** `TelFare-PC.exe` (Windows, kurulum gerekmez)

İndirme: [Releases → son](../../releases/tag/son)

## Kullanım
1. Bilgisayarda `TelFare-PC.exe`'yi bir kere açın. Pencere açılmaz; saatin yanında mavi fare simgesi olarak arka planda çalışır ve Windows ile birlikte kendiliğinden başlar. Simgeye sağ tık: durum, IP, gelen dosyalar, otomatik başlatma, Çıkış. Windows izin sorarsa "Erişime izin ver" deyin.
2. Telefon ve bilgisayar aynı Wi-Fi'da olsun.
3. Telefonda TelFare → **Bağlan** → listeden bilgisayarı seçin (bulamazsa PC penceresindeki IP'yi yazın).

## Bluetooth (program gerekmez, Android 9+)
1. TelFare → Bağlan → Bluetooth ile → **Görünür yap**.
2. Laptopta Ayarlar → Bluetooth → Cihaz ekle → telefonu seçin.
3. Sonraki seferlerde uygulamayı açmanız yeterli, kendiliğinden bağlanır.

Wi-Fi ve Bluetooth birlikte açık kalır; ikisi de bağlıysa Bluetooth kullanılır.
Not: Bluetooth'ta klavye İngilizce harflerle yazar; Türkçe/Kiril harfler için Wi-Fi kullanın.

## Laptop ekranı (yalnız Wi-Fi)
Alt sıradaki 🖥 laptopun ekranını açar. Telefon dikken ekran üstte, dokunmatik alan altta; yan çevirince laptop tam ekran olur.
Tam ekranda: dokun = tık, çift dokun = çift tık, basılı tut = sağ tık, tek parmak kaydır = sayfa kaydır, çift dokunup tut = sürükle, iki parmak = yakınlaştır.
Yeni bir telefon bağlanırken laptopta izin sorulur. İzinler saat yanındaki simgenin menüsünden sıfırlanır.

## Hareketler
- Tek parmak kaydır: imleç
- Dokun: sol tık · iki parmakla dokun: sağ tık
- İki parmak kaydır veya sağ şerit: sayfa kaydırma
- Sol tuşa basılı tutup padde kaydır: sürükle-bırak
- Çift dokun + tut-kaydır: sürükle-bırak
- İki parmak aç/kapa: yakınlaştır (Ctrl + tekerlek)
- Üstte: ⚙ (yeşil = bağlı, kırmızı = değil; içinde Bağlan), 🔊 ses ve ☀ parlaklık çubukları
- Alt sıra: klavye, 📁 dosya gönder, ses kapat/azalt/artır, önceki/oynat/sonraki
- Galeri vb.'den "Paylaş → TelFare" ile de dosya gönderilir; laptopta İndirilenler/TelFare klasörüne düşer

## Protokol (UDP 50505)
`M dx dy` hareket · `C/D/U n` tık/bas/bırak (1 sol, 2 sağ, 3 orta) · `W n` tekerlek · `T metin` yazı · `Z n` yakınlaştır · `B n` parlaklık (±5%) · dosya: TCP 50506 · `K ad` tuş · `P` ping · `TELFARE?` arama

Lisans: MIT
