package uz.fastbest.telfare;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Laptop ekranı. Dokun = o noktaya tık, çift dokun = çift tık, basılı tut = sağ tık,
 * çift dokunup tutarak kaydır = sürükle, tek parmak kaydır = sayfa kaydır,
 * iki parmak = yakınlaştır ve görüntüyü gezdir.
 */
public class EkranView extends View {

    public interface Olay {
        void komut(String m);
    }

    private static final int BOS = 0, KAYDIR = 1, IKILI = 2, SURUKLE = 3, TAMAM = 4;

    private Olay olay;
    private Bitmap ekran;
    private Canvas tuval;
    private final Object kilit = new Object();
    private String durum = "";
    private int imX = -1, imY = -1;

    private float yakin = 1f, kayX, kayY;   // kayX/kayY: ekranın sol üst köşesi (görünüm pikseli)
    private int sonDokX = -1, sonDokY = -1;
    private boolean klavyeYakin = false;

    private int mod = BOS;
    private float basX, basY, sonX, sonY, birikim, sonMesafe;
    private boolean ciftTik;
    private long sonTikZaman;
    private float sonTikX, sonTikY;
    private int tikX, tikY;

    private final float d;
    private final Paint resimBoya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint beyaz = new Paint(Paint.ANTI_ALIAS_FLAG), siyah = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yazi = new Paint(Paint.ANTI_ALIAS_FLAG), perde = new Paint();
    private final Path ok = new Path();
    private final Matrix m = new Matrix();

    private final Runnable uzunBasma = () -> {
        if (mod != BOS || ciftTik) return;
        mod = TAMAM;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        git(ekX(basX), ekY(basY));
        olay.komut("C 2");
    };

    public EkranView(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        beyaz.setColor(0xFFFFFFFF);
        siyah.setColor(0xFF000000);
        siyah.setStyle(Paint.Style.STROKE);
        siyah.setStrokeWidth(1.5f * d);
        siyah.setStrokeJoin(Paint.Join.ROUND);
        yazi.setColor(0xFFE8EAED);
        yazi.setTextAlign(Paint.Align.CENTER);
        yazi.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        perde.setColor(0xC0121417);
        ok.moveTo(0, 0);
        ok.lineTo(0, 15 * d);
        ok.lineTo(3.5f * d, 11.7f * d);
        ok.lineTo(6 * d, 17 * d);
        ok.lineTo(8.3f * d, 16 * d);
        ok.lineTo(5.9f * d, 10.8f * d);
        ok.lineTo(10.6f * d, 10.6f * d);
        ok.close();
        setBackgroundColor(0xFF000000);
    }

    public void setOlay(Olay o) {
        olay = o;
    }

    // ---- ekran bağlantısından (arka plan) ----

    public void boyut(int w, int h) {
        if (w <= 0 || h <= 0) return;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF000000);
        synchronized (kilit) {
            ekran = b;
            tuval = new Canvas(b);
        }
        post(() -> {
            yakin = 1f;
            sinirla();
            requestLayout();
            invalidate();
        });
    }

    public void parca(Bitmap b, int x, int y) {
        synchronized (kilit) {
            if (tuval != null) tuval.drawBitmap(b, x, y, null);
        }
        b.recycle();
    }

    public void imlec(final int x, final int y) {
        post(() -> {
            if (x == imX && y == imY) return;
            imX = x;
            imY = y;
            if (mod == BOS && yakin > 1f) izle(x, y);
            invalidate();
        });
    }

    public void durum(final String s) {
        post(() -> {
            if (s.equals(durum)) return;
            durum = s;
            invalidate();
        });
    }

    public void temizle() {
        synchronized (kilit) {
            ekran = null;
            tuval = null;
        }
        imX = imY = -1;
        yakin = 1f;
        invalidate();
    }

    /** Boy / en; ekran henüz gelmediyse 9/16. */
    public float oran() {
        Bitmap e = ekran;
        return e == null ? 9f / 16f : e.getHeight() / (float) e.getWidth();
    }

    // ---- çizim ----

    private float olcek() {
        Bitmap e = ekran;
        if (e == null) return 1f;
        return Math.min(getWidth() / (float) e.getWidth(), getHeight() / (float) e.getHeight()) * yakin;
    }

    private void sinirla() {
        Bitmap e = ekran;
        if (e == null) return;
        float s = olcek(), w = e.getWidth() * s, h = e.getHeight() * s;
        kayX = w <= getWidth() ? (getWidth() - w) / 2 : Math.max(getWidth() - w, Math.min(0, kayX));
        kayY = h <= getHeight() ? (getHeight() - h) / 2 : Math.max(getHeight() - h, Math.min(0, kayY));
    }

    /** Yakınlaştırılmışken imleç hep görünür kalsın. */
    private void izle(int x, int y) {
        float s = olcek(), gx = kayX + x * s, gy = kayY + y * s;
        float px = Math.min(48 * d, getWidth() / 4f), py = Math.min(48 * d, getHeight() / 4f);
        if (gx < px) kayX += px - gx;
        else if (gx > getWidth() - px) kayX -= gx - (getWidth() - px);
        if (gy < py) kayY += py - gy;
        else if (gy > getHeight() - py) kayY -= gy - (getHeight() - py);
        sinirla();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ew, int eh) {
        super.onSizeChanged(w, h, ew, eh);
        Bitmap e = ekran;
        if (e == null || w == 0 || h == 0) return;
        if (w == ew && h < eh * 0.75f) {
            // klavye açıldı: küçücük kalmasın, son dokunulan yer enine dolu görünsün
            klavyeYakin = true;
            yakin = Math.max(yakin, Math.max(1f, (w / (float) e.getWidth()) / (h / (float) e.getHeight())));
            int x = sonDokX >= 0 ? sonDokX : Math.max(0, imX), y = sonDokY >= 0 ? sonDokY : Math.max(0, imY);
            kayX = w / 2f - x * olcek();
            kayY = h / 2f - y * olcek();
        } else if (klavyeYakin || w != ew) {
            klavyeYakin = false;
            yakin = 1f;
        }
        sinirla();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        boolean var;
        synchronized (kilit) {
            var = ekran != null;
            if (var) {
                float s = olcek();
                m.setScale(s, s);
                m.postTranslate(kayX, kayY);
                c.drawBitmap(ekran, m, resimBoya);
                if (imX >= 0) {
                    c.save();
                    c.translate(kayX + imX * s, kayY + imY * s);
                    c.drawPath(ok, beyaz);
                    c.drawPath(ok, siyah);
                    c.restore();
                }
            }
        }
        if (!durum.isEmpty()) {
            if (var) c.drawRect(0, 0, getWidth(), getHeight(), perde);
            String[] sozler = durum.split(" ");
            java.util.ArrayList<String> satirlar = new java.util.ArrayList<>();
            String s = "";
            for (String z : sozler) {
                String yeni = s.isEmpty() ? z : s + " " + z;
                if (!s.isEmpty() && yazi.measureText(yeni) > getWidth() - 24 * d) {
                    satirlar.add(s);
                    s = z;
                } else s = yeni;
            }
            satirlar.add(s);
            float ab = yazi.getTextSize() * 1.4f, y = getHeight() / 2f - ab * (satirlar.size() - 1) / 2f + yazi.getTextSize() / 3;
            for (String l : satirlar) {
                c.drawText(l, getWidth() / 2f, y, yazi);
                y += ab;
            }
        }
    }

    // ---- dokunma ----

    private int ekX(float x) {
        Bitmap e = ekran;
        return e == null ? 0 : Math.max(0, Math.min(e.getWidth() - 1, (int) ((x - kayX) / olcek())));
    }

    private int ekY(float y) {
        Bitmap e = ekran;
        return e == null ? 0 : Math.max(0, Math.min(e.getHeight() - 1, (int) ((y - kayY) / olcek())));
    }

    private boolean icinde(float x, float y) {
        Bitmap e = ekran;
        if (e == null) return false;
        float s = olcek(), pay = 14 * d;
        return x > kayX - pay && x < kayX + e.getWidth() * s + pay && y > kayY - pay && y < kayY + e.getHeight() * s + pay;
    }

    private void git(int x, int y) {
        Bitmap e = ekran;
        if (e == null) return;
        sonDokX = x;
        sonDokY = y;
        olay.komut("X " + (int) ((x + 0.5) * 65536 / e.getWidth()) + " " + (int) ((y + 0.5) * 65536 / e.getHeight()));
        imX = x;    // cevabı beklemeden göster
        imY = y;
        invalidate();
    }

    private static float mesafe(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (olay == null || ekran == null || !durum.isEmpty()) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mod = icinde(e.getX(), e.getY()) ? BOS : TAMAM;   // siyah boşluk tıklama sayılmaz
                basX = sonX = e.getX();
                basY = sonY = e.getY();
                birikim = 0;
                ciftTik = e.getEventTime() - sonTikZaman < 320 && Math.hypot(basX - sonTikX, basY - sonTikY) < 36 * d;
                postDelayed(uzunBasma, 480);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(uzunBasma);
                if (mod == SURUKLE || e.getPointerCount() != 2) break;
                mod = IKILI;
                sonMesafe = Math.max(1, mesafe(e));
                sonX = (e.getX(0) + e.getX(1)) / 2;
                sonY = (e.getY(0) + e.getY(1)) / 2;
                break;
            case MotionEvent.ACTION_MOVE: {
                if (mod == IKILI) {
                    if (e.getPointerCount() < 2) break;
                    float x = (e.getX(0) + e.getX(1)) / 2, y = (e.getY(0) + e.getY(1)) / 2, ms = Math.max(1, mesafe(e));
                    float eski = yakin;
                    yakin = Math.max(1f, Math.min(6f, yakin * ms / sonMesafe));
                    float k = yakin / eski;
                    kayX = x - (sonX - kayX) * k;
                    kayY = y - (sonY - kayY) * k;
                    sonMesafe = ms;
                    sonX = x;
                    sonY = y;
                    sinirla();
                    invalidate();
                    break;
                }
                float x = e.getX(), y = e.getY();
                if (mod == BOS && Math.hypot(x - basX, y - basY) > 9 * d) {
                    removeCallbacks(uzunBasma);
                    if (ciftTik) {
                        mod = SURUKLE;
                        git(tikX, tikY);
                        olay.komut("D 1");
                    } else {
                        mod = KAYDIR;
                        git(ekX(basX), ekY(basY));
                    }
                }
                if (mod == SURUKLE) git(ekX(x), ekY(y));
                else if (mod == KAYDIR) {
                    birikim += y - sonY;
                    float adim = 22 * d;
                    while (Math.abs(birikim) >= adim) {
                        int yon = birikim > 0 ? 1 : -1;
                        olay.komut("W " + yon);
                        birikim -= yon * adim;
                    }
                }
                sonX = x;
                sonY = y;
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(uzunBasma);
                if (mod == SURUKLE) olay.komut("U 1");
                else if (mod == BOS && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    if (!ciftTik) {
                        tikX = ekX(basX);
                        tikY = ekY(basY);
                    }
                    git(tikX, tikY);    // çift tıkın ikisi de aynı noktaya gitsin
                    olay.komut("C 1");
                    sonTikZaman = ciftTik ? 0 : e.getEventTime();
                    sonTikX = basX;
                    sonTikY = basY;
                }
                mod = BOS;
                break;
        }
        return true;
    }
}
