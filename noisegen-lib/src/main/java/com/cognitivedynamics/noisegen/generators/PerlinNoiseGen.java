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
 * Classic Perlin noise generator implementation.
 */
public class PerlinNoiseGen implements NoiseGenerator {

    @Override
    public float single2D(int seed, float x, float y) {
        return single2D(seed, (double) x, y);
    }

    @Override
    public float single2D(int seed, double x, double y) {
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

        x0 *= PrimeX;
        y0 *= PrimeY;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;

        float xf0 = Lerp(GradCoord(seed, x0, y0, xd0, yd0), GradCoord(seed, x1, y0, xd1, yd0), xs);
        float xf1 = Lerp(GradCoord(seed, x0, y1, xd0, yd1), GradCoord(seed, x1, y1, xd1, yd1), xs);

        return Lerp(xf0, xf1, ys) * 1.4247691104677813f;
    }

    @Override
    public float single3D(int seed, float x, float y, float z) {
        return single3D(seed, (double) x, y, z);
    }

    @Override
    public float single3D(int seed, double x, double y, double z) {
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

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;

        float xf00 = Lerp(GradCoord(seed, x0, y0, z0, xd0, yd0, zd0), GradCoord(seed, x1, y0, z0, xd1, yd0, zd0), xs);
        float xf10 = Lerp(GradCoord(seed, x0, y1, z0, xd0, yd1, zd0), GradCoord(seed, x1, y1, z0, xd1, yd1, zd0), xs);
        float xf01 = Lerp(GradCoord(seed, x0, y0, z1, xd0, yd0, zd1), GradCoord(seed, x1, y0, z1, xd1, yd0, zd1), xs);
        float xf11 = Lerp(GradCoord(seed, x0, y1, z1, xd0, yd1, zd1), GradCoord(seed, x1, y1, z1, xd1, yd1, zd1), xs);

        float yf0 = Lerp(xf00, xf10, ys);
        float yf1 = Lerp(xf01, xf11, ys);

        return Lerp(yf0, yf1, zs) * 0.964921414852142333984375f;
    }

    /**
     * [EXT] 4D gradient noise: quadrilinear quintic blend of the 16 corner gradients.
     *
     * <p>The gradients come from {@link com.cognitivedynamics.noisegen.NoiseGradients#gradient4D(int)}.
     * The scale 0.6507949 is the reciprocal of the largest value the blend can take for any
     * assignment of gradients to corners (1.5365823). Upstream derives its 2D and 3D Perlin
     * scales the same way, so the output lies in [-1, 1] for every seed. Most samples
     * are well inside that range.
     */
    @Override
    public float single4D(int seed, float x, float y, float z, float w) {
        return single4D(seed, (double) x, y, z, w);
    }

    /** [EXT] Double-precision variant of {@link #single4D(int, float, float, float, float)}. */
    @Override
    public float single4D(int seed, double x, double y, double z, double w) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        long cellW = floorCell(w);
        int x0 = (int) cellX;
        int y0 = (int) cellY;
        int z0 = (int) cellZ;
        int w0 = (int) cellW;

        float xd0 = (float) (x - cellX);
        float yd0 = (float) (y - cellY);
        float zd0 = (float) (z - cellZ);
        float wd0 = (float) (w - cellW);
        float xd1 = xd0 - 1;
        float yd1 = yd0 - 1;
        float zd1 = zd0 - 1;
        float wd1 = wd0 - 1;

        float xs = InterpQuintic(xd0);
        float ys = InterpQuintic(yd0);
        float zs = InterpQuintic(zd0);
        float ws = InterpQuintic(wd0);

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        w0 *= PrimeW;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;
        int w1 = w0 + PrimeW;

        float xf000 = Lerp(GradCoord(seed, x0, y0, z0, w0, xd0, yd0, zd0, wd0), GradCoord(seed, x1, y0, z0, w0, xd1, yd0, zd0, wd0), xs);
        float xf100 = Lerp(GradCoord(seed, x0, y1, z0, w0, xd0, yd1, zd0, wd0), GradCoord(seed, x1, y1, z0, w0, xd1, yd1, zd0, wd0), xs);
        float xf010 = Lerp(GradCoord(seed, x0, y0, z1, w0, xd0, yd0, zd1, wd0), GradCoord(seed, x1, y0, z1, w0, xd1, yd0, zd1, wd0), xs);
        float xf110 = Lerp(GradCoord(seed, x0, y1, z1, w0, xd0, yd1, zd1, wd0), GradCoord(seed, x1, y1, z1, w0, xd1, yd1, zd1, wd0), xs);
        float xf001 = Lerp(GradCoord(seed, x0, y0, z0, w1, xd0, yd0, zd0, wd1), GradCoord(seed, x1, y0, z0, w1, xd1, yd0, zd0, wd1), xs);
        float xf101 = Lerp(GradCoord(seed, x0, y1, z0, w1, xd0, yd1, zd0, wd1), GradCoord(seed, x1, y1, z0, w1, xd1, yd1, zd0, wd1), xs);
        float xf011 = Lerp(GradCoord(seed, x0, y0, z1, w1, xd0, yd0, zd1, wd1), GradCoord(seed, x1, y0, z1, w1, xd1, yd0, zd1, wd1), xs);
        float xf111 = Lerp(GradCoord(seed, x0, y1, z1, w1, xd0, yd1, zd1, wd1), GradCoord(seed, x1, y1, z1, w1, xd1, yd1, zd1, wd1), xs);

        float yf00 = Lerp(xf000, xf100, ys);
        float yf10 = Lerp(xf010, xf110, ys);
        float yf01 = Lerp(xf001, xf101, ys);
        float yf11 = Lerp(xf011, xf111, ys);

        float zf0 = Lerp(yf00, yf10, zs);
        float zf1 = Lerp(yf01, yf11, zs);

        return Lerp(zf0, zf1, ws) * 0.6507949f;
    }

    /** [EXT] Perlin noise supports 4D. */
    @Override
    public boolean supports4D() {
        return true;
    }
}
