package com.cognitivedynamics.noisegen.field;

import com.cognitivedynamics.noisegen.internal.BulkChecks;
import com.cognitivedynamics.noisegen.internal.TileRunner;

import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * [EXT] Grid and line fills over any {@link NoiseField2D}, {@link NoiseField3D} or
 * {@link NoiseField4D}, written into a caller-supplied array without allocating.
 *
 * <h2>Layout</h2>
 * Fills are row-major with X fastest. In a 2D grid, sample {@code (i, j)} goes to
 * {@code dest[offset + j * width + i]}; in a 3D grid, sample {@code (i, j, k)} goes to
 * {@code dest[offset + (k * height + j) * width + i]}. A line writes sample {@code i} to
 * {@code dest[offset + i]}.
 *
 * <h2>Coordinates</h2>
 * Each coordinate is computed from its index as {@code start + index * step} in double
 * precision, so long rows accumulate no drift, and each value equals the single-point call
 * {@code field.sample(...)} at those coordinates.
 *
 * <h2>Parallel fills</h2>
 * The overloads that take an {@link Executor} split the grid into fixed tiles of whole rows,
 * which depend only on the grid size, so their output is identical to the sequential fill.
 * The field must be safe to call from several threads. The calling thread helps, and the call
 * returns when every tile is written.
 *
 * <pre>{@code
 * NoiseField2D field = NoiseFields.of2D(node, 42);
 * float[] tile = new float[128 * 128];
 * FieldSampler.fillGrid2D(field, tile, 0, 128, 128, 0.0, 0.0, 0.5, 0.5);
 * FieldSampler.fillGrid2D(field, tile, 0, 128, 128, 0.0, 0.0, 0.5, 0.5, ForkJoinPool.commonPool());
 * }</pre>
 *
 * <p>For a {@link com.cognitivedynamics.noisegen.FastNoiseLite} prefer its own
 * {@code fillGrid2D} and related methods, which can use SIMD kernels; these generic fills
 * call {@code sample} once per value.
 *
 * <p>All fills throw {@link NullPointerException} for a null field, array or executor, and
 * {@link IllegalArgumentException} when a size or the offset is negative, the value count
 * overflows {@code int}, {@code dest} is too short, or a start or step is not finite.
 * An exception from the field propagates; values before the failing sample may be written.
 */
public final class FieldSampler {

    private FieldSampler() {
    }

    // ---- 2D --------------------------------------------------------------------------------

    /**
     * Fills a 2D grid.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample {@code (0, 0)}
     * @param width samples along X (row length)
     * @param height samples along Y (number of rows)
     * @param startX X coordinate of the first column
     * @param startY Y coordinate of the first row
     * @param stepX X distance between columns
     * @param stepY Y distance between rows
     */
    public static void fillGrid2D(NoiseField2D field, float[] dest, int offset, int width, int height,
                                  double startX, double startY, double stepX, double stepY) {
        check2D(field, dest, offset, width, height, startX, startY, stepX, stepY);
        rows2D(field, dest, offset, width, 0, height, startX, startY, stepX, stepY);
    }

    /**
     * Fills a 2D grid in parallel; the output equals that of the sequential fill.
     *
     * @param field the field to sample; must be thread-safe
     * @param dest destination array
     * @param offset index of sample {@code (0, 0)}
     * @param width samples along X
     * @param height samples along Y
     * @param startX X coordinate of the first column
     * @param startY Y coordinate of the first row
     * @param stepX X distance between columns
     * @param stepY Y distance between rows
     * @param executor runs helper tasks
     */
    public static void fillGrid2D(NoiseField2D field, float[] dest, int offset, int width, int height,
                                  double startX, double startY, double stepX, double stepY,
                                  Executor executor) {
        check2D(field, dest, offset, width, height, startX, startY, stepX, stepY);
        Objects.requireNonNull(executor, "executor");
        TileRunner.run(height, width, executor, (from, to) ->
                rows2D(field, dest, offset, width, from, to, startX, startY, stepX, stepY));
    }

    /**
     * Fills {@code count} samples along a 2D line: sample {@code i} is
     * {@code field.sample(startX + i * stepX, startY + i * stepY)}.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample 0
     * @param count number of samples
     * @param startX X coordinate of sample 0
     * @param startY Y coordinate of sample 0
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     */
    public static void fillLine2D(NoiseField2D field, float[] dest, int offset, int count,
                                  double startX, double startY, double stepX, double stepY) {
        check2D(field, dest, offset, count, 1, startX, startY, stepX, stepY);
        for (int i = 0; i < count; i++) {
            dest[offset + i] = field.sample(startX + i * stepX, startY + i * stepY);
        }
    }

    // ---- 3D --------------------------------------------------------------------------------

    /**
     * Fills a 3D grid.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample {@code (0, 0, 0)}
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     */
    public static void fillGrid3D(NoiseField3D field, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ,
                                  double stepX, double stepY, double stepZ) {
        check3D(field, dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        rows3D(field, dest, offset, width, height, 0, height * depth,
                startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * Fills a 3D grid in parallel; the output equals that of the sequential fill.
     *
     * @param field the field to sample; must be thread-safe
     * @param dest destination array
     * @param offset index of sample {@code (0, 0, 0)}
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @param executor runs helper tasks
     */
    public static void fillGrid3D(NoiseField3D field, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ,
                                  double stepX, double stepY, double stepZ, Executor executor) {
        check3D(field, dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        Objects.requireNonNull(executor, "executor");
        TileRunner.run(height * depth, width, executor, (from, to) ->
                rows3D(field, dest, offset, width, height, from, to,
                        startX, startY, startZ, stepX, stepY, stepZ));
    }

    /**
     * Fills {@code count} samples along a 3D line: sample {@code i} is
     * {@code field.sample(startX + i * stepX, startY + i * stepY, startZ + i * stepZ)}.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample 0
     * @param count number of samples
     * @param startX X coordinate of sample 0
     * @param startY Y coordinate of sample 0
     * @param startZ Z coordinate of sample 0
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     */
    public static void fillLine3D(NoiseField3D field, float[] dest, int offset, int count,
                                  double startX, double startY, double startZ,
                                  double stepX, double stepY, double stepZ) {
        check3D(field, dest, offset, count, 1, 1, startX, startY, startZ, stepX, stepY, stepZ);
        for (int i = 0; i < count; i++) {
            dest[offset + i] = field.sample(startX + i * stepX, startY + i * stepY, startZ + i * stepZ);
        }
    }

    // ---- 4D --------------------------------------------------------------------------------

    /**
     * Fills a 3D slice of a 4D field at a fixed {@code w}, with the layout of
     * {@link #fillGrid3D(NoiseField3D, float[], int, int, int, int, double, double, double,
     * double, double, double) fillGrid3D}. Use {@code depth = 1} for a 2D slice.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample {@code (0, 0, 0)}
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param w the fixed W coordinate
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     */
    public static void fillGrid4D(NoiseField4D field, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ, double w,
                                  double stepX, double stepY, double stepZ) {
        check4D(field, dest, offset, width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ);
        rows4D(field, dest, offset, width, height, 0, height * depth,
                startX, startY, startZ, w, stepX, stepY, stepZ);
    }

    /**
     * Fills a 3D slice of a 4D field in parallel; the output equals that of the sequential fill.
     *
     * @param field the field to sample; must be thread-safe
     * @param dest destination array
     * @param offset index of sample {@code (0, 0, 0)}
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param w the fixed W coordinate
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @param executor runs helper tasks
     */
    public static void fillGrid4D(NoiseField4D field, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ, double w,
                                  double stepX, double stepY, double stepZ, Executor executor) {
        check4D(field, dest, offset, width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ);
        Objects.requireNonNull(executor, "executor");
        TileRunner.run(height * depth, width, executor, (from, to) ->
                rows4D(field, dest, offset, width, height, from, to,
                        startX, startY, startZ, w, stepX, stepY, stepZ));
    }

    /**
     * Fills {@code count} samples along a 4D line: sample {@code i} is
     * {@code field.sample(startX + i * stepX, startY + i * stepY, startZ + i * stepZ, startW + i * stepW)}.
     *
     * @param field the field to sample
     * @param dest destination array
     * @param offset index of sample 0
     * @param count number of samples
     * @param startX X coordinate of sample 0
     * @param startY Y coordinate of sample 0
     * @param startZ Z coordinate of sample 0
     * @param startW W coordinate of sample 0
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @param stepW W distance between samples
     */
    public static void fillLine4D(NoiseField4D field, float[] dest, int offset, int count,
                                  double startX, double startY, double startZ, double startW,
                                  double stepX, double stepY, double stepZ, double stepW) {
        check3D(field, dest, offset, count, 1, 1, startX, startY, startZ, stepX, stepY, stepZ);
        BulkChecks.finite(startW, "startW");
        BulkChecks.finite(stepW, "stepW");
        for (int i = 0; i < count; i++) {
            dest[offset + i] = field.sample(startX + i * stepX, startY + i * stepY,
                    startZ + i * stepZ, startW + i * stepW);
        }
    }

    // ---- Row loops -------------------------------------------------------------------------

    private static void rows2D(NoiseField2D field, float[] dest, int offset, int width, int fromRow, int toRow,
                               double startX, double startY, double stepX, double stepY) {
        for (int j = fromRow; j < toRow; j++) {
            double y = startY + j * stepY;
            int pos = offset + j * width;
            for (int i = 0; i < width; i++) {
                dest[pos + i] = field.sample(startX + i * stepX, y);
            }
        }
    }

    private static void rows3D(NoiseField3D field, float[] dest, int offset, int width, int height,
                               int fromRow, int toRow, double startX, double startY, double startZ,
                               double stepX, double stepY, double stepZ) {
        for (int r = fromRow; r < toRow; r++) {
            double y = startY + (r % height) * stepY;
            double z = startZ + (r / height) * stepZ;
            int pos = offset + r * width;
            for (int i = 0; i < width; i++) {
                dest[pos + i] = field.sample(startX + i * stepX, y, z);
            }
        }
    }

    private static void rows4D(NoiseField4D field, float[] dest, int offset, int width, int height,
                               int fromRow, int toRow, double startX, double startY, double startZ, double w,
                               double stepX, double stepY, double stepZ) {
        for (int r = fromRow; r < toRow; r++) {
            double y = startY + (r % height) * stepY;
            double z = startZ + (r / height) * stepZ;
            int pos = offset + r * width;
            for (int i = 0; i < width; i++) {
                dest[pos + i] = field.sample(startX + i * stepX, y, z, w);
            }
        }
    }

    // ---- Validation ------------------------------------------------------------------------

    private static void check2D(Object field, float[] dest, int offset, int width, int height,
                                double startX, double startY, double stepX, double stepY) {
        Objects.requireNonNull(field, "field");
        BulkChecks.grid(dest, offset, 1, width, height, 1);
        BulkChecks.finite(startX, "startX");
        BulkChecks.finite(startY, "startY");
        BulkChecks.finite(stepX, "stepX");
        BulkChecks.finite(stepY, "stepY");
    }

    private static void check3D(Object field, float[] dest, int offset, int width, int height, int depth,
                                double startX, double startY, double startZ,
                                double stepX, double stepY, double stepZ) {
        Objects.requireNonNull(field, "field");
        BulkChecks.grid(dest, offset, 1, width, height, depth);
        BulkChecks.finite(startX, "startX");
        BulkChecks.finite(startY, "startY");
        BulkChecks.finite(startZ, "startZ");
        BulkChecks.finite(stepX, "stepX");
        BulkChecks.finite(stepY, "stepY");
        BulkChecks.finite(stepZ, "stepZ");
    }

    private static void check4D(Object field, float[] dest, int offset, int width, int height, int depth,
                                double startX, double startY, double startZ, double w,
                                double stepX, double stepY, double stepZ) {
        check3D(field, dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        BulkChecks.finite(w, "w");
    }
}
