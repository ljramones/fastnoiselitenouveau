package com.cognitivedynamics.noisegen.internal;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.Vector2d;
import com.cognitivedynamics.noisegen.Vector3d;
import com.cognitivedynamics.noisegen.simd.SimdSupport;

/**
 * Row fillers behind the {@link FastNoiseLite} bulk methods. Internal: this package is not
 * exported.
 *
 * <p>Each row first offers its samples to the SIMD kernels, which write a prefix of the row
 * (all of it, or none when the configuration has no kernel). The scalar loop computes the
 * rest with {@link FastNoiseLite#getNoiseWithSeed}. Coordinates are always
 * {@code start + index * step} in double precision, recomputed for every sample.
 */
public final class NoiseBulk {

    private NoiseBulk() {
    }

    /** Warps and samples whole X rows. Each worker reuses its own coordinate. */
    public static void warpedGrid2D(FastNoiseLite noise, FastNoiseLite warp, int seed, float[] dest, int offset,
                                    int width, int fromRow, int toRow, double startX, double startY,
                                    double stepX, double stepY) {
        Vector2d point = new Vector2d(0, 0);
        for (int row = fromRow; row < toRow; row++) {
            double y = startY + row * stepY;
            int pos = offset + row * width;
            for (int x = 0; x < width; x++) {
                point.x = startX + x * stepX;
                point.y = y;
                warp.DomainWarp(point);
                dest[pos + x] = noise.getNoiseWithSeed(seed, point.x, point.y);
            }
        }
    }

    /** Warps a volume in X-major order, preserving double world coordinates. */
    public static void warpedGrid3D(FastNoiseLite noise, FastNoiseLite warp, int seed, float[] dest, int offset,
                                    int width, int height, int fromRow, int toRow, double startX, double startY,
                                    double startZ, double stepX, double stepY, double stepZ) {
        Vector3d point = new Vector3d(0, 0, 0);
        for (int row = fromRow; row < toRow; row++) {
            double y = startY + (row % height) * stepY;
            double z = startZ + (row / height) * stepZ;
            int pos = offset + row * width;
            for (int x = 0; x < width; x++) {
                point.x = startX + x * stepX;
                point.y = y;
                point.z = z;
                warp.DomainWarp(point);
                dest[pos + x] = noise.getNoiseWithSeed(seed, point.x, point.y, point.z);
            }
        }
    }

    /** Fills rows {@code [fromRow, toRow)} of a 2D grid. */
    public static void grid2D(FastNoiseLite noise, NoiseConfig config, int seed, float[] dest, int offset,
                              int width, int fromRow, int toRow,
                              double startX, double startY, double stepX, double stepY) {
        for (int j = fromRow; j < toRow; j++) {
            double y = startY + j * stepY;
            line2D(noise, config, seed, dest, offset + j * width, width, startX, stepX, true, y, 0, false);
        }
    }

    /** Fills rows {@code [fromRow, toRow)} of a 3D grid, where row {@code r} is {@code (j, k) = (r % height, r / height)}. */
    public static void grid3D(FastNoiseLite noise, NoiseConfig config, int seed, float[] dest, int offset,
                              int width, int height, int fromRow, int toRow,
                              double startX, double startY, double startZ,
                              double stepX, double stepY, double stepZ) {
        for (int r = fromRow; r < toRow; r++) {
            int j = r % height;
            int k = r / height;
            double y = startY + j * stepY;
            double z = startZ + k * stepZ;
            line3D(noise, config, seed, dest, offset + r * width, width,
                    startX, stepX, true, y, 0, false, z, 0, false);
        }
    }

    /** Fills rows {@code [fromRow, toRow)} of a 3D slice of the 4D field at a fixed {@code w}. */
    public static void grid4D(FastNoiseLite noise, int seed, float[] dest, int offset,
                              int width, int height, int fromRow, int toRow,
                              double startX, double startY, double startZ, double w,
                              double stepX, double stepY, double stepZ) {
        for (int r = fromRow; r < toRow; r++) {
            int j = r % height;
            int k = r / height;
            double y = startY + j * stepY;
            double z = startZ + k * stepZ;
            int pos = offset + r * width;
            for (int i = 0; i < width; i++) {
                dest[pos + i] = noise.getNoiseWithSeed(seed, startX + i * stepX, y, z, w);
            }
        }
    }

    /**
     * Fills {@code count} samples of the 2D field. Sample {@code i} is at
     * {@code (xVaries ? x0 + i * dx : x0, yVaries ? y0 + i * dy : y0)}.
     */
    public static void line2D(FastNoiseLite noise, NoiseConfig config, int seed, float[] dest, int pos, int count,
                              double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries) {
        int done = SimdSupport.fill2D(config, seed, dest, pos, count, x0, dx, xVaries, y0, dy, yVaries);
        for (int i = done; i < count; i++) {
            dest[pos + i] = noise.getNoiseWithSeed(seed, xVaries ? x0 + i * dx : x0, yVaries ? y0 + i * dy : y0);
        }
    }

    /** Fills {@code count} samples of the 3D field; see {@link #line2D}. */
    public static void line3D(FastNoiseLite noise, NoiseConfig config, int seed, float[] dest, int pos, int count,
                              double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries,
                              double z0, double dz, boolean zVaries) {
        int done = SimdSupport.fill3D(config, seed, dest, pos, count,
                x0, dx, xVaries, y0, dy, yVaries, z0, dz, zVaries);
        for (int i = done; i < count; i++) {
            dest[pos + i] = noise.getNoiseWithSeed(seed, xVaries ? x0 + i * dx : x0,
                    yVaries ? y0 + i * dy : y0, zVaries ? z0 + i * dz : z0);
        }
    }

    /** Fills {@code count} samples of the 4D field along a line. */
    public static void line4D(FastNoiseLite noise, int seed, float[] dest, int pos, int count,
                              double x0, double y0, double z0, double w0,
                              double dx, double dy, double dz, double dw) {
        for (int i = 0; i < count; i++) {
            dest[pos + i] = noise.getNoiseWithSeed(seed, x0 + i * dx, y0 + i * dy, z0 + i * dz, w0 + i * dw);
        }
    }
}
