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

import java.util.ArrayList;
import java.util.List;

/**
 * Displays a rendered PDF page bitmap and supports touch-based freehand marking
 * (highlighter and pen strokes) stored in normalized [0..1] page coordinates.
 */
public class PdfAnnotatorView extends View {

    public static class Stroke {
        public final int color;
        public final float widthFraction;
        public final List<float[]> points = new ArrayList<>();

        public Stroke(int color, float widthFraction) {
            this.color = color;
            this.widthFraction = widthFraction;
        }
    }

    private Bitmap pageBitmap;
    private final RectF pageBounds = new RectF();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private List<Stroke> pageStrokes = new ArrayList<>();
    private Stroke currentStroke;

    private boolean markingEnabled = false;
    private int brushColor = Color.argb(120, 255, 235, 59); // Yellow highlighter default
    private float brushWidthFraction = 0.022f;

    public PdfAnnotatorView(Context context) {
        super(context);
        init();
    }

    public PdfAnnotatorView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setPageContent(Bitmap bitmap, List<Stroke> strokesForPage) {
        this.pageBitmap = bitmap;
        this.pageStrokes = strokesForPage != null ? strokesForPage : new ArrayList<>();
        computePageBounds();
        invalidate();
    }

    public void setMarkingEnabled(boolean enabled) {
        this.markingEnabled = enabled;
    }

    public boolean isMarkingEnabled() {
        return markingEnabled;
    }

    public void setHighlighterStyle() {
        this.brushColor = Color.argb(120, 255, 235, 59);
        this.brushWidthFraction = 0.024f;
    }

    public void setRedPenStyle() {
        this.brushColor = Color.argb(235, 211, 47, 47);
        this.brushWidthFraction = 0.007f;
    }

    public boolean undoLastStroke() {
        if (!pageStrokes.isEmpty()) {
            pageStrokes.remove(pageStrokes.size() - 1);
            invalidate();
            return true;
        }
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computePageBounds();
    }

    private void computePageBounds() {
        if (pageBitmap == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        float vw = getWidth();
        float vh = getHeight();
        float bw = pageBitmap.getWidth();
        float bh = pageBitmap.getHeight();
        float scale = Math.min(vw / bw, vh / bh);
        float drawW = bw * scale;
        float drawH = bh * scale;
        float left = (vw - drawW) / 2f;
        float top = (vh - drawH) / 2f;
        pageBounds.set(left, top, left + drawW, top + drawH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (pageBitmap == null || pageBounds.isEmpty()) {
            return;
        }
        canvas.drawBitmap(pageBitmap, null, pageBounds, bitmapPaint);
        drawStrokesOnRect(canvas, pageStrokes, pageBounds);
    }

    public static void drawStrokesOnRect(Canvas canvas, List<Stroke> strokes, RectF rect) {
        if (strokes == null || strokes.isEmpty() || rect.isEmpty()) {
            return;
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        for (Stroke stroke : strokes) {
            if (stroke.points.isEmpty()) continue;
            paint.setColor(stroke.color);
            paint.setStrokeWidth(Math.max(3f, stroke.widthFraction * rect.width()));
            Path path = new Path();
            float[] first = stroke.points.get(0);
            path.moveTo(rect.left + first[0] * rect.width(), rect.top + first[1] * rect.height());
            for (int i = 1; i < stroke.points.size(); i++) {
                float[] pt = stroke.points.get(i);
                path.lineTo(rect.left + pt[0] * rect.width(), rect.top + pt[1] * rect.height());
            }
            if (stroke.points.size() == 1) {
                path.lineTo(
                        rect.left + first[0] * rect.width() + 0.5f,
                        rect.top + first[1] * rect.height() + 0.5f);
            }
            canvas.drawPath(path, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!markingEnabled || pageBitmap == null || pageBounds.isEmpty()) {
            return false;
        }
        float nx = PerspectiveMath.clamp((event.getX() - pageBounds.left) / pageBounds.width(), 0f, 1f);
        float ny = PerspectiveMath.clamp((event.getY() - pageBounds.top) / pageBounds.height(), 0f, 1f);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                currentStroke = new Stroke(brushColor, brushWidthFraction);
                currentStroke.points.add(new float[]{nx, ny});
                pageStrokes.add(currentStroke);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (currentStroke != null) {
                    currentStroke.points.add(new float[]{nx, ny});
                    invalidate();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                currentStroke = null;
                return true;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }
}
