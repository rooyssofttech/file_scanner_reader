package com.cg.filescanner.engine;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class PerspectiveMathTest {

    @Test
    public void toPixelPointsClampsOutOfRangeValues() {
        float[] quad = new float[]{-0.1f, 0.1f, 1.2f, 0.2f, 0.9f, 1.5f, 0.05f, 0.8f};
        float[] px = PerspectiveMath.toPixelPoints(quad, 1000, 2000);
        assertArrayEquals(
                new float[]{0f, 200f, 1000f, 400f, 900f, 2000f, 50f, 1600f},
                px,
                0.01f
        );
    }

    @Test
    public void computeTargetSizeCapsLargeQuadsProportionally() {
        float[] px = new float[]{0f, 0f, 4000f, 0f, 4000f, 2000f, 0f, 2000f};
        int[] dims = PerspectiveMath.computeTargetSize(px, 2000);
        assertEquals(2000, dims[0]);
        assertEquals(1000, dims[1]);
    }
}
