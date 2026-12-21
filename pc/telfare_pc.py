"""TelFare-PC: telefondaki TelFare uygulamasından gelen fare/klavye komutlarını
Windows'ta uygular. Ek kütüphane gerekmez (sadece Python + ctypes)."""

import ctypes
import socket
import subprocess
import threading
import time
import os
import sys
import winreg
from ctypes import wintypes

PORT = 50505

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
M_HAREKET, M_TEKERLEK = 0x0001, 0x0800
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
        capture_output=True, text=True, timeout=15,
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
                print("Parlaklık ayarlanamadı (harici monitörde çalışmaz).")
                continue
        deger = max(0, min(100, deger + adim * 5))
        okuma_zamani = time.time()
        try:
            _ps("Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods"
                " | Invoke-CimMethod -MethodName WmiSetBrightness"
                " -Arguments @{Timeout=0;Brightness=%d} | Out-Null" % deger)
        except Exception as e:
            print("Parlaklık hatası:", e)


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
        print("Dosya alındı:", yol)
    except Exception as e:
        print("Dosya alınamadı:", e)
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
        print("Dosya portu %d kullanımda, dosya alma kapalı." % DOSYA_PORT)
        return
    s.listen(5)
    while True:
        b, a = s.accept()
        threading.Thread(target=_dosya_al, args=(b, a), daemon=True).start()


def isle(m):
    if m.startswith("M "):
        _, dx, dy = m.split()
        gonder(fare(M_HAREKET, int(dx), int(dy)))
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


def _ip_izle(eski):
    """Laptop sonradan bir ağa bağlanırsa yeni IP'yi gösterir."""
    while True:
        time.sleep(5)
        yeni = set(yerel_ipler())
        if yeni != eski:
            if yeni:
                print("Ağa bağlandı. IP:", ", ".join(sorted(yeni)))
            else:
                print("Ağ bağlantısı koptu.")
            eski = yeni


def main():
    ctypes.windll.kernel32.SetConsoleTitleW("TelFare-PC")
    hizli_duzenleme_kapat()
    if "--otomatik-kapat" in sys.argv:
        otomatik_baslat(False)
        print("Otomatik başlatma kapatıldı. Program artık Windows ile açılmayacak.")
        input("Kapatmak için Enter'a basın...")
        return
    # her açılışta yolu yenile (exe taşınırsa da çalışsın)
    oto = otomatik_baslat(True)
    if "--arka" in sys.argv:
        pencere = ctypes.windll.kernel32.GetConsoleWindow()
        if pencere:
            ctypes.windll.user32.ShowWindow(pencere, 6)  # simge durumuna küçült
    ad = socket.gethostname()
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.bind(("0.0.0.0", PORT))
    except OSError:
        print("Port %d kullanımda. TelFare-PC zaten açık olabilir." % PORT)
        input("Kapatmak için Enter'a basın...")
        sys.exit(1)

    print("=" * 46)
    print("  TelFare-PC çalışıyor  (bilgisayar: %s)" % ad)
    print("=" * 46)
    print("Telefonda TelFare'ı açıp 'Bağlan'a basın.")
    print("Bulamazsa şu IP'yi elle yazın:")
    ipler = yerel_ipler()
    for ip in ipler:
        print("   ", ip)
    if not ipler:
        print("    (yok) Laptop bir Wi-Fi'a bağlı değil!")
        print("    Laptopu telefonla aynı Wi-Fi'a ya da telefonun")
        print("    erişim noktasına (hotspot) bağlayın.")
        print("    Bluetooth ile bağlanmak için ağ gerekmez.")
    threading.Thread(target=_ip_izle, args=(set(ipler),), daemon=True).start()
    if oto:
        print("\nWindows her açıldığında TelFare-PC kendiliğinden başlayacak.")
        print("(Kapatmak için: Görev Yöneticisi > Başlangıç > TelFare-PC > Devre dışı)")
    print("\nWindows izin sorarsa 'Erişime izin ver' deyin.")
    print("Kapatmak için bu pencereyi kapatın.\n")

    threading.Thread(target=_parlaklik_isci, daemon=True).start()
    threading.Thread(target=_dosya_sunucusu, daemon=True).start()
    print("Telefondan gelen dosyalar:", _indirilenler(), "\n")

    bagli = None
    while True:
        try:
            veri, adres = s.recvfrom(2048)
        except OSError:
            continue
        m = veri.decode("utf-8", "replace")
        if m == "TELFARE?":
            s.sendto(("TELFARE!" + ad).encode("utf-8"), adres)
            continue
        if m == "P":
            s.sendto(b"O", adres)
            if bagli != adres[0]:
                bagli = adres[0]
                print("Telefon bağlandı:", bagli)
            continue
        try:
            isle(m)
        except Exception as e:  # tek hatalı komut programı durdurmasın
            print("Hata:", e)


if __name__ == "__main__":
    main()
