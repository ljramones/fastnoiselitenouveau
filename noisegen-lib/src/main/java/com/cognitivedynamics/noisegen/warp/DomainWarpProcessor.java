package com.cognitivedynamics.noisegen.warp;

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

import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.NoiseTypes.DomainWarpType;
import com.cognitivedynamics.noisegen.NoiseTypes.TransformType3D;
import com.cognitivedynamics.noisegen.Vector2;
import com.cognitivedynamics.noisegen.Vector2d;
import com.cognitivedynamics.noisegen.Vector3;
import com.cognitivedynamics.noisegen.Vector3d;

import static com.cognitivedynamics.noisegen.NoiseGradients.*;
import static com.cognitivedynamics.noisegen.NoiseUtils.*;

/**
 * Domain warp processor that applies coordinate distortion.
 * Supports progressive and independent fractal domain warp modes.
 */
public class DomainWarpProcessor {

    private final NoiseConfig config;

    public DomainWarpProcessor(NoiseConfig config) {
        this.config = config;
    }

    // ==================== Domain Warp Single ====================

    public void domainWarpSingle(Vector2 coord) {
        warpSingle(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpSingle(Vector2)}. */
    public void domainWarpSingle(Vector2d coord) {
        warpSingle(null, coord);
    }

    private void warpSingle(Vector2 f, Vector2d d) {
        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();

        double xs = d == null ? f.x : d.x;
        double ys = d == null ? f.y : d.y;
        DomainWarpType warpType = config.getDomainWarpType();

        switch (warpType) {
            case OpenSimplex2:
            case OpenSimplex2Reduced: {
                final float SQRT3 = 1.7320508075688772935274463415059f;
                final float F2 = 0.5f * (SQRT3 - 1);
                double t = (xs + ys) * F2;
                xs += t;
                ys += t;
            }
            break;
            default:
                break;
        }

        doSingleDomainWarp(seed, amp, freq, xs, ys, f, d);
    }

    public void domainWarpSingle(Vector3 coord) {
        warpSingle(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpSingle(Vector3)}. */
    public void domainWarpSingle(Vector3d coord) {
        warpSingle(null, coord);
    }

    private void warpSingle(Vector3 f, Vector3d d) {
        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();

        double xs = d == null ? f.x : d.x;
        double ys = d == null ? f.y : d.y;
        double zs = d == null ? f.z : d.z;
        TransformType3D warpTransformType3D = config.getWarpTransformType3D();

        switch (warpTransformType3D) {
            case ImproveXYPlanes: {
                double xy = xs + ys;
                double s2 = xy * -0.211324865405187f;
                zs *= 0.577350269189626f;
                xs += s2 - zs;
                ys = ys + s2 - zs;
                zs += xy * 0.577350269189626f;
            }
            break;
            case ImproveXZPlanes: {
                double xz = xs + zs;
                double s2 = xz * -0.211324865405187f;
                ys *= 0.577350269189626f;
                xs += s2 - ys;
                zs += s2 - ys;
                ys += xz * 0.577350269189626f;
            }
            break;
            case DefaultOpenSimplex2: {
                final float R3 = (float) (2.0 / 3.0);
                double r = (xs + ys + zs) * R3;
                xs = r - xs;
                ys = r - ys;
                zs = r - zs;
            }
            break;
            default:
                break;
        }

        doSingleDomainWarp(seed, amp, freq, xs, ys, zs, f, d);
    }

    // ==================== Domain Warp Fractal Progressive ====================

    public void domainWarpFractalProgressive(Vector2 coord) {
        warpProgressive(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpFractalProgressive(Vector2)}. */
    public void domainWarpFractalProgressive(Vector2d coord) {
        warpProgressive(null, coord);
    }

    private void warpProgressive(Vector2 f, Vector2d d) {
        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();
        DomainWarpType warpType = config.getDomainWarpType();
        float gain = config.getGain();
        float lacunarity = config.getLacunarity();

        for (int i = 0; i < config.getOctaves(); i++) {
            double xs = d == null ? f.x : d.x;
            double ys = d == null ? f.y : d.y;
            switch (warpType) {
                case OpenSimplex2:
                case OpenSimplex2Reduced: {
                    final float SQRT3 = 1.7320508075688772935274463415059f;
                    final float F2 = 0.5f * (SQRT3 - 1);
                    double t = (xs + ys) * F2;
                    xs += t;
                    ys += t;
                }
                break;
                default:
                    break;
            }

            doSingleDomainWarp(seed, amp, freq, xs, ys, f, d);

            seed++;
            amp *= gain;
            freq *= lacunarity;
        }
    }

    public void domainWarpFractalProgressive(Vector3 coord) {
        warpProgressive(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpFractalProgressive(Vector3)}. */
    public void domainWarpFractalProgressive(Vector3d coord) {
        warpProgressive(null, coord);
    }

    private void warpProgressive(Vector3 f, Vector3d d) {
        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();
        TransformType3D warpTransformType3D = config.getWarpTransformType3D();
        float gain = config.getGain();
        float lacunarity = config.getLacunarity();

        for (int i = 0; i < config.getOctaves(); i++) {
            double xs = d == null ? f.x : d.x;
            double ys = d == null ? f.y : d.y;
            double zs = d == null ? f.z : d.z;
            switch (warpTransformType3D) {
                case ImproveXYPlanes: {
                    double xy = xs + ys;
                    double s2 = xy * -0.211324865405187f;
                    zs *= 0.577350269189626f;
                    xs += s2 - zs;
                    ys = ys + s2 - zs;
                    zs += xy * 0.577350269189626f;
                }
                break;
                case ImproveXZPlanes: {
                    double xz = xs + zs;
                    double s2 = xz * -0.211324865405187f;
                    ys *= 0.577350269189626f;
                    xs += s2 - ys;
                    zs += s2 - ys;
                    ys += xz * 0.577350269189626f;
                }
                break;
                case DefaultOpenSimplex2: {
                    final float R3 = (float) (2.0 / 3.0);
                    double r = (xs + ys + zs) * R3;
                    xs = r - xs;
                    ys = r - ys;
                    zs = r - zs;
                }
                break;
                default:
                    break;
            }

            doSingleDomainWarp(seed, amp, freq, xs, ys, zs, f, d);

            seed++;
            amp *= gain;
            freq *= lacunarity;
        }
    }

    // ==================== Domain Warp Fractal Independent ====================

    public void domainWarpFractalIndependent(Vector2 coord) {
        warpIndependent(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpFractalIndependent(Vector2)}. */
    public void domainWarpFractalIndependent(Vector2d coord) {
        warpIndependent(null, coord);
    }

    private void warpIndependent(Vector2 f, Vector2d d) {
        double xs = d == null ? f.x : d.x;
        double ys = d == null ? f.y : d.y;
        DomainWarpType warpType = config.getDomainWarpType();

        switch (warpType) {
            case OpenSimplex2:
            case OpenSimplex2Reduced: {
                final float SQRT3 = 1.7320508075688772935274463415059f;
                final float F2 = 0.5f * (SQRT3 - 1);
                double t = (xs + ys) * F2;
                xs += t;
                ys += t;
            }
            break;
            default:
                break;
        }

        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();
        float gain = config.getGain();
        float lacunarity = config.getLacunarity();

        for (int i = 0; i < config.getOctaves(); i++) {
            doSingleDomainWarp(seed, amp, freq, xs, ys, f, d);

            seed++;
            amp *= gain;
            freq *= lacunarity;
        }
    }

    public void domainWarpFractalIndependent(Vector3 coord) {
        warpIndependent(coord, null);
    }

    /** Double-precision variant of {@link #domainWarpFractalIndependent(Vector3)}. */
    public void domainWarpFractalIndependent(Vector3d coord) {
        warpIndependent(null, coord);
    }

    private void warpIndependent(Vector3 f, Vector3d d) {
        double xs = d == null ? f.x : d.x;
        double ys = d == null ? f.y : d.y;
        double zs = d == null ? f.z : d.z;
        TransformType3D warpTransformType3D = config.getWarpTransformType3D();

        switch (warpTransformType3D) {
            case ImproveXYPlanes: {
                double xy = xs + ys;
                double s2 = xy * -0.211324865405187f;
                zs *= 0.577350269189626f;
                xs += s2 - zs;
                ys = ys + s2 - zs;
                zs += xy * 0.577350269189626f;
            }
            break;
            case ImproveXZPlanes: {
                double xz = xs + zs;
                double s2 = xz * -0.211324865405187f;
                ys *= 0.577350269189626f;
                xs += s2 - ys;
                zs += s2 - ys;
                ys += xz * 0.577350269189626f;
            }
            break;
            case DefaultOpenSimplex2: {
                final float R3 = (float) (2.0 / 3.0);
                double r = (xs + ys + zs) * R3;
                xs = r - xs;
                ys = r - ys;
                zs = r - zs;
            }
            break;
            default:
                break;
        }

        int seed = config.getSeed();
        float amp = config.getDomainWarpAmp() * config.getFractalBounding();
        float freq = config.getFrequency();
        float gain = config.getGain();
        float lacunarity = config.getLacunarity();

        for (int i = 0; i < config.getOctaves(); i++) {
            doSingleDomainWarp(seed, amp, freq, xs, ys, zs, f, d);

            seed++;
            amp *= gain;
            freq *= lacunarity;
        }
    }

    // ==================== Internal Methods ====================

    // Exactly one target is non-null. The float target rounds after each octave as upstream does.
    private static void add(Vector2 f, Vector2d d, float dx, float dy) {
        if (d == null) {
            f.x += dx;
            f.y += dy;
        } else {
            d.x += dx;
            d.y += dy;
        }
    }

    private static void add(Vector3 f, Vector3d d, float dx, float dy, float dz) {
        if (d == null) {
            f.x += dx;
            f.y += dy;
            f.z += dz;
        } else {
            d.x += dx;
            d.y += dy;
            d.z += dz;
        }
    }

    private void doSingleDomainWarp(int seed, float amp, float freq, double x, double y, Vector2 f, Vector2d d) {
        switch (config.getDomainWarpType()) {
            case OpenSimplex2:
                singleDomainWarpSimplexGradient(seed, amp * 38.283687591552734375f, freq, x, y, f, d, false);
                break;
            case OpenSimplex2Reduced:
                singleDomainWarpSimplexGradient(seed, amp * 16.0f, freq, x, y, f, d, true);
                break;
            case BasicGrid:
                singleDomainWarpBasicGrid(seed, amp, freq, x, y, f, d);
                break;
        }
    }

    private void doSingleDomainWarp(int seed, float amp, float freq, double x, double y, double z, Vector3 f, Vector3d d) {
        switch (config.getDomainWarpType()) {
            case OpenSimplex2:
                singleDomainWarpOpenSimplex2Gradient(seed, amp * 32.69428253173828125f, freq, x, y, z, f, d, false);
                break;
            case OpenSimplex2Reduced:
                singleDomainWarpOpenSimplex2Gradient(seed, amp * 7.71604938271605f, freq, x, y, z, f, d, true);
                break;
            case BasicGrid:
                singleDomainWarpBasicGrid(seed, amp, freq, x, y, z, f, d);
                break;
        }
    }

    // ==================== Domain Warp Basic Grid ====================

    private void singleDomainWarpBasicGrid(int seed, float warpAmp, float frequency, double x, double y, Vector2 f, Vector2d d) {
        double xf = x * frequency;
        double yf = y * frequency;

        long cellX = floorCell(xf);
        int x0 = (int) cellX;
        long cellY = floorCell(yf);
        int y0 = (int) cellY;

        float xs = InterpHermite((float) (xf - cellX));
        float ys = InterpHermite((float) (yf - cellY));

        x0 *= PrimeX;
        y0 *= PrimeY;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;

        int hash0 = Hash(seed, x0, y0) & (255 << 1);
        int hash1 = Hash(seed, x1, y0) & (255 << 1);

        float lx0x = Lerp(randomVector2D(hash0), randomVector2D(hash1), xs);
        float ly0x = Lerp(randomVector2D(hash0 | 1), randomVector2D(hash1 | 1), xs);

        hash0 = Hash(seed, x0, y1) & (255 << 1);
        hash1 = Hash(seed, x1, y1) & (255 << 1);

        float lx1x = Lerp(randomVector2D(hash0), randomVector2D(hash1), xs);
        float ly1x = Lerp(randomVector2D(hash0 | 1), randomVector2D(hash1 | 1), xs);

        add(f, d, Lerp(lx0x, lx1x, ys) * warpAmp, Lerp(ly0x, ly1x, ys) * warpAmp);
    }

    private void singleDomainWarpBasicGrid(int seed, float warpAmp, float frequency, double x, double y, double z, Vector3 f, Vector3d d) {
        double xf = x * frequency;
        double yf = y * frequency;
        double zf = z * frequency;

        long cellX = floorCell(xf);
        int x0 = (int) cellX;
        long cellY = floorCell(yf);
        int y0 = (int) cellY;
        long cellZ = floorCell(zf);
        int z0 = (int) cellZ;

        float xs = InterpHermite((float) (xf - cellX));
        float ys = InterpHermite((float) (yf - cellY));
        float zs = InterpHermite((float) (zf - cellZ));

        x0 *= PrimeX;
        y0 *= PrimeY;
        z0 *= PrimeZ;
        int x1 = x0 + PrimeX;
        int y1 = y0 + PrimeY;
        int z1 = z0 + PrimeZ;

        int hash0 = Hash(seed, x0, y0, z0) & (255 << 2);
        int hash1 = Hash(seed, x1, y0, z0) & (255 << 2);

        float lx0x = Lerp(randomVector3D(hash0), randomVector3D(hash1), xs);
        float ly0x = Lerp(randomVector3D(hash0 | 1), randomVector3D(hash1 | 1), xs);
        float lz0x = Lerp(randomVector3D(hash0 | 2), randomVector3D(hash1 | 2), xs);

        hash0 = Hash(seed, x0, y1, z0) & (255 << 2);
        hash1 = Hash(seed, x1, y1, z0) & (255 << 2);

        float lx1x = Lerp(randomVector3D(hash0), randomVector3D(hash1), xs);
        float ly1x = Lerp(randomVector3D(hash0 | 1), randomVector3D(hash1 | 1), xs);
        float lz1x = Lerp(randomVector3D(hash0 | 2), randomVector3D(hash1 | 2), xs);

        float lx0y = Lerp(lx0x, lx1x, ys);
        float ly0y = Lerp(ly0x, ly1x, ys);
        float lz0y = Lerp(lz0x, lz1x, ys);

        hash0 = Hash(seed, x0, y0, z1) & (255 << 2);
        hash1 = Hash(seed, x1, y0, z1) & (255 << 2);

        lx0x = Lerp(randomVector3D(hash0), randomVector3D(hash1), xs);
        ly0x = Lerp(randomVector3D(hash0 | 1), randomVector3D(hash1 | 1), xs);
        lz0x = Lerp(randomVector3D(hash0 | 2), randomVector3D(hash1 | 2), xs);

        hash0 = Hash(seed, x0, y1, z1) & (255 << 2);
        hash1 = Hash(seed, x1, y1, z1) & (255 << 2);

        lx1x = Lerp(randomVector3D(hash0), randomVector3D(hash1), xs);
        ly1x = Lerp(randomVector3D(hash0 | 1), randomVector3D(hash1 | 1), xs);
        lz1x = Lerp(randomVector3D(hash0 | 2), randomVector3D(hash1 | 2), xs);

        add(f, d, Lerp(lx0y, Lerp(lx0x, lx1x, ys), zs) * warpAmp,
                Lerp(ly0y, Lerp(ly0x, ly1x, ys), zs) * warpAmp,
                Lerp(lz0y, Lerp(lz0x, lz1x, ys), zs) * warpAmp);
    }

    // ==================== Domain Warp Simplex/OpenSimplex2 ====================

    private void singleDomainWarpSimplexGradient(int seed, float warpAmp, float frequency, double x, double y, Vector2 f, Vector2d d, boolean outGradOnly) {
        final float SQRT3 = 1.7320508075688772935274463415059f;
        final float G2 = (3 - SQRT3) / 6;

        x *= frequency;
        y *= frequency;

        long cellI = floorCell(x);
        int i = (int) cellI;
        long cellJ = floorCell(y);
        int j = (int) cellJ;
        float xi = (float) (x - cellI);
        float yi = (float) (y - cellJ);

        float t = (xi + yi) * G2;
        float x0 = xi - t;
        float y0 = yi - t;

        i *= PrimeX;
        j *= PrimeY;

        float vx, vy;
        vx = vy = 0;

        float a = 0.5f - x0 * x0 - y0 * y0;
        if (a > 0) {
            float aaaa = (a * a) * (a * a);
            float xo, yo;
            if (outGradOnly) {
                int hash = Hash(seed, i, j) & (255 << 1);
                xo = randomVector2D(hash);
                yo = randomVector2D(hash | 1);
            } else {
                int hash = Hash(seed, i, j);
                int index1 = hash & (127 << 1);
                int index2 = (hash >> 7) & (255 << 1);
                float xg = gradient2D(index1);
                float yg = gradient2D(index1 | 1);
                float value = x0 * xg + y0 * yg;
                float xgo = randomVector2D(index2);
                float ygo = randomVector2D(index2 | 1);
                xo = value * xgo;
                yo = value * ygo;
            }
            vx += aaaa * xo;
            vy += aaaa * yo;
        }

        float c = (float) (2 * (1 - 2 * G2) * (1 / G2 - 2)) * t + ((float) (-2 * (1 - 2 * G2) * (1 - 2 * G2)) + a);
        if (c > 0) {
            float x2 = x0 + (2 * G2 - 1);
            float y2 = y0 + (2 * G2 - 1);
            float cccc = (c * c) * (c * c);
            float xo, yo;
            if (outGradOnly) {
                int hash = Hash(seed, i + PrimeX, j + PrimeY) & (255 << 1);
                xo = randomVector2D(hash);
                yo = randomVector2D(hash | 1);
            } else {
                int hash = Hash(seed, i + PrimeX, j + PrimeY);
                int index1 = hash & (127 << 1);
                int index2 = (hash >> 7) & (255 << 1);
                float xg = gradient2D(index1);
                float yg = gradient2D(index1 | 1);
                float value = x2 * xg + y2 * yg;
                float xgo = randomVector2D(index2);
                float ygo = randomVector2D(index2 | 1);
                xo = value * xgo;
                yo = value * ygo;
            }
            vx += cccc * xo;
            vy += cccc * yo;
        }

        if (y0 > x0) {
            float x1 = x0 + G2;
            float y1 = y0 + (G2 - 1);
            float b = 0.5f - x1 * x1 - y1 * y1;
            if (b > 0) {
                float bbbb = (b * b) * (b * b);
                float xo, yo;
                if (outGradOnly) {
                    int hash = Hash(seed, i, j + PrimeY) & (255 << 1);
                    xo = randomVector2D(hash);
                    yo = randomVector2D(hash | 1);
                } else {
                    int hash = Hash(seed, i, j + PrimeY);
                    int index1 = hash & (127 << 1);
                    int index2 = (hash >> 7) & (255 << 1);
                    float xg = gradient2D(index1);
                    float yg = gradient2D(index1 | 1);
                    float value = x1 * xg + y1 * yg;
                    float xgo = randomVector2D(index2);
                    float ygo = randomVector2D(index2 | 1);
                    xo = value * xgo;
                    yo = value * ygo;
                }
                vx += bbbb * xo;
                vy += bbbb * yo;
            }
        } else {
            float x1 = x0 + (G2 - 1);
            float y1 = y0 + G2;
            float b = 0.5f - x1 * x1 - y1 * y1;
            if (b > 0) {
                float bbbb = (b * b) * (b * b);
                float xo, yo;
                if (outGradOnly) {
                    int hash = Hash(seed, i + PrimeX, j) & (255 << 1);
                    xo = randomVector2D(hash);
                    yo = randomVector2D(hash | 1);
                } else {
                    int hash = Hash(seed, i + PrimeX, j);
                    int index1 = hash & (127 << 1);
                    int index2 = (hash >> 7) & (255 << 1);
                    float xg = gradient2D(index1);
                    float yg = gradient2D(index1 | 1);
                    float value = x1 * xg + y1 * yg;
                    float xgo = randomVector2D(index2);
                    float ygo = randomVector2D(index2 | 1);
                    xo = value * xgo;
                    yo = value * ygo;
                }
                vx += bbbb * xo;
                vy += bbbb * yo;
            }
        }

        add(f, d, vx * warpAmp, vy * warpAmp);
    }

    private void singleDomainWarpOpenSimplex2Gradient(int seed, float warpAmp, float frequency, double x, double y, double z, Vector3 f, Vector3d d, boolean outGradOnly) {
        x *= frequency;
        y *= frequency;
        z *= frequency;

        long cellI = roundLattice(x);
        int i = (int) cellI;
        long cellJ = roundLattice(y);
        int j = (int) cellJ;
        long cellK = roundLattice(z);
        int k = (int) cellK;
        float x0 = (float) (x - cellI);
        float y0 = (float) (y - cellJ);
        float z0 = (float) (z - cellK);

        int xNSign = (int) (-x0 - 1.0f) | 1;
        int yNSign = (int) (-y0 - 1.0f) | 1;
        int zNSign = (int) (-z0 - 1.0f) | 1;

        float ax0 = xNSign * -x0;
        float ay0 = yNSign * -y0;
        float az0 = zNSign * -z0;

        i *= PrimeX;
        j *= PrimeY;
        k *= PrimeZ;

        float vx, vy, vz;
        vx = vy = vz = 0;

        float a = (0.6f - x0 * x0) - (y0 * y0 + z0 * z0);
        for (int l = 0; ; l++) {
            if (a > 0) {
                float aaaa = (a * a) * (a * a);
                float xo, yo, zo;
                if (outGradOnly) {
                    int hash = Hash(seed, i, j, k) & (255 << 2);
                    xo = randomVector3D(hash);
                    yo = randomVector3D(hash | 1);
                    zo = randomVector3D(hash | 2);
                } else {
                    int hash = Hash(seed, i, j, k);
                    int index1 = hash & (63 << 2);
                    int index2 = (hash >> 6) & (255 << 2);
                    float xg = gradient3D(index1);
                    float yg = gradient3D(index1 | 1);
                    float zg = gradient3D(index1 | 2);
                    float value = x0 * xg + y0 * yg + z0 * zg;
                    float xgo = randomVector3D(index2);
                    float ygo = randomVector3D(index2 | 1);
                    float zgo = randomVector3D(index2 | 2);
                    xo = value * xgo;
                    yo = value * ygo;
                    zo = value * zgo;
                }
                vx += aaaa * xo;
                vy += aaaa * yo;
                vz += aaaa * zo;
            }

            float b = a;
            int i1 = i;
            int j1 = j;
            int k1 = k;
            float x1 = x0;
            float y1 = y0;
            float z1 = z0;

            if (ax0 >= ay0 && ax0 >= az0) {
                x1 += xNSign;
                b = b + ax0 + ax0;
                i1 -= xNSign * PrimeX;
            } else if (ay0 > ax0 && ay0 >= az0) {
                y1 += yNSign;
                b = b + ay0 + ay0;
                j1 -= yNSign * PrimeY;
            } else {
                z1 += zNSign;
                b = b + az0 + az0;
                k1 -= zNSign * PrimeZ;
            }

            if (b > 1) {
                b -= 1;
                float bbbb = (b * b) * (b * b);
                float xo, yo, zo;
                if (outGradOnly) {
                    int hash = Hash(seed, i1, j1, k1) & (255 << 2);
                    xo = randomVector3D(hash);
                    yo = randomVector3D(hash | 1);
                    zo = randomVector3D(hash | 2);
                } else {
                    int hash = Hash(seed, i1, j1, k1);
                    int index1 = hash & (63 << 2);
                    int index2 = (hash >> 6) & (255 << 2);
                    float xg = gradient3D(index1);
                    float yg = gradient3D(index1 | 1);
                    float zg = gradient3D(index1 | 2);
                    float value = x1 * xg + y1 * yg + z1 * zg;
                    float xgo = randomVector3D(index2);
                    float ygo = randomVector3D(index2 | 1);
                    float zgo = randomVector3D(index2 | 2);
                    xo = value * xgo;
                    yo = value * ygo;
                    zo = value * zgo;
                }
                vx += bbbb * xo;
                vy += bbbb * yo;
                vz += bbbb * zo;
            }

            if (l == 1) break;

            ax0 = 0.5f - ax0;
            ay0 = 0.5f - ay0;
            az0 = 0.5f - az0;

            x0 = xNSign * ax0;
            y0 = yNSign * ay0;
            z0 = zNSign * az0;

            a += (0.75f - ax0) - (ay0 + az0);

            i += (xNSign >> 1) & PrimeX;
            j += (yNSign >> 1) & PrimeY;
            k += (zNSign >> 1) & PrimeZ;

            xNSign = -xNSign;
            yNSign = -yNSign;
            zNSign = -zNSign;

            seed += 1293373;
        }

        add(f, d, vx * warpAmp, vy * warpAmp, vz * warpAmp);
    }
}
