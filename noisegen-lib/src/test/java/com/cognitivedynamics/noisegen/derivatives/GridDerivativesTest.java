package com.cognitivedynamics.noisegen.derivatives;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GridDerivativesTest {
    @Test void centeredAndOneSidedSlopesRespectSignedSpacingAndOffsets() {
        int w = 5, h = 3, d = 2, shift = 3;
        float[] src = new float[shift + w * h * d];
        float[] out = new float[4 + 3 * w * h * d];
        Arrays.fill(out, -81);
        for (int z = 0; z < d; z++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            src[shift + (z * h + y) * w + x] = 4 * x * x + 3 * y - 8 * z;
        }
        GridDerivatives.gradients3D(src, shift, w, h, d, -2, 0.5f, 4, out, 2);
        for (int i = 0; i < w * h * d; i++) {
            int x = i % w;
            float dx = x == 0 ? -2 : x == w - 1 ? -14 : -4 * x;
            assertEquals(dx, out[2 + 3 * i]);
            assertEquals(6, out[3 + 3 * i]);
            assertEquals(-2, out[4 + 3 * i]);
        }
        assertEquals(-81, out[1]);
        assertEquals(-81, out[out.length - 1]);
        GridDerivatives.gradients2D(src, shift, w, h, -2, 0.5f, out, 0);
        assertArrayEquals(new float[]{-2, 6, -4, 6, -8, 6, -12, 6, -14, 6}, Arrays.copyOf(out, 10));
    }

    @Test void normalsAreUnitLengthAtEdgesAndSingletons() {
        float[] src = {0, 3, 6}, out = new float[9];
        GridDerivatives.heightNormals2D(src, 0, 3, 1, 1, 0, -2, out, 0);
        for (int i = 0; i < 9; i += 3) {
            assertEquals(6 / Math.sqrt(37), out[i], 1e-6);
            assertEquals(0f, out[i + 1], 0f);
            assertEquals(1 / Math.sqrt(37), out[i + 2], 1e-6);
        }
        GridDerivatives.surfaceNormals3D(src, 0, 1, 1, 3, 0, 0, -2, out, 0);
        assertArrayEquals(new float[]{0, 0, -1, 0, 0, -1, 0, 0, -1}, out, 0f);
        src[1] = 1e-5f;
        GridDerivatives.surfaceNormals3D(src, 0, 2, 1, 1, 1, 0, 0, out, 0);
        assertArrayEquals(new float[]{0, 1, 0}, Arrays.copyOf(out, 3));
        src[1] = 1e-4f;
        GridDerivatives.surfaceNormals3D(src, 0, 2, 1, 1, 1, 0, 0, out, 0);
        assertArrayEquals(new float[]{1, 0, 0}, Arrays.copyOf(out, 3));
        src[0] = -Float.MAX_VALUE;
        src[1] = Float.MAX_VALUE;
        GridDerivatives.gradients2D(src, 0, 2, 1, 2, 0, out, 0);
        assertEquals(Float.MAX_VALUE, out[0]);
        GridDerivatives.heightNormals2D(src, 0, 2, 1, 2, 0, Float.MAX_VALUE, out, 0);
        assertEquals(-1, out[0]);
        assertEquals(0, out[2], 1e-38);
    }

    @Test void parallelAndSequentialMatchForAllOutputs() {
        int w = 131, h = 93, d = 3;
        float[] src = new float[w * h * d], one = new float[3 * src.length], many = one.clone();
        for (int i = 0; i < src.length; i++) src[i] = (float) Math.sin(i * 0.031);
        try (var pool = new ForkJoinPool(3)) {
            GridDerivatives.gradients2D(src, 0, w, h, 2, -1, one, 0);
            GridDerivatives.gradients2D(src, 0, w, h, 2, -1, many, 0, pool);
            assertArrayEquals(one, many);
            GridDerivatives.heightNormals2D(src, 0, w, h, 2, -1, 3, one, 0);
            GridDerivatives.heightNormals2D(src, 0, w, h, 2, -1, 3, many, 0, pool);
            assertArrayEquals(one, many);
            GridDerivatives.gradients3D(src, 0, w, h, d, 2, -1, 3, one, 0);
            GridDerivatives.gradients3D(src, 0, w, h, d, 2, -1, 3, many, 0, pool);
            assertArrayEquals(one, many);
            GridDerivatives.surfaceNormals3D(src, 0, w, h, d, 2, -1, 3, one, 0);
            GridDerivatives.surfaceNormals3D(src, 0, w, h, d, 2, -1, 3, many, 0, pool);
            assertArrayEquals(one, many);
        }
    }

    @Test void rejectsInvalidRangesBeforeWritingAndAllowsDisjointStorage() {
        float[] src = {2, 4, 6, -10, -10, -10, -10, -10, -10};
        float[] before = src.clone();
        assertThrows(IllegalArgumentException.class, () -> GridDerivatives.gradients2D(src, 0, 3, 1, 1, 0, src, 2));
        assertThrows(IllegalArgumentException.class, () -> GridDerivatives.gradients2D(src, 0, 3, 1, 0, 0, src, 3));
        assertThrows(IllegalArgumentException.class, () -> GridDerivatives.gradients2D(src, 0, 3, 1, 1, 0, src, 4));
        assertThrows(IllegalArgumentException.class, () -> GridDerivatives.gradients3D(src, 0, 1 << 22, 1 << 22, 1 << 20, 1, 1, 1, src, 0));
        assertThrows(IllegalArgumentException.class, () -> GridDerivatives.heightNormals2D(src, 0, 1, 1, 1, 1, Float.NaN, src, 3));
        assertThrows(NullPointerException.class, () -> GridDerivatives.gradients2D(src, 0, 3, 1, 1, 0, src, 3, null));
        GridDerivatives.gradients3D(src, 0, 0, 100, 300, 1, 1, 1, src, 9, task -> fail());
        assertArrayEquals(before, src);
        GridDerivatives.gradients2D(src, 0, 3, 1, 1, 0, src, 3);
        assertArrayEquals(new float[]{2, 4, 6, 2, 0, 2, 0, 2, 0}, src);
    }
}
