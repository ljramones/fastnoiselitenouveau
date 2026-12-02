package com.cognitivedynamics.noisegen.derivatives;

import static com.cognitivedynamics.noisegen.NoiseGradients.gradient2D;
import static com.cognitivedynamics.noisegen.NoiseGradients.gradient3D;
import static com.cognitivedynamics.noisegen.NoiseUtils.CubicLerp;
import static com.cognitivedynamics.noisegen.NoiseUtils.Hash;
import static com.cognitivedynamics.noisegen.NoiseUtils.InterpHermite;
import static com.cognitivedynamics.noisegen.NoiseUtils.InterpQuintic;
import static com.cognitivedynamics.noisegen.NoiseUtils.Lerp;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeX;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeY;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeZ;
import static com.cognitivedynamics.noisegen.NoiseUtils.ValCoord;
import static com.cognitivedynamics.noisegen.NoiseUtils.floorCell;

/**
 * Value-and-gradient kernels for Perlin, Value and ValueCubic noise.
 *
 * <p>Each kernel takes the same lattice-space input as the matching generator method and
 * returns the same value bit for bit. It writes the partial derivatives with respect to that
 * input into {@code g[go]}, {@code g[go + 1]} and, in 3D, {@code g[go + 2]}.
 *
 * <p>Perlin noise interpolates gradient dot products with the quintic fade
 * {@code 6t^5 - 15t^4 + 10t^3}, whose derivative is {@code 30t^2 (t - 1)^2}. Value noise
 * interpolates lattice values with the Hermite fade {@code 3t^2 - 2t^3}, whose derivative is
 * {@code 6t (1 - t)}. ValueCubic uses {@code CubicLerp}, which is linear in its four control
 * values, so the cross-axis derivatives are cubic interpolations of the inner derivatives.
 */
final class LatticeGradientKernels {

    private LatticeGradientKernels() {
    }

    /** Derivative of {@link com.cognitivedynamics.noisegen.NoiseUtils#InterpQuintic(float)}. */
    static float quinticDerivative(float t) {
        float u = t * (t - 1);
        return 30 * u * u;
    }

    /** Derivative of {@link com.cognitivedynamics.noisegen.NoiseUtils#InterpHermite(float)}. */
    static float hermiteDerivative(float t) {
        return 6 * t * (1 - t);
    }

    /** Derivative of {@code CubicLerp(a, b, c, d, t)} with respect to {@code t}. */
    static float cubicLerpDerivative(float a, float b, float c, float d, float t) {
        float p = (d - c) - (a - b);
        return 3 * t * t * p + 2 * t * ((a - b) - p) + (c - a);
    }

    private static int gradientIndex2D(int seed, int xPrimed, int yPrimed) {
        int hash = Hash(seed, xPrimed, yPrimed);
        hash ^= hash >> 15;
        return hash & (127 << 1);
    }

    private static int gradientIndex3D(int seed, int xPrimed, int yPrimed, int zPrimed) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed);
        hash ^= hash >> 15;
        return hash & (63 << 2);
    }

    // ==================== Perlin ====================

    /** Perlin 2D at a lattice coordinate. */
    static float perlin(int seed, double x, double y, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int x0 = (int) cellX;
        int y0 = (int) cellY;

        float xd0 = (float) (x - cellX);
        float yd0 = (float) (y - cellY);
        float xd1 = xd0 - 1;
        float yd1 = yd0 - 1;

        float xs = InterpQuintic(xd0);
        float ys = InterpQuintic(yd0);
        float dxs = quinticDerivative(xd0);
        float dys = quinticDerivative(yd0);

        x0 *= PrimeX;
        y0 *= PrimeY;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;

        int h00 = gradientIndex2D(seed, x0, y0);
        int h10 = gradientIndex2D(seed, x1, y0);
        int h01 = gradientIndex2D(seed, x0, y1);
        int h11 = gradientIndex2D(seed, x1, y1);
        float g00x = gradient2D(h00), g00y = gradient2D(h00 | 1);
        float g10x = gradient2D(h10), g10y = gradient2D(h10 | 1);
        float g01x = gradient2D(h01), g01y = gradient2D(h01 | 1);
        float g11x = gradient2D(h11), g11y = gradient2D(h11 | 1);

        float v00 = xd0 * g00x + yd0 * g00y;
        float v10 = xd1 * g10x + yd0 * g10y;
        float v01 = xd0 * g01x + yd1 * g01y;
        float v11 = xd1 * g11x + yd1 * g11y;

        float xf0 = Lerp(v00, v10, xs);
        float xf1 = Lerp(v01, v11, xs);

        float xf0dx = g00x + xs * (g10x - g00x) + dxs * (v10 - v00);
        float xf0dy = g00y + xs * (g10y - g00y);
        float xf1dx = g01x + xs * (g11x - g01x) + dxs * (v11 - v01);
        float xf1dy = g01y + xs * (g11y - g01y);

        final float scale = 1.4247691104677813f;
        g[go] = (xf0dx + ys * (xf1dx - xf0dx)) * scale;
        g[go + 1] = (xf0dy + ys * (xf1dy - xf0dy) + dys * (xf1 - xf0)) * scale;
        return Lerp(xf0, xf1, ys) * scale;
    }

    /** Perlin 3D at a lattice coordinate. */
    static float perlin(int seed, double x, double y, double z, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        int x0 = (int) cellX;
        int y0 = (int) cellY;
        int z0 = (int) cellZ;

        float xd0 = (float) (x - cellX);
        float yd0 = (float) (y - cellY);
        float zd0 = (float) (z - cellZ);
        float xd1 = xd0 - 1;
        float yd1 = yd0 - 1;
        float zd1 = zd0 - 1;

        float xs = InterpQuintic(xd0);
        float ys = InterpQuintic(yd0);
        float zs = InterpQuintic(zd0);
        float dxs = quinticDerivative(xd0);
        float dys = quinticDerivative(yd0);
        float dzs = quinticDerivative(zd0);

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;

        // Corner gradients, named g[corner x][corner y][corner z][component].
        int h = gradientIndex3D(seed, x0, y0, z0);
        float g000x = gradient3D(h), g000y = gradient3D(h | 1), g000z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x1, y0, z0);
        float g100x = gradient3D(h), g100y = gradient3D(h | 1), g100z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x0, y1, z0);
        float g010x = gradient3D(h), g010y = gradient3D(h | 1), g010z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x1, y1, z0);
        float g110x = gradient3D(h), g110y = gradient3D(h | 1), g110z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x0, y0, z1);
        float g001x = gradient3D(h), g001y = gradient3D(h | 1), g001z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x1, y0, z1);
        float g101x = gradient3D(h), g101y = gradient3D(h | 1), g101z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x0, y1, z1);
        float g011x = gradient3D(h), g011y = gradient3D(h | 1), g011z = gradient3D(h | 2);
        h = gradientIndex3D(seed, x1, y1, z1);
        float g111x = gradient3D(h), g111y = gradient3D(h | 1), g111z = gradient3D(h | 2);

        float v000 = xd0 * g000x + yd0 * g000y + zd0 * g000z;
        float v100 = xd1 * g100x + yd0 * g100y + zd0 * g100z;
        float v010 = xd0 * g010x + yd1 * g010y + zd0 * g010z;
        float v110 = xd1 * g110x + yd1 * g110y + zd0 * g110z;
        float v001 = xd0 * g001x + yd0 * g001y + zd1 * g001z;
        float v101 = xd1 * g101x + yd0 * g101y + zd1 * g101z;
        float v011 = xd0 * g011x + yd1 * g011y + zd1 * g011z;
        float v111 = xd1 * g111x + yd1 * g111y + zd1 * g111z;

        float xf00 = Lerp(v000, v100, xs);
        float xf10 = Lerp(v010, v110, xs);
        float xf01 = Lerp(v001, v101, xs);
        float xf11 = Lerp(v011, v111, xs);

        float yf0 = Lerp(xf00, xf10, ys);
        float yf1 = Lerp(xf01, xf11, ys);

        // Derivatives of the x interpolations.
        float xf00dx = g000x + xs * (g100x - g000x) + dxs * (v100 - v000);
        float xf00dy = g000y + xs * (g100y - g000y);
        float xf00dz = g000z + xs * (g100z - g000z);
        float xf10dx = g010x + xs * (g110x - g010x) + dxs * (v110 - v010);
        float xf10dy = g010y + xs * (g110y - g010y);
        float xf10dz = g010z + xs * (g110z - g010z);
        float xf01dx = g001x + xs * (g101x - g001x) + dxs * (v101 - v001);
        float xf01dy = g001y + xs * (g101y - g001y);
        float xf01dz = g001z + xs * (g101z - g001z);
        float xf11dx = g011x + xs * (g111x - g011x) + dxs * (v111 - v011);
        float xf11dy = g011y + xs * (g111y - g011y);
        float xf11dz = g011z + xs * (g111z - g011z);

        // Derivatives of the y interpolations.
        float yf0dx = xf00dx + ys * (xf10dx - xf00dx);
        float yf0dy = xf00dy + ys * (xf10dy - xf00dy) + dys * (xf10 - xf00);
        float yf0dz = xf00dz + ys * (xf10dz - xf00dz);
        float yf1dx = xf01dx + ys * (xf11dx - xf01dx);
        float yf1dy = xf01dy + ys * (xf11dy - xf01dy) + dys * (xf11 - xf01);
        float yf1dz = xf01dz + ys * (xf11dz - xf01dz);

        final float scale = 0.964921414852142333984375f;
        g[go] = (yf0dx + zs * (yf1dx - yf0dx)) * scale;
        g[go + 1] = (yf0dy + zs * (yf1dy - yf0dy)) * scale;
        g[go + 2] = (yf0dz + zs * (yf1dz - yf0dz) + dzs * (yf1 - yf0)) * scale;
        return Lerp(yf0, yf1, zs) * scale;
    }

    // ==================== Value ====================

    /** Value 2D at a lattice coordinate. */
    static float value(int seed, double x, double y, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int x0 = (int) cellX;
        int y0 = (int) cellY;

        float tx = (float) (x - cellX);
        float ty = (float) (y - cellY);
        float xs = InterpHermite(tx);
        float ys = InterpHermite(ty);

        x0 *= PrimeX;
        y0 *= PrimeY;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;

        float v00 = ValCoord(seed, x0, y0);
        float v10 = ValCoord(seed, x1, y0);
        float v01 = ValCoord(seed, x0, y1);
        float v11 = ValCoord(seed, x1, y1);

        float xf0 = Lerp(v00, v10, xs);
        float xf1 = Lerp(v01, v11, xs);

        float dxs = hermiteDerivative(tx);
        float xf0dx = dxs * (v10 - v00);
        float xf1dx = dxs * (v11 - v01);
        g[go] = xf0dx + ys * (xf1dx - xf0dx);
        g[go + 1] = hermiteDerivative(ty) * (xf1 - xf0);
        return Lerp(xf0, xf1, ys);
    }

    /** Value 3D at a lattice coordinate. */
    static float value(int seed, double x, double y, double z, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        int x0 = (int) cellX;
        int y0 = (int) cellY;
        int z0 = (int) cellZ;

        float tx = (float) (x - cellX);
        float ty = (float) (y - cellY);
        float tz = (float) (z - cellZ);
        float xs = InterpHermite(tx);
        float ys = InterpHermite(ty);
        float zs = InterpHermite(tz);

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;

        float v000 = ValCoord(seed, x0, y0, z0);
        float v100 = ValCoord(seed, x1, y0, z0);
        float v010 = ValCoord(seed, x0, y1, z0);
        float v110 = ValCoord(seed, x1, y1, z0);
        float v001 = ValCoord(seed, x0, y0, z1);
        float v101 = ValCoord(seed, x1, y0, z1);
        float v011 = ValCoord(seed, x0, y1, z1);
        float v111 = ValCoord(seed, x1, y1, z1);

        float xf00 = Lerp(v000, v100, xs);
        float xf10 = Lerp(v010, v110, xs);
        float xf01 = Lerp(v001, v101, xs);
        float xf11 = Lerp(v011, v111, xs);

        float yf0 = Lerp(xf00, xf10, ys);
        float yf1 = Lerp(xf01, xf11, ys);

        float dxs = hermiteDerivative(tx);
        float dys = hermiteDerivative(ty);
        float xf00dx = dxs * (v100 - v000);
        float xf10dx = dxs * (v110 - v010);
        float xf01dx = dxs * (v101 - v001);
        float xf11dx = dxs * (v111 - v011);
        float yf0dx = xf00dx + ys * (xf10dx - xf00dx);
        float yf1dx = xf01dx + ys * (xf11dx - xf01dx);
        float yf0dy = dys * (xf10 - xf00);
        float yf1dy = dys * (xf11 - xf01);

        g[go] = yf0dx + zs * (yf1dx - yf0dx);
        g[go + 1] = yf0dy + zs * (yf1dy - yf0dy);
        g[go + 2] = hermiteDerivative(tz) * (yf1 - yf0);
        return Lerp(yf0, yf1, zs);
    }

    // ==================== ValueCubic ====================

    /**
     * Interpolates one row of four lattice values along x. Writes the x derivative to
     * {@code g[go]} and returns the interpolated value.
     */
    private static float cubicRow(int seed, int x0, int x1, int x2, int x3, int yPrimed,
                                  float xs, float[] g, int go) {
        float a = ValCoord(seed, x0, yPrimed);
        float b = ValCoord(seed, x1, yPrimed);
        float c = ValCoord(seed, x2, yPrimed);
        float d = ValCoord(seed, x3, yPrimed);
        g[go] = cubicLerpDerivative(a, b, c, d, xs);
        return CubicLerp(a, b, c, d, xs);
    }

    private static float cubicRow(int seed, int x0, int x1, int x2, int x3, int yPrimed, int zPrimed,
                                  float xs, float[] g, int go) {
        float a = ValCoord(seed, x0, yPrimed, zPrimed);
        float b = ValCoord(seed, x1, yPrimed, zPrimed);
        float c = ValCoord(seed, x2, yPrimed, zPrimed);
        float d = ValCoord(seed, x3, yPrimed, zPrimed);
        g[go] = cubicLerpDerivative(a, b, c, d, xs);
        return CubicLerp(a, b, c, d, xs);
    }

    /**
     * Interpolates one z plane of four rows along y. Writes the x and y derivatives to
     * {@code g[go]} and {@code g[go + 1]} and returns the interpolated value.
     */
    private static float cubicPlane(int seed, int x0, int x1, int x2, int x3,
                                    int y0, int y1, int y2, int y3, int zPrimed,
                                    float xs, float ys, float[] g, int go) {
        float r0 = cubicRow(seed, x0, x1, x2, x3, y0, zPrimed, xs, g, go);
        float d0 = g[go];
        float r1 = cubicRow(seed, x0, x1, x2, x3, y1, zPrimed, xs, g, go);
        float d1 = g[go];
        float r2 = cubicRow(seed, x0, x1, x2, x3, y2, zPrimed, xs, g, go);
        float d2 = g[go];
        float r3 = cubicRow(seed, x0, x1, x2, x3, y3, zPrimed, xs, g, go);
        float d3 = g[go];
        g[go] = CubicLerp(d0, d1, d2, d3, ys);
        g[go + 1] = cubicLerpDerivative(r0, r1, r2, r3, ys);
        return CubicLerp(r0, r1, r2, r3, ys);
    }

    /** ValueCubic 2D at a lattice coordinate. */
    static float valueCubic(int seed, double x, double y, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int x1 = (int) cellX;
        int y1 = (int) cellY;

        float xs = (float) (x - cellX);
        float ys = (float) (y - cellY);

        x1 *= PrimeX;
        y1 *= PrimeY;
        int x0 = x1 - PrimeX;
        int y0 = y1 - PrimeY;
        int x2 = x1 + PrimeX;
        int y2 = y1 + PrimeY;
        int x3 = x1 + (PrimeX << 1);
        int y3 = y1 + (PrimeY << 1);

        float r0 = cubicRow(seed, x0, x1, x2, x3, y0, xs, g, go);
        float d0 = g[go];
        float r1 = cubicRow(seed, x0, x1, x2, x3, y1, xs, g, go);
        float d1 = g[go];
        float r2 = cubicRow(seed, x0, x1, x2, x3, y2, xs, g, go);
        float d2 = g[go];
        float r3 = cubicRow(seed, x0, x1, x2, x3, y3, xs, g, go);
        float d3 = g[go];

        final float scale = 1 / (1.5f * 1.5f);
        g[go] = CubicLerp(d0, d1, d2, d3, ys) * scale;
        g[go + 1] = cubicLerpDerivative(r0, r1, r2, r3, ys) * scale;
        return CubicLerp(r0, r1, r2, r3, ys) * scale;
    }

    /** ValueCubic 3D at a lattice coordinate. */
    static float valueCubic(int seed, double x, double y, double z, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        int x1 = (int) cellX;
        int y1 = (int) cellY;
        int z1 = (int) cellZ;

        float xs = (float) (x - cellX);
        float ys = (float) (y - cellY);
        float zs = (float) (z - cellZ);

        x1 *= PrimeX;
        y1 *= PrimeY;
        z1 *= PrimeZ;

        int x0 = x1 - PrimeX;
        int y0 = y1 - PrimeY;
        int z0 = z1 - PrimeZ;
        int x2 = x1 + PrimeX;
        int y2 = y1 + PrimeY;
        int z2 = z1 + PrimeZ;
        int x3 = x1 + (PrimeX << 1);
        int y3 = y1 + (PrimeY << 1);
        int z3 = z1 + (PrimeZ << 1);

        float p0 = cubicPlane(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, xs, ys, g, go);
        float p0dx = g[go], p0dy = g[go + 1];
        float p1 = cubicPlane(seed, x0, x1, x2, x3, y0, y1, y2, y3, z1, xs, ys, g, go);
        float p1dx = g[go], p1dy = g[go + 1];
        float p2 = cubicPlane(seed, x0, x1, x2, x3, y0, y1, y2, y3, z2, xs, ys, g, go);
        float p2dx = g[go], p2dy = g[go + 1];
        float p3 = cubicPlane(seed, x0, x1, x2, x3, y0, y1, y2, y3, z3, xs, ys, g, go);
        float p3dx = g[go], p3dy = g[go + 1];

        final float scale = 1 / (1.5f * 1.5f * 1.5f);
        g[go] = CubicLerp(p0dx, p1dx, p2dx, p3dx, zs) * scale;
        g[go + 1] = CubicLerp(p0dy, p1dy, p2dy, p3dy, zs) * scale;
        g[go + 2] = cubicLerpDerivative(p0, p1, p2, p3, zs) * scale;
        return CubicLerp(p0, p1, p2, p3, zs) * scale;
    }
}
