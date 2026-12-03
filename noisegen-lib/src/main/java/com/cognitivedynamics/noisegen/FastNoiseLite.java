package com.cognitivedynamics.noisegen;

// MIT License
//
// Copyright(c) 2023 Jordan Peck (jordan.me2@gmail.com)
// Copyright(c) 2023 Contributors
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files(the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions :
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.
//
// VERSION: 1.1.1 (Refactored)
// https://github.com/Auburn/FastNoiseLite

import com.cognitivedynamics.noisegen.NoiseTypes.*;
import com.cognitivedynamics.noisegen.fractal.FractalProcessor;
import com.cognitivedynamics.noisegen.generators.*;
import com.cognitivedynamics.noisegen.warp.DomainWarpProcessor;
import com.cognitivedynamics.noisegen.internal.NoiseBulk;
import com.cognitivedynamics.noisegen.internal.TileRunner;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * FastNoiseLite - Fast portable noise library.
 *
 * This facade follows the source conventions of the original
 * monolithic FastNoiseLite while delegating to modular components for better maintainability.
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite noise = new FastNoiseLite(1337);
 * noise.SetNoiseType(NoiseType.OpenSimplex2);
 * noise.SetFractalType(FractalType.FBm);
 * noise.SetFractalOctaves(4);
 * float value = noise.GetNoise(x, y, z);
 * }</pre>
 *
 * <h2>Coordinate range</h2>
 * Sampling methods multiply each coordinate by the frequency before lattice lookup. Unlike
 * upstream, which returns undefined values in this case, they throw
 * {@link IllegalArgumentException} when a scaled coordinate is NaN, infinite, or outside the
 * signed 64-bit cell range ({@code |coordinate × frequency| ≥ 2^63}, about 9.2e18). Lattice
 * lookups for later fractal octaves, after lacunarity scaling, are checked the same way.
 */
public class FastNoiseLite implements com.cognitivedynamics.noisegen.field.NoiseField2D,
        com.cognitivedynamics.noisegen.field.NoiseField3D, com.cognitivedynamics.noisegen.field.NoiseField4D {

    // Re-export enums for backward compatibility
    public enum NoiseType {
        OpenSimplex2,
        OpenSimplex2S,
        Cellular,
        Perlin,
        ValueCubic,
        Value
    }

    public enum RotationType3D {
        None,
        ImproveXYPlanes,
        ImproveXZPlanes
    }

    public enum FractalType {
        None,
        FBm,
        Ridged,
        PingPong,
        DomainWarpProgressive,
        DomainWarpIndependent,
        /** [EXT] Billow noise - soft, cloud-like (inverted ridged) */
        Billow,
        /** [EXT] Hybrid multifractal - multiplicative/additive blend for terrain */
        HybridMulti
    }

    public enum CellularDistanceFunction {
        Euclidean,
        EuclideanSq,
        Manhattan,
        Hybrid
    }

    public enum CellularReturnType {
        CellValue,
        Distance,
        Distance2,
        Distance2Add,
        Distance2Sub,
        Distance2Mul,
        Distance2Div
    }

    public enum DomainWarpType {
        OpenSimplex2,
        OpenSimplex2Reduced,
        BasicGrid
    }

    /** Upstream-compatible source name for the domain warp vector. */
    public static class Vector2 extends com.cognitivedynamics.noisegen.Vector2 {
        public Vector2(float x, float y) {
            super(x, y);
        }
    }

    /** Upstream-compatible source name for the domain warp vector. */
    public static class Vector3 extends com.cognitivedynamics.noisegen.Vector3 {
        public Vector3(float x, float y, float z) {
            super(x, y, z);
        }
    }

    // Configuration
    private final NoiseConfig config = new NoiseConfig();

    private static final NoiseGenerator SIMPLEX = new SimplexNoiseGen(false);
    private static final NoiseGenerator SIMPLEX_SMOOTH = new SimplexNoiseGen(true);
    private static final NoiseGenerator PERLIN = new PerlinNoiseGen();
    private static final NoiseGenerator VALUE = new ValueNoiseGen(false);
    private static final NoiseGenerator VALUE_CUBIC = new ValueNoiseGen(true);
    private static final NoiseGenerator SIMPLEX_4D = new Simplex4DNoiseGen();
    // Replaced, never mutated, when a cellular setting changes.
    private CellularNoiseGen cellularGen = new CellularNoiseGen(config.getCellularDistanceFunction(),
            config.getCellularReturnType(), config.getCellularJitterModifier());
    private NoiseGenerator generator = SIMPLEX;
    private FractalProcessor fractal = new FractalProcessor(config, generator);
    private final FractalProcessor fractal4D = new FractalProcessor(config, SIMPLEX_4D);
    private final DomainWarpProcessor warpProcessor = new DomainWarpProcessor(config);

    /**
     * Create new FastNoise object with default seed (1337)
     */
    public FastNoiseLite() {
    }

    /**
     * Create new FastNoise object with specified seed
     */
    public FastNoiseLite(int seed) {
        SetSeed(seed);
    }

    // ==================== [EXT] Fields and Bulk Sampling ====================
    //
    // Grid and line fills write into a caller-supplied array without allocating. Every value
    // is bit-identical to getNoiseWithSeed at the same seed and coordinates. When the
    // jdk.incubator.vector module is present, supported configurations run on SIMD kernels
    // that reproduce the scalar arithmetic exactly; see isSimdActive().

    /**
     * [EXT] Samples the 2D field with the current seed.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return {@code getNoiseWithSeed(GetSeed(), x, y)}
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    @Override
    public float sample(double x, double y) {
        return getNoiseWithSeed(config.getSeed(), x, y);
    }

    /**
     * [EXT] Samples the 3D field with the current seed.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return {@code getNoiseWithSeed(GetSeed(), x, y, z)}
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    @Override
    public float sample(double x, double y, double z) {
        return getNoiseWithSeed(config.getSeed(), x, y, z);
    }

    /**
     * [EXT] Samples the 4D field with the current seed.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param w W coordinate
     * @return {@code getNoiseWithSeed(GetSeed(), x, y, z, w)}
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    @Override
    public float sample(double x, double y, double z, double w) {
        return getNoiseWithSeed(config.getSeed(), x, y, z, w);
    }

    /**
     * [EXT] Whether bulk fills use SIMD kernels in this JVM.
     *
     * <p>The kernels need the incubating Vector API: run with
     * {@code --add-modules jdk.incubator.vector}. Without it, or with the system property
     * {@code noisegen.simd=false}, every fill uses the scalar path. Both paths give
     * bit-identical results. The kernels cover 2D and 3D {@code OpenSimplex2}, {@code Perlin}
     * and {@code Value} noise with every fractal type; other configurations use the scalar path.
     *
     * @return true if supported configurations run on SIMD kernels
     */
    public static boolean isSimdActive() {
        return com.cognitivedynamics.noisegen.simd.SimdSupport.isActive();
    }

    /**
     * [EXT] Fills a 2D grid with the current seed. See
     * {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}.
     */
    public void fillGrid2D(float[] dest, int offset, int width, int height,
                           double startX, double startY, double stepX, double stepY) {
        fillGrid2D(config.getSeed(), dest, offset, width, height, startX, startY, stepX, stepY);
    }

    /**
     * [EXT] Fills a 2D grid of samples in row-major order, without allocating.
     *
     * <p>Sample {@code (i, j)}, for {@code 0 <= i < width} and {@code 0 <= j < height}, is
     * written to {@code dest[offset + j * width + i]} and equals, bit for bit,
     * {@code getNoiseWithSeed(seed, startX + i * stepX, startY + j * stepY)}. Each coordinate
     * is computed from its index, so no rounding error accumulates along a row.
     *
     * <pre>{@code
     * float[] tile = new float[256 * 256];
     * noise.fillGrid2D(1337, tile, 0, 256, 256, originX, originY, 1.0, 1.0);
     * }</pre>
     *
     * @param seed seed for every sample
     * @param dest destination array
     * @param offset index of sample {@code (0, 0)}
     * @param width samples along X (row length)
     * @param height samples along Y (number of rows)
     * @param startX X coordinate of the first column
     * @param startY Y coordinate of the first row
     * @param stepX X distance between columns
     * @param stepY Y distance between rows
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException if a size or {@code offset} is negative, the sample
     *         count overflows {@code int}, {@code dest} is too short, a start or step is not
     *         finite, or a sample coordinate is out of range (see "Coordinate range"; values
     *         before that sample may already be written)
     */
    public void fillGrid2D(int seed, float[] dest, int offset, int width, int height,
                           double startX, double startY, double stepX, double stepY) {
        checkGrid2D(dest, offset, width, height, startX, startY, stepX, stepY);
        com.cognitivedynamics.noisegen.internal.NoiseBulk.grid2D(this, config, seed, dest, offset, width,
                0, height, startX, startY, stepX, stepY);
    }

    /**
     * [EXT] Fills a 2D grid in parallel on {@code executor}, with output bit-identical to
     * {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}.
     *
     * <p>The grid is split into fixed tiles of whole rows, which depend only on the grid size.
     * The calling thread fills tiles too and returns when all are written. Do not change this
     * generator's settings during the call.
     *
     * @param executor runs helper tasks, for example a {@link java.util.concurrent.ForkJoinPool}
     * @throws NullPointerException if {@code dest} or {@code executor} is null
     * @throws IllegalArgumentException as for the sequential fill; when several rows fail,
     *         the exception is the one the sequential fill would throw first
     */
    public void fillGrid2D(int seed, float[] dest, int offset, int width, int height,
                           double startX, double startY, double stepX, double stepY,
                           java.util.concurrent.Executor executor) {
        checkGrid2D(dest, offset, width, height, startX, startY, stepX, stepY);
        java.util.Objects.requireNonNull(executor, "executor");
        com.cognitivedynamics.noisegen.internal.TileRunner.run(height, width, executor, (from, to) ->
                com.cognitivedynamics.noisegen.internal.NoiseBulk.grid2D(this, config, seed, dest, offset, width,
                        from, to, startX, startY, stepX, stepY));
    }

    /**
     * [EXT] Fills a 3D grid with the current seed. See
     * {@link #fillGrid3D(int, float[], int, int, int, int, double, double, double, double, double, double)}.
     */
    public void fillGrid3D(float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ) {
        fillGrid3D(config.getSeed(), dest, offset, width, height, depth,
                startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * [EXT] Fills a 3D grid of samples in row-major order (X fastest, then Y, then Z), without
     * allocating.
     *
     * <p>Sample {@code (i, j, k)} is written to {@code dest[offset + (k * height + j) * width + i]}
     * and equals, bit for bit, {@code getNoiseWithSeed(seed, startX + i * stepX,
     * startY + j * stepY, startZ + k * stepZ)}.
     *
     * @param seed seed for every sample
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
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for
     *         {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}
     */
    public void fillGrid3D(int seed, float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ) {
        checkGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        com.cognitivedynamics.noisegen.internal.NoiseBulk.grid3D(this, config, seed, dest, offset, width, height,
                0, height * depth, startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * [EXT] Fills a 3D grid in parallel on {@code executor}, with output bit-identical to the
     * sequential {@link #fillGrid3D(int, float[], int, int, int, int, double, double, double,
     * double, double, double) fillGrid3D}. Tiles are whole X rows; see
     * {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double,
     * java.util.concurrent.Executor) the 2D variant}.
     *
     * @param executor runs helper tasks
     * @throws NullPointerException if {@code dest} or {@code executor} is null
     */
    public void fillGrid3D(int seed, float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ,
                           java.util.concurrent.Executor executor) {
        checkGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        java.util.Objects.requireNonNull(executor, "executor");
        com.cognitivedynamics.noisegen.internal.TileRunner.run(height * depth, width, executor, (from, to) ->
                com.cognitivedynamics.noisegen.internal.NoiseBulk.grid3D(this, config, seed, dest, offset,
                        width, height, from, to, startX, startY, startZ, stepX, stepY, stepZ));
    }

    /**
     * [EXT] Fills a 3D slice of the 4D field with the current seed. See
     * {@link #fillGrid4D(int, float[], int, int, int, int, double, double, double, double,
     * double, double, double)}.
     */
    public void fillGrid4D(float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ, double w,
                           double stepX, double stepY, double stepZ) {
        fillGrid4D(config.getSeed(), dest, offset, width, height, depth,
                startX, startY, startZ, w, stepX, stepY, stepZ);
    }

    /**
     * [EXT] Fills an axis-aligned slice of the 4D field at a fixed {@code w}, for example one
     * frame of an animation. Use {@code depth = 1} for a 2D slice at fixed {@code z} and
     * {@code w}.
     *
     * <p>The layout is that of
     * {@link #fillGrid3D(int, float[], int, int, int, int, double, double, double, double, double, double)}:
     * sample {@code (i, j, k)} is written to {@code dest[offset + (k * height + j) * width + i]}
     * and equals {@code getNoiseWithSeed(seed, startX + i * stepX, startY + j * stepY,
     * startZ + k * stepZ, w)}. 4D fills always use the scalar path.
     *
     * @param seed seed for every sample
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
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for
     *         {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)},
     *         or if {@code w} is not finite
     */
    public void fillGrid4D(int seed, float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ, double w,
                           double stepX, double stepY, double stepZ) {
        checkGrid4D(dest, offset, width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ);
        com.cognitivedynamics.noisegen.internal.NoiseBulk.grid4D(this, seed, dest, offset, width, height,
                0, height * depth, startX, startY, startZ, w, stepX, stepY, stepZ);
    }

    /**
     * [EXT] Fills a 3D slice of the 4D field in parallel on {@code executor}, with output
     * bit-identical to the sequential
     * {@link #fillGrid4D(int, float[], int, int, int, int, double, double, double, double,
     * double, double, double) fillGrid4D}.
     *
     * @param executor runs helper tasks
     * @throws NullPointerException if {@code dest} or {@code executor} is null
     */
    public void fillGrid4D(int seed, float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ, double w,
                           double stepX, double stepY, double stepZ,
                           java.util.concurrent.Executor executor) {
        checkGrid4D(dest, offset, width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ);
        java.util.Objects.requireNonNull(executor, "executor");
        com.cognitivedynamics.noisegen.internal.TileRunner.run(height * depth, width, executor, (from, to) ->
                com.cognitivedynamics.noisegen.internal.NoiseBulk.grid4D(this, seed, dest, offset, width, height,
                        from, to, startX, startY, startZ, w, stepX, stepY, stepZ));
    }

    /**
     * [EXT] Fills samples along a 2D line with the current seed. See
     * {@link #fillLine2D(int, float[], int, int, double, double, double, double)}.
     */
    public void fillLine2D(float[] dest, int offset, int count,
                           double startX, double startY, double stepX, double stepY) {
        fillLine2D(config.getSeed(), dest, offset, count, startX, startY, stepX, stepY);
    }

    /**
     * [EXT] Fills {@code count} samples along a straight line, without allocating.
     *
     * <p>Sample {@code i} is written to {@code dest[offset + i]} and equals, bit for bit,
     * {@code getNoiseWithSeed(seed, startX + i * stepX, startY + i * stepY)}.
     *
     * @param seed seed for every sample
     * @param dest destination array
     * @param offset index of sample 0
     * @param count number of samples
     * @param startX X coordinate of sample 0
     * @param startY Y coordinate of sample 0
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for
     *         {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}
     */
    public void fillLine2D(int seed, float[] dest, int offset, int count,
                           double startX, double startY, double stepX, double stepY) {
        checkGrid2D(dest, offset, count, 1, startX, startY, stepX, stepY);
        com.cognitivedynamics.noisegen.internal.NoiseBulk.line2D(this, config, seed, dest, offset, count,
                startX, stepX, true, startY, stepY, true);
    }

    /**
     * [EXT] Fills samples along a 3D line with the current seed. See
     * {@link #fillLine3D(int, float[], int, int, double, double, double, double, double, double)}.
     */
    public void fillLine3D(float[] dest, int offset, int count, double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ) {
        fillLine3D(config.getSeed(), dest, offset, count, startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * [EXT] Fills {@code count} samples along a 3D line: sample {@code i} is written to
     * {@code dest[offset + i]} and equals {@code getNoiseWithSeed(seed, startX + i * stepX,
     * startY + i * stepY, startZ + i * stepZ)}.
     *
     * @param seed seed for every sample
     * @param dest destination array
     * @param offset index of sample 0
     * @param count number of samples
     * @param startX X coordinate of sample 0
     * @param startY Y coordinate of sample 0
     * @param startZ Z coordinate of sample 0
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for
     *         {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}
     */
    public void fillLine3D(int seed, float[] dest, int offset, int count,
                           double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ) {
        checkGrid3D(dest, offset, count, 1, 1, startX, startY, startZ, stepX, stepY, stepZ);
        com.cognitivedynamics.noisegen.internal.NoiseBulk.line3D(this, config, seed, dest, offset, count,
                startX, stepX, true, startY, stepY, true, startZ, stepZ, true);
    }

    /**
     * [EXT] Fills samples along a 4D line with the current seed. See
     * {@link #fillLine4D(int, float[], int, int, double, double, double, double, double, double,
     * double, double)}.
     */
    public void fillLine4D(float[] dest, int offset, int count,
                           double startX, double startY, double startZ, double startW,
                           double stepX, double stepY, double stepZ, double stepW) {
        fillLine4D(config.getSeed(), dest, offset, count, startX, startY, startZ, startW,
                stepX, stepY, stepZ, stepW);
    }

    /**
     * [EXT] Fills {@code count} samples along a 4D line: sample {@code i} is written to
     * {@code dest[offset + i]} and equals {@code getNoiseWithSeed(seed, startX + i * stepX,
     * startY + i * stepY, startZ + i * stepZ, startW + i * stepW)}.
     *
     * @param seed seed for every sample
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
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for
     *         {@link #fillGrid2D(int, float[], int, int, int, double, double, double, double)}
     */
    public void fillLine4D(int seed, float[] dest, int offset, int count,
                           double startX, double startY, double startZ, double startW,
                           double stepX, double stepY, double stepZ, double stepW) {
        checkGrid3D(dest, offset, count, 1, 1, startX, startY, startZ, stepX, stepY, stepZ);
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(startW, "startW");
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(stepW, "stepW");
        com.cognitivedynamics.noisegen.internal.NoiseBulk.line4D(this, seed, dest, offset, count,
                startX, startY, startZ, startW, stepX, stepY, stepZ, stepW);
    }

    /**
     * Fills a 2D grid with this generator's configured seed after warping each world point
     * with the independently configured warp generator.
     * @see #fillWarpedGrid2D(FastNoiseLite, int, float[], int, int, int, double, double, double, double)
     */
    public void fillWarpedGrid2D(FastNoiseLite warp, float[] dest, int offset, int width, int height,
                                  double startX, double startY, double stepX, double stepY) {
        fillWarpedGrid2D(warp, config.getSeed(), dest, offset, width, height,
                startX, startY, stepX, stepY);
    }

    /**
     * Warps each point in double precision with {@code warp.DomainWarp(Vector2d)}, then
     * samples this field with {@code getNoiseWithSeed(seed, ...)}. X varies fastest.
     * Each axis uses {@code start + index * step}. The seed argument changes only the
     * sampled field. Both generators must retain their settings throughout the call.
     *
     * @param warp generator that displaces the coordinates
     * @param seed seed for the sampled field
     * @param dest destination array
     * @param offset first element written
     * @param width samples along X
     * @param height samples along Y
     * @param startX origin along X
     * @param startY origin along Y
     * @param stepX spacing along X
     * @param stepY spacing along Y
     * @throws NullPointerException if the warp or destination is null
     * @throws IllegalArgumentException for invalid dimensions, destination range, or coordinates
     * @see #fillGrid2D(int, float[], int, int, int, double, double, double, double)
     */
    public void fillWarpedGrid2D(FastNoiseLite warp, int seed, float[] dest, int offset, int width, int height,
                                  double startX, double startY, double stepX, double stepY) {
        Objects.requireNonNull(warp, "warp");
        checkGrid2D(dest, offset, width, height, startX, startY, stepX, stepY);
        if (width == 0 || height == 0) return;
        NoiseBulk.warpedGrid2D(this, warp, seed, dest, offset, width, 0, height,
                startX, startY, stepX, stepY);
    }

    /**
     * Parallel row-tiled variant with the same results as the sequential warped fill.
     * The calling thread participates and waits for all writes before returning.
     * @param executor executor for helper tasks
     * @see #fillWarpedGrid2D(FastNoiseLite, int, float[], int, int, int, double, double, double, double)
     */
    public void fillWarpedGrid2D(FastNoiseLite warp, int seed, float[] dest, int offset, int width, int height,
                                  double startX, double startY, double stepX, double stepY, Executor executor) {
        Objects.requireNonNull(warp, "warp");
        Objects.requireNonNull(executor, "executor");
        checkGrid2D(dest, offset, width, height, startX, startY, stepX, stepY);
        if (width == 0 || height == 0) return;
        TileRunner.run(height, width, executor, (from, to) ->
                NoiseBulk.warpedGrid2D(this, warp, seed, dest, offset, width, from, to,
                        startX, startY, stepX, stepY));
    }

    /**
     * Fills a 3D grid with this generator's configured seed after warping each world point
     * with the independently configured warp generator.
     * @see #fillWarpedGrid3D(FastNoiseLite, int, float[], int, int, int, int, double, double, double, double, double, double)
     */
    public void fillWarpedGrid3D(FastNoiseLite warp, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ, double stepX, double stepY, double stepZ) {
        fillWarpedGrid3D(warp, config.getSeed(), dest, offset, width, height, depth,
                startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * Warps each point in double precision with {@code warp.DomainWarp(Vector3d)}, then
     * samples this field with {@code getNoiseWithSeed(seed, ...)}. X varies fastest.
     * Each axis uses {@code start + index * step}. The seed argument changes only the
     * sampled field. Both generators must retain their settings throughout the call.
     *
     * @param warp generator that displaces the coordinates
     * @param seed seed for the sampled field
     * @param dest destination array
     * @param offset first element written
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX origin along X
     * @param startY origin along Y
     * @param startZ origin along Z
     * @param stepX spacing along X
     * @param stepY spacing along Y
     * @param stepZ spacing along Z
     * @throws NullPointerException if the warp or destination is null
     * @throws IllegalArgumentException for invalid dimensions, destination range, or coordinates
     * @see #fillGrid3D(int, float[], int, int, int, int, double, double, double, double, double, double)
     */
    public void fillWarpedGrid3D(FastNoiseLite warp, int seed, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ, double stepX, double stepY, double stepZ) {
        Objects.requireNonNull(warp, "warp");
        checkGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        if (width == 0 || height == 0 || depth == 0) return;
        NoiseBulk.warpedGrid3D(this, warp, seed, dest, offset, width, height, 0, height * depth,
                startX, startY, startZ, stepX, stepY, stepZ);
    }

    /**
     * Parallel row-tiled variant with the same results as the sequential warped fill.
     * The calling thread participates and waits for all writes before returning.
     * @param executor executor for helper tasks
     * @see #fillWarpedGrid3D(FastNoiseLite, int, float[], int, int, int, int, double, double, double, double, double, double)
     */
    public void fillWarpedGrid3D(FastNoiseLite warp, int seed, float[] dest, int offset, int width, int height, int depth,
                                  double startX, double startY, double startZ, double stepX, double stepY, double stepZ, Executor executor) {
        Objects.requireNonNull(warp, "warp");
        Objects.requireNonNull(executor, "executor");
        checkGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        if (width == 0 || height == 0 || depth == 0) return;
        TileRunner.run(height * depth, width, executor, (from, to) ->
                NoiseBulk.warpedGrid3D(this, warp, seed, dest, offset, width, height, from, to,
                        startX, startY, startZ, stepX, stepY, stepZ));
    }

    private static void checkGrid2D(float[] dest, int offset, int width, int height,
                                    double startX, double startY, double stepX, double stepY) {
        com.cognitivedynamics.noisegen.internal.BulkChecks.grid(dest, offset, 1, width, height, 1);
        checkAxes(startX, startY, stepX, stepY);
    }

    private static void checkGrid3D(float[] dest, int offset, int width, int height, int depth,
                                    double startX, double startY, double startZ,
                                    double stepX, double stepY, double stepZ) {
        com.cognitivedynamics.noisegen.internal.BulkChecks.grid(dest, offset, 1, width, height, depth);
        checkAxes(startX, startY, stepX, stepY);
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(startZ, "startZ");
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(stepZ, "stepZ");
    }

    private static void checkAxes(double startX, double startY, double stepX, double stepY) {
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(startX, "startX");
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(startY, "startY");
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(stepX, "stepX");
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(stepY, "stepY");
    }

    private static void checkGrid4D(float[] dest, int offset, int width, int height, int depth,
                                    double startX, double startY, double startZ, double w,
                                    double stepX, double stepY, double stepZ) {
        checkGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        com.cognitivedynamics.noisegen.internal.BulkChecks.finite(w, "w");
    }

    // ==================== Configuration Setters ====================

    /**
     * Sets seed used for all noise types
     * Default: 1337
     */
    public void SetSeed(int seed) {
        config.setSeed(seed);
    }

    /**
     * Gets the current seed used for all noise types.
     * @return The current seed value
     */
    public int GetSeed() {
        return config.getSeed();
    }

    /**
     * Gets the current frequency used for all noise types.
     * @return The current frequency value
     */
    public float GetFrequency() {
        return config.getFrequency();
    }

    // [EXT] Getters for every setting, so a configuration can be inspected, copied or saved.
    // Enum values() copies its array on every call; cache them so the getters never allocate.
    private static final NoiseType[] NOISE_TYPES = NoiseType.values();
    private static final RotationType3D[] ROTATION_TYPES = RotationType3D.values();
    private static final FractalType[] FRACTAL_TYPES = FractalType.values();
    private static final CellularDistanceFunction[] DISTANCE_FUNCTIONS = CellularDistanceFunction.values();
    private static final CellularReturnType[] RETURN_TYPES = CellularReturnType.values();
    private static final DomainWarpType[] WARP_TYPES = DomainWarpType.values();


    public NoiseType GetNoiseType() {
        return NOISE_TYPES[config.getNoiseType().ordinal()];
    }

    public RotationType3D GetRotationType3D() {
        return ROTATION_TYPES[config.getRotationType3D().ordinal()];
    }

    public FractalType GetFractalType() {
        return FRACTAL_TYPES[config.getFractalType().ordinal()];
    }

    public int GetFractalOctaves() {
        return config.getOctaves();
    }

    public float GetFractalLacunarity() {
        return config.getLacunarity();
    }

    public float GetFractalGain() {
        return config.getGain();
    }

    public float GetFractalWeightedStrength() {
        return config.getWeightedStrength();
    }

    public float GetFractalPingPongStrength() {
        return config.getPingPongStrength();
    }

    public CellularDistanceFunction GetCellularDistanceFunction() {
        return DISTANCE_FUNCTIONS[config.getCellularDistanceFunction().ordinal()];
    }

    public CellularReturnType GetCellularReturnType() {
        return RETURN_TYPES[config.getCellularReturnType().ordinal()];
    }

    public float GetCellularJitter() {
        return config.getCellularJitterModifier();
    }

    public DomainWarpType GetDomainWarpType() {
        return WARP_TYPES[config.getDomainWarpType().ordinal()];
    }

    public float GetDomainWarpAmp() {
        return config.getDomainWarpAmp();
    }

    /**
     * Sets frequency for all noise types
     * Default: 0.01
     */
    public void SetFrequency(float frequency) {
        config.setFrequency(frequency);
    }

    /**
     * Sets noise algorithm used for GetNoise(...)
     * Default: OpenSimplex2
     */
    public void SetNoiseType(NoiseType noiseType) {
        config.setNoiseType(toInternal(noiseType));
        selectGenerator();
    }

    private void selectGenerator() {
        generator = switch (config.getNoiseType()) {
            case OpenSimplex2 -> SIMPLEX;
            case OpenSimplex2S -> SIMPLEX_SMOOTH;
            case Cellular -> cellularGen;
            case Perlin -> PERLIN;
            case Value -> VALUE;
            case ValueCubic -> VALUE_CUBIC;
        };
        fractal = new FractalProcessor(config, generator);
    }

    /** Whether the 2D field uses the plain OpenSimplex2 kernel. */
    public boolean usesPlainSimplex2D() {
        return config.getNoiseType() == NoiseTypes.NoiseType.OpenSimplex2
                && switch (config.getFractalType()) {
                    case None, DomainWarpProgressive, DomainWarpIndependent -> true;
                    default -> false;
                };
    }

    /**
     * Sets domain rotation type for 3D Noise and 3D DomainWarp.
     * Can aid in reducing directional artifacts when sampling a 2D plane in 3D
     * Default: None
     */
    public void SetRotationType3D(RotationType3D rotationType3D) {
        config.setRotationType3D(toInternal(rotationType3D));
    }

    /**
     * Sets method for combining octaves in all fractal noise types
     * Default: None
     * Note: FractalType.DomainWarp... only affects DomainWarp(...)
     */
    public void SetFractalType(FractalType fractalType) {
        config.setFractalType(toInternal(fractalType));
    }

    /**
     * Sets octave count for all fractal noise types
     * Default: 3
     */
    public void SetFractalOctaves(int octaves) {
        config.setOctaves(octaves);
    }

    /**
     * Sets octave lacunarity for all fractal noise types
     * Default: 2.0
     */
    public void SetFractalLacunarity(float lacunarity) {
        config.setLacunarity(lacunarity);
    }

    /**
     * Sets octave gain for all fractal noise types
     * Default: 0.5
     */
    public void SetFractalGain(float gain) {
        config.setGain(gain);
    }

    /**
     * Sets octave weighting for all none DomainWarp fractal types
     * Default: 0.0
     * Note: Keep between 0...1 to maintain -1...1 output bounding
     */
    public void SetFractalWeightedStrength(float weightedStrength) {
        config.setWeightedStrength(weightedStrength);
    }

    /**
     * Sets strength of the fractal ping pong effect
     * Default: 2.0
     */
    public void SetFractalPingPongStrength(float pingPongStrength) {
        config.setPingPongStrength(pingPongStrength);
    }

    /**
     * Sets distance function used in cellular noise calculations
     * Default: EuclideanSq
     */
    public void SetCellularDistanceFunction(CellularDistanceFunction cellularDistanceFunction) {
        config.setCellularDistanceFunction(toInternal(cellularDistanceFunction));
        cellularGen = cellularGen.withDistanceFunction(toInternal(cellularDistanceFunction));
        selectGenerator();
    }

    /**
     * Sets return type from cellular noise calculations
     * Default: Distance
     */
    public void SetCellularReturnType(CellularReturnType cellularReturnType) {
        config.setCellularReturnType(toInternal(cellularReturnType));
        cellularGen = cellularGen.withReturnType(toInternal(cellularReturnType));
        selectGenerator();
    }

    /**
     * Sets the maximum distance a cellular point can move from its grid position
     * Default: 1.0
     * Note: Setting this higher than 1 will cause artifacts
     */
    public void SetCellularJitter(float cellularJitter) {
        config.setCellularJitterModifier(cellularJitter);
        cellularGen = cellularGen.withJitterModifier(cellularJitter);
        selectGenerator();
    }

    /**
     * Sets the warp algorithm when using DomainWarp(...)
     * Default: OpenSimplex2
     */
    public void SetDomainWarpType(DomainWarpType domainWarpType) {
        config.setDomainWarpType(toInternal(domainWarpType));
    }

    /**
     * Sets the maximum warp distance from original position when using DomainWarp(...)
     * Default: 1.0
     */
    public void SetDomainWarpAmp(float domainWarpAmp) {
        config.setDomainWarpAmp(domainWarpAmp);
    }

    // ==================== Noise Generation ====================

    /**
     * 2D noise at given position using current settings
     * @return Noise output bounded between -1...1
     * @throws IllegalArgumentException if a coordinate times the frequency is NaN, infinite,
     *         or outside the signed 64-bit cell range (see "Coordinate range" above)
     */
    public float GetNoise(float x, float y) {
        return getNoiseWithSeed(config.getSeed(), x, y);
    }

    /**
     * Samples world coordinates with an explicit seed and the current settings.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseWithSeed(int seed, double x, double y) {
        return sample2D(seed, config.getOctaves(), config.getFrequency(), x, y);
    }

    /**
     * Samples world coordinates using an octave count local to this call.
     * @throws IllegalArgumentException if {@code octaves < 1} or a scaled coordinate is out of range
     */
    public float getNoiseWithOctaves(int octaves, double x, double y) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        return sample2D(config.getSeed(), octaves, config.getFrequency(), x, y);
    }

    /**
     * Sample the configured field with a caller-supplied frequency in world units.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseAtFrequency(int seed, double frequency, double x, double y) {
        return sample2D(seed, config.getOctaves(), frequency, x, y);
    }

    private float sample2D(int seed, int octaves, double frequency, double x, double y) {
        x *= frequency;
        y *= frequency;
        NoiseUtils.checkCellRange(x);
        NoiseUtils.checkCellRange(y);

        NoiseTypes.NoiseType noiseType = config.getNoiseType();
        switch (noiseType) {
            case OpenSimplex2:
            case OpenSimplex2S: {
                double t = SimplexNoiseGen.skew2D(x, y);
                x += t;
                y += t;
            }
            break;
            default:
                break;
        }

        NoiseTypes.FractalType type = config.getFractalType();
        return switch (type) {
            case FBm, Ridged, PingPong, Billow, HybridMulti ->
                    fractal.sample2D(type, seed, octaves, x, y);
            default -> generator.single2D(seed, x, y);
        };
    }

    /**
     * 3D noise at given position using current settings
     * @return Noise output bounded between -1...1
     * @throws IllegalArgumentException if a coordinate times the frequency is NaN, infinite,
     *         or outside the signed 64-bit cell range (see "Coordinate range" above)
     */
    public float GetNoise(float x, float y, float z) {
        return getNoiseWithSeed(config.getSeed(), x, y, z);
    }

    /**
     * Samples world coordinates with an explicit seed and the current settings.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseWithSeed(int seed, double x, double y, double z) {
        return sample3D(seed, config.getOctaves(), config.getFrequency(), x, y, z);
    }

    /**
     * Samples world coordinates using an octave count local to this call.
     * @throws IllegalArgumentException if {@code octaves < 1} or a scaled coordinate is out of range
     */
    public float getNoiseWithOctaves(int octaves, double x, double y, double z) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        return sample3D(config.getSeed(), octaves, config.getFrequency(), x, y, z);
    }

    /**
     * Sample the configured field with a caller-supplied frequency in world units.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseAtFrequency(int seed, double frequency, double x, double y, double z) {
        return sample3D(seed, config.getOctaves(), frequency, x, y, z);
    }

    private float sample3D(int seed, int octaves, double frequency, double x, double y, double z) {
        x *= frequency;
        y *= frequency;
        z *= frequency;
        // Check before the 3D rotation, which can map an out-of-range input back inside the range.
        NoiseUtils.checkCellRange(x);
        NoiseUtils.checkCellRange(y);
        NoiseUtils.checkCellRange(z);

        TransformType3D transformType3D = config.getTransformType3D();
        switch (transformType3D) {
            case ImproveXYPlanes: {
                double xy = x + y;
                double s2 = xy * -0.211324865405187;
                z *= 0.577350269189626;
                x += s2 - z;
                y = y + s2 - z;
                z += xy * 0.577350269189626;
            }
            break;
            case ImproveXZPlanes: {
                double xz = x + z;
                double s2 = xz * -0.211324865405187;
                y *= 0.577350269189626;
                x += s2 - y;
                z += s2 - y;
                y += xz * 0.577350269189626;
            }
            break;
            case DefaultOpenSimplex2: {
                double r = SimplexNoiseGen.rotation3D(x, y, z);
                x = r - x;
                y = r - y;
                z = r - z;
            }
            break;
            default:
                break;
        }

        NoiseTypes.FractalType type = config.getFractalType();
        return switch (type) {
            case FBm, Ridged, PingPong, Billow, HybridMulti ->
                    fractal.sample3D(type, seed, octaves, x, y, z);
            default -> generator.single3D(seed, x, y, z);
        };
    }

    /**
     * [EXT] 4D noise at given position using current settings.
     * The W dimension is typically used for time-based animation or looping effects.
     *
     * <p>Every noise type has its own 4D field, and every fractal type applies to it. Perlin,
     * Value, ValueCubic and Cellular sample 4D versions of their 2D/3D lattices. OpenSimplex2 and
     * OpenSimplex2S both use the 4D simplex generator
     * ({@link com.cognitivedynamics.noisegen.generators.Simplex4DNoiseGen}), so their 4D outputs
     * are identical.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param w W coordinate (typically time or animation parameter)
     * @return Noise output bounded between -1...1
     * @throws IllegalArgumentException if a coordinate times the frequency is NaN, infinite,
     *         or outside the signed 64-bit cell range (see "Coordinate range" above)
     */
    public float GetNoise(float x, float y, float z, float w) {
        return getNoiseWithSeed(config.getSeed(), x, y, z, w);
    }

    /**
     * Samples world coordinates with an explicit seed and the current settings.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseWithSeed(int seed, double x, double y, double z, double w) {
        return sample4D(seed, config.getOctaves(), config.getFrequency(), x, y, z, w);
    }

    /**
     * Samples world coordinates using an octave count local to this call.
     * @throws IllegalArgumentException if {@code octaves < 1} or a scaled coordinate is out of range
     */
    public float getNoiseWithOctaves(int octaves, double x, double y, double z, double w) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        return sample4D(config.getSeed(), octaves, config.getFrequency(), x, y, z, w);
    }

    /**
     * Sample the configured field with a caller-supplied frequency in world units.
     * @throws IllegalArgumentException if a scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseAtFrequency(int seed, double frequency, double x, double y, double z, double w) {
        return sample4D(seed, config.getOctaves(), frequency, x, y, z, w);
    }

    private float sample4D(int seed, int octaves, double frequency, double x, double y, double z, double w) {
        x *= frequency;
        y *= frequency;
        z *= frequency;
        w *= frequency;
        NoiseUtils.checkCellRange(x);
        NoiseUtils.checkCellRange(y);
        NoiseUtils.checkCellRange(z);
        NoiseUtils.checkCellRange(w);

        // Both simplex types share the 4D simplex generator. The other generators implement 4D
        // themselves, so the 2D/3D fractal processor, which wraps them, also serves 4D.
        boolean simplex = switch (config.getNoiseType()) {
            case OpenSimplex2, OpenSimplex2S -> true;
            default -> false;
        };
        NoiseTypes.FractalType type = config.getFractalType();
        return switch (type) {
            case FBm, Ridged, PingPong, Billow, HybridMulti ->
                    (simplex ? fractal4D : fractal).sample4D(type, seed, octaves, x, y, z, w);
            default -> (simplex ? SIMPLEX_4D : generator).single4D(seed, x, y, z, w);
        };
    }

    /**
     * [EXT] 1D noise at given position using current settings.
     *
     * <p>1D noise is the configured 2D field along the x-axis:
     * {@code GetNoise(x) == GetNoise(x, 0)} for every noise type, fractal type and setting.
     * The x-axis is never degenerate:
     * <ul>
     *   <li>Value, ValueCubic, Perlin and Cellular: the axis runs along a lattice row, so the
     *       result is the 1D form of each algorithm. Value and ValueCubic interpolate the row's
     *       lattice values. Perlin uses the row's gradient slopes, none of which is zero in the
     *       2D gradient table. Cellular measures distances to the feature points of three rows
     *       of cells.</li>
     *   <li>OpenSimplex2 and OpenSimplex2S: after the simplex skew the axis has an irrational
     *       slope relative to the triangular lattice, so it meets only one lattice vertex
     *       and never repeats.</li>
     *   <li>Fractal octaves scale y as well as x. Because y is zero, every octave samples the
     *       same kind of line. A line at any other y would cross the lattice in a different
     *       place in each octave.</li>
     * </ul>
     * The 1D output stays within the 2D output range. Perlin and ValueCubic use less of it
     * (at most about 0.71 and 0.67), because their normalisation covers the 2D worst case.
     *
     * @param x X coordinate
     * @return Noise output, within the range of the 2D field
     * @throws IllegalArgumentException if the coordinate times the frequency is NaN, infinite,
     *         or outside the signed 64-bit cell range (see "Coordinate range" above)
     */
    public float GetNoise(float x) {
        return getNoiseWithSeed(config.getSeed(), x);
    }

    /**
     * [EXT] 1D noise at a world coordinate with an explicit seed and the current settings.
     * Equal to {@code getNoiseWithSeed(seed, x, 0)}; see {@link #GetNoise(float)}.
     *
     * @param seed the seed
     * @param x    X coordinate
     * @return Noise output, within the range of the 2D field
     * @throws IllegalArgumentException if the scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseWithSeed(int seed, double x) {
        return sample2D(seed, config.getOctaves(), config.getFrequency(), x, 0);
    }

    /**
     * [EXT] 1D noise at a world coordinate using an octave count local to this call.
     * Equal to {@code getNoiseWithOctaves(octaves, x, 0)}; see {@link #GetNoise(float)}.
     *
     * @param octaves the octave count used by fractal types
     * @param x       X coordinate
     * @return Noise output, within the range of the 2D field
     * @throws IllegalArgumentException if {@code octaves < 1} or the scaled coordinate is out of range
     */
    public float getNoiseWithOctaves(int octaves, double x) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        return sample2D(config.getSeed(), octaves, config.getFrequency(), x, 0);
    }

    /**
     * [EXT] 1D noise with a caller-supplied frequency in world units.
     * Equal to {@code getNoiseAtFrequency(seed, frequency, x, 0)}; see {@link #GetNoise(float)}.
     *
     * @param seed      the seed
     * @param frequency the frequency
     * @param x         X coordinate
     * @return Noise output, within the range of the 2D field
     * @throws IllegalArgumentException if the scaled coordinate is out of range (see "Coordinate range")
     */
    public float getNoiseAtFrequency(int seed, double frequency, double x) {
        return sample2D(seed, config.getOctaves(), frequency, x, 0);
    }

    // ==================== Domain Warp ====================

    /**
     * 2D warps the input position using current domain warp settings
     *
     * Example usage with GetNoise:
     * <pre>{@code
     * DomainWarp(coord);
     * noise = GetNoise(coord.x, coord.y);
     * }</pre>
     */
    public void DomainWarp(com.cognitivedynamics.noisegen.Vector2 coord) {
        NoiseTypes.FractalType fractalType = config.getFractalType();
        switch (fractalType) {
            case DomainWarpProgressive:
                warpProcessor.domainWarpFractalProgressive(coord);
                break;
            case DomainWarpIndependent:
                warpProcessor.domainWarpFractalIndependent(coord);
                break;
            default:
                warpProcessor.domainWarpSingle(coord);
                break;
        }
    }

    /**
     * 3D warps the input position using current domain warp settings
     *
     * Example usage with GetNoise:
     * <pre>{@code
     * DomainWarp(coord);
     * noise = GetNoise(coord.x, coord.y, coord.z);
     * }</pre>
     */
    public void DomainWarp(com.cognitivedynamics.noisegen.Vector3 coord) {
        NoiseTypes.FractalType fractalType = config.getFractalType();
        switch (fractalType) {
            case DomainWarpProgressive:
                warpProcessor.domainWarpFractalProgressive(coord);
                break;
            case DomainWarpIndependent:
                warpProcessor.domainWarpFractalIndependent(coord);
                break;
            default:
                warpProcessor.domainWarpSingle(coord);
                break;
        }
    }

    /**
     * [EXT] Double-precision 2D domain warp using current domain warp settings.
     *
     * <p>A float {@link com.cognitivedynamics.noisegen.Vector2} quantizes the warp displacement
     * from roughly 1e7 and drops it once its spacing exceeds the warp amplitude. This overload
     * keeps the coordinates in double precision. Sample the result with a double
     * method:
     * <pre>{@code
     * Vector2d coord = new Vector2d(x, y);
     * noise.DomainWarp(coord);
     * float value = noise.getNoiseWithSeed(noise.GetSeed(), coord.x, coord.y);
     * }</pre>
     */
    public void DomainWarp(Vector2d coord) {
        switch (config.getFractalType()) {
            case DomainWarpProgressive -> warpProcessor.domainWarpFractalProgressive(coord);
            case DomainWarpIndependent -> warpProcessor.domainWarpFractalIndependent(coord);
            default -> warpProcessor.domainWarpSingle(coord);
        }
    }

    /**
     * [EXT] Double-precision 3D domain warp using current domain warp settings.
     * See {@link #DomainWarp(Vector2d)}.
     */
    public void DomainWarp(Vector3d coord) {
        switch (config.getFractalType()) {
            case DomainWarpProgressive -> warpProcessor.domainWarpFractalProgressive(coord);
            case DomainWarpIndependent -> warpProcessor.domainWarpFractalIndependent(coord);
            default -> warpProcessor.domainWarpSingle(coord);
        }
    }

    /**
     * [EXT] 4D warps the input position using current domain warp settings.
     *
     * <p>Upstream has no 4D warp. All three modes (single, {@code DomainWarpProgressive},
     * {@code DomainWarpIndependent}) and all three {@link DomainWarpType}s are supported. The
     * frequency, amplitude, octaves, gain and lacunarity work as in 2D and 3D, and the rotation
     * type does not apply. Each displacement is continuous and its Euclidean length is at most
     * the domain warp amplitude:
     * <ul>
     *   <li>{@code BasicGrid}: quadrilinear Hermite interpolation of hashed unit random vectors.</li>
     *   <li>{@code OpenSimplex2}: 4D simplex lattice. Each vertex contributes a gradient dot
     *       product times a hashed unit output vector.</li>
     *   <li>{@code OpenSimplex2Reduced}: the same lattice, with each vertex contributing only
     *       its output vector.</li>
     * </ul>
     * <pre>{@code
     * Vector4 coord = new Vector4(x, y, z, time);
     * noise.DomainWarp(coord);
     * float value = noise.GetNoise(coord.x, coord.y, coord.z, coord.w);
     * }</pre>
     *
     * @param coord the position, updated in place
     */
    public void DomainWarp(Vector4 coord) {
        switch (config.getFractalType()) {
            case DomainWarpProgressive -> warpProcessor.domainWarpFractalProgressive(coord);
            case DomainWarpIndependent -> warpProcessor.domainWarpFractalIndependent(coord);
            default -> warpProcessor.domainWarpSingle(coord);
        }
    }

    /**
     * [EXT] Double-precision 4D domain warp using current domain warp settings.
     * See {@link #DomainWarp(Vector4)} and {@link #DomainWarp(Vector2d)}.
     *
     * @param coord the position, updated in place
     */
    public void DomainWarp(Vector4d coord) {
        switch (config.getFractalType()) {
            case DomainWarpProgressive -> warpProcessor.domainWarpFractalProgressive(coord);
            case DomainWarpIndependent -> warpProcessor.domainWarpFractalIndependent(coord);
            default -> warpProcessor.domainWarpSingle(coord);
        }
    }

    // ==================== Internal Helpers ====================

    // ==================== Enum Conversion Helpers ====================

    private static NoiseTypes.NoiseType toInternal(NoiseType type) {
        return NoiseTypes.NoiseType.values()[type.ordinal()];
    }

    private static NoiseTypes.RotationType3D toInternal(RotationType3D type) {
        return NoiseTypes.RotationType3D.values()[type.ordinal()];
    }

    private static NoiseTypes.FractalType toInternal(FractalType type) {
        return NoiseTypes.FractalType.values()[type.ordinal()];
    }

    private static NoiseTypes.CellularDistanceFunction toInternal(CellularDistanceFunction type) {
        return NoiseTypes.CellularDistanceFunction.values()[type.ordinal()];
    }

    private static NoiseTypes.CellularReturnType toInternal(CellularReturnType type) {
        return NoiseTypes.CellularReturnType.values()[type.ordinal()];
    }

    private static NoiseTypes.DomainWarpType toInternal(DomainWarpType type) {
        return NoiseTypes.DomainWarpType.values()[type.ordinal()];
    }
}
