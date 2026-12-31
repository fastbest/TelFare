package uz.fastbest.telfare;

import android.app.Activity;
import android.app.AlertDialog;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {

    private BtHid bt;

    private final Baglanti baglanti = new Baglanti();
    private final Handler ana = new Handler(Looper.getMainLooper());
    private SharedPreferences ayar;
    private TouchpadView pad;
    private Button btnAyar;
    private TextView durumYazi;
    private LinearLayout klavyePanel;
    private EditText yazi;
    private boolean yaziKodla = false;
    private boolean tersKaydirma = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Dil.ayarla(this);
        setContentView(R.layout.ana);
        ayar = getSharedPreferences("telfare", MODE_PRIVATE);
        ((Button) findViewById(R.id.btnSol)).setText(Dil.t("Sol"));
        ((Button) findViewById(R.id.btnSag)).setText(Dil.t("Sağ"));
        ((EditText) findViewById(R.id.yazi)).setHint(Dil.t("Buraya yazın, bilgisayara gider"));

        pad = findViewById(R.id.pad);
        btnAyar = findViewById(R.id.btnAyar);
        durumYazi = findViewById(R.id.durumYazi);
        klavyePanel = findViewById(R.id.klavyePanel);
        yazi = findViewById(R.id.yazi);

        baglanti.kimlikAyarla(kimlik(), telefonAdi());
        baglanti.baslat();
        otoDinleyici();
        btBaslat();

        pad.setHassasiyet(ayar.getFloat("hassasiyet", 1.6f));
        tersKaydirma = ayar.getBoolean("ters", false);
        pad.setOlay(new TouchpadView.Olay() {
            @Override
            public void hareket(int dx, int dy) {
                bekleyenX += dx;
                bekleyenY += dy;
                if (!hareketPlanli) {
                    hareketPlanli = true;
                    ana.postDelayed(hareketGonder, 8);
                }
            }

            @Override
            public void tik(int tus) {
                gonder("C " + tus);
                titret();
            }

            @Override
            public void tekerlek(int adim) {
                kaydir(adim);
            }

            @Override
            public void tusBas(int tus) {
                gonder("D " + tus);
                titret();
            }

            @Override
            public void tusBirak(int tus) {
                gonder("U " + tus);
            }

            @Override
            public void yakinlastir(int adim) {
                gonder("Z " + adim);
            }
        });
        ((KaydirmaView) findViewById(R.id.kaydir)).setOlay(this::kaydir);

        basiliTut(findViewById(R.id.btnSol), 1);
        basiliTut(findViewById(R.id.btnSag), 2);
        basiliTut(findViewById(R.id.btnOrta), 3);

        btnAyar.setOnClickListener(v -> ayarDiyalogu());
        ((SesCubugu) findViewById(R.id.sesCubugu)).setOlay(yon -> {
            gonder(yon > 0 ? "K volup" : "K voldown");
            titret();
        });
        ((SesCubugu) findViewById(R.id.parlakCubugu)).setOlay(yon -> {
            if (!baglanti.bagliMi()) {
                wifiGerekli(Dil.t("Parlaklık için Wi-Fi bağlantısı ve TelFare-PC gerekir"));
                return;
            }
            baglanti.gonder("B " + yon);
            titret();
        });

        altSiraKur();
        klavyeKur();

        String sonIp = ayar.getString("ip", null);
        if (sonIp != null) baglanti.hedefAyarla(sonIp);
        else if (ayar.getString("btHost", null) == null) ana.postDelayed(this::yolSec, 400);

        ekranKur();
        durumGuncelle();
        paylasimiAl(getIntent());
    }

    // ---------------------------------------------------------------- laptop ekranı

    private EkranView ekran;
    private EkranBaglanti ekranBag;
    private boolean ekranAcik = false, izinSoylendi = false;
    private Button btnEkran;

    /** Laptopun bu telefonu tanıması için rastgele, kalıcı kimlik. */
    private String kimlik() {
        String k = ayar.getString("kimlik", "");
        if (k.length() != 32) {
            byte[] b = new byte[16];
            new java.security.SecureRandom().nextBytes(b);
            StringBuilder s = new StringBuilder();
            for (byte x : b) s.append(String.format("%02x", x & 0xFF));
            k = s.toString();
            ayar.edit().putString("kimlik", k).apply();
        }
        return k;
    }

    private static String telefonAdi() {
        String m = Build.MODEL == null ? "Telefon" : Build.MODEL, u = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        return (m.toLowerCase().startsWith(u.toLowerCase()) ? m : u + " " + m).replaceAll("[\\t\\n]", " ").trim();
    }

    private void ekranKur() {
        ekran = findViewById(R.id.ekran);
        ekran.setOlay(m -> {
            if (ekranBag != null) ekranBag.gonder(m);
            if (m.startsWith("C ")) titret();
        });
        LinearLayout t = findViewById(R.id.ekranTuslar);
        int boy = (int) (40 * getResources().getDisplayMetrics().density);
        Button k = kucukTus("⌨", v -> klavyeAcKapa()), x = kucukTus("✕", v -> ekranAcKapa());
        k.setContentDescription(Dil.t("Klavye"));
        x.setContentDescription(Dil.t("Ekranı kapat"));
        t.addView(k, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, boy));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, boy);
        lp.topMargin = boy / 6;
        t.addView(x, lp);
        ekran.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> ana.post(this::ekranBoyu));
    }

    private void ekranAcKapa() {
        if (!ekranAcik && baglanti.hedefIp() == null) {
            Toast.makeText(this, Dil.t("Ekranı görmek için önce Wi-Fi ile laptopa bağlanın"), Toast.LENGTH_LONG).show();
            baglanDiyalogu();
            return;
        }
        ekranAcik = !ekranAcik;
        if (ekranAcik) {
            ekranBaslat();
            if (!ayar.getBoolean("ekranIpucu", false)) {
                ayar.edit().putBoolean("ekranIpucu", true).apply();
                Toast.makeText(this, Dil.t("Tam ekran için telefonu yan çevirin"), Toast.LENGTH_LONG).show();
            }
        } else {
            ekranDurdur();
        }
        setRequestedOrientation(ekranAcik ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        yerlesim();
    }

    private void ekranBaslat() {
        ekranDurdur();
        ekran.temizle();
        final EkranBaglanti[] ben = new EkranBaglanti[1];
        ben[0] = new EkranBaglanti(baglanti.hedefIp(), kimlik(), telefonAdi(), new EkranBaglanti.Olay() {
            private boolean benimMi() {
                return ekranBag == ben[0];
            }

            @Override
            public void durum(String yazi) {
                if (benimMi()) ekran.durum(yazi);
            }

            @Override
            public void boyut(int w, int h) {
                if (benimMi()) ekran.boyut(w, h);
            }

            @Override
            public void parca(android.graphics.Bitmap b, int x, int y) {
                if (benimMi()) ekran.parca(b, x, y);
            }

            @Override
            public void imlec(int x, int y) {
                if (benimMi()) ekran.imlec(x, y);
            }

            @Override
            public void kare() {
                if (!benimMi()) return;
                ekran.durum("");
                ekran.postInvalidate();
            }

            @Override
            public void reddedildi() {
                if (benimMi()) ekran.durum(Dil.t("Laptopta izin verilmedi. 10 dakika sonra ya da TelFare-PC menüsünden izinleri sıfırlayıp yeniden deneyin."));
            }
        });
        ekranBag = ben[0];
        ekranBag.baslat();
    }

    private void ekranDurdur() {
        EkranBaglanti e = ekranBag;
        ekranBag = null;
        if (e != null) e.durdur();
    }

    private boolean yanMi() {
        return getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        yerlesim();
    }

    /** Dik: ekran üstte, fare altta. Yan: yalnız laptop ekranı. */
    @SuppressWarnings("deprecation")
    private void yerlesim() {
        boolean tam = ekranAcik && yanMi();
        int gor = tam ? View.GONE : View.VISIBLE;
        for (int id : new int[]{R.id.ustSira, R.id.padSira, R.id.tusSira, R.id.altSira}) findViewById(id).setVisibility(gor);
        findViewById(R.id.ekranTuslar).setVisibility(tam ? View.VISIBLE : View.GONE);
        findViewById(R.id.ekranKutu).setVisibility(ekranAcik ? View.VISIBLE : View.GONE);
        int p = tam ? 0 : (int) (10 * getResources().getDisplayMetrics().density);
        findViewById(R.id.kok).setPadding(p, p, p, p);
        getWindow().getDecorView().setSystemUiVisibility(tam ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN : 0);
        if (btnEkran != null) btnEkran.setBackgroundTintList(ekranAcik
                ? android.content.res.ColorStateList.valueOf(0xFF2E9E62) : null);
        ekranBoyu();
    }

    private void ekranBoyu() {
        if (!ekranAcik) return;
        View kutu = findViewById(R.id.ekranKutu), kok = findViewById(R.id.kok);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) kutu.getLayoutParams();
        int ust = (int) (6 * getResources().getDisplayMetrics().density);
        int boy;
        float agirlik = 0;
        if (yanMi()) {
            boy = ust = 0;
            agirlik = 1;
        } else {
            int en = kok.getWidth() - kok.getPaddingLeft() - kok.getPaddingRight();
            boy = Math.min(Math.round(en * ekran.oran()), Math.max(1, kok.getHeight() * 45 / 100));
        }
        if (lp.height == boy && lp.weight == agirlik && lp.topMargin == ust) return;
        lp.height = boy;
        lp.weight = agirlik;
        lp.topMargin = ust;
        kutu.setLayoutParams(lp);
    }

    @Override
    public void onBackPressed() {
        if (klavyePanel.getVisibility() == View.VISIBLE) klavyeAcKapa();
        else if (ekranAcik) ekranAcKapa();
        else super.onBackPressed();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        paylasimiAl(i);
    }

    private long sonUyari = 0;

    private void wifiGerekli(String ne) {
        long simdi = android.os.SystemClock.elapsedRealtime();
        if (simdi - sonUyari < 3000) return;
        sonUyari = simdi;
        Toast.makeText(this, Dil.t(ne), Toast.LENGTH_SHORT).show();
    }

    private static final int DOSYA_SEC = 21;

    private void dosyaSec() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(i, Dil.t("Laptopa gönderilecek dosya")), DOSYA_SEC);
    }

    @Override
    protected void onActivityResult(int kod, int sonuc, Intent veri) {
        super.onActivityResult(kod, sonuc, veri);
        if (kod != DOSYA_SEC || sonuc != RESULT_OK || veri == null) return;
        List<android.net.Uri> liste = new ArrayList<>();
        if (veri.getClipData() != null) {
            for (int i = 0; i < veri.getClipData().getItemCount(); i++)
                liste.add(veri.getClipData().getItemAt(i).getUri());
        } else if (veri.getData() != null) {
            liste.add(veri.getData());
        }
        dosyalariGonder(liste, 0);
    }

    @SuppressWarnings("deprecation")
    private void paylasimiAl(Intent i) {
        if (i == null) return;
        List<android.net.Uri> liste = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            android.net.Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) liste.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            ArrayList<android.net.Uri> us = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (us != null) liste.addAll(us);
        }
        i.setAction(null);
        if (!liste.isEmpty()) dosyalariGonder(liste, 0);
    }

    /** Wi-Fi henüz bağlanmadıysa (uygulama yeni açıldı) birkaç saniye bekler. */
    private void dosyalariGonder(final List<android.net.Uri> liste, final int deneme) {
        if (liste.isEmpty()) return;
        if (!baglanti.bagliMi() || baglanti.hedefIp() == null) {
            if (deneme < 8) {
                if (deneme == 0) Toast.makeText(this, Dil.t("Laptop bekleniyor…"), Toast.LENGTH_SHORT).show();
                ana.postDelayed(() -> dosyalariGonder(liste, deneme + 1), 1000);
            } else {
                sonUyari = 0;
                wifiGerekli(Dil.t("Dosya göndermek için Wi-Fi bağlantısı ve TelFare-PC gerekir"));
            }
            return;
        }
        DosyaGonder.gonder(this, baglanti.hedefIp(), liste,
                yazi -> Toast.makeText(this, yazi, Toast.LENGTH_SHORT).show());
    }

    @Override
    protected void onDestroy() {
        ana.removeCallbacksAndMessages(null);
        ekranDurdur();
        baglanti.durdur();
        if (bt != null) bt.durdur();
        if (btAlici != null) {
            try {
                unregisterReceiver(btAlici);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    private void kaydir(int adim) {
        // parmak aşağı = sayfa aşağı (telefon gibi). Ayarlardan ters çevrilebilir.
        int yon = tersKaydirma ? adim : -adim;
        gonder("W " + yon);
    }

    /** 0 = kapalı, 1 = hafif, 2 = normal */
    private int titresimSeviyesi() {
        return ayar.getInt("titresim", 1);
    }

    @SuppressWarnings("deprecation")
    private void titret() {
        int seviye = titresimSeviyesi();
        if (seviye == 0) return;
        try {
            android.os.Vibrator v = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 29) {
                v.vibrate(android.os.VibrationEffect.createPredefined(seviye == 1
                        ? android.os.VibrationEffect.EFFECT_TICK
                        : android.os.VibrationEffect.EFFECT_CLICK));
            } else if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(android.os.VibrationEffect.createOneShot(seviye == 1 ? 8 : 22,
                        seviye == 1 ? 60 : android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(seviye == 1 ? 8 : 22);
            }
        } catch (Exception ignored) {
        }
    }

    private void basiliTut(View v, final int tus) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    gonder("D " + tus);
                    titret();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    gonder("U " + tus);
                    return true;
            }
            return true;
        });
    }

    private Button kucukTus(String etiket, View.OnClickListener tik) {
        Button b = new Button(this);
        b.setText(etiket);
        b.setAllCaps(false);
        b.setTextColor(0xFFE8EAED);
        b.setTextSize(etiket.length() > 3 ? 11 : 14);
        b.setSingleLine(true);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        b.setBackgroundResource(R.drawable.tus);
        b.setOnClickListener(v -> {
            titret();
            tik.onClick(v);
        });
        return b;
    }

    private void sirayaEkle(LinearLayout sira, Button b, boolean ilk) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        if (!ilk) lp.setMarginStart((int) (4 * getResources().getDisplayMetrics().density));
        sira.addView(b, lp);
    }

    private void altSiraKur() {
        LinearLayout sira = findViewById(R.id.altSira);
        sirayaEkle(sira, kucukTus("⌨", v -> klavyeAcKapa()), true);
        btnEkran = kucukTus("🖥", v -> ekranAcKapa());
        btnEkran.setContentDescription(Dil.t("Laptop ekranı"));
        sirayaEkle(sira, btnEkran, false);
        sirayaEkle(sira, kucukTus("📁", v -> dosyaSec()), false);
        sirayaEkle(sira, kucukTus("🔇", v -> gonder("K mute")), false);
        sirayaEkle(sira, kucukTus("🔉", v -> gonder("K voldown")), false);
        sirayaEkle(sira, kucukTus("🔊", v -> gonder("K volup")), false);
        sirayaEkle(sira, kucukTus("⏮", v -> gonder("K prev")), false);
        sirayaEkle(sira, kucukTus("⏯", v -> gonder("K play")), false);
        sirayaEkle(sira, kucukTus("⏭", v -> gonder("K next")), false);
    }

    private void klavyeKur() {
        LinearLayout sira = findViewById(R.id.ozelTuslar);
        sirayaEkle(sira, kucukTus("Esc", v -> gonder("K esc")), true);
        sirayaEkle(sira, kucukTus("Tab", v -> gonder("K tab")), false);
        sirayaEkle(sira, kucukTus("←", v -> gonder("K left")), false);
        sirayaEkle(sira, kucukTus("↑", v -> gonder("K up")), false);
        sirayaEkle(sira, kucukTus("↓", v -> gonder("K down")), false);
        sirayaEkle(sira, kucukTus("→", v -> gonder("K right")), false);
        sirayaEkle(sira, kucukTus("⌫", v -> gonder("K back")), false);
        sirayaEkle(sira, kucukTus("Enter", v -> gonder("K enter")), false);

        yazi.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (yaziKodla) return;
                for (int i = 0; i < before; i++) gonder("K back");
                if (count > 0) {
                    String yeni = s.subSequence(start, start + count).toString();
                    gonder("T " + yeni);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                // kutu çok dolmasın; sonunda temizle (bilgisayara silme göndermeden)
                if (s.length() > 60) {
                    yaziKodla = true;
                    s.clear();
                    yaziKodla = false;
                }
            }
        });
        yazi.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_DONE
                    || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                gonder("K enter");
                yaziKodla = true;
                yazi.setText("");
                yaziKodla = false;
                return true;
            }
            return false;
        });
        yazi.setOnKeyListener((v, kod, e) -> {
            // kutu boşken silme tuşu metin değişikliği üretmez; burada yakala
            if (kod == KeyEvent.KEYCODE_DEL && e.getAction() == KeyEvent.ACTION_DOWN
                    && yazi.length() == 0) {
                gonder("K back");
                return true;
            }
            return false;
        });
    }

    private void klavyeAcKapa() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (klavyePanel.getVisibility() == View.VISIBLE) {
            klavyePanel.setVisibility(View.GONE);
            imm.hideSoftInputFromWindow(yazi.getWindowToken(), 0);
        } else {
            klavyePanel.setVisibility(View.VISIBLE);
            yazi.requestFocus();
            ana.postDelayed(() -> imm.showSoftInput(yazi, InputMethodManager.SHOW_IMPLICIT), 120);
        }
    }

    private void durumGuncelle() {
        boolean wifi = baglanti.bagliMi();
        boolean blue = bt != null && bt.bagliMi();
        btnAyar.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                wifi || blue ? 0xFF2E9E62 : 0xFFC94A43));
        boolean izinYok = !wifi && baglanti.izinBekliyorMu();
        if (izinYok && !izinSoylendi) Toast.makeText(this, Dil.t("Laptopta çıkan soruda Evet'e basın"), Toast.LENGTH_LONG).show();
        izinSoylendi = izinYok;
        StringBuilder y = new StringBuilder();
        if (blue) y.append("BT ✓ ").append(bt.bagliAd());
        else if (bt != null && bt.hazirMi()) y.append("BT –");
        if (y.length() > 0) y.append("   ");
        if (wifi) {
            String ad = ayar.getString("ad", "");
            y.append("Wi-Fi ✓ ").append(ad.isEmpty() ? baglanti.hedefIp() : ad);
        } else if (baglanti.hedefIp() != null) {
            y.append("Wi-Fi –");
        }
        durumYazi.setText(y.length() == 0 ? Dil.t("Bağlı değil") : y.toString());
        // Wi-Fi koptuysa (laptop kapanıp açıldı, IP değişti) laptopu ağda yeniden ara
        if (!wifi && ayar.getString("ip", null) != null && ++aramaSayaci % 5 == 0) baglanti.ara();
        ana.postDelayed(this::durumGuncelle, 1000);
    }

    private int aramaSayaci = 0;
    private int bekleyenX, bekleyenY;
    private boolean hareketPlanli = false;
    private final Runnable hareketGonder = () -> {
        hareketPlanli = false;
        if (bekleyenX != 0 || bekleyenY != 0) {
            gonder("M " + bekleyenX + " " + bekleyenY);
            bekleyenX = bekleyenY = 0;
        }
    };
    private android.net.wifi.WifiManager.WifiLock wifiKilit;

    @Override
    protected void onResume() {
        super.onResume();
        if (ekranAcik && ekranBag == null && baglanti.hedefIp() != null) ekranBaslat();
        // Wi-Fi güç tasarrufu hareketleri toplu (zıplayarak) gönderir; açıkken kapat
        try {
            if (wifiKilit == null) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                        getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                int mod = Build.VERSION.SDK_INT >= 29 ? android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                wifiKilit = wm.createWifiLock(mod, "telfare");
                wifiKilit.setReferenceCounted(false);
            }
            wifiKilit.acquire();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onPause() {
        ekranDurdur();
        try {
            if (wifiKilit != null) wifiKilit.release();
        } catch (Exception ignored) {
        }
        super.onPause();
    }

    /** Kayıtlı laptop ağda yeni bir IP ile bulunursa ona kendiliğinden geçer. */
    private void otoDinleyici() {
        baglanti.setDinleyici((ad, ip) -> ana.post(() -> {
            if (baglanti.bagliMi() || ip.equals(baglanti.hedefIp())) return;
            String kayitliAd = ayar.getString("ad", "");
            if (!kayitliAd.isEmpty() && !kayitliAd.equals(ad)) return;
            ayar.edit().putString("ip", ip).putString("ad", ad).apply();
            baglanti.hedefAyarla(ip);
            if (ekranAcik) ana.postDelayed(() -> { if (ekranAcik && ekranBag != null) ekranBaslat(); }, 500);
        }));
    }

    /** Bluetooth bağlıysa onu, değilse Wi-Fi'ı kullanır. */
    private void gonder(String m) {
        // tam ekranda yazı ve tuşlar dokunuşlarla aynı yoldan, sırası bozulmadan gitsin
        if (ekranAcik && yanMi() && ekranBag != null && ekranBag.gonder(m)) return;
        if (bt != null && bt.bagliMi()) bt.gonder(m);
        else baglanti.gonder(m);
    }

    private static final int IZIN_KODU = 7;

    private void btBaslat() {
        if (!BtHid.destekliMi()) return;
        if (Build.VERSION.SDK_INT >= 31) {
            String[] izinler = {"android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_ADVERTISE"};
            for (String iz : izinler) {
                if (checkSelfPermission(iz) != PackageManager.PERMISSION_GRANTED) {
                    ayar.edit().putBoolean("btIzinSoruldu", true).apply();
                    requestPermissions(izinler, IZIN_KODU);
                    return;
                }
            }
        }
        if (bt == null) bt = new BtHid(this, () -> { });
        btKendiligindenAc();
        bt.baslat(ayar.getString("btHost", null));
    }

    @Override
    public void onRequestPermissionsResult(int kod, String[] izinler, int[] sonuc) {
        super.onRequestPermissionsResult(kod, izinler, sonuc);
        if (kod != IZIN_KODU) return;
        boolean tamam = sonuc.length > 0;
        for (int r : sonuc) if (r != PackageManager.PERMISSION_GRANTED) tamam = false;
        if (tamam) btBaslat();
        else Toast.makeText(this, Dil.t("Bluetooth izni verilmedi, sadece Wi-Fi çalışacak"), Toast.LENGTH_LONG).show();
    }

    private boolean btAcmaIstendi = false;
    private android.content.BroadcastReceiver btAlici;

    /** Telefonun Bluetooth'u kapalıysa kendiliğinden açar, açılınca fareyi başlatır. */
    @SuppressWarnings("deprecation")
    private void btKendiligindenAc() {
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) return;
        if (btAlici == null) {
            btAlici = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    int st = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
                    if (st == BluetoothAdapter.STATE_ON && bt != null) bt.baslat(ayar.getString("btHost", null));
                }
            };
            registerReceiver(btAlici, new android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
        }
        if (ad.isEnabled() || btAcmaIstendi) return;
        btAcmaIstendi = true;
        boolean acildi = false;
        try {
            acildi = ad.enable();
        } catch (Exception ignored) {
        }
        if (!acildi) {
            try {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (Exception ignored) {
            }
        }
    }

    private void yolSec() {
        new AlertDialog.Builder(this)
                .setTitle(Dil.t("Nasıl bağlanılsın?"))
                .setItems(new String[]{Dil.t("Wi-Fi ile (TelFare-PC programı gerekir)"),
                        Dil.t("Bluetooth ile (program gerekmez)")}, (d, i) -> {
                    if (i == 0) baglanDiyalogu();
                    else btDiyalogu();
                })
                .show();
    }

    private void btDiyalogu() {
        if (!BtHid.destekliMi()) {
            new AlertDialog.Builder(this).setTitle("Bluetooth")
                    .setMessage(Dil.t("Bluetooth fare için Android 9 veya üstü gerekir. Wi-Fi ile bağlanabilirsiniz."))
                    .setPositiveButton(Dil.t("Tamam"), null).show();
            return;
        }
        if (bt == null) {
            if (Build.VERSION.SDK_INT >= 31 && !shouldShowRequestPermissionRationale("android.permission.BLUETOOTH_CONNECT")
                    && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED
                    && ayar.getBoolean("btIzinSoruldu", false)) {
                new AlertDialog.Builder(this).setTitle(Dil.t("Bluetooth izni kapalı"))
                        .setMessage(Dil.t("Ayarlar → Uygulamalar → TelFare → İzinler → \"Yakındaki cihazlar\" iznini açın."))
                        .setPositiveButton(Dil.t("Ayarları aç"), (d, w) -> startActivity(new Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + getPackageName()))))
                        .setNegativeButton(Dil.t("Kapat"), null).show();
                return;
            }
            btBaslat();
            Toast.makeText(this, Dil.t("\"Yakındaki cihazlar\" iznine İzin ver deyip tekrar deneyin"), Toast.LENGTH_LONG).show();
            return;
        }
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) return;
        if (!ad.isEnabled()) {
            try {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (Exception e) {
                Toast.makeText(this, Dil.t("Telefonun Bluetooth'unu açın"), Toast.LENGTH_LONG).show();
            }
            return;
        }
        bt.baslat(ayar.getString("btHost", null));
        final List<BluetoothDevice> cihazlar = new ArrayList<>();
        final List<String> adlar = new ArrayList<>();
        try {
            for (BluetoothDevice c : ad.getBondedDevices()) {
                android.bluetooth.BluetoothClass sinif = c.getBluetoothClass();
                // kulaklık, saat vb. gösterme; sadece bilgisayarlar
                if (sinif != null && sinif.getMajorDeviceClass()
                        != android.bluetooth.BluetoothClass.Device.Major.COMPUTER) continue;
                cihazlar.add(c);
                String n = c.getName();
                adlar.add(n == null ? c.getAddress() : n);
            }
        } catch (Exception ignored) {
        }
        String mesaj = Dil.t("Durum: ") + bt.durumAciklama() + (cihazlar.isEmpty()
                ? Dil.t("\n\nEşleşmiş bilgisayar yok.") : "") + Dil.t("\n\nİlk kez: \"Görünür yap\"a basın, sonra laptopta Ayarlar → Bluetooth → Cihaz ekle → bu telefonu seçin.\n\nEşleşmiş cihazlardan laptopunuzu seçin:");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(Dil.t("Bluetooth fare"));
        TextView bilgi = new TextView(this);
        int p = (int) (20 * getResources().getDisplayMetrics().density);
        bilgi.setPadding(p, p / 2, p, p / 2);
        bilgi.setText(mesaj);
        b.setCustomTitle(null);
        LinearLayout kutu = new LinearLayout(this);
        kutu.setOrientation(LinearLayout.VERTICAL);
        kutu.addView(bilgi);
        ListView liste = new ListView(this);
        liste.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, adlar));
        kutu.addView(liste, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (220 * getResources().getDisplayMetrics().density)));
        b.setView(kutu);
        b.setNeutralButton(Dil.t("Görünür yap"), (d, w) -> {
            Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180);
            startActivity(i);
        });
        b.setNegativeButton(Dil.t("Kapat"), null);
        final AlertDialog d = b.show();
        liste.setOnItemClickListener((par, v, konum, id) -> {
            BluetoothDevice c = cihazlar.get(konum);
            bt.baglan(c.getAddress());
            Toast.makeText(this, Dil.t("Bağlanılıyor: ") + adlar.get(konum), Toast.LENGTH_SHORT).show();
            d.dismiss();
        });
    }

    private void baglanDiyalogu() {
        final List<String> adlar = new ArrayList<>();
        final List<String> ipler = new ArrayList<>();
        final ArrayAdapter<String> uyarlayici = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, adlar);

        LinearLayout kutu = new LinearLayout(this);
        kutu.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        kutu.setPadding(p, p / 2, p, 0);

        final TextView bilgi = new TextView(this);
        bilgi.setText(Dil.t("Bilgisayarda TelFare-PC programını açın. Telefon ve bilgisayar aynı Wi-Fi'da olmalı.\n\nAranıyor…"));
        kutu.addView(bilgi);

        final ListView liste = new ListView(this);
        liste.setAdapter(uyarlayici);
        kutu.addView(liste, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (180 * getResources().getDisplayMetrics().density)));

        final EditText elle = new EditText(this);
        elle.setHint(Dil.t("veya IP yazın (örn. 192.168.1.5)"));
        elle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        String sonIp = ayar.getString("ip", null);
        if (sonIp != null) elle.setText(sonIp);
        kutu.addView(elle);

        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(Dil.t("Bilgisayara bağlan"))
                .setView(kutu)
                .setPositiveButton(Dil.t("Bağlan"), (di, w) -> {
                    String ip = elle.getText().toString().trim();
                    if (!ip.isEmpty()) hedefSec("", ip);
                })
                .setNeutralButton(Dil.t("Tekrar ara"), null)
                .setNegativeButton(Dil.t("Kapat"), null)
                .create();

        baglanti.setDinleyici((ad, ip) -> ana.post(() -> {
            if (ipler.contains(ip)) return;
            ipler.add(ip);
            adlar.add(ad + "   (" + ip + ")");
            uyarlayici.notifyDataSetChanged();
            bilgi.setText(Dil.t("Bulunan bilgisayarlar — dokunun:"));
        }));
        liste.setOnItemClickListener((par, v, konum, id) -> {
            String ad = adlar.get(konum);
            int i = ad.indexOf("   (");
            hedefSec(i > 0 ? ad.substring(0, i) : ad, ipler.get(konum));
            d.dismiss();
        });
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            adlar.clear();
            ipler.clear();
            uyarlayici.notifyDataSetChanged();
            bilgi.setText(Dil.t("Aranıyor…"));
            aramaYap(bilgi, ipler);
        }));
        d.setOnDismissListener(x -> otoDinleyici());
        d.show();
        aramaYap(bilgi, ipler);
    }

    private void aramaYap(final TextView bilgi, final List<String> ipler) {
        baglanti.ara();
        ana.postDelayed(baglanti::ara, 600);
        ana.postDelayed(baglanti::ara, 1400);
        ana.postDelayed(() -> {
            if (ipler.isEmpty()) {
                bilgi.setText(Dil.t("Bilgisayar bulunamadı.\n• TelFare-PC açık mı?\n• Aynı Wi-Fi'da mısınız?\n• Windows güvenlik duvarı izni verildi mi?\nIP'yi aşağıya elle de yazabilirsiniz (PC programı gösterir)."));
            }
        }, 3000);
    }

    private void hedefSec(String ad, String ip) {
        ayar.edit().putString("ip", ip).putString("ad", ad).apply();
        baglanti.hedefAyarla(ip);
        Toast.makeText(this, Dil.t("Bağlanılıyor: ") + ip, Toast.LENGTH_SHORT).show();
        if (ekranAcik) ana.postDelayed(() -> { if (ekranAcik && ekranBag != null) ekranBaslat(); }, 500);
    }

    private void ayarDiyalogu() {
        LinearLayout kutu = new LinearLayout(this);
        kutu.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * getResources().getDisplayMetrics().density);
        kutu.setPadding(p, p / 2, p, 0);

        final TextView hBaslik = new TextView(this);
        float h = ayar.getFloat("hassasiyet", 1.6f);
        hBaslik.setText(Dil.t("İmleç hızı: ") + Math.round(h * 10) / 10f);
        kutu.addView(hBaslik);

        SeekBar cubuk = new SeekBar(this);
        cubuk.setMax(45);
        cubuk.setProgress(Math.round((h - 0.5f) * 10));
        cubuk.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int i, boolean f) {
                float yeni = 0.5f + i / 10f;
                hBaslik.setText(Dil.t("İmleç hızı: ") + Math.round(yeni * 10) / 10f);
                pad.setHassasiyet(yeni);
                ayar.edit().putFloat("hassasiyet", yeni).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        kutu.addView(cubuk);

        final android.widget.CheckBox ters = new android.widget.CheckBox(this);
        ters.setText(Dil.t("Kaydırma yönünü ters çevir"));
        ters.setChecked(tersKaydirma);
        ters.setOnCheckedChangeListener((c, v) -> {
            tersKaydirma = v;
            ayar.edit().putBoolean("ters", v).apply();
        });
        kutu.addView(ters);

        TextView tBaslik = new TextView(this);
        tBaslik.setText(Dil.t("Titreşim"));
        tBaslik.setPadding(0, p / 2, 0, 0);
        kutu.addView(tBaslik);
        android.widget.RadioGroup grup = new android.widget.RadioGroup(this);
        grup.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        String[] secenekler = {Dil.t("Kapalı"), Dil.t("Hafif"), Dil.t("Normal")};
        for (int i = 0; i < secenekler.length; i++) {
            android.widget.RadioButton r = new android.widget.RadioButton(this);
            r.setText(secenekler[i]);
            r.setId(1000 + i);
            grup.addView(r);
        }
        grup.check(1000 + titresimSeviyesi());
        grup.setOnCheckedChangeListener((g, id) -> {
            ayar.edit().putInt("titresim", id - 1000).apply();
            titret();
        });
        kutu.addView(grup);

        TextView dBaslik = new TextView(this);
        dBaslik.setText(Dil.t("Dil") + " / Язык");
        dBaslik.setPadding(0, p / 2, 0, 0);
        kutu.addView(dBaslik);
        android.widget.RadioGroup dilGrup = new android.widget.RadioGroup(this);
        dilGrup.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        final String[] dilKod = {"oto", "tr", "ru"};
        String[] dilAd = {Dil.t("Otomatik"), "Türkçe", "Русский"};
        for (int i = 0; i < dilKod.length; i++) {
            android.widget.RadioButton r = new android.widget.RadioButton(this);
            r.setText(dilAd[i]);
            r.setId(2000 + i);
            dilGrup.addView(r);
        }
        String suanki = ayar.getString("dil", "oto");
        for (int i = 0; i < dilKod.length; i++) if (dilKod[i].equals(suanki)) dilGrup.check(2000 + i);
        kutu.addView(dilGrup);

        final AlertDialog[] pencere = new AlertDialog[1];
        dilGrup.setOnCheckedChangeListener((g, id) -> {
            ayar.edit().putString("dil", dilKod[id - 2000]).apply();
            if (pencere[0] != null) pencere[0].dismiss();
            recreate();
        });

        pencere[0] = new AlertDialog.Builder(this)
                .setTitle(durumYazi.getText())
                .setView(kutu)
                .setNeutralButton(Dil.t("Bağlan"), (d, w) -> yolSec())
                .setPositiveButton(Dil.t("Tamam"), null)
                .show();
    }
}
