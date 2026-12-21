package uz.fastbest.telfare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Dokunmatik alan:
 * tek parmak kaydır = imleç, tek dokunuş = sol tık,
 * iki parmak dokunuş = sağ tık, iki parmak kaydır = sayfa kaydırma.
 */
public class TouchpadView extends View {

    public interface Olay {
        void hareket(int dx, int dy);
        void tik(int tus);
        void tekerlek(int adim);
    }

    private Olay olay;
    private float hassasiyet = 1.6f;
    private float sonX, sonY, kalanX, kalanY, kaydirmaBirikim;
    private float baslaX, baslaY;
    private long baslaZaman;
    private int enCokParmak;
    private boolean hareketEtti, oynadi;
    private final Paint yazi = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TouchpadView(Context c, AttributeSet a) {
        super(c, a);
        yazi.setColor(0xFF5F6670);
        yazi.setTextAlign(Paint.Align.CENTER);
        yazi.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity);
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
        c.drawText("Parmağınızı kaydırın", getWidth() / 2f, getHeight() / 2f, yazi);
        c.drawText("Dokun: sol tık · 2 parmak: sağ tık / kaydır", getWidth() / 2f,
                getHeight() / 2f + yazi.getTextSize() * 1.6f, yazi);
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
                kalanX = kalanY = kaydirmaBirikim = 0;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                enCokParmak = Math.max(enCokParmak, e.getPointerCount());
                if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
                    // kalan parmakların ortalamasına geç, sıçrama olmasın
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
                } else {
                    sonX = ortX(e);
                    sonY = ortY(e);
                }
                break;
            case MotionEvent.ACTION_MOVE: {
                float x = ortX(e), y = ortY(e);
                float dx = x - sonX, dy = y - sonY;
                sonX = x;
                sonY = y;
                if (Math.hypot(x - baslaX, y - baslaY) > 10 * yogunluk) hareketEtti = true;
                // dokunurken titreme imleci oynatmasın (çift tık bozulmasın)
                if (!oynadi) {
                    if (Math.hypot(x - baslaX, y - baslaY) < 6 * yogunluk) break;
                    oynadi = true;
                }
                if (e.getPointerCount() >= 2) {
                    kaydirmaBirikim += dy;
                    float adimBoy = 18 * yogunluk;
                    while (Math.abs(kaydirmaBirikim) >= adimBoy) {
                        int yon = kaydirmaBirikim > 0 ? 1 : -1;
                        olay.tekerlek(yon);
                        kaydirmaBirikim -= yon * adimBoy;
                    }
                } else {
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
                }
                break;
            }
            case MotionEvent.ACTION_UP:
                if (!hareketEtti && e.getEventTime() - baslaZaman < 250) {
                    olay.tik(enCokParmak >= 2 ? 2 : 1);
                }
                break;
        }
        return true;
    }
}
