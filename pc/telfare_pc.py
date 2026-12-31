"""TelFare-PC: telefondaki TelFare uygulamasından gelen fare/klavye komutlarını
Windows'ta uygular, isterse laptop ekranını telefona gösterir (ekran.py)."""

import ctypes
import socket
import subprocess
import threading
import time
import os
import sys
import re
import winreg
from ctypes import wintypes

import ekran

PORT = 50505

_son_mesajlar = []


def log(*parcalar):
    """Pencere olmadığı için mesajlar günlük dosyasına ve menüdeki durum satırına gider."""
    yazi = " ".join(str(p) for p in parcalar)
    _son_mesajlar.append(yazi)
    del _son_mesajlar[:-20]
    try:
        klasor = os.path.join(os.environ.get("APPDATA", os.path.expanduser("~")), "TelFare")
        os.makedirs(klasor, exist_ok=True)
        with open(os.path.join(klasor, "gunluk.txt"), "a", encoding="utf-8") as f:
            f.write(time.strftime("%Y-%m-%d %H:%M:%S ") + yazi + "\n")
    except OSError:
        pass


def mesaj_kutusu(yazi, baslik="TelFare-PC"):
    ctypes.windll.user32.MessageBoxW(None, yazi, baslik, 0x40)

user32 = ctypes.WinDLL("user32", use_last_error=True)
ULONG_PTR = wintypes.WPARAM


class MOUSEINPUT(ctypes.Structure):
    _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD),
                ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [("wVk", wintypes.WORD), ("wScan", wintypes.WORD), ("dwFlags", wintypes.DWORD),
                ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]


class HARDWAREINPUT(ctypes.Structure):
    _fields_ = [("uMsg", wintypes.DWORD), ("wParamL", wintypes.WORD), ("wParamH", wintypes.WORD)]


class _GIRDI(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT), ("hi", HARDWAREINPUT)]


class INPUT(ctypes.Structure):
    _fields_ = [("type", wintypes.DWORD), ("u", _GIRDI)]


user32.SendInput.argtypes = (wintypes.UINT, ctypes.POINTER(INPUT), ctypes.c_int)

FARE, KLAVYE = 0, 1
M_HAREKET, M_TEKERLEK, M_MUTLAK = 0x0001, 0x0800, 0x8000
M_TUS = {1: (0x0002, 0x0004), 2: (0x0008, 0x0010), 3: (0x0020, 0x0040)}
K_UZATILMIS, K_BIRAK, K_UNICODE = 0x0001, 0x0002, 0x0004

TUSLAR = {
    "enter": (0x0D, False), "back": (0x08, False), "tab": (0x09, False), "esc": (0x1B, False),
    "left": (0x25, True), "up": (0x26, True), "right": (0x27, True), "down": (0x28, True),
    "mute": (0xAD, True), "voldown": (0xAE, True), "volup": (0xAF, True),
    "next": (0xB0, True), "prev": (0xB1, True), "play": (0xB3, True),
}


def gonder(*girdiler):
    dizi = (INPUT * len(girdiler))(*girdiler)
    user32.SendInput(len(girdiler), dizi, ctypes.sizeof(INPUT))


def fare(bayrak, dx=0, dy=0, veri=0):
    g = INPUT(type=FARE)
    g.u.mi = MOUSEINPUT(dx, dy, veri & 0xFFFFFFFF, bayrak, 0, 0)
    return g


def klavye(vk=0, tarama=0, bayrak=0):
    g = INPUT(type=KLAVYE)
    g.u.ki = KEYBDINPUT(vk, tarama, bayrak, 0, 0)
    return g


def tus_bas(ad):
    if ad not in TUSLAR:
        return
    vk, uzun = TUSLAR[ad]
    b = K_UZATILMIS if uzun else 0
    gonder(klavye(vk, 0, b), klavye(vk, 0, b | K_BIRAK))


def yazi_yaz(metin):
    for harf in metin:
        if harf == "\n":
            tus_bas("enter")
            continue
        kod = harf.encode("utf-16-le")
        for i in range(0, len(kod), 2):
            birim = int.from_bytes(kod[i:i + 2], "little")
            gonder(klavye(0, birim, K_UNICODE), klavye(0, birim, K_UNICODE | K_BIRAK))


# ---------- Parlaklık (laptop ekranı, WMI) ----------
_parlak_bekleyen = 0
_parlak_kilit = threading.Lock()
_parlak_olay = threading.Event()


def _ps(komut):
    return subprocess.run(
        ["powershell", "-NoProfile", "-NonInteractive", "-Command", komut],
        capture_output=True, text=True, timeout=40,
        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0)).stdout.strip()


def _parlaklik_oku():
    try:
        return int(_ps("(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightness"
                       " | Select-Object -First 1).CurrentBrightness"))
    except Exception:
        return None


def _parlaklik_isci():
    global _parlak_bekleyen
    deger, okuma_zamani = None, 0
    while True:
        _parlak_olay.wait()
        time.sleep(0.25)  # art arda gelen adımları topla
        with _parlak_kilit:
            adim, _parlak_bekleyen = _parlak_bekleyen, 0
            _parlak_olay.clear()
        if adim == 0:
            continue
        if deger is None or time.time() - okuma_zamani > 15:
            deger = _parlaklik_oku()
            okuma_zamani = time.time()
            if deger is None:
                log("Parlaklık ayarlanamadı (harici monitörde çalışmaz).")
                continue
        deger = max(0, min(100, deger + adim * 5))
        okuma_zamani = time.time()
        try:
            _ps("Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods"
                " | Invoke-CimMethod -MethodName WmiSetBrightness"
                " -Arguments @{Timeout=0;Brightness=%d} | Out-Null" % deger)
        except Exception as e:
            log("Parlaklık hatası:", e)


def parlaklik(adim):
    global _parlak_bekleyen
    with _parlak_kilit:
        _parlak_bekleyen += adim
        _parlak_olay.set()


# ---------- Dosya alma (TCP 50506) ----------
DOSYA_PORT = 50506


def _indirilenler():
    yol = os.path.join(os.path.expanduser("~"), "Downloads", "TelFare")
    os.makedirs(yol, exist_ok=True)
    return yol


def _guvenli_ad(ad):
    ad = os.path.basename(ad.replace("\\", "/")).strip() or "dosya"
    for k in '<>:"/\\|?*':
        ad = ad.replace(k, "_")
    return ad[:150]


def _bos_yol(klasor, ad):
    yol = os.path.join(klasor, ad)
    kok, uzanti = os.path.splitext(ad)
    i = 1
    while os.path.exists(yol):
        yol = os.path.join(klasor, "%s (%d)%s" % (kok, i, uzanti))
        i += 1
    return yol


def _satir_oku(baglanti):
    veri = b""
    while not veri.endswith(b"\n"):
        parca = baglanti.recv(1)
        if not parca:
            raise ConnectionError("bağlantı koptu")
        veri += parca
        if len(veri) > 1024:
            raise ValueError("başlık çok uzun")
    return veri[:-1].decode("utf-8", "replace")


def _dosya_al(baglanti, adres):
    yol = None
    try:
        baglanti.settimeout(30)
        if _satir_oku(baglanti) != "TELFARE-DOSYA":
            return
        ad = _guvenli_ad(_satir_oku(baglanti))
        boy = int(_satir_oku(baglanti))
        yol = _bos_yol(_indirilenler(), ad)
        alinan = 0
        with open(yol, "wb") as f:
            while True:
                parca = baglanti.recv(65536)
                if not parca:
                    break
                f.write(parca)
                alinan += len(parca)
        if boy >= 0 and alinan != boy:
            raise ValueError("eksik geldi (%d/%d bayt)" % (alinan, boy))
        baglanti.sendall(b"OK\n")
        log("Dosya alındı:", yol)
    except Exception as e:
        log("Dosya alınamadı:", e)
        if yol and os.path.exists(yol):
            try:
                os.remove(yol)
            except OSError:
                pass
    finally:
        baglanti.close()


def _dosya_sunucusu():
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        s.bind(("0.0.0.0", DOSYA_PORT))
    except OSError:
        log("Dosya portu %d kullanımda, dosya alma kapalı." % DOSYA_PORT)
        return
    s.listen(5)
    while True:
        b, a = s.accept()
        if not izinler.izinli(a[0]):
            log("İzinsiz dosya reddedildi:", a[0])
            b.close()
            continue
        threading.Thread(target=_dosya_al, args=(b, a), daemon=True).start()


# ---------- Yumuşak imleç ----------
# Wi-Fi paketleri bazen toplu gelir; imleç zıplamasın diye hareketi birkaç ms'ye yayarız.
_hareket = [0.0, 0.0]
_hareket_kilit = threading.Lock()
_hareket_olay = threading.Event()


def _hareket_isci():
    winmm = ctypes.WinDLL("winmm")
    winmm.timeBeginPeriod(1)  # 1 ms zamanlayıcı
    kalan_x = kalan_y = 0.0
    while True:
        _hareket_olay.wait()
        with _hareket_kilit:
            px, py = _hareket
            if abs(px) < 1 and abs(py) < 1:
                _hareket[0] = _hareket[1] = 0.0
                _hareket_olay.clear()
                kalan_x += px
                kalan_y += py
                ix, iy = int(round(kalan_x)), int(round(kalan_y))
                kalan_x -= ix
                kalan_y -= iy
                if ix or iy:
                    gonder(fare(M_HAREKET, ix, iy))
                continue
            # bekleyenin bir kısmını şimdi uygula (yaklaşık 15-20 ms'de tamamı)
            ax, ay = px * 0.35, py * 0.35
            if abs(ax) < 1 and abs(px) >= 1:
                ax = 1 if px > 0 else -1
            if abs(ay) < 1 and abs(py) >= 1:
                ay = 1 if py > 0 else -1
            _hareket[0] -= ax
            _hareket[1] -= ay
        kalan_x += ax
        kalan_y += ay
        ix, iy = int(kalan_x), int(kalan_y)
        kalan_x -= ix
        kalan_y -= iy
        if ix or iy:
            gonder(fare(M_HAREKET, ix, iy))
        time.sleep(0.004)


def hareket_ekle(dx, dy):
    with _hareket_kilit:
        _hareket[0] += dx
        _hareket[1] += dy
        _hareket_olay.set()


def imleci_koy(x, y):
    """Ekrandaki tam yere gider (0-65535, birincil ekran)."""
    with _hareket_kilit:
        _hareket[0] = _hareket[1] = 0.0
    gonder(fare(M_HAREKET | M_MUTLAK, max(0, min(65535, x)), max(0, min(65535, y))))


# ---------- Telefon izinleri ----------
class Izinler:
    """Yeni bir telefon laptopa ancak ekranda çıkan soruya Evet denirse bağlanabilir."""
    TAZE = 20           # tanınan telefon kendini 1,5 sn'de bir hatırlatır
    RED_SURESI = 600

    def __init__(self, dosya=None):
        self.dosya = dosya or os.path.join(os.environ.get("APPDATA", os.path.expanduser("~")), "TelFare", "izinli.txt")
        self.kilit = threading.Lock()
        self.kalici = set()
        self.acik = {}      # ip -> son görülme
        self.oturum = set()  # kimlik yollamayan eski sürümler (program kapanana kadar)
        self.red = {}
        self.eski_say = {}
        self.soruluyor = None
        try:
            with open(self.dosya, encoding="utf-8") as f:
                self.kalici = {x.split("\t")[0] for x in f.read().splitlines() if x}
        except OSError:
            pass

    @staticmethod
    def sor(ad, ip):
        yazi = ('"%s" (%s) bu laptopa bağlanmak istiyor.\n\nİzin verirsen fareyi ve klavyeyi kullanabilir, '
                "dosya gönderebilir ve ekranını görebilir.\n\nBu telefon senin mi, izin verilsin mi?" % (ad, ip))
        # Evet/Hayır, soru, varsayılan Hayır, en önde; 45 sn cevap yoksa kapanır
        return user32.MessageBoxTimeoutW(None, yazi, "TelFare: yeni telefon", 0x4 | 0x20 | 0x100 | 0x10000 | 0x40000, 0, 45000) == 6

    def izinli(self, ip):
        return ip in self.oturum or time.time() - self.acik.get(ip, 0) < self.TAZE

    def _sor(self, ip, kimlik, ad):
        evet = False
        try:
            evet = self.sor(ad, ip)
        except Exception as e:
            log("İzin sorulamadı:", e)
        with self.kilit:
            if evet:
                self.red.pop(ip, None)
                if kimlik:
                    self.kalici.add(kimlik)
                    self.acik[ip] = time.time()
                    try:
                        os.makedirs(os.path.dirname(self.dosya), exist_ok=True)
                        with open(self.dosya, "a", encoding="utf-8") as f:
                            f.write(kimlik + "\t" + ad + "\n")
                    except OSError as e:
                        log("İzin kaydedilemedi:", e)
                else:
                    self.oturum.add(ip)
            else:
                self.red[ip] = time.time() + self.RED_SURESI
            self.soruluyor = None
        log("Telefona izin verildi:" if evet else "Telefona izin verilmedi:", ad, ip)

    def bak(self, ip, kimlik, ad):
        """True izinli, False reddedildi, None soruluyor."""
        if kimlik and not re.fullmatch("[0-9a-f]{32}", kimlik):
            return False
        ad = "".join(c for c in ad if c.isprintable()).replace('"', "").strip()[:40] or "Telefon"
        with self.kilit:
            if kimlik in self.kalici:
                self.acik[ip] = time.time()
                return True
            if not kimlik and ip in self.oturum:
                return True
            if self.red.get(ip, 0) > time.time():
                return False
            if self.soruluyor is None:
                self.soruluyor = ip
                threading.Thread(target=self._sor, args=(ip, kimlik, ad), daemon=True).start()
            return None

    def bekle(self, ip, kimlik, ad, bekliyor):
        """Ekran bağlantısı için: cevap gelene kadar bekler."""
        if not kimlik:
            return False
        r = self.bak(ip, kimlik, ad)
        if r is None:
            bekliyor()
            son = time.time() + 50
            while r is None and time.time() < son:
                time.sleep(0.3)
                r = self.bak(ip, kimlik, ad)
        return bool(r)

    def eski_surum(self, ip):
        """Kimlik yollamayan eski TelFare: birkaç yoklamadan sonra adresle sorulur."""
        self.eski_say[ip] = self.eski_say.get(ip, 0) + 1
        return self.bak(ip, "", "Eski sürüm TelFare") if self.eski_say[ip] >= 3 else None

    def sifirla(self):
        with self.kilit:
            self.kalici.clear()
            self.acik.clear()
            self.oturum.clear()
            self.red.clear()
            self.eski_say.clear()
            try:
                os.remove(self.dosya)
            except OSError:
                pass


izinler = Izinler()
ekran_sunucu = ekran.Sunucu(izinler.bekle, lambda m: isle(m), log)


def isle(m):
    if m.startswith("X "):
        _, x, y = m.split()
        imleci_koy(int(x), int(y))
    elif m.startswith("M "):
        _, dx, dy = m.split()
        hareket_ekle(int(dx), int(dy))
    elif m.startswith("W "):
        gonder(fare(M_TEKERLEK, veri=int(m[2:]) * 120))
    elif m[:2] in ("C ", "D ", "U "):
        tus = int(m[2:])
        if tus not in M_TUS:
            return
        bas, birak = M_TUS[tus]
        if m[0] == "C":
            gonder(fare(bas), fare(birak))
        elif m[0] == "D":
            gonder(fare(bas))
        else:
            gonder(fare(birak))
    elif m.startswith("Z "):
        ctrl = 0x11
        gonder(klavye(ctrl), fare(M_TEKERLEK, veri=int(m[2:]) * 120), klavye(ctrl, 0, K_BIRAK))
    elif m.startswith("B "):
        parlaklik(int(m[2:]))
    elif m.startswith("T "):
        yazi_yaz(m[2:])
    elif m.startswith("K "):
        tus_bas(m[2:].strip())


def yerel_ipler():
    ipler = set()
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ipler.add(s.getsockname()[0])
        s.close()
    except OSError:
        pass
    try:
        for bilgi in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = bilgi[4][0]
            if not ip.startswith("127.") and not ip.startswith("169.254."):
                ipler.add(ip)
    except OSError:
        pass
    try:
        for ip in socket.gethostbyname_ex(socket.gethostname())[2]:
            if not ip.startswith("127.") and not ip.startswith("169.254."):
                ipler.add(ip)
    except OSError:
        pass
    return sorted(ipler)


def hizli_duzenleme_kapat():
    """Pencereye tıklayınca Windows'un programı duraklatmasını (Select) engeller."""
    try:
        k = ctypes.windll.kernel32
        giris = k.GetStdHandle(-10)
        mod = wintypes.DWORD()
        if k.GetConsoleMode(giris, ctypes.byref(mod)):
            # ENABLE_QUICK_EDIT_MODE (0x40) kapat, ENABLE_EXTENDED_FLAGS (0x80) aç
            k.SetConsoleMode(giris, (mod.value & ~0x0040) | 0x0080)
    except Exception:
        pass


CALISTIR_ANAHTARI = r"Software\Microsoft\Windows\CurrentVersion\Run"
DEGER_ADI = "TelFare-PC"


def kendi_komutu():
    if getattr(sys, "frozen", False):
        return '"%s" --arka' % sys.executable
    return '"%s" "%s" --arka' % (sys.executable, os.path.abspath(__file__))


def otomatik_baslat(ac):
    """Windows açılınca programın kendiliğinden çalışmasını açar/kapatır."""
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, CALISTIR_ANAHTARI, 0,
                            winreg.KEY_SET_VALUE) as k:
            if ac:
                winreg.SetValueEx(k, DEGER_ADI, 0, winreg.REG_SZ, kendi_komutu())
            else:
                try:
                    winreg.DeleteValue(k, DEGER_ADI)
                except FileNotFoundError:
                    pass
        return True
    except OSError:
        return False


BT_AC_BETIGI = r"""
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$g = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
Function Bekle($is, $tur) { $t = $g.MakeGenericMethod($tur).Invoke($null, @($is)); $t.Wait(-1) | Out-Null; $t.Result }
[Windows.Devices.Radios.Radio,Windows.System.Devices,ContentType=WindowsRuntime] | Out-Null
[Windows.Devices.Radios.RadioAccessStatus,Windows.System.Devices,ContentType=WindowsRuntime] | Out-Null
Bekle ([Windows.Devices.Radios.Radio]::RequestAccessAsync()) ([Windows.Devices.Radios.RadioAccessStatus]) | Out-Null
$r = Bekle ([Windows.Devices.Radios.Radio]::GetRadiosAsync()) ([System.Collections.Generic.IReadOnlyList[Windows.Devices.Radios.Radio]])
$bt = $r | Where-Object { $_.Kind -eq 'Bluetooth' } | Select-Object -First 1
if (-not $bt) { 'yok' } elseif ($bt.State -eq 'On') { 'zaten' } else {
  $s = Bekle ($bt.SetStateAsync('On')) ([Windows.Devices.Radios.RadioAccessStatus]); "acildi:$s" }
"""


BT_DURUM = {"yazi": "Bluetooth: kontrol ediliyor…"}


def bluetooth_ac():
    """Laptopun Bluetooth'u kapalıysa açar (Windows 10/11)."""
    for deneme in range(6):  # açılışta Bluetooth sürücüsü geç hazır olabilir
        try:
            sonuc = _ps(BT_AC_BETIGI)
        except Exception as e:
            sonuc = "hata: %s" % e
        log("Bluetooth:", sonuc or "?")
        son = (sonuc or "").strip().splitlines()[-1:] or [""]
        son = son[0]
        if son.startswith("zaten"):
            BT_DURUM["yazi"] = "Bluetooth: açık ✓"
            return
        if son.startswith("acildi:Allowed"):
            BT_DURUM["yazi"] = "Bluetooth: açıldı ✓"
            return
        if son.startswith("yok"):
            BT_DURUM["yazi"] = "Bluetooth: bulunamadı (laptopta yok ya da kapalı/sürücü yok)"
        elif son.startswith("acildi:"):
            BT_DURUM["yazi"] = "Bluetooth: Windows izin vermedi (%s)" % son[7:]
        else:
            BT_DURUM["yazi"] = "Bluetooth: açılamadı (günlüğe bakın)"
        time.sleep(10)


durum = {"telefon": None, "telefon_zaman": 0.0, "ipler": []}


def _ip_izle(simge):
    eski = None
    while True:
        yeni = yerel_ipler()
        if yeni != eski:
            durum["ipler"] = yeni
            log("IP:", ", ".join(yeni) if yeni else "yok (ağa bağlı değil)")
            if simge is not None:
                try:
                    simge.update_menu()
                except Exception:
                    pass
            eski = yeni
        time.sleep(5)


def _udp_dongu(s, ad):
    tanitan = {}
    while True:
        try:
            veri, adres = s.recvfrom(2048)
        except OSError:
            continue
        m = veri.decode("utf-8", "replace")
        if m == "TELFARE?":
            s.sendto(("TELFARE!" + ad).encode("utf-8"), adres)
            continue
        if m.startswith("H "):
            kimlik, _, tel = m[2:].partition("\t")
            tanitan[adres[0]] = time.time()
            izinler.bak(adres[0], kimlik, tel)
            continue
        if m == "P":
            if not izinler.izinli(adres[0]):
                if time.time() - tanitan.get(adres[0], 0) > 5:
                    izinler.eski_surum(adres[0])
                s.sendto(b"N", adres)
                continue
            s.sendto(b"O", adres)
            if durum["telefon"] != adres[0]:
                log("Telefon bağlandı:", adres[0])
            durum["telefon"] = adres[0]
            durum["telefon_zaman"] = time.time()
            continue
        if not izinler.izinli(adres[0]):
            continue
        try:
            isle(m)
        except Exception as e:  # tek hatalı komut programı durdurmasın
            log("Hata:", e)


def _simge_resmi():
    from PIL import Image, ImageDraw
    r = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(r)
    d.rounded_rectangle((2, 2, 62, 62), radius=14, fill=(30, 111, 217, 255))
    d.rounded_rectangle((20, 12, 44, 52), radius=12, fill=(255, 255, 255, 255))
    d.line((32, 14, 32, 28), fill=(30, 111, 217, 255), width=2)
    d.line((20, 28, 44, 28), fill=(30, 111, 217, 255), width=2)
    return r


def _otomatik_acik_mi():
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, CALISTIR_ANAHTARI) as k:
            winreg.QueryValueEx(k, DEGER_ADI)
            return True
    except OSError:
        return False


def main():
    if "--otomatik-kapat" in sys.argv:
        otomatik_baslat(False)
        mesaj_kutusu("Otomatik başlatma kapatıldı. Program artık Windows ile açılmayacak.")
        return

    ekran.dpi_ayarla()
    ad = socket.gethostname()
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.bind(("0.0.0.0", PORT))
    except OSError:
        mesaj_kutusu("TelFare-PC zaten çalışıyor.\n\nSaatin yanındaki mavi fare simgesine bakın "
                     "(görünmüyorsa ^ okuna tıklayın).")
        sys.exit(0)

    # her açılışta yolu yenile (exe taşınırsa da çalışsın)
    otomatik_baslat(True)
    log("TelFare-PC başladı (bilgisayar: %s)" % ad)

    threading.Thread(target=_udp_dongu, args=(s, ad), daemon=True).start()
    threading.Thread(target=_parlaklik_isci, daemon=True).start()
    threading.Thread(target=_dosya_sunucusu, daemon=True).start()
    threading.Thread(target=ekran_sunucu.calis, daemon=True).start()
    threading.Thread(target=bluetooth_ac, daemon=True).start()
    threading.Thread(target=_hareket_isci, daemon=True).start()

    import pystray
    from pystray import Menu, MenuItem as Oge

    def telefon_yazi(_):
        if durum["telefon"] and time.time() - durum["telefon_zaman"] < 6:
            return "Telefon bağlı (Wi-Fi): " + durum["telefon"]
        return "Telefon bağlı değil"

    def ip_yazi(_):
        return "IP: " + (", ".join(durum["ipler"]) if durum["ipler"] else "yok — laptop Wi-Fi'a bağlı değil")

    def klasor_ac(_simge, _oge):
        os.startfile(_indirilenler())

    def gunluk_ac(_simge, _oge):
        yol = os.path.join(os.environ.get("APPDATA", os.path.expanduser("~")), "TelFare", "gunluk.txt")
        if os.path.exists(yol):
            os.startfile(yol)

    def ekran_yazi(_):
        a = ekran_sunucu.aktif
        return "Ekranı görüyor: " + a.ad if a else "Ekran gösterilmiyor"

    def izin_sifirla(_simge, _oge):
        izinler.sifirla()
        ekran_sunucu.durdur()

    def oto_degistir(_simge, _oge):
        otomatik_baslat(not _otomatik_acik_mi())

    def cikis(simge, _oge):
        simge.stop()

    simge = pystray.Icon("TelFare-PC", _simge_resmi(), "TelFare-PC (%s)" % ad, Menu(
        Oge(telefon_yazi, None, enabled=False),
        Oge(ekran_yazi, None, enabled=False),
        Oge(ip_yazi, None, enabled=False),
        Oge(lambda _: BT_DURUM["yazi"], None, enabled=False),
        Menu.SEPARATOR,
        Oge("Gelen dosyalar klasörünü aç", klasor_ac, default=True),
        Oge("Günlüğü aç (sorun olursa)", gunluk_ac),
        Oge("Telefon izinlerini sıfırla", izin_sifirla),
        Oge("Windows ile birlikte başlasın", oto_degistir, checked=lambda _: _otomatik_acik_mi()),
        Menu.SEPARATOR,
        Oge("Çıkış (TelFare'ı kapat)", cikis),
    ))

    def hazir(ic):
        ic.visible = True
        threading.Thread(target=_ip_izle, args=(ic,), daemon=True).start()
        if "--arka" not in sys.argv:
            try:
                ic.notify("Arka planda çalışıyor. Menü için saatin yanındaki mavi fare simgesine "
                          "sağ tıklayın.", "TelFare-PC")
            except Exception:
                pass

    # telefon bağlanınca/kopunca menüyü tazele
    def menu_tazele():
        while True:
            time.sleep(3)
            try:
                simge.update_menu()
            except Exception:
                pass
    threading.Thread(target=menu_tazele, daemon=True).start()

    simge.run(setup=hazir)


if __name__ == "__main__":
    main()
