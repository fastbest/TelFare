package uz.fastbest.telfare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Dokunmatik alan:
 * tek parmak kaydır = imleç, dokun = sol tık, çift dokunup tut-kaydır = sürükle,
 * iki parmak dokun = sağ tık, iki parmak kaydır = sayfa kaydır, iki parmak aç/kapa = yakınlaştır.
 */
public class TouchpadView extends View {

    public interface Olay {
        void hareket(int dx, int dy);
        void tik(int tus);
        void tekerlek(int adim);
        void tusBas(int tus);
        void tusBirak(int tus);
        void yakinlastir(int adim);
    }

    private static final int MOD_YOK = 0, MOD_KAYDIR = 1, MOD_ZOOM = 2;

    private Olay olay;
    private float hassasiyet = 1.6f;
    private float sonX, sonY, kalanX, kalanY, kaydirmaBirikim;
    private float baslaX, baslaY;
    private long baslaZaman;
    private int enCokParmak;
    private boolean hareketEtti, oynadi;

    private long sonTikZaman = 0;
    private float sonTikX, sonTikY;
    private boolean surukle;

    private int ikiliMod = MOD_YOK;
    private float sonMesafe, mesafeBirikim, ikiliKaydirmaToplam;

    private final Paint yazi = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TouchpadView(Context c, AttributeSet a) {
        super(c, a);
        yazi.setColor(0xFF5F6670);
        yazi.setTextAlign(Paint.Align.CENTER);
        yazi.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
    }

    public void setOlay(Olay o) {
        olay = o;
    }

    public void setHassasiyet(float h) {
        hassasiyet = h;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float cx = getWidth() / 2f, cy = getHeight() / 2f, s = yazi.getTextSize() * 1.6f;
        c.drawText(Dil.t("Parmağınızı kaydırın"), cx, cy - s, yazi);
        c.drawText(Dil.t("Dokun: sol tık · Çift dokun-tut: sürükle"), cx, cy, yazi);
        c.drawText(Dil.t("2 parmak: sağ tık / kaydır / yakınlaştır"), cx, cy + s, yazi);
    }

    private float ortX(MotionEvent e) {
        float t = 0;
        for (int i = 0; i < e.getPointerCount(); i++) t += e.getX(i);
        return t / e.getPointerCount();
    }

    private float ortY(MotionEvent e) {
        float t = 0;
        for (int i = 0; i < e.getPointerCount(); i++) t += e.getY(i);
        return t / e.getPointerCount();
    }

    private static float mesafe(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0;
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (olay == null) return true;
        float yogunluk = getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sonX = baslaX = e.getX();
                sonY = baslaY = e.getY();
                baslaZaman = e.getEventTime();
                enCokParmak = 1;
                hareketEtti = false;
                oynadi = false;
                ikiliMod = MOD_YOK;
                kalanX = kalanY = kaydirmaBirikim = 0;
                surukle = e.getEventTime() - sonTikZaman < 300
                        && Math.hypot(e.getX() - sonTikX, e.getY() - sonTikY) < 40 * yogunluk;
                if (surukle) {
                    olay.tusBas(1);
                    oynadi = true;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                enCokParmak = Math.max(enCokParmak, e.getPointerCount());
                sonX = ortX(e);
                sonY = ortY(e);
                sonMesafe = mesafe(e);
                mesafeBirikim = 0;
                ikiliKaydirmaToplam = 0;
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                float tx = 0, ty = 0;
                int n = 0;
                for (int i = 0; i < e.getPointerCount(); i++) {
                    if (i == e.getActionIndex()) continue;
                    tx += e.getX(i);
                    ty += e.getY(i);
                    n++;
                }
                if (n > 0) {
                    sonX = tx / n;
                    sonY = ty / n;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                float x = ortX(e), y = ortY(e);
                float dx = x - sonX, dy = y - sonY;
                sonX = x;
                sonY = y;
                if (Math.hypot(x - baslaX, y - baslaY) > 10 * yogunluk) hareketEtti = true;
                if (e.getPointerCount() >= 2) {
                    float m = mesafe(e);
                    float dm = m - sonMesafe;
                    sonMesafe = m;
                    if (ikiliMod == MOD_YOK) {
                        mesafeBirikim += dm;
                        ikiliKaydirmaToplam += dy;
                        if (Math.abs(mesafeBirikim) > 30 * yogunluk) {
                            ikiliMod = MOD_ZOOM;
                            hareketEtti = true;
                            mesafeBirikim = 0;
                        } else if (Math.abs(ikiliKaydirmaToplam) > 14 * yogunluk) {
                            ikiliMod = MOD_KAYDIR;
                            hareketEtti = true;
                        }
                    } else if (ikiliMod == MOD_ZOOM) {
                        mesafeBirikim += dm;
                        float adim = 28 * yogunluk;
                        while (Math.abs(mesafeBirikim) >= adim) {
                            int yon = mesafeBirikim > 0 ? 1 : -1;
                            olay.yakinlastir(yon);
                            mesafeBirikim -= yon * adim;
                        }
                    } else {
                        kaydirmaBirikim += dy;
                        float adimBoy = 18 * yogunluk;
                        while (Math.abs(kaydirmaBirikim) >= adimBoy) {
                            int yon = kaydirmaBirikim > 0 ? 1 : -1;
                            olay.tekerlek(yon);
                            kaydirmaBirikim -= yon * adimBoy;
                        }
                    }
                    break;
                }
                if (!oynadi) {
                    if (Math.hypot(x - baslaX, y - baslaY) < 6 * yogunluk) break;
                    oynadi = true;
                }
                float hiz = (float) Math.hypot(dx, dy) / yogunluk;
                float ivme = 1f + Math.min(hiz / 12f, 1.5f);
                float k = hassasiyet * ivme / yogunluk * 2f;
                kalanX += dx * k;
                kalanY += dy * k;
                int ix = (int) kalanX, iy = (int) kalanY;
                if (ix != 0 || iy != 0) {
                    kalanX -= ix;
                    kalanY -= iy;
                    olay.hareket(ix, iy);
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean kisa = !hareketEtti && e.getEventTime() - baslaZaman < 250;
                if (surukle) {
                    olay.tusBirak(1);
                    surukle = false;
                    sonTikZaman = 0;
                } else if (kisa && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    int tus = enCokParmak >= 2 ? 2 : 1;
                    olay.tik(tus);
                    if (tus == 1) {
                        sonTikZaman = e.getEventTime();
                        sonTikX = e.getX();
                        sonTikY = e.getY();
                    } else {
                        sonTikZaman = 0;
                    }
                }
                break;
            }
        }
        return true;
    }
}
