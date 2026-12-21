package uz.fastbest.telfare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Yatay ses çubuğu: sağa kaydır = ses artar, sola = azalır.
 * Bırakınca ortaya döner (laptopun ses seviyesi bilinmediği için tekerlek gibi çalışır).
 */
public class SesCubugu extends View {

    public interface Olay {
        void adim(int yon);
    }

    private Olay olay;
    private float konum = 0.5f; // 0..1
    private float sonX, birikim;
    private boolean surukleniyor;
    private final Paint iz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dolu = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint top = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint isaret = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SesCubugu(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        iz.setColor(0xFF2E343B);
        iz.setStrokeWidth(5 * d);
        iz.setStrokeCap(Paint.Cap.ROUND);
        dolu.setColor(0xFF1E6FD9);
        dolu.setStrokeWidth(5 * d);
        dolu.setStrokeCap(Paint.Cap.ROUND);
        top.setColor(0xFF4A90E8);
        isaret.setColor(0xFF9AA0A6);
        isaret.setTextAlign(Paint.Align.CENTER);
        isaret.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
    }

    public void setOlay(Olay o) {
        olay = o;
    }

    private float sol() {
        return 18 * getResources().getDisplayMetrics().density;
    }

    private float sag() {
        return getWidth() - 18 * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float y = getHeight() / 2f;
        float l = sol(), r = sag();
        float orta = (l + r) / 2f;
        float x = l + (r - l) * konum;
        c.drawLine(l, y, r, y, iz);
        c.drawLine(orta, y, x, y, dolu);
        c.drawText("−", 6 * d, y + 5 * d, isaret);
        c.drawText("+", getWidth() - 6 * d, y + 5 * d, isaret);
        c.drawCircle(x, y, (surukleniyor ? 10 : 8) * d, top);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float adimBoy = 12 * getResources().getDisplayMetrics().density;
        float genislik = Math.max(1, sag() - sol());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                surukleniyor = true;
                sonX = e.getX();
                birikim = 0;
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - sonX;
                sonX = e.getX();
                birikim += dx;
                konum = Math.max(0f, Math.min(1f, konum + dx / genislik));
                while (Math.abs(birikim) >= adimBoy) {
                    int yon = birikim > 0 ? 1 : -1;
                    if (olay != null) olay.adim(yon);
                    birikim -= yon * adimBoy;
                }
                invalidate();
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                surukleniyor = false;
                konum = 0.5f;
                invalidate();
                break;
        }
        return true;
    }
}
