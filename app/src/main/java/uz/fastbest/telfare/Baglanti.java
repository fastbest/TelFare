package uz.fastbest.telfare;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Bilgisayardaki TelFare-PC programıyla UDP üzerinden konuşur. */
public class Baglanti {
    public static final int PORT = 50505;

    public interface Dinleyici {
        void bulundu(String ad, String ip);
    }

    private HandlerThread isParcacigi;
    private Handler is;
    private volatile DatagramSocket soket;
    private volatile InetAddress hedef;
    private volatile boolean bitti = false;
    private volatile long sonCevap = 0;
    private volatile Dinleyici dinleyici;
    private volatile String tanitim;
    private volatile long sonRed = 0;

    /** Laptop bu telefonu tanısın diye her yoklamada yollanır. */
    public void kimlikAyarla(String kimlik, String ad) {
        tanitim = "H " + kimlik + "\t" + ad;
    }

    /** Laptop bulundu ama henüz izin vermedi. */
    public boolean izinBekliyorMu() {
        return hedef != null && sonRed != 0 && SystemClock.elapsedRealtime() - sonRed < 4500;
    }

    private void yokla(InetAddress h) {
        if (tanitim != null) gonderHemen(tanitim, h);
        gonderHemen("P", h);
    }

    public void baslat() {
        isParcacigi = new HandlerThread("telfare-ag");
        isParcacigi.start();
        is = new Handler(isParcacigi.getLooper());
        is.post(() -> {
            try {
                DatagramSocket s = new DatagramSocket();
                s.setBroadcast(true);
                soket = s;
            } catch (Exception ignored) {
            }
        });
        Thread t = new Thread(this::dinle, "telfare-dinle");
        t.setDaemon(true);
        t.start();
        is.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (bitti) return;
                if (hedef != null) yokla(hedef);
                is.postDelayed(this, 1500);
            }
        }, 500);
    }

    public void durdur() {
        bitti = true;
        DatagramSocket s = soket;
        if (s != null) s.close();
        if (isParcacigi != null) isParcacigi.quitSafely();
    }

    public void setDinleyici(Dinleyici d) {
        dinleyici = d;
    }

    public void hedefAyarla(final String ip) {
        is.post(() -> {
            try {
                hedef = InetAddress.getByName(ip);
                sonCevap = 0;
                yokla(hedef);
            } catch (Exception e) {
                hedef = null;
            }
        });
    }

    public boolean bagliMi() {
        return hedef != null && sonCevap != 0 && SystemClock.elapsedRealtime() - sonCevap < 4500;
    }

    public String hedefIp() {
        InetAddress h = hedef;
        return h == null ? null : h.getHostAddress();
    }

    public void gonder(final String mesaj) {
        if (is == null) return;
        is.post(() -> {
            InetAddress h = hedef;
            if (h != null) gonderHemen(mesaj, h);
        });
    }

    /** Ağdaki TelFare-PC programlarını arar. */
    public void ara() {
        is.post(() -> {
            for (InetAddress a : yayinAdresleri()) gonderHemen("TELFARE?", a);
        });
    }

    private void gonderHemen(String mesaj, InetAddress adres) {
        DatagramSocket s = soket;
        if (s == null) return;
        try {
            byte[] b = mesaj.getBytes(StandardCharsets.UTF_8);
            s.send(new DatagramPacket(b, b.length, adres, PORT));
        } catch (Exception ignored) {
        }
    }

    private List<InetAddress> yayinAdresleri() {
        List<InetAddress> liste = new ArrayList<>();
        try {
            liste.add(InetAddress.getByName("255.255.255.255"));
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b != null && !liste.contains(b)) liste.add(b);
                }
            }
        } catch (Exception ignored) {
        }
        return liste;
    }

    private void dinle() {
        byte[] tampon = new byte[1024];
        while (!bitti) {
            DatagramSocket s = soket;
            if (s == null) {
                SystemClock.sleep(100);
                continue;
            }
            try {
                DatagramPacket p = new DatagramPacket(tampon, tampon.length);
                s.receive(p);
                String m = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                InetAddress h = hedef;
                if (h != null && h.equals(p.getAddress())) {
                    if (m.equals("O")) {
                        sonCevap = SystemClock.elapsedRealtime();
                        sonRed = 0;
                    } else if (m.equals("N")) {
                        sonRed = SystemClock.elapsedRealtime();
                        sonCevap = 0;
                    }
                }
                if (m.startsWith("TELFARE!")) {
                    Dinleyici d = dinleyici;
                    if (d != null) d.bulundu(m.substring(8), p.getAddress().getHostAddress());
                }
            } catch (Exception e) {
                if (!bitti) SystemClock.sleep(200);
            }
        }
    }
}
