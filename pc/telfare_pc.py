"""TelFare-PC: telefondaki TelFare uygulamasından gelen fare/klavye komutlarını
Windows'ta uygular. Ek kütüphane gerekmez (sadece Python + ctypes)."""

import ctypes
import socket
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
            if not ip.startswith("127."):
                ipler.add(ip)
    except OSError:
        pass
    return sorted(ipler)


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


def main():
    ctypes.windll.kernel32.SetConsoleTitleW("TelFare-PC")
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
    for ip in yerel_ipler():
        print("   ", ip)
    if oto:
        print("\nWindows her açıldığında TelFare-PC kendiliğinden başlayacak.")
        print("(Kapatmak için: Görev Yöneticisi > Başlangıç > TelFare-PC > Devre dışı)")
    print("\nWindows izin sorarsa 'Erişime izin ver' deyin.")
    print("Kapatmak için bu pencereyi kapatın.\n")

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
