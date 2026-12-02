package com.cg.filescanner.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class CameraGridOverlayView extends View {

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint idFramePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean showGrid = true;
    private boolean idCardMode = false;

    public CameraGridOverlayView(Context context) {
        super(context);
        init();
    }

    public CameraGridOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.argb(120, 255, 255, 255));
        gridPaint.setStrokeWidth(2f);

        idFramePaint.setColor(Color.argb(220, 41, 182, 246));
        idFramePaint.setStyle(Paint.Style.STROKE);
        idFramePaint.setStrokeWidth(5f);
        idFramePaint.setPathEffect(new DashPathEffect(new float[]{18f, 12f}, 0f));
    }

    public void setShowGrid(boolean showGrid) {
        this.showGrid = showGrid;
        invalidate();
    }

    public void setIdCardMode(boolean idCardMode) {
        this.idCardMode = idCardMode;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();

        if (showGrid) {
            canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint);
            canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint);
            canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint);
            canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint);
        }

        if (idCardMode) {
            float cardW = w * 0.84f;
            float cardH = cardW / 1.586f; // Standard ISO/IEC 7810 ID-1 aspect ratio
            float left = (w - cardW) / 2f;
            float top = (h - cardH) / 2f;
            canvas.drawRoundRect(new RectF(left, top, left + cardW, top + cardH), 24f, 24f, idFramePaint);
        }
    }
}
