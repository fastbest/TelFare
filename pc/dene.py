"""CI denemesi: gerçek Windows'ta ekran yayını, izin ve komutlar."""
import io, os, socket, struct, sys, tempfile, threading, time, tkinter
from PIL import Image
import ekran
import telfare_pc as t

hata = 0


def T(ad, ok, ek=""):
    global hata
    hata += not ok
    print("TAMAM " if ok else "HATA  ", ad, ek, flush=True)


KIM = "0123456789abcdef" * 2
t.izinler.dosya = os.path.join(tempfile.mkdtemp(), "izinli.txt")
t.izinler.kalici.clear()
sorulan, cevap = [], [False]
gercek_sor = t.Izinler.sor
t.izinler.sor = lambda ad, ip: (sorulan.append(ad), time.sleep(0.5), cevap[0])[2]
ekran.dpi_ayarla()
u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.bind(("127.0.0.1", t.PORT))
for f, a in ((t._udp_dongu, (u, "PC")), (t.ekran_sunucu.calis, ()), (t._hareket_isci, ()), (t._dosya_sunucusu, ())):
    threading.Thread(target=f, args=a, daemon=True).start()
time.sleep(0.5)
c = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); c.settimeout(3)


def udp(m, cevapli=True):
    c.sendto(m.encode(), ("127.0.0.1", t.PORT))
    return c.recv(100).decode() if cevapli else time.sleep(0.4)


def baglan(kim=KIM):
    s = socket.create_connection(("127.0.0.1", ekran.PORT)); s.settimeout(8)
    s.sendall(("TELFARE-EKRAN\n%s\nDeneme Tel\n" % kim).encode())
    return s, s.makefile("rb")


T("arama cevabı", udp("TELFARE?") == "TELFARE!PC")
T("izinsiz yoklama", udp("P") == "N")
once = ekran.imlec(); udp("M 50 50", False); udp("X 100 100", False)
T("izinsiz fare çalışmaz", ekran.imlec() == once)
s, r = baglan(); T("izin istenir", r.readline() == b"BEKLE\n"); T("reddedilir", r.readline() == b"HAYIR\n" and sorulan == ["Deneme Tel"]); s.close()
s, r = baglan(); T("red hatırlanır", r.readline() == b"HAYIR\n" and len(sorulan) == 1); s.close()
s, r = baglan("bozuk"); T("bozuk kimlik", r.readline() == b"HAYIR\n"); s.close()
d = socket.create_connection(("127.0.0.1", t.DOSYA_PORT)); d.settimeout(3)
try:
    d.sendall(b"TELFARE-DOSYA\nx.txt\n1\na"); T("izinsiz dosya reddi", d.recv(10) == b"")
except OSError:
    T("izinsiz dosya reddi", True)
t.izinler.red.clear(); cevap[0] = True
udp("H %s\tDeneme Tel" % KIM, False); time.sleep(0.5)
T("izin verilince bağlı", udp("P") == "O" and KIM in open(t.izinler.dosya).read())
T("izin yeniden açılınca durur", KIM in t.Izinler(t.izinler.dosya).kalici)
b0 = time.time(); g = t.user32.MessageBoxTimeoutW(None, "deneme", "x", 0x4 | 0x40000, 0, 800)
T("soru penceresi süresi dolunca kapanır", g not in (6, 7) and time.time() - b0 < 5, g)

# ekranda oynayan bir pencere
kok = tkinter.Tk(); kok.geometry("400x300+60+60"); kok.attributes("-topmost", True); tuval = tkinter.Canvas(kok, bg="#cc2020"); tuval.pack(fill="both", expand=True)
tik, teker = [], []
for ad in ("<Button-1>", "<ButtonRelease-1>", "<Button-3>"):
    kok.bind(ad, lambda e, ad=ad: tik.append((ad, e.x_root, e.y_root)))
kok.bind("<MouseWheel>", lambda e: teker.append(e.delta))
kok.update(); kok.focus_force()
say = {"kare": 0, "bayt": 0, "C": 0, "S": None, "N": 0}; govde = [None]; son_parca = [None]; dur = [False]
s, r = baglan(); T("izinli telefona sorulmaz", r.readline() == b"OK\n")


def oku():
    try:
        while not dur[0]:
            k = r.read(1)
            if k == b"S":
                say["S"] = struct.unpack(">HH", r.read(4)); govde[0] = Image.new("RGB", say["S"])
            elif k == b"C":
                say["C"] += 1; say["i"] = struct.unpack(">hh", r.read(4))
            elif k == b"K":
                x, y, w, h, n = struct.unpack(">HHHHI", r.read(12)); v = r.read(n); say["bayt"] += n
                p = Image.open(io.BytesIO(v)); assert p.size == (w, h); govde[0].paste(p, (x, y)); son_parca[0] = (x, y, w, h)
            elif k == b"E":
                say["kare"] += 1; s.sendall(b"A\n")
            elif k == b"N":
                say["N"] += 1
            else:
                return
    except (OSError, ValueError):
        pass


threading.Thread(target=oku, daemon=True).start()


def bekle(sn, f=None):
    son = time.time() + sn
    while time.time() < son and not (f and f()):
        kok.update(); time.sleep(0.005)


bekle(5, lambda: say["kare"] > 0); W, Hh = ekran.ekran_boyu()
T("ekran boyu", say["S"] == (W, Hh), say["S"]); T("ilk kare", say["kare"] > 0, son_parca[0])
kok.update(); px, py = tuval.winfo_rootx() + 100, tuval.winfo_rooty() + 100
bekle(2); T("renk doğru (kırmızı/mavi yer değiştirmemiş)", all(abs(a - b) < 12 for a, b in zip(govde[0].getpixel((px, py)), (0xcc, 0x20, 0x20))), govde[0].getpixel((px, py)))
tuval.create_rectangle(20, 20, 60, 40, fill="#20cc20", outline=""); k0 = say["kare"]; bekle(2, lambda: say["kare"] > k0)
T("yalnız değişen parça gelir", son_parca[0][2] < 80 and son_parca[0][3] < 60, son_parca[0])
bekle(2); k0 = say["kare"]; bekle(2); T("durgunken kare yollanmaz", say["kare"] - k0 <= 2, say["kare"] - k0)
nx = lambda x: int((x + 0.5) * 65536 / W); ny = lambda y: int((y + 0.5) * 65536 / Hh)
t0 = time.time(); s.sendall(b"X %d %d\nC 1\n" % (nx(px), ny(py))); bekle(3, lambda: len(tik) >= 2)
T("dokunulan yere tıklar", tik[:1] == [("<Button-1>", px, py)] and len(tik) == 2, (tik, (px, py)))
bekle(1, lambda: say.get("i") == (px, py)); T("imleç konumu gelir", say.get("i") == (px, py), say.get("i"))
tik.clear(); s.sendall(b"C 2\nW -1\n"); bekle(3, lambda: tik and teker); T("sağ tık ve kaydırma", tik[:1] == [("<Button-3>", px, py)] and teker == [-120], (tik, teker))
tik.clear(); s.sendall(b"D 1\n"); bekle(1, lambda: tik)
k0, b0, z0 = say["kare"], say["bayt"], time.time()
i = 0
while time.time() - z0 < 4:
    i += 7; tuval.configure(bg="#%02x%02x40" % (i % 256, 255 - i % 256)); kok.update(); time.sleep(0.01)
print("BİLGİ  hareketli bölgede %.1f kare/sn, %d KB/kare" % ((say["kare"] - k0) / 4.0, (say["bayt"] - b0) / 1024 / max(1, say["kare"] - k0)))
T("akıcılık", say["kare"] - k0 > 20, say["kare"] - k0)
n = 20; z = time.time(); y = ekran.Yakalayici(); y.cek(); a = time.time()
for _ in range(n): y.cek()
b1 = time.time(); im = Image.open(io.BytesIO(ekran.jpeg(govde[0], 60)))
for _ in range(n): ekran.jpeg(govde[0], 60)
print("BİLGİ  yakalama %.1f ms, tam ekran jpeg %.1f ms (%dx%d)" % ((b1 - a) * 1000 / n, (time.time() - b1) * 1000 / n, W, Hh)); y.kapat()
s2, r2 = baglan(); T("ikinci bağlantı eskisini kapatır", r2.readline() == b"OK\n"); bekle(2, lambda: len(tik) >= 2)
T("kopunca basılı tuş bırakılır", [x[0] for x in tik] == ["<Button-1>", "<ButtonRelease-1>"], tik); s2.shutdown(2); r2.close(); s2.close()
bekle(3, lambda: t.ekran_sunucu.aktif is None); T("bağlantı kapanınca yayın durur", t.ekran_sunucu.aktif is None)
t.izinler.sifirla(); cevap[0] = False; T("izin sıfırlanınca erişim yok", udp("P") == "N" and not os.path.exists(t.izinler.dosya))
# kimliksiz eski sürüm
sorulan.clear(); cevap[0] = True; t.izinler.red.clear(); time.sleep(5.2)
for _ in range(4): udp("P")
time.sleep(1); T("eski sürüm telefon da sorulur", sorulan == ["Eski sürüm TelFare"] and udp("P") == "O", sorulan)
print("HEPSİ TAMAM" if not hata else "%d HATA" % hata); sys.stdout.flush(); os._exit(1 if hata else 0)
