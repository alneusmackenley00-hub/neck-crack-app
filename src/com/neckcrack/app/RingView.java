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
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public RingView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        bg.setStyle(Paint.Style.STROKE);
        bg.setStrokeWidth(3f * d);
        bg.setColor(Color.parseColor("#22344F"));
        fg.setStyle(Paint.Style.STROKE);
        fg.setStrokeWidth(3f * d);
        fg.setStrokeCap(Paint.Cap.ROUND);
        fg.setColor(Color.parseColor("#36D6E8"));
        text.setColor(Color.parseColor("#93A5BE"));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(10f * d);
    }

    public void setPercent(float p) {
        percent = Math.max(0f, Math.min(100f, p));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float pad = 4f * d;
        float size = Math.min(getWidth(), getHeight());
        rect.set((getWidth() - size) / 2f + pad, (getHeight() - size) / 2f + pad,
                (getWidth() + size) / 2f - pad, (getHeight() + size) / 2f - pad);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = rect.width() / 2f;
        canvas.drawCircle(cx, cy, r, bg);
        canvas.drawArc(rect, -90f, 360f * (percent / 100f), false, fg);
        String label = Math.round(percent) + "%";
        canvas.drawText(label, cx, cy + text.getTextSize() / 3f, text);
    }
}
