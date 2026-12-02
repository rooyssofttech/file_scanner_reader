package com.cg.filescanner.ui.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.cg.filescanner.engine.PerspectiveMath;

/**
 * Interactive 4-corner perspective crop view allowing the user to adjust document bounds
 * cleanly before applying perspective deskew and scan enhancement.
 */
public class PerspectiveCropView extends View {

    private Bitmap bitmap;
    private final RectF imageBounds = new RectF();
    private final float[] normalizedCorners = PerspectiveMath.defaultQuad();

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shadePaint = new Paint();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int activeCorner = -1;
    private float touchRadiusPx;

    public PerspectiveCropView(Context context) {
        super(context);
        init();
    }

    public PerspectiveCropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;
        touchRadiusPx = 32f * density;

        shadePaint.setColor(Color.argb(110, 0, 0, 0));
        shadePaint.setStyle(Paint.Style.FILL);

        linePaint.setColor(Color.rgb(41, 182, 246));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(3f * density);

        handleFillPaint.setColor(Color.rgb(41, 182, 246));
        handleFillPaint.setStyle(Paint.Style.FILL);

        handleStrokePaint.setColor(Color.WHITE);
        handleStrokePaint.setStyle(Paint.Style.STROKE);
        handleStrokePaint.setStrokeWidth(2.5f * density);
    }

    public void setImageBitmap(Bitmap bmp) {
        this.bitmap = bmp;
        computeImageBounds();
        invalidate();
    }

    public void setNormalizedCorners(float[] quad) {
        if (quad != null && quad.length == 8) {
            System.arraycopy(quad, 0, normalizedCorners, 0, 8);
            invalidate();
        }
    }

    public float[] getNormalizedCorners() {
        float[] copy = new float[8];
        System.arraycopy(normalizedCorners, 0, copy, 0, 8);
        return copy;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeImageBounds();
    }

    private void computeImageBounds() {
        if (bitmap == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        float vw = getWidth() - 32f;
        float vh = getHeight() - 32f;
        float bw = bitmap.getWidth();
        float bh = bitmap.getHeight();
        float scale = Math.min(vw / bw, vh / bh);
        float drawW = bw * scale;
        float drawH = bh * scale;
        float left = (getWidth() - drawW) / 2f;
        float top = (getHeight() - drawH) / 2f;
        imageBounds.set(left, top, left + drawW, top + drawH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || imageBounds.isEmpty()) {
            return;
        }

        canvas.drawBitmap(bitmap, null, imageBounds, bitmapPaint);

        float[] sx = new float[4];
        float[] sy = new float[4];
        for (int i = 0; i < 4; i++) {
            sx[i] = imageBounds.left + normalizedCorners[i * 2] * imageBounds.width();
            sy[i] = imageBounds.top + normalizedCorners[i * 2 + 1] * imageBounds.height();
        }

        // Shade area outside quad using even-odd fill rule
        Path shadePath = new Path();
        shadePath.setFillType(Path.FillType.EVEN_ODD);
        shadePath.addRect(imageBounds, Path.Direction.CW);
        Path quadPath = new Path();
        quadPath.moveTo(sx[0], sy[0]);
        quadPath.lineTo(sx[1], sy[1]);
        quadPath.lineTo(sx[2], sy[2]);
        quadPath.lineTo(sx[3], sy[3]);
        quadPath.close();
        shadePath.addPath(quadPath);
        canvas.drawPath(shadePath, shadePaint);

        canvas.drawPath(quadPath, linePaint);

        float handleR = touchRadiusPx * 0.36f;
        for (int i = 0; i < 4; i++) {
            canvas.drawCircle(sx[i], sy[i], handleR, handleFillPaint);
            canvas.drawCircle(sx[i], sy[i], handleR, handleStrokePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (bitmap == null || imageBounds.isEmpty()) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activeCorner = findClosestCorner(x, y);
                return activeCorner != -1;
            case MotionEvent.ACTION_MOVE:
                if (activeCorner != -1) {
                    float nx = PerspectiveMath.clamp((x - imageBounds.left) / imageBounds.width(), 0f, 1f);
                    float ny = PerspectiveMath.clamp((y - imageBounds.top) / imageBounds.height(), 0f, 1f);
                    normalizedCorners[activeCorner * 2] = nx;
                    normalizedCorners[activeCorner * 2 + 1] = ny;
                    invalidate();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activeCorner = -1;
                return true;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }

    private int findClosestCorner(float x, float y) {
        int best = -1;
        float bestDist = touchRadiusPx * 1.4f;
        for (int i = 0; i < 4; i++) {
            float cx = imageBounds.left + normalizedCorners[i * 2] * imageBounds.width();
            float cy = imageBounds.top + normalizedCorners[i * 2 + 1] * imageBounds.height();
            float dist = (float) Math.hypot(x - cx, y - cy);
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }
}
