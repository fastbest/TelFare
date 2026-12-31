package uz.fastbest.telfare;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;

/** Laptop ekranını TCP 50507 üzerinden alır, dokunuşları aynı bağlantıdan yollar. Koparsa yeniden bağlanır. */
public class EkranBaglanti {
    public static final int PORT = 50507;

    /** Hepsi arka plandan çağrılır. */
    public interface Olay {
        void durum(String yazi);
        void boyut(int w, int h);
        void parca(Bitmap b, int x, int y);
        void imlec(int x, int y);
        void kare();
        void reddedildi();
    }

    private final String ip, kimlik, ad;
    private final Olay olay;
    private volatile boolean bitti = false;
    private volatile Socket soket;
    private volatile LinkedBlockingQueue<String> kuyruk;

    public EkranBaglanti(String ip, String kimlik, String ad, Olay olay) {
        this.ip = ip;
        this.kimlik = kimlik;
        this.ad = ad;
        this.olay = olay;
    }

    public void baslat() {
        Thread t = new Thread(this::calis, "telfare-ekran");
        t.setDaemon(true);
        t.start();
    }

    public void durdur() {
        bitti = true;
        final Socket s = soket;
        new Thread(() -> kapat(s)).start();
    }

    private static void kapat(Socket s) {
        try {
            if (s != null) s.close();
        } catch (Exception ignored) {
        }
    }

    /** Ekran bağlıysa komutu yollar. */
    public boolean gonder(String m) {
        LinkedBlockingQueue<String> k = kuyruk;
        if (k == null) return false;
        k.offer(m.replace('\n', ' '));
        return true;
    }

    private void calis() {
        while (!bitti) {
            Socket s = new Socket();
            soket = s;
            try {
                olay.durum(Dil.t("Laptop ekranına bağlanılıyor…"));
                s.setTcpNoDelay(true);
                s.connect(new InetSocketAddress(ip, PORT), 4000);
                s.setSoTimeout(60000);
                OutputStream out = s.getOutputStream();
                out.write(("TELFARE-EKRAN\n" + kimlik + "\n" + ad + "\n").getBytes(StandardCharsets.UTF_8));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 128 * 1024));
                String c = satir(in);
                if (c.equals("BEKLE")) {
                    olay.durum(Dil.t("Laptopta çıkan soruda Evet'e basın"));
                    c = satir(in);
                }
                if (c.equals("HAYIR")) {
                    bitti = true;
                    olay.reddedildi();
                    return;
                }
                if (!c.equals("OK")) throw new Exception("cevap: " + c);
                s.setSoTimeout(12000);
                yaziciBaslat(s, out);
                oku(in);
            } catch (ConnectException e) {
                if (!bitti) olay.durum(Dil.t("Laptopta yeni TelFare-PC açık değil"));
            } catch (Throwable e) {
                if (!bitti) olay.durum(Dil.t("Bağlantı koptu, yeniden deneniyor…"));
            } finally {
                LinkedBlockingQueue<String> k = kuyruk;
                kuyruk = null;
                if (k != null) k.offer("");
                kapat(s);
            }
            for (int i = 0; i < 20 && !bitti; i++) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    private void yaziciBaslat(final Socket s, final OutputStream out) {
        final LinkedBlockingQueue<String> k = new LinkedBlockingQueue<>();
        kuyruk = k;
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    String m = k.take();
                    if (m.isEmpty()) return;
                    out.write((m + "\n").getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                kapat(s);
            }
        }, "telfare-ekran-yaz");
        t.setDaemon(true);
        t.start();
    }

    private static String satir(DataInputStream in) throws Exception {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = in.readUnsignedByte()) != '\n') {
            b.append((char) c);
            if (b.length() > 100) throw new Exception("uzun satır");
        }
        return b.toString();
    }

    private void oku(DataInputStream in) throws Exception {
        byte[] tampon = new byte[256 * 1024];
        BitmapFactory.Options ops = new BitmapFactory.Options();
        ops.inPreferredConfig = Bitmap.Config.ARGB_8888;
        while (!bitti) {
            int tur = in.readUnsignedByte();
            switch (tur) {
                case 'S':
                    olay.boyut(in.readUnsignedShort(), in.readUnsignedShort());
                    break;
                case 'C': {
                    int x = in.readShort(), y = in.readShort();
                    if (x >= 0) olay.imlec(x, y);
                    break;
                }
                case 'K': {
                    int x = in.readUnsignedShort(), y = in.readUnsignedShort();
                    in.readUnsignedShort();
                    in.readUnsignedShort();
                    int n = in.readInt();
                    if (n < 0 || n > 32 * 1024 * 1024) throw new Exception("boy " + n);
                    if (n > tampon.length) tampon = new byte[n + n / 2];
                    in.readFully(tampon, 0, n);
                    Bitmap b = BitmapFactory.decodeByteArray(tampon, 0, n, ops);
                    if (b != null) olay.parca(b, x, y);
                    break;
                }
                case 'E':
                    olay.kare();
                    gonder("A");
                    break;
                case 'N':
                    olay.durum(Dil.t("Laptopta şifre ya da yönetici izni ekranı açık, buradan görünmez"));
                    break;
                default:
                    throw new Exception("bilinmeyen " + tur);
            }
        }
    }
}
