package com.cognitivedynamics.noisegen.generators;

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

import static com.cognitivedynamics.noisegen.NoiseUtils.*;

/**
 * Value noise generator implementation.
 * Includes both standard Value noise and ValueCubic (smoother cubic interpolation).
 */
public class ValueNoiseGen implements NoiseGenerator {

    private final boolean useCubic;

    /**
     * Create a ValueNoiseGen.
     * @param useCubic If true, use cubic interpolation for smoother results. If false, use standard hermite interpolation.
     */
    public ValueNoiseGen(boolean useCubic) {
        this.useCubic = useCubic;
    }

    @Override
    public float single2D(int seed, float x, float y) {
        return single2D(seed, (double) x, y);
    }

    @Override
    public float single2D(int seed, double x, double y) {
        return useCubic ? singleValueCubic2D(seed, x, y) : singleValue2D(seed, x, y);
    }

    @Override
    public float single3D(int seed, float x, float y, float z) {
        return single3D(seed, (double) x, y, z);
    }

    @Override
    public float single3D(int seed, double x, double y, double z) {
        return useCubic ? singleValueCubic3D(seed, x, y, z) : singleValue3D(seed, x, y, z);
    }

    /**
     * [EXT] 4D value noise.
     *
     * <p>Value: quadrilinear Hermite blend of the 16 corner values, a convex combination of
     * values in [-1, 1). ValueCubic: tensor-product cubic blend of the 4x4x4x4 surrounding values.
     * The absolute cubic weights of one axis sum to at most 1.5, so the result is scaled by
     * {@code 1 / 1.5^4}, as the 2D and 3D versions scale by {@code 1 / 1.5^2} and {@code 1 / 1.5^3}.
     * Both outputs lie in [-1, 1].
     */
    @Override
    public float single4D(int seed, float x, float y, float z, float w) {
        return single4D(seed, (double) x, y, z, w);
    }

    /** [EXT] Double-precision variant of {@link #single4D(int, float, float, float, float)}. */
    @Override
    public float single4D(int seed, double x, double y, double z, double w) {
        return useCubic ? singleValueCubic4D(seed, x, y, z, w) : singleValue4D(seed, x, y, z, w);
    }

    /** [EXT] Value and ValueCubic noise support 4D. */
    @Override
    public boolean supports4D() {
        return true;
    }

    // ==================== Standard Value Noise ====================

    private float singleValue2D(int seed, double x, double y) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int x0 = (int) cellX;
        int y0 = (int) cellY;

        float xs = InterpHermite((float) (x - cellX));
        float ys = InterpHermite((float) (y - cellY));

        x0 *= PrimeX;
        y0 *= PrimeY;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;

        float xf0 = Lerp(ValCoord(seed, x0, y0), ValCoord(seed, x1, y0), xs);
        float xf1 = Lerp(ValCoord(seed, x0, y1), ValCoord(seed, x1, y1), xs);

        return Lerp(xf0, xf1, ys);
    }

    private float singleValue3D(int seed, double x, double y, double z) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        int x0 = (int) cellX;
        int y0 = (int) cellY;
        int z0 = (int) cellZ;

        float xs = InterpHermite((float) (x - cellX));
        float ys = InterpHermite((float) (y - cellY));
        float zs = InterpHermite((float) (z - cellZ));

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;

        float xf00 = Lerp(ValCoord(seed, x0, y0, z0), ValCoord(seed, x1, y0, z0), xs);
        float xf10 = Lerp(ValCoord(seed, x0, y1, z0), ValCoord(seed, x1, y1, z0), xs);
        float xf01 = Lerp(ValCoord(seed, x0, y0, z1), ValCoord(seed, x1, y0, z1), xs);
        float xf11 = Lerp(ValCoord(seed, x0, y1, z1), ValCoord(seed, x1, y1, z1), xs);

        float yf0 = Lerp(xf00, xf10, ys);
        float yf1 = Lerp(xf01, xf11, ys);

        return Lerp(yf0, yf1, zs);
    }

    private float singleValue4D(int seed, double x, double y, double z, double w) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        long cellW = floorCell(w);
        int x0 = (int) cellX;
        int y0 = (int) cellY;
        int z0 = (int) cellZ;
        int w0 = (int) cellW;

        float xs = InterpHermite((float) (x - cellX));
        float ys = InterpHermite((float) (y - cellY));
        float zs = InterpHermite((float) (z - cellZ));
        float ws = InterpHermite((float) (w - cellW));

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        w0 *= PrimeW;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;
        int w1 = w0 + PrimeW;

        float xf000 = Lerp(ValCoord(seed, x0, y0, z0, w0), ValCoord(seed, x1, y0, z0, w0), xs);
        float xf100 = Lerp(ValCoord(seed, x0, y1, z0, w0), ValCoord(seed, x1, y1, z0, w0), xs);
        float xf010 = Lerp(ValCoord(seed, x0, y0, z1, w0), ValCoord(seed, x1, y0, z1, w0), xs);
        float xf110 = Lerp(ValCoord(seed, x0, y1, z1, w0), ValCoord(seed, x1, y1, z1, w0), xs);
        float xf001 = Lerp(ValCoord(seed, x0, y0, z0, w1), ValCoord(seed, x1, y0, z0, w1), xs);
        float xf101 = Lerp(ValCoord(seed, x0, y1, z0, w1), ValCoord(seed, x1, y1, z0, w1), xs);
        float xf011 = Lerp(ValCoord(seed, x0, y0, z1, w1), ValCoord(seed, x1, y0, z1, w1), xs);
        float xf111 = Lerp(ValCoord(seed, x0, y1, z1, w1), ValCoord(seed, x1, y1, z1, w1), xs);

        float zf0 = Lerp(Lerp(xf000, xf100, ys), Lerp(xf010, xf110, ys), zs);
        float zf1 = Lerp(Lerp(xf001, xf101, ys), Lerp(xf011, xf111, ys), zs);

        return Lerp(zf0, zf1, ws);
    }

    // ==================== Value Cubic Noise ====================

    private float singleValueCubic2D(int seed, double x, double y) {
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

        return CubicLerp(
                CubicLerp(ValCoord(seed, x0, y0), ValCoord(seed, x1, y0), ValCoord(seed, x2, y0), ValCoord(seed, x3, y0), xs),
                CubicLerp(ValCoord(seed, x0, y1), ValCoord(seed, x1, y1), ValCoord(seed, x2, y1), ValCoord(seed, x3, y1), xs),
                CubicLerp(ValCoord(seed, x0, y2), ValCoord(seed, x1, y2), ValCoord(seed, x2, y2), ValCoord(seed, x3, y2), xs),
                CubicLerp(ValCoord(seed, x0, y3), ValCoord(seed, x1, y3), ValCoord(seed, x2, y3), ValCoord(seed, x3, y3), xs),
                ys) * (1 / (1.5f * 1.5f));
    }

    private float singleValueCubic3D(int seed, double x, double y, double z) {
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

        return CubicLerp(
                CubicLerp(
                        CubicLerp(ValCoord(seed, x0, y0, z0), ValCoord(seed, x1, y0, z0), ValCoord(seed, x2, y0, z0), ValCoord(seed, x3, y0, z0), xs),
                        CubicLerp(ValCoord(seed, x0, y1, z0), ValCoord(seed, x1, y1, z0), ValCoord(seed, x2, y1, z0), ValCoord(seed, x3, y1, z0), xs),
                        CubicLerp(ValCoord(seed, x0, y2, z0), ValCoord(seed, x1, y2, z0), ValCoord(seed, x2, y2, z0), ValCoord(seed, x3, y2, z0), xs),
                        CubicLerp(ValCoord(seed, x0, y3, z0), ValCoord(seed, x1, y3, z0), ValCoord(seed, x2, y3, z0), ValCoord(seed, x3, y3, z0), xs),
                        ys),
                CubicLerp(
                        CubicLerp(ValCoord(seed, x0, y0, z1), ValCoord(seed, x1, y0, z1), ValCoord(seed, x2, y0, z1), ValCoord(seed, x3, y0, z1), xs),
                        CubicLerp(ValCoord(seed, x0, y1, z1), ValCoord(seed, x1, y1, z1), ValCoord(seed, x2, y1, z1), ValCoord(seed, x3, y1, z1), xs),
                        CubicLerp(ValCoord(seed, x0, y2, z1), ValCoord(seed, x1, y2, z1), ValCoord(seed, x2, y2, z1), ValCoord(seed, x3, y2, z1), xs),
                        CubicLerp(ValCoord(seed, x0, y3, z1), ValCoord(seed, x1, y3, z1), ValCoord(seed, x2, y3, z1), ValCoord(seed, x3, y3, z1), xs),
                        ys),
                CubicLerp(
                        CubicLerp(ValCoord(seed, x0, y0, z2), ValCoord(seed, x1, y0, z2), ValCoord(seed, x2, y0, z2), ValCoord(seed, x3, y0, z2), xs),
                        CubicLerp(ValCoord(seed, x0, y1, z2), ValCoord(seed, x1, y1, z2), ValCoord(seed, x2, y1, z2), ValCoord(seed, x3, y1, z2), xs),
                        CubicLerp(ValCoord(seed, x0, y2, z2), ValCoord(seed, x1, y2, z2), ValCoord(seed, x2, y2, z2), ValCoord(seed, x3, y2, z2), xs),
                        CubicLerp(ValCoord(seed, x0, y3, z2), ValCoord(seed, x1, y3, z2), ValCoord(seed, x2, y3, z2), ValCoord(seed, x3, y3, z2), xs),
                        ys),
                CubicLerp(
                        CubicLerp(ValCoord(seed, x0, y0, z3), ValCoord(seed, x1, y0, z3), ValCoord(seed, x2, y0, z3), ValCoord(seed, x3, y0, z3), xs),
                        CubicLerp(ValCoord(seed, x0, y1, z3), ValCoord(seed, x1, y1, z3), ValCoord(seed, x2, y1, z3), ValCoord(seed, x3, y1, z3), xs),
                        CubicLerp(ValCoord(seed, x0, y2, z3), ValCoord(seed, x1, y2, z3), ValCoord(seed, x2, y2, z3), ValCoord(seed, x3, y2, z3), xs),
                        CubicLerp(ValCoord(seed, x0, y3, z3), ValCoord(seed, x1, y3, z3), ValCoord(seed, x2, y3, z3), ValCoord(seed, x3, y3, z3), xs),
                        ys),
                zs) * (1 / (1.5f * 1.5f * 1.5f));
    }

    private float singleValueCubic4D(int seed, double x, double y, double z, double w) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        long cellW = floorCell(w);

        float xs = (float) (x - cellX);
        float ys = (float) (y - cellY);
        float zs = (float) (z - cellZ);
        float ws = (float) (w - cellW);

        int x1 = (int) cellX * PrimeX;
        int y1 = (int) cellY * PrimeY;
        int z1 = (int) cellZ * PrimeZ;
        int w1 = (int) cellW * PrimeW;
        int x0 = x1 - PrimeX;
        int x2 = x1 + PrimeX;
        int x3 = x1 + (PrimeX << 1);
        int y0 = y1 - PrimeY;
        int y2 = y1 + PrimeY;
        int y3 = y1 + (PrimeY << 1);
        int z0 = z1 - PrimeZ;
        int z2 = z1 + PrimeZ;
        int z3 = z1 + (PrimeZ << 1);

        // Blend along x, then y, then z for each of the four w rows, then along w.
        return CubicLerp(
                cubicXYZ(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, z1, z2, z3, w1 - PrimeW, xs, ys, zs),
                cubicXYZ(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, z1, z2, z3, w1, xs, ys, zs),
                cubicXYZ(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, z1, z2, z3, w1 + PrimeW, xs, ys, zs),
                cubicXYZ(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, z1, z2, z3, w1 + (PrimeW << 1), xs, ys, zs),
                ws) * (1 / (1.5f * 1.5f * 1.5f * 1.5f));
    }

    private static float cubicXYZ(int seed, int x0, int x1, int x2, int x3, int y0, int y1, int y2, int y3,
                                  int z0, int z1, int z2, int z3, int w, float xs, float ys, float zs) {
        return CubicLerp(
                cubicXY(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, w, xs, ys),
                cubicXY(seed, x0, x1, x2, x3, y0, y1, y2, y3, z1, w, xs, ys),
                cubicXY(seed, x0, x1, x2, x3, y0, y1, y2, y3, z2, w, xs, ys),
                cubicXY(seed, x0, x1, x2, x3, y0, y1, y2, y3, z3, w, xs, ys),
                zs);
    }

    private static float cubicXY(int seed, int x0, int x1, int x2, int x3, int y0, int y1, int y2, int y3,
                                 int z, int w, float xs, float ys) {
        return CubicLerp(
                cubicX(seed, x0, x1, x2, x3, y0, z, w, xs),
                cubicX(seed, x0, x1, x2, x3, y1, z, w, xs),
                cubicX(seed, x0, x1, x2, x3, y2, z, w, xs),
                cubicX(seed, x0, x1, x2, x3, y3, z, w, xs),
                ys);
    }

    private static float cubicX(int seed, int x0, int x1, int x2, int x3, int y, int z, int w, float xs) {
        return CubicLerp(ValCoord(seed, x0, y, z, w), ValCoord(seed, x1, y, z, w),
                ValCoord(seed, x2, y, z, w), ValCoord(seed, x3, y, z, w), xs);
    }
}
