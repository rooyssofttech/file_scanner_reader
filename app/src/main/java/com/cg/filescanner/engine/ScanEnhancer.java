package com.cg.filescanner.engine;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;

import com.cg.filescanner.model.ScanFilterMode;

/**
 * Provides document edge detection, perspective deskew/crop, scan quality
 * enhancement filters (Magic Color, B&W Crisp adaptive threshold, Grayscale),
 * brightness/contrast/sharpness tuning, and ID card layout merging.
 */
public final class ScanEnhancer {

    private static final int MAX_WARP_DIMENSION = 2200;

    private ScanEnhancer() {
    }

    /**
     * Heuristic edge/gradient scan on a downsampled frame to estimate the 4 corners
     * of a bright rectangular sheet. Falls back cleanly to a slight inset rectangle.
     */
    public static float[] detectDocumentCorners(Bitmap source) {
        if (source == null || source.getWidth() < 32 || source.getHeight() < 32) {
            return PerspectiveMath.defaultQuad();
        }
        int sw = 160;
        int sh = Math.max(80, Math.round(source.getHeight() * (160f / source.getWidth())));
        Bitmap small = Bitmap.createScaledBitmap(source, sw, sh, true);
        int[] pixels = new int[sw * sh];
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh);
        if (small != source) {
            small.recycle();
        }

        int[] gray = new int[sw * sh];
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            gray[i] = (((c >> 16) & 0xFF) * 77 + ((c >> 8) & 0xFF) * 150 + (c & 0xFF) * 29) >> 8;
        }

        // Compute horizontal & vertical gradient energy bounds for strong paper edges
        int minX = sw - 1;
        int minY = sh - 1;
        int maxX = 0;
        int maxY = 0;
        int edgeCount = 0;

        for (int y = 4; y < sh - 4; y++) {
            int rowOffset = y * sw;
            for (int x = 4; x < sw - 4; x++) {
                int idx = rowOffset + x;
                int gx = Math.abs(gray[idx + 1] - gray[idx - 1]);
                int gy = Math.abs(gray[idx + sw] - gray[idx - sw]);
                if (gx + gy > 72) {
                    edgeCount++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (edgeCount < 30 || (maxX - minX) < sw * 0.25f || (maxY - minY) < sh * 0.25f) {
            return PerspectiveMath.defaultQuad();
        }

        float l = PerspectiveMath.clamp((float) minX / sw, 0.02f, 0.35f);
        float t = PerspectiveMath.clamp((float) minY / sh, 0.02f, 0.35f);
        float r = PerspectiveMath.clamp((float) maxX / sw, 0.65f, 0.98f);
        float b = PerspectiveMath.clamp((float) maxY / sh, 0.65f, 0.98f);
        return new float[]{l, t, r, t, r, b, l, b};
    }

    public static Bitmap warpPerspective(Bitmap source, float[] normalizedQuad) {
        if (source == null) {
            return null;
        }
        float[] srcPts = PerspectiveMath.toPixelPoints(normalizedQuad, source.getWidth(), source.getHeight());
        int[] targetSize = PerspectiveMath.computeTargetSize(srcPts, MAX_WARP_DIMENSION);
        int outW = targetSize[0];
        int outH = targetSize[1];

        float[] dstPts = new float[]{
                0f, 0f,
                outW, 0f,
                outW, outH,
                0f, outH
        };

        Matrix matrix = new Matrix();
        boolean mapped = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4);
        Bitmap output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (mapped) {
            canvas.drawBitmap(source, matrix, paint);
        } else {
            canvas.drawBitmap(source, 0f, 0f, paint);
        }
        return output;
    }

    public static Bitmap rotateBitmap(Bitmap source, float degrees) {
        if (source == null || degrees % 360 == 0) {
            return source;
        }
        Matrix matrix = new Matrix();
        matrix.postRotate(degrees);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    /**
     * Improves scan readability using illumination normalization, adaptive thresholding,
     * brightness/contrast scaling, and optional 3x3 unsharp-mask sharpening.
     *
     * @param brightness 0..100 (50 = neutral)
     * @param contrast   0..100 (50 = neutral)
     * @param sharpness  0..100 (0 = none)
     */
    public static Bitmap enhance(
            Bitmap source,
            ScanFilterMode mode,
            int brightness,
            int contrast,
            int sharpness) {
        if (source == null) {
            return null;
        }

        int w = source.getWidth();
        int h = source.getHeight();
        int total = w * h;
        int[] pixels = new int[total];
        source.getPixels(pixels, 0, w, 0, 0, w, h);

        int[] result;
        switch (mode) {
            case MAGIC_COLOR:
                result = applyMagicColor(pixels, source, w, h);
                break;
            case BW_CRISP:
                result = applyAdaptiveThreshold(pixels, w, h);
                break;
            case GRAYSCALE:
                result = applyGrayscaleClean(pixels);
                break;
            case ORIGINAL:
            default:
                result = pixels;
                break;
        }

        if (brightness != 50 || contrast != 50) {
            applyBrightnessContrast(result, brightness, contrast);
        }

        if (sharpness > 0) {
            result = applySharpen(result, w, h, sharpness / 100f);
        }

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(result, 0, w, 0, 0, w, h);
        return out;
    }

    /**
     * Merges Front and Back ID card scans onto a clean vertical page layout.
     */
    public static Bitmap mergeIdCardFrontBack(Bitmap front, Bitmap back) {
        int pageWidth = 1240;
        int margin = 90;
        int targetCardW = pageWidth - margin * 2;

        int frontH = Math.round(front.getHeight() * ((float) targetCardW / front.getWidth()));
        int backH = Math.round(back.getHeight() * ((float) targetCardW / back.getWidth()));
        int spacing = 80;
        int pageHeight = Math.max(1754, margin * 2 + frontH + backH + spacing);

        Bitmap page = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(page);
        canvas.drawColor(Color.WHITE);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint borderPaint = new Paint();
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(Color.LTGRAY);
        borderPaint.setStrokeWidth(3f);

        int top1 = (pageHeight - (frontH + spacing + backH)) / 2;
        Bitmap scaledFront = Bitmap.createScaledBitmap(front, targetCardW, frontH, true);
        canvas.drawBitmap(scaledFront, margin, top1, paint);
        canvas.drawRect(margin, top1, margin + targetCardW, top1 + frontH, borderPaint);
        if (scaledFront != front) {
            scaledFront.recycle();
        }

        int top2 = top1 + frontH + spacing;
        Bitmap scaledBack = Bitmap.createScaledBitmap(back, targetCardW, backH, true);
        canvas.drawBitmap(scaledBack, margin, top2, paint);
        canvas.drawRect(margin, top2, margin + targetCardW, top2 + backH, borderPaint);
        if (scaledBack != back) {
            scaledBack.recycle();
        }
        return page;
    }

    private static int[] applyMagicColor(int[] pixels, Bitmap source, int w, int h) {
        // Estimate uneven illumination via coarse background map, then whiten paper
        int bgW = Math.max(16, w / 24);
        int bgH = Math.max(16, h / 24);
        Bitmap tiny = Bitmap.createScaledBitmap(source, bgW, bgH, true);
        Bitmap smoothBg = Bitmap.createScaledBitmap(tiny, w, h, true);
        if (tiny != source) {
            tiny.recycle();
        }

        int[] bgPixels = new int[w * h];
        smoothBg.getPixels(bgPixels, 0, w, 0, 0, w, h);
        if (smoothBg != source) {
            smoothBg.recycle();
        }

        int[] out = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int bg = bgPixels[i];

            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;

            int br = Math.max(40, (bg >> 16) & 0xFF);
            int bgG = Math.max(40, (bg >> 8) & 0xFF);
            int bb = Math.max(40, bg & 0xFF);

            int nr = clampByte((int) ((r * 245f) / br));
            int ng = clampByte((int) ((g * 245f) / bgG));
            int nb = clampByte((int) ((b * 245f) / bb));

            // Boost text darkness while keeping light paper pure white
            int lum = (nr * 77 + ng * 150 + nb * 29) >> 8;
            if (lum > 218) {
                nr = 255;
                ng = 255;
                nb = 255;
            } else {
                nr = clampByte((int) ((nr - 128) * 1.18f + 122));
                ng = clampByte((int) ((ng - 128) * 1.18f + 122));
                nb = clampByte((int) ((nb - 128) * 1.18f + 122));
            }
            out[i] = 0xFF000000 | (nr << 16) | (ng << 8) | nb;
        }
        return out;
    }

    /**
     * Integral-image Bradley-Roth adaptive thresholding in O(W*H) time.
     */
    private static int[] applyAdaptiveThreshold(int[] pixels, int w, int h) {
        int[] gray = new int[w * h];
        long[] integral = new long[w * h];

        for (int y = 0; y < h; y++) {
            long rowSum = 0;
            int rowOffset = y * w;
            for (int x = 0; x < w; x++) {
                int c = pixels[rowOffset + x];
                int lum = (((c >> 16) & 0xFF) * 77 + ((c >> 8) & 0xFF) * 150 + (c & 0xFF) * 29) >> 8;
                gray[rowOffset + x] = lum;
                rowSum += lum;
                integral[rowOffset + x] = (y == 0 ? rowSum : integral[(y - 1) * w + x] + rowSum);
            }
        }

        int radius = Math.max(8, Math.min(w, h) / 28);
        float tFactor = 0.88f; // pixels darker than 88% of local mean become crisp ink
        int[] out = new int[w * h];

        for (int y = 0; y < h; y++) {
            int y1 = Math.max(0, y - radius);
            int y2 = Math.min(h - 1, y + radius);
            int rowOffset = y * w;
            for (int x = 0; x < w; x++) {
                int x1 = Math.max(0, x - radius);
                int x2 = Math.min(w - 1, x + radius);
                int count = (x2 - x1 + 1) * (y2 - y1 + 1);

                long sum = integral[y2 * w + x2];
                if (x1 > 0) sum -= integral[y2 * w + (x1 - 1)];
                if (y1 > 0) sum -= integral[(y1 - 1) * w + x2];
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * w + (x1 - 1)];

                int lum = gray[rowOffset + x];
                out[rowOffset + x] = (lum * count < sum * tFactor) ? Color.BLACK : Color.WHITE;
            }
        }
        return out;
    }

    private static int[] applyGrayscaleClean(int[] pixels) {
        int[] out = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            int lum = (((c >> 16) & 0xFF) * 77 + ((c >> 8) & 0xFF) * 150 + (c & 0xFF) * 29) >> 8;
            int boosted = clampByte((int) ((lum - 128) * 1.25f + 132));
            out[i] = 0xFF000000 | (boosted << 16) | (boosted << 8) | boosted;
        }
        return out;
    }

    private static void applyBrightnessContrast(int[] pixels, int brightness, int contrast) {
        float bShift = (brightness - 50) * 2.2f;
        float cFactor = 0.4f + (contrast / 50f) * 0.6f; // 50 -> 1.0, 100 -> 1.6

        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int r = clampByte((int) (((((p >> 16) & 0xFF) - 128) * cFactor) + 128 + bShift));
            int g = clampByte((int) (((((p >> 8) & 0xFF) - 128) * cFactor) + 128 + bShift));
            int b = clampByte((int) ((((p & 0xFF) - 128) * cFactor) + 128 + bShift));
            pixels[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
    }

    private static int[] applySharpen(int[] pixels, int w, int h, float amount) {
        if (w < 3 || h < 3 || amount <= 0.01f) {
            return pixels;
        }
        int[] out = new int[pixels.length];
        System.arraycopy(pixels, 0, out, 0, pixels.length);
        float k = amount * 0.85f;

        for (int y = 1; y < h - 1; y++) {
            int row = y * w;
            for (int x = 1; x < w - 1; x++) {
                int idx = row + x;
                int c = pixels[idx];
                int top = pixels[idx - w];
                int bot = pixels[idx + w];
                int left = pixels[idx - 1];
                int right = pixels[idx + 1];

                int r = sharpenChannel(c >> 16, top >> 16, bot >> 16, left >> 16, right >> 16, k);
                int g = sharpenChannel(c >> 8, top >> 8, bot >> 8, left >> 8, right >> 8, k);
                int b = sharpenChannel(c, top, bot, left, right, k);
                out[idx] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    private static int sharpenChannel(int c, int t, int b, int l, int r, float k) {
        int center = c & 0xFF;
        float neighborAvg = ((t & 0xFF) + (b & 0xFF) + (l & 0xFF) + (r & 0xFF)) * 0.25f;
        return clampByte(Math.round(center + k * (center - neighborAvg)));
    }

    private static int clampByte(int val) {
        return Math.max(0, Math.min(255, val));
    }
}
