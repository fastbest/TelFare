package uz.fastbest.telfare;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Dosyaları Wi-Fi (TCP 50506) ile laptoptaki TelFare-PC'ye gönderir. */
public class DosyaGonder {
    public static final int PORT = 50506;

    public interface Durum {
        void mesaj(String yazi);
    }

    public static void gonder(final Context ctx, final String ip, final List<Uri> dosyalar, final Durum durum) {
        final Handler ana = new Handler(Looper.getMainLooper());
        final ContentResolver cr = ctx.getContentResolver();
        new Thread(() -> {
            int tamam = 0;
            for (int i = 0; i < dosyalar.size(); i++) {
                Uri u = dosyalar.get(i);
                String ad = "dosya";
                long boy = -1;
                try (Cursor c = cr.query(u, null, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        int ai = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        int bi = c.getColumnIndex(OpenableColumns.SIZE);
                        if (ai >= 0 && c.getString(ai) != null) ad = c.getString(ai);
                        if (bi >= 0 && !c.isNull(bi)) boy = c.getLong(bi);
                    }
                } catch (Exception ignored) {
                }
                final String gosterAd = ad;
                final int sira = i + 1;
                ana.post(() -> durum.mesaj(Dil.t("Gönderiliyor") + " (" + sira + "/" + dosyalar.size() + "): " + gosterAd));
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(ip, PORT), 5000);
                    s.setSoTimeout(30000);
                    OutputStream out = s.getOutputStream();
                    String baslik = "TELFARE-DOSYA\n" + ad.replace("\n", " ") + "\n" + boy + "\n";
                    out.write(baslik.getBytes(StandardCharsets.UTF_8));
                    try (InputStream in = cr.openInputStream(u)) {
                        if (in == null) throw new Exception("açılamadı");
                        byte[] tampon = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(tampon)) > 0) out.write(tampon, 0, n);
                    }
                    out.flush();
                    s.shutdownOutput();
                    BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    String cevap = r.readLine();
                    if (cevap != null && cevap.startsWith("OK")) tamam++;
                } catch (Exception e) {
                    ana.post(() -> durum.mesaj(Dil.t("Gönderilemedi: ") + gosterAd));
                }
            }
            final int t = tamam;
            ana.post(() -> durum.mesaj(t == dosyalar.size()
                    ? Dil.t("Gönderildi ✓") + " (" + Dil.t("dosya") + ": " + t + ") → " + Dil.t("İndirilenler/TelFare")
                    : Dil.t("Gönderilen dosya") + ": " + t + "/" + dosyalar.size()));
        }).start();
    }
}
