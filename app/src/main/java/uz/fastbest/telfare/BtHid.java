package uz.fastbest.telfare;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.Executors;

/**
 * Telefonu gerçek bir Bluetooth fare + klavye (HID) gibi gösterir.
 * Bilgisayarda program gerekmez. Android 9+ ister.
 */
@SuppressLint("MissingPermission")
public class BtHid {

    public interface Durum {
        void degisti();
    }

    private static final byte[] TANIM = {
            // Fare (rapor 1): 3 tuş, X, Y, tekerlek
            0x05, 0x01, 0x09, 0x02, (byte) 0xA1, 0x01, (byte) 0x85, 0x01, 0x09, 0x01, (byte) 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, (byte) 0x95, 0x03, 0x75, 0x01, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x05, (byte) 0x81, 0x03,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, (byte) 0x81, 0x25, 0x7F, 0x75, 0x08, (byte) 0x95, 0x03, (byte) 0x81, 0x06,
            (byte) 0xC0, (byte) 0xC0,
            // Klavye (rapor 2)
            0x05, 0x01, 0x09, 0x06, (byte) 0xA1, 0x01, (byte) 0x85, 0x02,
            0x05, 0x07, 0x19, (byte) 0xE0, 0x29, (byte) 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
            (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00,
            (byte) 0xC0,
            // Medya tuşları (rapor 3)
            0x05, 0x0C, 0x09, 0x01, (byte) 0xA1, 0x01, (byte) 0x85, 0x03,
            0x15, 0x00, 0x26, (byte) 0xFF, 0x03, 0x19, 0x00, 0x2A, (byte) 0xFF, 0x03, 0x75, 0x10, (byte) 0x95, 0x01, (byte) 0x81, 0x00,
            (byte) 0xC0
    };

    private final Context ctx;
    private final Handler ana = new Handler(Looper.getMainLooper());
    private final Durum durum;
    private BluetoothAdapter adaptor;
    private BluetoothHidDevice hid;
    private volatile BluetoothDevice bagliCihaz;
    private boolean kayitli = false;
    private String hedefAdres;
    private int tuslar = 0;
    private boolean bitti = false;
    private volatile String hata = null;
    private boolean profilCevap = false;
    private boolean istendi = false;
    private boolean donguVar = false;
    private volatile boolean kayitIstendi = false;

    public BtHid(Context c, Durum d) {
        ctx = c.getApplicationContext();
        durum = d;
    }

    public static boolean destekliMi() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    public boolean acikMi() {
        return adaptor != null && adaptor.isEnabled();
    }

    public void baslat(String sonAdres) {
        hedefAdres = sonAdres;
        if (!destekliMi() || hid != null || istendi) return;
        hata = null;
        try {
            adaptor = BluetoothAdapter.getDefaultAdapter();
            if (adaptor == null) {
                hata = Dil.t("Bu telefonda Bluetooth bulunamadı.");
                return;
            }
            boolean ok = adaptor.getProfileProxy(ctx, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profil, BluetoothProfile p) {
                    profilCevap = true;
                    hid = (BluetoothHidDevice) p;
                    kaydol();
                }

                @Override
                public void onServiceDisconnected(int profil) {
                    hid = null;
                    istendi = false;
                    kayitIstendi = false;
                    kayitli = false;
                    bagliCihaz = null;
                    bildir();
                }
            }, BluetoothProfile.HID_DEVICE);
            istendi = ok;
            if (!ok) hata = Dil.t("Bu telefon Bluetooth fare özelliğini desteklemiyor (üretici kapatmış). Wi-Fi ile kullanın.");
        } catch (Exception e) {
            hata = Dil.t("Bluetooth başlatılamadı: ") + e.getMessage();
        }
        ana.postDelayed(() -> {
            if (!profilCevap && hata == null && acikMi())
                hata = Dil.t("Bu telefon Bluetooth fare özelliğini desteklemiyor (üretici kapatmış). Wi-Fi ile kullanın.");
            bildir();
        }, 5000);
        if (donguVar) return;
        donguVar = true;
        ana.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (bitti) return;
                // laptop uyanınca/açılınca kendiliğinden yeniden bağlan
                if (hid != null && !kayitli && !kayitIstendi) kaydol();
                else if (kayitli && bagliCihaz == null) {
                    // kendiliğinden yeniden bağlanma: sadece daha önce bağlanmış laptopa
                    String host = ctx.getSharedPreferences("telfare", Context.MODE_PRIVATE).getString("btHost", null);
                    if (host != null) baglan(host);
                }
                ana.postDelayed(this, 6000);
            }
        }, 6000);
    }

    private void kaydol() {
        if (hid == null) return;
        try {
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                    "TelFare", "Telefon fare ve klavye", "fastbest",
                    BluetoothHidDevice.SUBCLASS1_COMBO, TANIM);
            boolean ok = hid.registerApp(sdp, null, null, Executors.newSingleThreadExecutor(),
                    new BluetoothHidDevice.Callback() {
                        @Override
                        public void onAppStatusChanged(BluetoothDevice cihaz, boolean kayit) {
                            kayitli = kayit;
                            if (kayit) hata = null;
                            else kayitIstendi = false;
                            String host = ctx.getSharedPreferences("telfare", Context.MODE_PRIVATE).getString("btHost", null);
                            if (kayit && host != null && bagliCihaz == null) baglan(host);
                            bildir();
                        }

                        @Override
                        public void onConnectionStateChanged(BluetoothDevice cihaz, int st) {
                            if (st == BluetoothProfile.STATE_CONNECTED) {
                                bagliCihaz = cihaz;
                                hedefAdres = cihaz.getAddress();
                                // sadece gerçekten fare olarak bağlanan cihaz hatırlanır
                                ctx.getSharedPreferences("telfare", Context.MODE_PRIVATE).edit()
                                        .putString("btHost", hedefAdres).apply();
                            } else if (st == BluetoothProfile.STATE_DISCONNECTED) {
                                if (bagliCihaz != null && bagliCihaz.equals(cihaz)) bagliCihaz = null;
                            }
                            bildir();
                        }
                    });
            kayitIstendi = ok;
            if (!ok) hata = Dil.t("Bluetooth fare kaydı yapılamadı. Başka bir uygulama (ör. başka bir fare/klavye uygulaması) kullanıyor olabilir; onu kapatıp TelFare'ı yeniden açın.");
        } catch (Exception e) {
            hata = Dil.t("Bluetooth fare kaydı yapılamadı: ") + e.getMessage();
        }
    }

    /** Kullanıcıya gösterilecek durum açıklaması. */
    public String durumAciklama() {
        if (!destekliMi()) return Dil.t("Bluetooth fare için Android 9 veya üstü gerekir.");
        if (adaptor == null) return hata != null ? hata : Dil.t("Bluetooth başlatılıyor…");
        if (!acikMi()) return Dil.t("Telefonun Bluetooth'u kapalı. Açın.");
        if (hata != null && !kayitli) return hata;
        if (bagliCihaz != null) return Dil.t("Bağlı: ") + bagliAd();
        if (kayitli) return Dil.t("Hazır ✓ (laptoptan bağlanması bekleniyor)");
        return Dil.t("Bluetooth fare hazırlanıyor…");
    }

    public void durdur() {
        bitti = true;
        ana.removeCallbacksAndMessages(null);
        try {
            if (hid != null) {
                hid.unregisterApp();
                adaptor.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
            }
        } catch (Exception ignored) {
        }
    }

    public boolean bagliMi() {
        return bagliCihaz != null;
    }

    public String bagliAd() {
        BluetoothDevice c = bagliCihaz;
        if (c == null) return null;
        try {
            String a = c.getName();
            return a == null ? c.getAddress() : a;
        } catch (Exception e) {
            return c.getAddress();
        }
    }

    public boolean hazirMi() {
        return kayitli;
    }

    public void baglan(String adres) {
        hedefAdres = adres;
        try {
            if (hid == null || adaptor == null) return;
            BluetoothDevice c = adaptor.getRemoteDevice(adres);
            hid.connect(c);
        } catch (Exception ignored) {
        }
    }

    private void bildir() {
        ana.post(durum::degisti);
    }

    // ---------- Gönderme ----------

    private void rapor(int id, byte[] veri) {
        BluetoothDevice c = bagliCihaz;
        if (c == null || hid == null) return;
        try {
            hid.sendReport(c, id, veri);
        } catch (Exception ignored) {
        }
    }

    private void fare(int dx, int dy, int teker) {
        rapor(1, new byte[]{(byte) tuslar, (byte) dx, (byte) dy, (byte) teker});
    }

    private static int bit(int tus) {
        return tus == 1 ? 1 : tus == 2 ? 2 : tus == 3 ? 4 : 0;
    }

    private void klavyeTus(int mod, int kod) {
        rapor(2, new byte[]{(byte) mod, 0, (byte) kod, 0, 0, 0, 0, 0});
        rapor(2, new byte[8]);
    }

    private void medya(int kod) {
        rapor(3, new byte[]{(byte) (kod & 0xFF), (byte) (kod >> 8)});
        rapor(3, new byte[2]);
    }

    /** Wi-Fi ile aynı komut dilini HID raporlarına çevirir. */
    public void gonder(String m) {
        try {
            if (m.startsWith("M ")) {
                String[] p = m.split(" ");
                int dx = Integer.parseInt(p[1]), dy = Integer.parseInt(p[2]);
                while (dx != 0 || dy != 0) {
                    int sx = Math.max(-127, Math.min(127, dx));
                    int sy = Math.max(-127, Math.min(127, dy));
                    fare(sx, sy, 0);
                    dx -= sx;
                    dy -= sy;
                }
            } else if (m.startsWith("W ")) {
                fare(0, 0, Integer.parseInt(m.substring(2).trim()));
            } else if (m.startsWith("C ")) {
                int b = bit(Integer.parseInt(m.substring(2).trim()));
                tuslar |= b;
                fare(0, 0, 0);
                tuslar &= ~b;
                fare(0, 0, 0);
            } else if (m.startsWith("D ")) {
                tuslar |= bit(Integer.parseInt(m.substring(2).trim()));
                fare(0, 0, 0);
            } else if (m.startsWith("U ")) {
                tuslar &= ~bit(Integer.parseInt(m.substring(2).trim()));
                fare(0, 0, 0);
            } else if (m.startsWith("Z ")) {
                // yakınlaştır: Ctrl basılıyken tekerlek
                rapor(2, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0});
                fare(0, 0, Integer.parseInt(m.substring(2).trim()));
                rapor(2, new byte[8]);
            } else if (m.startsWith("T ")) {
                String t = m.substring(2);
                for (int i = 0; i < t.length(); i++) {
                    int[] k = harfKodu(t.charAt(i));
                    if (k != null) klavyeTus(k[0], k[1]);
                }
            } else if (m.startsWith("K ")) {
                tusAdi(m.substring(2).trim());
            }
        } catch (Exception ignored) {
        }
    }

    private void tusAdi(String ad) {
        switch (ad) {
            case "enter": klavyeTus(0, 0x28); break;
            case "esc": klavyeTus(0, 0x29); break;
            case "back": klavyeTus(0, 0x2A); break;
            case "tab": klavyeTus(0, 0x2B); break;
            case "right": klavyeTus(0, 0x4F); break;
            case "left": klavyeTus(0, 0x50); break;
            case "down": klavyeTus(0, 0x51); break;
            case "up": klavyeTus(0, 0x52); break;
            case "mute": medya(0xE2); break;
            case "volup": medya(0xE9); break;
            case "voldown": medya(0xEA); break;
            case "next": medya(0xB5); break;
            case "prev": medya(0xB6); break;
            case "play": medya(0xCD); break;
        }
    }

    private static final int SHIFT = 0x02;
    private static final String SAYI_SHIFT = "!@#$%^&*()";

    /** İngilizce (US) klavye düzenine göre harf -> {mod, kod}. */
    private static int[] harfKodu(char c) {
        if (c >= 'a' && c <= 'z') return new int[]{0, 0x04 + (c - 'a')};
        if (c >= 'A' && c <= 'Z') return new int[]{SHIFT, 0x04 + (c - 'A')};
        if (c >= '1' && c <= '9') return new int[]{0, 0x1E + (c - '1')};
        if (c == '0') return new int[]{0, 0x27};
        int s = SAYI_SHIFT.indexOf(c);
        if (s >= 0) return new int[]{SHIFT, 0x1E + s};
        switch (c) {
            case ' ': return new int[]{0, 0x2C};
            case '\n': return new int[]{0, 0x28};
            case '-': return new int[]{0, 0x2D};
            case '_': return new int[]{SHIFT, 0x2D};
            case '=': return new int[]{0, 0x2E};
            case '+': return new int[]{SHIFT, 0x2E};
            case '[': return new int[]{0, 0x2F};
            case '{': return new int[]{SHIFT, 0x2F};
            case ']': return new int[]{0, 0x30};
            case '}': return new int[]{SHIFT, 0x30};
            case '\\': return new int[]{0, 0x31};
            case '|': return new int[]{SHIFT, 0x31};
            case ';': return new int[]{0, 0x33};
            case ':': return new int[]{SHIFT, 0x33};
            case '\'': return new int[]{0, 0x34};
            case '"': return new int[]{SHIFT, 0x34};
            case '`': return new int[]{0, 0x35};
            case '~': return new int[]{SHIFT, 0x35};
            case ',': return new int[]{0, 0x36};
            case '<': return new int[]{SHIFT, 0x36};
            case '.': return new int[]{0, 0x37};
            case '>': return new int[]{SHIFT, 0x37};
            case '/': return new int[]{0, 0x38};
            case '?': return new int[]{SHIFT, 0x38};
        }
        return null;
    }
}
