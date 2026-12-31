"""Laptop ekranını telefona yollar (TCP 50507). Yalnız değişen parçalar JPEG olarak gider,
imleç ayrıca konum olarak yollanır (telefonda çizilir, böylece gecikmesi az olur).

Telefon -> PC satırları: TELFARE-EKRAN / kimlik / ad, sonra A (kare alındı) ve fare/klavye komutları.
PC -> telefon: BEKLE / HAYIR / OK satırı, sonra ikili mesajlar:
  S w h        ekran boyu          K x y w h uzunluk jpeg   parça
  E            karenin sonu        C x y                    imleç
  N            ekran okunamıyor (şifre ya da yönetici izni ekranı)
"""

import ctypes
import io
import socket
import struct
import threading
import time
from ctypes import wintypes

from PIL import Image, ImageChops

PORT = 50507
BANT = 6            # ekran yatay bantlara bölünür; uzak iki küçük değişiklik koca bir parça olmasın
KARE_ARASI = 0.045  # en çok ~22 kare/sn

user32 = ctypes.WinDLL("user32", use_last_error=True)
gdi32 = ctypes.WinDLL("gdi32", use_last_error=True)
msvcrt = ctypes.CDLL("msvcrt")
H = wintypes.HANDLE
user32.GetDC.argtypes, user32.GetDC.restype = (H,), H
user32.ReleaseDC.argtypes = (H, H)
gdi32.CreateCompatibleDC.argtypes, gdi32.CreateCompatibleDC.restype = (H,), H
gdi32.CreateDIBSection.argtypes = (H, ctypes.c_void_p, wintypes.UINT, ctypes.POINTER(ctypes.c_void_p), H, wintypes.DWORD)
gdi32.CreateDIBSection.restype = H
gdi32.SelectObject.argtypes, gdi32.SelectObject.restype = (H, H), H
gdi32.DeleteObject.argtypes = (H,)
gdi32.DeleteDC.argtypes = (H,)
gdi32.BitBlt.argtypes = (H, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int, H, ctypes.c_int, ctypes.c_int, wintypes.DWORD)
msvcrt.memcmp.argtypes = (ctypes.c_void_p, ctypes.c_void_p, ctypes.c_size_t)


class BITMAPINFOHEADER(ctypes.Structure):
    _fields_ = [("biSize", wintypes.DWORD), ("biWidth", wintypes.LONG), ("biHeight", wintypes.LONG),
                ("biPlanes", wintypes.WORD), ("biBitCount", wintypes.WORD), ("biCompression", wintypes.DWORD),
                ("biSizeImage", wintypes.DWORD), ("biXPelsPerMeter", wintypes.LONG),
                ("biYPelsPerMeter", wintypes.LONG), ("biClrUsed", wintypes.DWORD),
                ("biClrImportant", wintypes.DWORD)]


def dpi_ayarla():
    """Yakınlaştırılmış ekranlarda da gerçek pikselleri görelim."""
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(2)
    except Exception:
        try:
            user32.SetProcessDPIAware()
        except Exception:
            pass


def ekran_boyu():
    return user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)


def imlec():
    p = wintypes.POINT()
    return (p.x, p.y) if user32.GetCursorPos(ctypes.byref(p)) else None


class Yakalayici:
    """Birincil ekranı iki tampona sırayla kopyalar; ikisi aynıysa hiç iş yapılmaz."""

    def __init__(self):
        self.w, self.h = ekran_boyu()
        self.dc = gdi32.CreateCompatibleDC(None)
        self.boy = self.w * self.h * 4
        self.tampon = []
        b = BITMAPINFOHEADER(ctypes.sizeof(BITMAPINFOHEADER), self.w, -self.h, 1, 32, 0, 0, 0, 0, 0, 0)
        for _ in range(2):
            yer = ctypes.c_void_p()
            bmp = gdi32.CreateDIBSection(self.dc, ctypes.byref(b), 0, ctypes.byref(yer), None, 0)
            if not bmp or not yer.value:
                raise OSError("ekran tamponu açılamadı")
            self.tampon.append((bmp, yer.value))
        self.ilk = gdi32.SelectObject(self.dc, self.tampon[0][0])
        self.sira = 0
        self.son = None     # telefona en son giden görüntü
        self.kaba = False   # son giden parçalar düşük kaliteli miydi

    def kapat(self):
        gdi32.SelectObject(self.dc, self.ilk)
        for bmp, _ in self.tampon:
            gdi32.DeleteObject(bmp)
        gdi32.DeleteDC(self.dc)

    def cek(self):
        """False: ekran okunamadı. None: değişiklik yok. Yoksa PIL görüntüsü."""
        yeni = 1 - self.sira
        gdi32.SelectObject(self.dc, self.tampon[yeni][0])
        ekran = user32.GetDC(None)
        if not ekran:
            return False
        try:
            tamam = gdi32.BitBlt(self.dc, 0, 0, self.w, self.h, ekran, 0, 0, 0x00CC0020)
            gdi32.GdiFlush()
        finally:
            user32.ReleaseDC(None, ekran)
        if not tamam:
            return False
        a, b = self.tampon[self.sira][1], self.tampon[yeni][1]
        ayni = self.son is not None and msvcrt.memcmp(a, b, self.boy) == 0
        self.sira = yeni
        if ayni:
            return None
        ham = (ctypes.c_char * self.boy).from_address(b)
        return Image.frombuffer("RGB", (self.w, self.h), ham, "raw", "BGRX", 0, 1).copy()

    def parcalar(self, resim):
        """Son yollanan görüntüden farklı dikdörtgenler."""
        if self.son is None:
            return [(0, 0, self.w, self.h)]
        fark = ImageChops.difference(resim, self.son)
        adim = (self.h + BANT - 1) // BANT
        liste = []
        for y in range(0, self.h, adim):
            k = fark.crop((0, y, self.w, min(self.h, y + adim))).getbbox()
            if k:
                liste.append((k[0], k[1] + y, k[2], k[3] + y))
        return liste


def jpeg(resim, kalite):
    c = io.BytesIO()
    resim.save(c, "JPEG", quality=kalite, subsampling=0 if kalite >= 75 else 2)
    return c.getvalue()


class Oturum:
    def __init__(self, sok, ad, isle, log):
        self.sok, self.ad, self.isle, self.log = sok, ad, isle, log
        self.bitti = False
        self.havada = 0         # telefonun henüz almadığı kare sayısı
        self.gonderim = []      # kare gönderme zamanları
        self.sure = 0.1         # bir karenin telefona varıp çizilme süresi (ortalama)
        self.kilit = threading.Lock()
        self.uyan = threading.Event()
        self.basili = set()
        self.kare = self.bayt = 0

    def kapat(self):
        self.bitti = True
        self.uyan.set()
        try:
            self.sok.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass

    def oku(self):
        """Telefondan gelen satırlar."""
        kalan = b""
        try:
            while not self.bitti:
                try:
                    v = self.sok.recv(4096)
                except socket.timeout:
                    continue
                if not v:
                    break
                kalan += v
                if len(kalan) > 65536:
                    break
                *satirlar, kalan = kalan.split(b"\n")
                for s in satirlar:
                    m = s.decode("utf-8", "replace")
                    if m == "A":
                        with self.kilit:
                            self.havada = max(0, self.havada - 1)
                            if self.gonderim:
                                self.sure = self.sure * 0.7 + (time.time() - self.gonderim.pop(0)) * 0.3
                    elif m:
                        if m[:2] == "D ":
                            self.basili.add(m[2:])
                        elif m[:2] == "U ":
                            self.basili.discard(m[2:])
                        try:
                            self.isle(m)
                        except Exception as e:
                            self.log("Ekran komutu hatası:", e)
                    self.uyan.set()
        except OSError:
            pass
        finally:
            for t in self.basili:   # bağlantı sürüklerken koptuysa tuş basılı kalmasın
                try:
                    self.isle("U " + t)
                except Exception:
                    pass
            self.kapat()

    def yolla(self, veri):
        self.sok.sendall(veri)
        self.bayt += len(veri)

    def yayin(self):
        # yayın sürerken ekran kararmasın, laptop uyumasın
        ctypes.windll.kernel32.SetThreadExecutionState(0x80000000 | 0x1 | 0x2)
        threading.Thread(target=self.oku, daemon=True).start()
        y = None
        son_imlec, son_imlec_zaman, son_degisim, okunmuyor = None, 0.0, time.time(), False
        try:
            while not self.bitti:
                bas = time.time()
                i = imlec()
                if i and (i != son_imlec or bas - son_imlec_zaman > 1):
                    self.yolla(struct.pack(">chh", b"C", max(-1, min(32767, i[0])), max(-1, min(32767, i[1]))))
                    son_imlec, son_imlec_zaman = i, bas
                elif bas - son_imlec_zaman > 1:
                    self.yolla(struct.pack(">chh", b"C", -1, -1))
                    son_imlec_zaman = bas
                with self.kilit:
                    bos = self.havada < 2
                if bos:
                    if y is None or (y.w, y.h) != ekran_boyu():
                        if y:
                            y.kapat()
                        y = Yakalayici()
                        self.yolla(struct.pack(">cHH", b"S", y.w, y.h))
                    r = y.cek()
                    if r is False:
                        if not okunmuyor:
                            self.yolla(b"N")
                        okunmuyor = True
                        y.son = None
                    else:
                        if okunmuyor and r is None:
                            y.son = None
                        parca = None
                        if r is not None:
                            parca = y.parcalar(r)
                        elif y.kaba and bas - son_degisim > 0.5:
                            r, parca = y.son, [(0, 0, y.w, y.h)]    # durunca bir kez net hali
                        okunmuyor = okunmuyor and not parca
                        if parca:
                            alan = sum((p[2] - p[0]) * (p[3] - p[1]) for p in parca) / float(y.w * y.h)
                            net = r is y.son
                            kalite = 78 if net or alan < 0.12 else (60 if self.sure < 0.25 else 42)
                            cikti = []
                            for p in parca:
                                j = jpeg(r.crop(p), kalite)
                                cikti.append(struct.pack(">cHHHHI", b"K", p[0], p[1], p[2] - p[0], p[3] - p[1], len(j)) + j)
                            cikti.append(b"E")
                            y.kaba = False if net else (y.kaba or kalite < 70)
                            y.son = r
                            if not net:
                                son_degisim = bas
                            with self.kilit:
                                self.havada += 1
                                self.gonderim.append(time.time())
                            self.yolla(b"".join(cikti))
                            self.kare += 1
                # ekran uzun süre durgunsa daha seyrek bak (işlemci yorulmasın); dokununca hemen uyan
                ara = KARE_ARASI if time.time() - son_degisim < 1.5 else 0.12
                kal = ara - (time.time() - bas)
                if kal > 0.03 and ara > KARE_ARASI:
                    self.uyan.clear()
                    self.uyan.wait(kal)
                else:
                    time.sleep(max(0.004, kal))
        except OSError:
            pass
        finally:
            ctypes.windll.kernel32.SetThreadExecutionState(0x80000000)
            if y:
                y.kapat()
            self.kapat()


class Sunucu:
    """izin_iste(ip, kimlik, ad, bekliyor) -> bool; isle(komut) fare/klavye komutunu uygular."""

    def __init__(self, izin_iste, isle, log, port=PORT):
        self.izin_iste, self.isle, self.log, self.port = izin_iste, isle, log, port
        self.aktif = None
        self.kilit = threading.Lock()

    def calis(self):
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        try:
            s.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
            s.bind(("0.0.0.0", self.port))
        except OSError as e:
            self.log("Ekran portu %d açılamadı: %s" % (self.port, e))
            return
        s.listen(4)
        while True:
            try:
                b, a = s.accept()
            except OSError:
                time.sleep(0.2)
                continue
            threading.Thread(target=self._baglanan, args=(b, a[0]), daemon=True).start()

    def durdur(self):
        a = self.aktif
        if a:
            a.kapat()

    def _baglanan(self, b, ip):
        o = None
        try:
            b.settimeout(10)
            b.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            satirlar = []
            while len(satirlar) < 3:
                v = b""
                while not v.endswith(b"\n"):
                    p = b.recv(1)
                    if not p or len(v) > 300:
                        return
                    v += p
                satirlar.append(v[:-1].decode("utf-8", "replace"))
                if satirlar[0] != "TELFARE-EKRAN":
                    return
            if not self.izin_iste(ip, satirlar[1], satirlar[2], lambda: b.sendall(b"BEKLE\n")):
                b.sendall(b"HAYIR\n")
                return
            b.sendall(b"OK\n")
            o = Oturum(b, satirlar[2], self.isle, self.log)
            with self.kilit:
                eski, self.aktif = self.aktif, o
            if eski:
                eski.kapat()
            self.log("Ekran izleniyor:", o.ad, ip)
            bas = time.time()
            o.yayin()
            sn = max(0.1, time.time() - bas)
            self.log("Ekran kapandı: %d sn, %d kare, %d KB, kare süresi %d ms"
                     % (sn, o.kare, o.bayt // 1024, o.sure * 1000))
        except OSError:
            pass
        except Exception as e:
            self.log("Ekran hatası:", repr(e))
        finally:
            with self.kilit:
                if o and self.aktif is o:
                    self.aktif = None
            b.close()
