"""Emülatör denemesi için sahte TelFare-PC: çizilmiş bir masaüstü yollar, gelen komutları yazar."""
import io, socket, struct, sys, threading, time
from PIL import Image, ImageDraw, ImageFont

W, H = 1366, 768
r = Image.new("RGB", (W, H), "#0f5fa8"); d = ImageDraw.Draw(r); f = ImageFont.load_default(22)
d.rectangle((200, 90, 1100, 640), fill="white"); d.rectangle((200, 90, 1100, 130), fill="#cfd4da"); d.text((215, 98), "Belge.txt", fill="black", font=f)
for i in range(14): d.text((220, 150 + i * 34), "Satir %d: laptop ekrani telefonda goruluyor, yazi okunuyor mu?" % (i + 1), fill="#222", font=f)
d.rectangle((0, 728, W, H), fill="#20242a"); d.rectangle((8, 734, 42, 762), fill="#3aa0ff"); d.text((1270, 736), "14:30", fill="white", font=f)
for x, y in ((0, 0), (W - 20, 0), (0, H - 20), (W - 20, H - 20)): d.rectangle((x, y, x + 19, y + 19), fill="#ff3030")


def log(*a):
    print(*a, flush=True)


def udp():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(("0.0.0.0", 50505)); son = None
    while True:
        v, a = s.recvfrom(2048); m = v.decode()
        if m == "P": s.sendto(b"O", a)
        elif m.startswith("H "):
            if son != m: log("UDP", m.replace("\t", "|"))
            son = m
        else: log("UDP", m)


def oku(b, dur):
    k = b.makefile("r")
    try:
        for x in k:
            x = x.rstrip("\n")
            if x == "A": dur["a"] += 1
            elif x.startswith("X "):
                _, p, q = x.split(); dur["im"] = (int(p) * W // 65536, int(q) * H // 65536); log("TCP X", *dur["im"])
            else: log("TCP", x)
    except OSError: pass
    dur["son"] = True


def tcp():
    s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("0.0.0.0", 50507)); s.listen(5)
    while True:
        b, _ = s.accept(); threading.Thread(target=ver, args=(b,), daemon=True).start()


def ver(b):
    k = b.makefile("rb"); log("EKRAN", [k.readline().decode().strip() for _ in range(3)][::2])
    dur = {"a": 0, "im": (640, 300), "son": False}
    try:
        b.sendall(b"BEKLE\n"); time.sleep(1.5); b.sendall(b"OK\n"); threading.Thread(target=oku, args=(b, dur), daemon=True).start()
        c = io.BytesIO(); r.save(c, "JPEG", quality=80); j = c.getvalue()
        b.sendall(struct.pack(">cHH", b"S", W, H) + struct.pack(">chh", b"C", *dur["im"]) + struct.pack(">cHHHHI", b"K", 0, 0, W, H, len(j)) + j + b"E")
        n = 0
        while not dur["son"]:
            if n >= 8: time.sleep(0.5); b.sendall(struct.pack(">chh", b"C", *dur["im"])); continue
            n += 1; p = Image.new("RGB", (120, 40), "#ffe08a"); ImageDraw.Draw(p).text((8, 6), "sayac %d" % n, fill="black", font=f)
            c = io.BytesIO(); p.save(c, "JPEG", quality=80); j = c.getvalue()
            b.sendall(struct.pack(">cHHHHI", b"K", 940, 580, 120, 40, len(j)) + j + b"E" + struct.pack(">chh", b"C", *dur["im"])); time.sleep(0.2)
    except OSError: pass
    log("EKRAN kapandi, onaylanan kare", dur["a"])


threading.Thread(target=udp, daemon=True).start(); tcp()
