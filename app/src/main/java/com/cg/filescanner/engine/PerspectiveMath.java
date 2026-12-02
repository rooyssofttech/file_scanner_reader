package com.cg.filescanner.engine;

/**
 * Pure Java geometry utilities for ordering 4 document corners and calculating
 * perspective-corrected output dimensions.
 */
public final class PerspectiveMath {

    private PerspectiveMath() {
    }

    /**
     * Converts normalized [0..1] quad coordinates [tlX, tlY, trX, trY, brX, brY, blX, blY]
     * into pixel coordinates for the given source image dimensions.
     */
    public static float[] toPixelPoints(float[] normalizedQuad, int width, int height) {
        if (normalizedQuad == null || normalizedQuad.length != 8) {
            return new float[]{0, 0, width, 0, width, height, 0, height};
        }
        float[] pts = new float[8];
        for (int i = 0; i < 4; i++) {
            pts[i * 2] = clamp(normalizedQuad[i * 2], 0f, 1f) * width;
            pts[i * 2 + 1] = clamp(normalizedQuad[i * 2 + 1], 0f, 1f) * height;
        }
        return pts;
    }

    /**
     * Computes target rectangle dimensions [targetWidth, targetHeight] from an ordered
     * 8-element pixel quad [tlX, tlY, trX, trY, brX, brY, blX, blY], clamped to maxDimension.
     */
    public static int[] computeTargetSize(float[] quadPx, int maxDimension) {
        double topWidth = distance(quadPx[0], quadPx[1], quadPx[2], quadPx[3]);
        double bottomWidth = distance(quadPx[6], quadPx[7], quadPx[4], quadPx[5]);
        double leftHeight = distance(quadPx[0], quadPx[1], quadPx[6], quadPx[7]);
        double rightHeight = distance(quadPx[2], quadPx[3], quadPx[4], quadPx[5]);

        int targetW = Math.max(64, (int) Math.round(Math.max(topWidth, bottomWidth)));
        int targetH = Math.max(64, (int) Math.round(Math.max(leftHeight, rightHeight)));

        if (maxDimension > 0 && (targetW > maxDimension || targetH > maxDimension)) {
            double scale = Math.min((double) maxDimension / targetW, (double) maxDimension / targetH);
            targetW = Math.max(64, (int) Math.round(targetW * scale));
            targetH = Math.max(64, (int) Math.round(targetH * scale));
        }
        return new int[]{targetW, targetH};
    }

    public static float[] defaultQuad() {
        return new float[]{0.06f, 0.06f, 0.94f, 0.06f, 0.94f, 0.94f, 0.06f, 0.94f};
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double distance(float x1, float y1, float x2, float y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        return Math.hypot(dx, dy);
    }
}
