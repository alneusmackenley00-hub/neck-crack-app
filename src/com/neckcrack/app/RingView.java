package com.neckcrack.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class RingView extends View {
    private float percent = 0f;
    private final Paint bgFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();

    public RingView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        bgFill.setStyle(Paint.Style.FILL);
        bgFill.setColor(Color.parseColor("#16273E"));
        bgStroke.setStyle(Paint.Style.STROKE);
        bgStroke.setStrokeWidth(1f * d);
        bgStroke.setColor(Color.parseColor("#2A4362"));
        fg.setStyle(Paint.Style.STROKE);
        fg.setStrokeWidth(3f * d);
        fg.setStrokeCap(Paint.Cap.ROUND);
        fg.setColor(Color.parseColor("#9CC4FF"));
        text.setColor(Color.parseColor("#DCE7F5"));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(11f * d);
    }

    public void setPercent(float p) {
        percent = Math.max(0f, Math.min(100f, p));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float outer = Math.min(getWidth(), getHeight()) / 2f - 1.5f * d;
        canvas.drawCircle(cx, cy, outer, bgFill);
        canvas.drawCircle(cx, cy, outer, bgStroke);

        float inset = 5f * d;
        arcRect.set(cx - outer + inset, cy - outer + inset, cx + outer - inset, cy + outer - inset);
        if (percent > 0f) {
            canvas.drawArc(arcRect, -90f, 360f * (percent / 100f), false, fg);
        }

        String label = Math.round(percent) + "%";
        canvas.drawText(label, cx, cy + text.getTextSize() / 3f, text);
    }
}
