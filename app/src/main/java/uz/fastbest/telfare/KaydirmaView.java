package uz.fastbest.telfare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Sağdaki ince şerit: yukarı/aşağı kaydırınca fare tekerleği gibi çalışır. */
public class KaydirmaView extends View {

    public interface Olay {
        void tekerlek(int adim);
    }

    private Olay olay;
    private float sonY, birikim;
    private final Paint boya = new Paint(Paint.ANTI_ALIAS_FLAG);

    public KaydirmaView(Context c, AttributeSet a) {
        super(c, a);
        boya.setColor(0xFF5F6670);
        boya.setStrokeWidth(3 * getResources().getDisplayMetrics().density);
        boya.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setOlay(Olay o) {
        olay = o;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float d = getResources().getDisplayMetrics().density;
        float x = getWidth() / 2f;
        for (int i = -2; i <= 2; i++) {
            float y = getHeight() / 2f + i * 10 * d;
            c.drawLine(x - 8 * d, y, x + 8 * d, y, boya);
        }
        c.drawLine(x, 16 * d, x - 6 * d, 24 * d, boya);
        c.drawLine(x, 16 * d, x + 6 * d, 24 * d, boya);
        c.drawLine(x, getHeight() - 16 * d, x - 6 * d, getHeight() - 24 * d, boya);
        c.drawLine(x, getHeight() - 16 * d, x + 6 * d, getHeight() - 24 * d, boya);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float adimBoy = 16 * getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sonY = e.getY();
                birikim = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                birikim += e.getY() - sonY;
                sonY = e.getY();
                while (Math.abs(birikim) >= adimBoy) {
                    int yon = birikim > 0 ? 1 : -1;
                    if (olay != null) olay.tekerlek(yon);
                    birikim -= yon * adimBoy;
                }
                break;
        }
        return true;
    }
}
