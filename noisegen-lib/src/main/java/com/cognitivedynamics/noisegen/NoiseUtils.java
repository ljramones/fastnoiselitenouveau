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

import java.util.function.DoubleUnaryOperator;

import static com.cognitivedynamics.noisegen.NoiseGradients.*;

/**
 * Static utility methods for noise generation.
 * Includes fast math functions, interpolation, hashing, and gradient computations.
 */
public final class NoiseUtils {

    private NoiseUtils() {
        // Utility class, no instantiation
    }

    // Prime constants for hashing
    public static final int PrimeX = 501125321;
    public static final int PrimeY = 1136930381;
    public static final int PrimeZ = 1720413743;
    public static final int PrimeW = 1183186591;

    // ==================== Fast Math Functions ====================

    /** Estimate a slope using the actual distance between two double-precision sample coordinates. */
    public static float centralDifference(double coordinate, double epsilon, DoubleUnaryOperator sample) {
        if (epsilon == 0) return Float.NaN;
        double step = Math.max(Math.abs(epsilon), Math.ulp(coordinate));
        double lower = coordinate - step;
        double upper = coordinate + step;
        return (float) ((sample.applyAsDouble(upper) - sample.applyAsDouble(lower)) / (upper - lower));
    }

    public static float FastMin(float a, float b) {
        return a < b ? a : b;
    }

    public static float FastMax(float a, float b) {
        return a > b ? a : b;
    }

    public static float FastAbs(float f) {
        return f < 0 ? -f : f;
    }

    public static float FastSqrt(float f) {
        return (float) Math.sqrt(f);
    }

    public static int FastFloor(float f) {
        return f >= 0 ? (int) f : (int) f - 1;
    }

    /** Floor a finite coordinate to a signed 64-bit cell index. */
    public static long floorCell(double coordinate) {
        checkCellRange(coordinate);
        return (long) Math.floor(coordinate);
    }

    /** Reject a lattice-space coordinate that is NaN, infinite, or outside the signed 64-bit cell range. */
    static void checkCellRange(double coordinate) {
        if (!(coordinate >= -0x1p63 && coordinate < 0x1p63)) {
            throw new IllegalArgumentException("Cell coordinate outside the signed 64-bit range: " + coordinate);
        }
    }

    /** Nearest lattice point, with half-way ties rounded away from zero as in FastRound. */
    public static long roundLattice(double coordinate) {
        checkCellRange(coordinate);
        long whole = (long) coordinate;
        double fraction = coordinate - whole;
        if (fraction >= 0.5) return whole + 1;
        if (fraction <= -0.5) return whole - 1;
        return whole;
    }

    public static int FastRound(float f) {
        return f >= 0 ? (int) (f + 0.5f) : (int) (f - 0.5f);
    }

    // ==================== Interpolation Functions ====================

    public static float Lerp(float a, float b, float t) {
        return a + t * (b - a);
    }

    public static float InterpHermite(float t) {
        return t * t * (3 - 2 * t);
    }

    public static float InterpQuintic(float t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    public static float CubicLerp(float a, float b, float c, float d, float t) {
        float p = (d - c) - (a - b);
        return t * t * t * p + t * t * ((a - b) - p) + t * (c - a) + b;
    }

    public static float PingPong(float t) {
        t -= (int) (t * 0.5f) * 2;
        return t < 1 ? t : 2 - t;
    }

    // ==================== Hashing Functions ====================

    /** Fold a wide cell coordinate into a 32-bit hash input, preserving signed int coordinates. */
    public static int foldCoordinate(long coordinate) {
        int low = (int) coordinate;
        int high = (int) ((coordinate - low) >> 32);
        return low ^ (high * 0x9e3779b9);
    }

    public static int Hash(int seed, int xPrimed, int yPrimed) {
        int hash = seed ^ xPrimed ^ yPrimed;
        hash *= 0x27d4eb2d;
        return hash;
    }

    public static int Hash(int seed, int xPrimed, int yPrimed, int zPrimed) {
        int hash = seed ^ xPrimed ^ yPrimed ^ zPrimed;
        hash *= 0x27d4eb2d;
        return hash;
    }

    // ==================== Value Coordinate Functions ====================

    public static float ValCoord(int seed, int xPrimed, int yPrimed) {
        int hash = Hash(seed, xPrimed, yPrimed);
        hash *= hash;
        hash ^= hash << 19;
        return hash * (1 / 2147483648.0f);
    }

    public static float ValCoord(int seed, int xPrimed, int yPrimed, int zPrimed) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed);
        hash *= hash;
        hash ^= hash << 19;
        return hash * (1 / 2147483648.0f);
    }

    // ==================== Gradient Coordinate Functions ====================

    public static float GradCoord(int seed, int xPrimed, int yPrimed, float xd, float yd) {
        int hash = Hash(seed, xPrimed, yPrimed);
        hash ^= hash >> 15;
        hash &= 127 << 1;

        float xg = gradient2D(hash);
        float yg = gradient2D(hash | 1);

        return xd * xg + yd * yg;
    }

    public static float GradCoord(int seed, int xPrimed, int yPrimed, int zPrimed, float xd, float yd, float zd) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed);
        hash ^= hash >> 15;
        hash &= 63 << 2;

        float xg = gradient3D(hash);
        float yg = gradient3D(hash | 1);
        float zg = gradient3D(hash | 2);

        return xd * xg + yd * yg + zd * zg;
    }

    // ==================== [EXT] 4D Lattice Helpers ====================

    /**
     * [EXT] Hashes a primed 4D lattice point, in the same style as the 2D and 3D overloads.
     *
     * <p>Like those overloads, the low bits of the result depend only on the low bits of the
     * coordinates. Pass the result through {@link #mixHash(int)} before taking a table index
     * from its low bits.
     *
     * @param seed    the seed
     * @param xPrimed x cell index multiplied by {@link #PrimeX}
     * @param yPrimed y cell index multiplied by {@link #PrimeY}
     * @param zPrimed z cell index multiplied by {@link #PrimeZ}
     * @param wPrimed w cell index multiplied by {@link #PrimeW}
     * @return the hash
     */
    public static int Hash(int seed, int xPrimed, int yPrimed, int zPrimed, int wPrimed) {
        int hash = seed ^ xPrimed ^ yPrimed ^ zPrimed ^ wPrimed;
        hash *= 0x27d4eb2d;
        return hash;
    }

    /**
     * [EXT] Avalanches every input bit into every output bit (the MurmurHash3 finalizer).
     *
     * @param hash the value to mix
     * @return the mixed value
     */
    public static int mixHash(int hash) {
        hash ^= hash >>> 16;
        hash *= 0x85ebca6b;
        hash ^= hash >>> 13;
        hash *= 0xc2b2ae35;
        return hash ^ (hash >>> 16);
    }

    /**
     * [EXT] Pseudo-random lattice value in [-1, 1) for a primed 4D lattice point.
     *
     * @param seed    the seed
     * @param xPrimed x cell index multiplied by {@link #PrimeX}
     * @param yPrimed y cell index multiplied by {@link #PrimeY}
     * @param zPrimed z cell index multiplied by {@link #PrimeZ}
     * @param wPrimed w cell index multiplied by {@link #PrimeW}
     * @return the lattice value
     */
    public static float ValCoord(int seed, int xPrimed, int yPrimed, int zPrimed, int wPrimed) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed, wPrimed);
        hash *= hash;
        hash ^= hash << 19;
        return hash * (1 / 2147483648.0f);
    }

    /**
     * [EXT] Dot product of a hashed 4D gradient with an offset from the lattice point.
     *
     * <p>The gradient is one of the 32 vectors of {@link NoiseGradients#gradient4D(int)}: three
     * components of magnitude 1 and one zero component.
     *
     * @param seed    the seed
     * @param xPrimed x cell index multiplied by {@link #PrimeX}
     * @param yPrimed y cell index multiplied by {@link #PrimeY}
     * @param zPrimed z cell index multiplied by {@link #PrimeZ}
     * @param wPrimed w cell index multiplied by {@link #PrimeW}
     * @param xd      x offset of the sample from the lattice point
     * @param yd      y offset of the sample from the lattice point
     * @param zd      z offset of the sample from the lattice point
     * @param wd      w offset of the sample from the lattice point
     * @return the dot product
     */
    public static float GradCoord(int seed, int xPrimed, int yPrimed, int zPrimed, int wPrimed,
                                  float xd, float yd, float zd, float wd) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed, wPrimed);
        hash ^= hash >> 15;
        hash &= 31 << 2;

        return xd * gradient4D(hash) + yd * gradient4D(hash | 1)
                + zd * gradient4D(hash | 2) + wd * gradient4D(hash | 3);
    }

    /**
     * [EXT] Reads one component from the table of 256 unit-length 4D random vectors.
     *
     * <p>Index the table like {@link NoiseGradients#randomVector3D(int)}: {@code idx = hash & (255 << 2)},
     * then components {@code idx}, {@code idx | 1}, {@code idx | 2} and {@code idx | 3}. The table is
     * built when the class loads, using integer hashing and {@link StrictMath#sqrt(double)}, so it is
     * identical on every JVM.
     *
     * <p>Every axis is treated alike. The 256 vectors are the orbits of 8 random unit vectors under
     * the 4 cyclic coordinate shifts, 4 sign patterns and negation. The vectors therefore
     * sum to zero, each axis has the same mean square (1/4), and no two axes are correlated.
     * A table of 256 independent random vectors has a sampling error of about 10% in these
     * moments, so warps and jitter built on it would be noticeably weaker along some axes.
     *
     * @param index component index in {@code [0, 1024)}
     * @return the component
     */
    public static float randomVector4D(int index) {
        return RandVecs4D[index];
    }

    private static final float[] RandVecs4D = buildRandomVectors4D();

    private static float[] buildRandomVectors4D() {
        float[] table = new float[256 * 4];
        double[] v = new double[4];
        int counter = 0;
        int base = 0;
        while (base < 8) {
            double lengthSq = 0;
            for (int i = 0; i < 4; i++) {
                // An int times 2^-31 is exact, giving a uniform point in the cube [-1, 1)^4.
                v[i] = mixHash(0x9e3779b9 * ++counter) * 0x1p-31;
                lengthSq += v[i] * v[i];
            }
            // Rejection sampling inside the unit ball gives uniformly distributed directions.
            if (lengthSq > 1 || lengthSq < 0.0625) continue;
            double inverseLength = 1 / StrictMath.sqrt(lengthSq);
            for (int pattern = 0; pattern < 4; pattern++) {
                for (int shift = 0; shift < 4; shift++) {
                    int k = base * 16 + pattern * 4 + shift;
                    for (int i = 0; i < 4; i++) {
                        // Sign patterns ++++, +-+-, ++--, +--+: averaging over them cancels every
                        // cross term v_i v_j, and the cyclic shifts equalize the squares.
                        double sign = (Integer.bitCount(i & pattern) & 1) == 0 ? 1 : -1;
                        double component = sign * v[(i + shift) & 3] * inverseLength;
                        table[k * 4 + i] = (float) component;
                        table[(k + 128) * 4 + i] = (float) -component;
                    }
                }
            }
            base++;
        }
        return table;
    }
}
