package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.internal.BulkChecks;
import com.cognitivedynamics.noisegen.internal.TileRunner;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * Spatial derivatives of an already sampled scalar grid. Input and output have X varying fastest.
 * Each output vector occupies consecutive floats. Offsets are measured in floats.
 * Interior slopes use centered differences, edges use one-sided differences, and singleton axes
 * have slope zero. Spacing is signed and expressed in world units.
 *
 * <p>Input values and slopes should be finite. Spacings must be finite and nonzero for axes
 * with more than one sample. Input and output ranges must be disjoint. Empty grids write nothing.
 * Parallel fills return when all writes are complete.
 *
 * @see NoiseDerivatives
 */
public final class GridDerivatives {
    private GridDerivatives() { }

    private enum Output {
        GRADIENT_2D(2), HEIGHT_NORMAL(3), GRADIENT_3D(3), SURFACE_NORMAL(3);

        final int components;
        Output(int components) { this.components = components; }
    }

    /** Writes packed world-space slopes (dx, dy). */
    public static void gradients2D(float[] values, int inputOffset, int width, int height,
                                   float stepX, float stepY, float[] dest, int destOffset) {
        fill(Output.GRADIENT_2D, values, inputOffset, width, height, 1, stepX, stepY, 0,
                1, dest, destOffset, null);
    }

    /** Writes packed world-space slopes (dx, dy). The executor runs whole rows in parallel. */
    public static void gradients2D(float[] values, int inputOffset, int width, int height,
                                   float stepX, float stepY, float[] dest, int destOffset,
                                   Executor executor) {
        fill(Output.GRADIENT_2D, values, inputOffset, width, height, 1, stepX, stepY, 0,
                1, dest, destOffset, Objects.requireNonNull(executor, "executor"));
    }

    /** Writes packed unit normals to the height surface z = heightScale * value. */
    public static void heightNormals2D(float[] values, int inputOffset, int width, int height,
                                       float stepX, float stepY, float heightScale, float[] dest, int destOffset) {
        fill(Output.HEIGHT_NORMAL, values, inputOffset, width, height, 1, stepX, stepY, 0,
                heightScale, dest, destOffset, null);
    }

    /** Writes packed unit normals to the height surface z = heightScale * value. The executor runs whole rows in parallel. */
    public static void heightNormals2D(float[] values, int inputOffset, int width, int height,
                                       float stepX, float stepY, float heightScale, float[] dest, int destOffset,
                                       Executor executor) {
        fill(Output.HEIGHT_NORMAL, values, inputOffset, width, height, 1, stepX, stepY, 0,
                heightScale, dest, destOffset, Objects.requireNonNull(executor, "executor"));
    }

    /** Writes packed world-space slopes (dx, dy, dz). */
    public static void gradients3D(float[] values, int inputOffset, int width, int height, int depth,
                                   float stepX, float stepY, float stepZ, float[] dest, int destOffset) {
        fill(Output.GRADIENT_3D, values, inputOffset, width, height, depth, stepX, stepY, stepZ,
                1, dest, destOffset, null);
    }

    /** Writes packed world-space slopes (dx, dy, dz). The executor runs whole rows in parallel. */
    public static void gradients3D(float[] values, int inputOffset, int width, int height, int depth,
                                   float stepX, float stepY, float stepZ, float[] dest, int destOffset,
                                   Executor executor) {
        fill(Output.GRADIENT_3D, values, inputOffset, width, height, depth, stepX, stepY, stepZ,
                1, dest, destOffset, Objects.requireNonNull(executor, "executor"));
    }

    /** Writes normalized gradients. A gradient shorter than 1e-4 gives (0, 1, 0). */
    public static void surfaceNormals3D(float[] values, int inputOffset, int width, int height, int depth,
                                        float stepX, float stepY, float stepZ, float[] dest, int destOffset) {
        fill(Output.SURFACE_NORMAL, values, inputOffset, width, height, depth, stepX, stepY, stepZ,
                1, dest, destOffset, null);
    }

    /** Writes normalized gradients. A gradient shorter than 1e-4 gives (0, 1, 0). The executor runs whole rows in parallel. */
    public static void surfaceNormals3D(float[] values, int inputOffset, int width, int height, int depth,
                                        float stepX, float stepY, float stepZ, float[] dest, int destOffset,
                                        Executor executor) {
        fill(Output.SURFACE_NORMAL, values, inputOffset, width, height, depth, stepX, stepY, stepZ,
                1, dest, destOffset, Objects.requireNonNull(executor, "executor"));
    }

    private static void fill(Output output, float[] values, int inputOffset, int width, int height, int depth,
                             float sx, float sy, float sz, float scale, float[] dest, int offset, Executor executor) {
        int count = BulkChecks.grid(values, inputOffset, 1, width, height, depth);
        BulkChecks.grid(dest, offset, output.components, width, height, depth);
        spacing(width, sx, "stepX");
        spacing(height, sy, "stepY");
        spacing(depth, sz, "stepZ");
        BulkChecks.finite(scale, "heightScale");
        if (count == 0) return;
        if (values == dest && inputOffset < offset + count * output.components && offset < inputOffset + count) {
            throw new IllegalArgumentException("Input and output ranges overlap");
        }
        int plane = width * height;
        TileRunner.Rows rows = (from, to) -> {
            for (int row = from; row < to; row++) {
                int y = row % height, z = row / height;
                int i = inputOffset + row * width, o = offset + row * width * output.components;
                for (int x = 0; x < width; x++, i++, o += output.components) {
                    float dx = slope(values, i, x, width, 1, sx);
                    float dy = slope(values, i, y, height, width, sy);
                    switch (output) {
                        case GRADIENT_2D -> { dest[o] = dx; dest[o + 1] = dy; }
                        case HEIGHT_NORMAL -> heightNormal(dx, dy, scale, dest, o);
                        case GRADIENT_3D -> {
                            dest[o] = dx;
                            dest[o + 1] = dy;
                            dest[o + 2] = slope(values, i, z, depth, plane, sz);
                        }
                        case SURFACE_NORMAL -> unit(dx, dy, slope(values, i, z, depth, plane, sz), true, dest, o);
                    }
                }
            }
        };
        if (executor == null) rows.fill(0, height * depth);
        else TileRunner.run(height * depth, width, executor, rows);
    }

    private static void spacing(int size, float step, String name) {
        BulkChecks.finite(step, name);
        if (size > 1 && step == 0) throw new IllegalArgumentException(name + " is zero on a sampled axis");
    }

    private static float slope(float[] v, int i, int axis, int size, int stride, float step) {
        if (size == 1) return 0;
        boolean prev = axis > 0, next = axis < size - 1;
        float lo = v[prev ? i - stride : i], hi = v[next ? i + stride : i];
        boolean centered = prev && next;
        float delta = hi - lo;
        if (Float.isInfinite(delta)) {
            // A finite slope can have a numerator larger than Float.MAX_VALUE.
            float half = (0.5f * hi - 0.5f * lo) / step;
            return centered ? half : 2 * half;
        }
        return (centered ? 0.5f * delta : delta) / step;
    }

    private static void heightNormal(float dx, float dy, float scale, float[] dest, int o) {
        // For large scales divide the normal by |scale| before forming the products.
        if (Math.abs(scale) > 1) {
            float sign = Math.copySign(1f, scale);
            unit(-dx * sign, -dy * sign, 1 / Math.abs(scale), false, dest, o);
        } else {
            unit(-dx * scale, -dy * scale, 1, false, dest, o);
        }
    }

    private static void unit(float x, float y, float z, boolean surface, float[] dest, int o) {
        float m = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z));
        if (m != 0) {
            x /= m;
            y /= m;
            z /= m;
            float length = (float) Math.sqrt(x * x + y * y + z * z);
            if (!surface || m >= 1e-4f || m * length >= 1e-4f) {
                dest[o] = x / length;
                dest[o + 1] = y / length;
                dest[o + 2] = z / length;
                return;
            }
        }
        dest[o] = 0;
        dest[o + 1] = surface ? 1 : 0;
        dest[o + 2] = surface ? 0 : 1;
    }
}
