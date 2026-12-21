package uz.fastbest.telfare;

import android.app.Activity;
import android.app.AlertDialog;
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

public class MainActivity extends Activity {

    private final Baglanti baglanti = new Baglanti();
    private final Handler ana = new Handler(Looper.getMainLooper());
    private SharedPreferences ayar;
    private TouchpadView pad;
    private View durumNokta;
    private TextView durumYazi;
    private LinearLayout klavyePanel;
    private EditText yazi;
    private boolean yaziKodla = false;
    private boolean tersKaydirma = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.ana);
        ayar = getSharedPreferences("telfare", MODE_PRIVATE);

        pad = findViewById(R.id.pad);
        durumNokta = findViewById(R.id.durumNokta);
        durumYazi = findViewById(R.id.durumYazi);
        klavyePanel = findViewById(R.id.klavyePanel);
        yazi = findViewById(R.id.yazi);

        baglanti.baslat();

        pad.setHassasiyet(ayar.getFloat("hassasiyet", 1.6f));
        tersKaydirma = ayar.getBoolean("ters", false);
        pad.setOlay(new TouchpadView.Olay() {
            @Override
            public void hareket(int dx, int dy) {
                baglanti.gonder("M " + dx + " " + dy);
            }

            @Override
            public void tik(int tus) {
                baglanti.gonder("C " + tus);
                titret();
            }

            @Override
            public void tekerlek(int adim) {
                kaydir(adim);
            }
        });
        ((KaydirmaView) findViewById(R.id.kaydir)).setOlay(this::kaydir);

        basiliTut(findViewById(R.id.btnSol), 1);
        basiliTut(findViewById(R.id.btnSag), 2);
        basiliTut(findViewById(R.id.btnOrta), 3);

        findViewById(R.id.btnBaglan).setOnClickListener(v -> baglanDiyalogu());
        findViewById(R.id.btnAyar).setOnClickListener(v -> ayarDiyalogu());

        altSiraKur();
        klavyeKur();

        String sonIp = ayar.getString("ip", null);
        if (sonIp != null) baglanti.hedefAyarla(sonIp);
        else ana.postDelayed(this::baglanDiyalogu, 400);

        durumGuncelle();
    }

    @Override
    protected void onDestroy() {
        ana.removeCallbacksAndMessages(null);
        baglanti.durdur();
        super.onDestroy();
    }

    private void kaydir(int adim) {
        // parmak aşağı = sayfa aşağı (telefon gibi). Ayarlardan ters çevrilebilir.
        int yon = tersKaydirma ? adim : -adim;
        baglanti.gonder("W " + yon);
    }

    private void titret() {
        View v = pad;
        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private void basiliTut(View v, final int tus) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    baglanti.gonder("D " + tus);
                    titret();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    baglanti.gonder("U " + tus);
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
        b.setTextSize(16);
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
        if (!ilk) lp.setMarginStart((int) (6 * getResources().getDisplayMetrics().density));
        sira.addView(b, lp);
    }

    private void altSiraKur() {
        LinearLayout sira = findViewById(R.id.altSira);
        sirayaEkle(sira, kucukTus("⌨", v -> klavyeAcKapa()), true);
        sirayaEkle(sira, kucukTus("🔇", v -> baglanti.gonder("K mute")), false);
        sirayaEkle(sira, kucukTus("🔉", v -> baglanti.gonder("K voldown")), false);
        sirayaEkle(sira, kucukTus("🔊", v -> baglanti.gonder("K volup")), false);
        sirayaEkle(sira, kucukTus("⏮", v -> baglanti.gonder("K prev")), false);
        sirayaEkle(sira, kucukTus("⏯", v -> baglanti.gonder("K play")), false);
        sirayaEkle(sira, kucukTus("⏭", v -> baglanti.gonder("K next")), false);
    }

    private void klavyeKur() {
        LinearLayout sira = findViewById(R.id.ozelTuslar);
        sirayaEkle(sira, kucukTus("Esc", v -> baglanti.gonder("K esc")), true);
        sirayaEkle(sira, kucukTus("Tab", v -> baglanti.gonder("K tab")), false);
        sirayaEkle(sira, kucukTus("←", v -> baglanti.gonder("K left")), false);
        sirayaEkle(sira, kucukTus("↑", v -> baglanti.gonder("K up")), false);
        sirayaEkle(sira, kucukTus("↓", v -> baglanti.gonder("K down")), false);
        sirayaEkle(sira, kucukTus("→", v -> baglanti.gonder("K right")), false);
        sirayaEkle(sira, kucukTus("⌫", v -> baglanti.gonder("K back")), false);
        sirayaEkle(sira, kucukTus("Enter", v -> baglanti.gonder("K enter")), false);

        yazi.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (yaziKodla) return;
                for (int i = 0; i < before; i++) baglanti.gonder("K back");
                if (count > 0) {
                    String yeni = s.subSequence(start, start + count).toString();
                    baglanti.gonder("T " + yeni);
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
                baglanti.gonder("K enter");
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
                baglanti.gonder("K back");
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
        boolean bagli = baglanti.bagliMi();
        String ip = baglanti.hedefIp();
        durumNokta.setBackgroundColor(bagli ? 0xFF34C77B : 0xFFE5534B);
        if (bagli) {
            String ad = ayar.getString("ad", "");
            durumYazi.setText("Bağlı: " + (ad.isEmpty() ? ip : ad));
        } else if (ip != null) {
            durumYazi.setText("Bekleniyor: " + ip);
        } else {
            durumYazi.setText("Bağlı değil");
        }
        ana.postDelayed(this::durumGuncelle, 1000);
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
        bilgi.setText("Bilgisayarda TelFare-PC programını açın. Telefon ve bilgisayar aynı Wi-Fi'da olmalı.\n\nAranıyor…");
        kutu.addView(bilgi);

        final ListView liste = new ListView(this);
        liste.setAdapter(uyarlayici);
        kutu.addView(liste, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (180 * getResources().getDisplayMetrics().density)));

        final EditText elle = new EditText(this);
        elle.setHint("veya IP yazın (örn. 192.168.1.5)");
        elle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        String sonIp = ayar.getString("ip", null);
        if (sonIp != null) elle.setText(sonIp);
        kutu.addView(elle);

        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Bilgisayara bağlan")
                .setView(kutu)
                .setPositiveButton("Bağlan", (di, w) -> {
                    String ip = elle.getText().toString().trim();
                    if (!ip.isEmpty()) hedefSec("", ip);
                })
                .setNeutralButton("Tekrar ara", null)
                .setNegativeButton("Kapat", null)
                .create();

        baglanti.setDinleyici((ad, ip) -> ana.post(() -> {
            if (ipler.contains(ip)) return;
            ipler.add(ip);
            adlar.add(ad + "   (" + ip + ")");
            uyarlayici.notifyDataSetChanged();
            bilgi.setText("Bulunan bilgisayarlar — dokunun:");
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
            bilgi.setText("Aranıyor…");
            aramaYap(bilgi, ipler);
        }));
        d.setOnDismissListener(x -> baglanti.setDinleyici(null));
        d.show();
        aramaYap(bilgi, ipler);
    }

    private void aramaYap(final TextView bilgi, final List<String> ipler) {
        baglanti.ara();
        ana.postDelayed(baglanti::ara, 600);
        ana.postDelayed(baglanti::ara, 1400);
        ana.postDelayed(() -> {
            if (ipler.isEmpty()) {
                bilgi.setText("Bilgisayar bulunamadı.\n• TelFare-PC açık mı?\n• Aynı Wi-Fi'da mısınız?\n• Windows güvenlik duvarı izni verildi mi?\nIP'yi aşağıya elle de yazabilirsiniz (PC programı gösterir).");
            }
        }, 3000);
    }

    private void hedefSec(String ad, String ip) {
        ayar.edit().putString("ip", ip).putString("ad", ad).apply();
        baglanti.hedefAyarla(ip);
        Toast.makeText(this, "Bağlanılıyor: " + ip, Toast.LENGTH_SHORT).show();
    }

    private void ayarDiyalogu() {
        LinearLayout kutu = new LinearLayout(this);
        kutu.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * getResources().getDisplayMetrics().density);
        kutu.setPadding(p, p / 2, p, 0);

        final TextView hBaslik = new TextView(this);
        float h = ayar.getFloat("hassasiyet", 1.6f);
        hBaslik.setText("İmleç hızı: " + Math.round(h * 10) / 10f);
        kutu.addView(hBaslik);

        SeekBar cubuk = new SeekBar(this);
        cubuk.setMax(45);
        cubuk.setProgress(Math.round((h - 0.5f) * 10));
        cubuk.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int i, boolean f) {
                float yeni = 0.5f + i / 10f;
                hBaslik.setText("İmleç hızı: " + Math.round(yeni * 10) / 10f);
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
        ters.setText("Kaydırma yönünü ters çevir");
        ters.setChecked(tersKaydirma);
        ters.setOnCheckedChangeListener((c, v) -> {
            tersKaydirma = v;
            ayar.edit().putBoolean("ters", v).apply();
        });
        kutu.addView(ters);

        new AlertDialog.Builder(this)
                .setTitle("Ayarlar")
                .setView(kutu)
                .setPositiveButton("Tamam", null)
                .show();
    }
}
