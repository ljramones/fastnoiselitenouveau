package com.cognitivedynamics.noisegen.derivatives;

import static com.cognitivedynamics.noisegen.NoiseGradients.gradient2D;
import static com.cognitivedynamics.noisegen.NoiseGradients.gradient3D;
import static com.cognitivedynamics.noisegen.NoiseUtils.Hash;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeX;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeY;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeZ;
import static com.cognitivedynamics.noisegen.NoiseUtils.floorCell;
import static com.cognitivedynamics.noisegen.NoiseUtils.roundLattice;

/**
 * Value-and-gradient kernels for OpenSimplex2 and OpenSimplex2S.
 *
 * <p>Each kernel takes the same lattice-space input as the matching
 * {@code SimplexNoiseGen} method, which is after frequency scaling and the 2D skew or 3D
 * rotation. It returns the same value bit for bit, because it repeats the generator's float
 * operations in the same order. It also writes the partial derivatives with respect to that
 * input into {@code g[go]}, {@code g[go + 1]} and, in 3D, {@code g[go + 2]}.
 *
 * <p>Every simplex contribution has the form {@code A^4 (grad . d)}, where {@code d} is the
 * input minus a lattice point and {@code A = r^2 - |d|^2}. The generators compute {@code A}
 * incrementally, but it always equals that expression, so the gradient of one contribution is
 * {@code A^3 (A grad - 8 (grad . d) d)}.
 */
final class SimplexGradientKernels {

    private static final float SQRT3 = 1.7320508075688772935274463415059f;
    private static final float G2 = (3 - SQRT3) / 6;

    private SimplexGradientKernels() {
    }

    // ==================== Shared contribution helpers ====================

    /** Adds one 2D falloff contribution's gradient to {@code g} and returns its value. */
    private static float contribution2D(int seed, int xPrimed, int yPrimed, float a, float xd, float yd,
                                        float[] g, int go) {
        int hash = Hash(seed, xPrimed, yPrimed);
        hash ^= hash >> 15;
        hash &= 127 << 1;
        float xg = gradient2D(hash);
        float yg = gradient2D(hash | 1);
        float dot = xd * xg + yd * yg;
        float a3 = a * a * a;
        float a4 = a3 * a;
        float k = -8 * a3 * dot;
        g[go] += a4 * xg + k * xd;
        g[go + 1] += a4 * yg + k * yd;
        return (a * a) * (a * a) * dot;
    }

    /** Adds one 3D falloff contribution's gradient to {@code g} and returns its value. */
    private static float contribution3D(int seed, int xPrimed, int yPrimed, int zPrimed, float a,
                                        float xd, float yd, float zd, float[] g, int go) {
        int hash = Hash(seed, xPrimed, yPrimed, zPrimed);
        hash ^= hash >> 15;
        hash &= 63 << 2;
        float xg = gradient3D(hash);
        float yg = gradient3D(hash | 1);
        float zg = gradient3D(hash | 2);
        float dot = xd * xg + yd * yg + zd * zg;
        float a3 = a * a * a;
        float a4 = a3 * a;
        float k = -8 * a3 * dot;
        g[go] += a4 * xg + k * xd;
        g[go + 1] += a4 * yg + k * yd;
        g[go + 2] += a4 * zg + k * zd;
        return (a * a) * (a * a) * dot;
    }

    /**
     * Converts a gradient with respect to the unskewed offset {@code (x0, y0)} into one with
     * respect to the skewed input, where {@code x0 = xi - (xi + yi) G2}, and scales it.
     */
    private static void unskewGradient(float[] g, int go, float scale) {
        float gx0 = g[go];
        float gy0 = g[go + 1];
        float shared = (gx0 + gy0) * G2;
        g[go] = (gx0 - shared) * scale;
        g[go + 1] = (gy0 - shared) * scale;
    }

    // ==================== 2D OpenSimplex2 ====================

    /** OpenSimplex2 2D at a skewed lattice coordinate. */
    static float openSimplex2(int seed, double x, double y, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int i = (int) cellX;
        int j = (int) cellY;
        float xi = (float) (x - cellX);
        float yi = (float) (y - cellY);

        float t = (xi + yi) * G2;
        float x0 = xi - t;
        float y0 = yi - t;

        i *= PrimeX;
        j *= PrimeY;

        g[go] = 0;
        g[go + 1] = 0;
        float n0;
        float n1;
        float n2;

        float a = 0.5f - x0 * x0 - y0 * y0;
        if (a <= 0) n0 = 0;
        else n0 = contribution2D(seed, i, j, a, x0, y0, g, go);

        float c = (float) (2 * (1 - 2 * G2) * (1 / G2 - 2)) * t + ((float) (-2 * (1 - 2 * G2) * (1 - 2 * G2)) + a);
        if (c <= 0) n2 = 0;
        else {
            float x2 = x0 + (2 * G2 - 1);
            float y2 = y0 + (2 * G2 - 1);
            n2 = contribution2D(seed, i + PrimeX, j + PrimeY, c, x2, y2, g, go);
        }

        if (y0 > x0) {
            float x1 = x0 + G2;
            float y1 = y0 + (G2 - 1);
            float b = 0.5f - x1 * x1 - y1 * y1;
            if (b <= 0) n1 = 0;
            else n1 = contribution2D(seed, i, j + PrimeY, b, x1, y1, g, go);
        } else {
            float x1 = x0 + (G2 - 1);
            float y1 = y0 + G2;
            float b = 0.5f - x1 * x1 - y1 * y1;
            if (b <= 0) n1 = 0;
            else n1 = contribution2D(seed, i + PrimeX, j, b, x1, y1, g, go);
        }

        unskewGradient(g, go, 99.83685446303647f);
        return (n0 + n1 + n2) * 99.83685446303647f;
    }

    // ==================== 3D OpenSimplex2 ====================

    /** OpenSimplex2 3D at a rotated lattice coordinate. */
    static float openSimplex2(int seed, double x, double y, double z, float[] g, int go) {
        long cellX = roundLattice(x);
        long cellY = roundLattice(y);
        long cellZ = roundLattice(z);
        int i = (int) cellX;
        int j = (int) cellY;
        int k = (int) cellZ;
        float x0 = (float) (x - cellX);
        float y0 = (float) (y - cellY);
        float z0 = (float) (z - cellZ);

        int xNSign = (int) (-1.0f - x0) | 1;
        int yNSign = (int) (-1.0f - y0) | 1;
        int zNSign = (int) (-1.0f - z0) | 1;

        float ax0 = xNSign * -x0;
        float ay0 = yNSign * -y0;
        float az0 = zNSign * -z0;

        i *= PrimeX;
        j *= PrimeY;
        k *= PrimeZ;

        g[go] = 0;
        g[go + 1] = 0;
        g[go + 2] = 0;
        float value = 0;
        float a = (0.6f - x0 * x0) - (y0 * y0 + z0 * z0);

        for (int l = 0; ; l++) {
            if (a > 0) {
                value += contribution3D(seed, i, j, k, a, x0, y0, z0, g, go);
            }

            if (ax0 >= ay0 && ax0 >= az0) {
                float b = a + ax0 + ax0;
                if (b > 1) {
                    b -= 1;
                    value += contribution3D(seed, i - xNSign * PrimeX, j, k, b, x0 + xNSign, y0, z0, g, go);
                }
            } else if (ay0 > ax0 && ay0 >= az0) {
                float b = a + ay0 + ay0;
                if (b > 1) {
                    b -= 1;
                    value += contribution3D(seed, i, j - yNSign * PrimeY, k, b, x0, y0 + yNSign, z0, g, go);
                }
            } else {
                float b = a + az0 + az0;
                if (b > 1) {
                    b -= 1;
                    value += contribution3D(seed, i, j, k - zNSign * PrimeZ, b, x0, y0, z0 + zNSign, g, go);
                }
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

            seed = ~seed;
        }

        g[go] *= 32.69428253173828125f;
        g[go + 1] *= 32.69428253173828125f;
        g[go + 2] *= 32.69428253173828125f;
        return value * 32.69428253173828125f;
    }

    // ==================== 2D OpenSimplex2S ====================

    /** OpenSimplex2S 2D at a skewed lattice coordinate. */
    static float openSimplex2S(int seed, double x, double y, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        int i = (int) cellX;
        int j = (int) cellY;
        float xi = (float) (x - cellX);
        float yi = (float) (y - cellY);

        i *= PrimeX;
        j *= PrimeY;
        int i1 = i + PrimeX;
        int j1 = j + PrimeY;

        float t = (xi + yi) * G2;
        float x0 = xi - t;
        float y0 = yi - t;

        g[go] = 0;
        g[go + 1] = 0;

        float a0 = (2.0f / 3.0f) - x0 * x0 - y0 * y0;
        float value = contribution2D(seed, i, j, a0, x0, y0, g, go);

        float a1 = (float) (2 * (1 - 2 * G2) * (1 / G2 - 2)) * t + ((float) (-2 * (1 - 2 * G2) * (1 - 2 * G2)) + a0);
        float x1 = x0 - (float) (1 - 2 * G2);
        float y1 = y0 - (float) (1 - 2 * G2);
        value += contribution2D(seed, i1, j1, a1, x1, y1, g, go);

        float xmyi = xi - yi;
        if (t > G2) {
            if (xi + xmyi > 1) {
                float x2 = x0 + (float) (3 * G2 - 2);
                float y2 = y0 + (float) (3 * G2 - 1);
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i + (PrimeX << 1), j + PrimeY, a2, x2, y2, g, go);
                }
            } else {
                float x2 = x0 + G2;
                float y2 = y0 + (G2 - 1);
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i, j + PrimeY, a2, x2, y2, g, go);
                }
            }

            if (yi - xmyi > 1) {
                float x3 = x0 + (float) (3 * G2 - 1);
                float y3 = y0 + (float) (3 * G2 - 2);
                float a3 = (2.0f / 3.0f) - x3 * x3 - y3 * y3;
                if (a3 > 0) {
                    value += contribution2D(seed, i + PrimeX, j + (PrimeY << 1), a3, x3, y3, g, go);
                }
            } else {
                float x3 = x0 + (G2 - 1);
                float y3 = y0 + G2;
                float a3 = (2.0f / 3.0f) - x3 * x3 - y3 * y3;
                if (a3 > 0) {
                    value += contribution2D(seed, i + PrimeX, j, a3, x3, y3, g, go);
                }
            }
        } else {
            if (xi + xmyi < 0) {
                float x2 = x0 + (float) (1 - G2);
                float y2 = y0 - G2;
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i - PrimeX, j, a2, x2, y2, g, go);
                }
            } else {
                float x2 = x0 + (G2 - 1);
                float y2 = y0 + G2;
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i + PrimeX, j, a2, x2, y2, g, go);
                }
            }

            if (yi < xmyi) {
                float x2 = x0 - G2;
                float y2 = y0 - (G2 - 1);
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i, j - PrimeY, a2, x2, y2, g, go);
                }
            } else {
                float x2 = x0 + G2;
                float y2 = y0 + (G2 - 1);
                float a2 = (2.0f / 3.0f) - x2 * x2 - y2 * y2;
                if (a2 > 0) {
                    value += contribution2D(seed, i, j + PrimeY, a2, x2, y2, g, go);
                }
            }
        }

        unskewGradient(g, go, 18.24196194486065f);
        return value * 18.24196194486065f;
    }

    // ==================== 3D OpenSimplex2S ====================

    /** OpenSimplex2S 3D at a rotated lattice coordinate. */
    static float openSimplex2S(int seed, double x, double y, double z, float[] g, int go) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        int i = (int) cellX;
        int j = (int) cellY;
        int k = (int) cellZ;
        float xi = (float) (x - cellX);
        float yi = (float) (y - cellY);
        float zi = (float) (z - cellZ);

        i *= PrimeX;
        j *= PrimeY;
        k *= PrimeZ;
        int seed2 = seed + 1293373;

        int xNMask = (int) (-0.5f - xi);
        int yNMask = (int) (-0.5f - yi);
        int zNMask = (int) (-0.5f - zi);

        g[go] = 0;
        g[go + 1] = 0;
        g[go + 2] = 0;

        float x0 = xi + xNMask;
        float y0 = yi + yNMask;
        float z0 = zi + zNMask;
        float a0 = 0.75f - x0 * x0 - y0 * y0 - z0 * z0;
        float value = contribution3D(seed,
                i + (xNMask & PrimeX), j + (yNMask & PrimeY), k + (zNMask & PrimeZ), a0, x0, y0, z0, g, go);

        float x1 = xi - 0.5f;
        float y1 = yi - 0.5f;
        float z1 = zi - 0.5f;
        float a1 = 0.75f - x1 * x1 - y1 * y1 - z1 * z1;
        value += contribution3D(seed2,
                i + PrimeX, j + PrimeY, k + PrimeZ, a1, x1, y1, z1, g, go);

        float xAFlipMask0 = ((xNMask | 1) << 1) * x1;
        float yAFlipMask0 = ((yNMask | 1) << 1) * y1;
        float zAFlipMask0 = ((zNMask | 1) << 1) * z1;
        float xAFlipMask1 = (-2 - (xNMask << 2)) * x1 - 1.0f;
        float yAFlipMask1 = (-2 - (yNMask << 2)) * y1 - 1.0f;
        float zAFlipMask1 = (-2 - (zNMask << 2)) * z1 - 1.0f;

        boolean skip5 = false;
        float a2 = xAFlipMask0 + a0;
        if (a2 > 0) {
            float x2 = x0 - (xNMask | 1);
            value += contribution3D(seed,
                    i + (~xNMask & PrimeX), j + (yNMask & PrimeY), k + (zNMask & PrimeZ), a2, x2, y0, z0, g, go);
        } else {
            float a3 = yAFlipMask0 + zAFlipMask0 + a0;
            if (a3 > 0) {
                float y3 = y0 - (yNMask | 1);
                float z3 = z0 - (zNMask | 1);
                value += contribution3D(seed,
                        i + (xNMask & PrimeX), j + (~yNMask & PrimeY), k + (~zNMask & PrimeZ), a3, x0, y3, z3, g, go);
            }

            float a4 = xAFlipMask1 + a1;
            if (a4 > 0) {
                float x4 = (xNMask | 1) + x1;
                value += contribution3D(seed2,
                        i + (xNMask & (PrimeX * 2)), j + PrimeY, k + PrimeZ, a4, x4, y1, z1, g, go);
                skip5 = true;
            }
        }

        boolean skip9 = false;
        float a6 = yAFlipMask0 + a0;
        if (a6 > 0) {
            float y6 = y0 - (yNMask | 1);
            value += contribution3D(seed,
                    i + (xNMask & PrimeX), j + (~yNMask & PrimeY), k + (zNMask & PrimeZ), a6, x0, y6, z0, g, go);
        } else {
            float a7 = xAFlipMask0 + zAFlipMask0 + a0;
            if (a7 > 0) {
                float x7 = x0 - (xNMask | 1);
                float z7 = z0 - (zNMask | 1);
                value += contribution3D(seed,
                        i + (~xNMask & PrimeX), j + (yNMask & PrimeY), k + (~zNMask & PrimeZ), a7, x7, y0, z7, g, go);
            }

            float a8 = yAFlipMask1 + a1;
            if (a8 > 0) {
                float y8 = (yNMask | 1) + y1;
                value += contribution3D(seed2,
                        i + PrimeX, j + (yNMask & (PrimeY << 1)), k + PrimeZ, a8, x1, y8, z1, g, go);
                skip9 = true;
            }
        }

        boolean skipD = false;
        float aA = zAFlipMask0 + a0;
        if (aA > 0) {
            float zA = z0 - (zNMask | 1);
            value += contribution3D(seed,
                    i + (xNMask & PrimeX), j + (yNMask & PrimeY), k + (~zNMask & PrimeZ), aA, x0, y0, zA, g, go);
        } else {
            float aB = xAFlipMask0 + yAFlipMask0 + a0;
            if (aB > 0) {
                float xB = x0 - (xNMask | 1);
                float yB = y0 - (yNMask | 1);
                value += contribution3D(seed,
                        i + (~xNMask & PrimeX), j + (~yNMask & PrimeY), k + (zNMask & PrimeZ), aB, xB, yB, z0, g, go);
            }

            float aC = zAFlipMask1 + a1;
            if (aC > 0) {
                float zC = (zNMask | 1) + z1;
                value += contribution3D(seed2,
                        i + PrimeX, j + PrimeY, k + (zNMask & (PrimeZ << 1)), aC, x1, y1, zC, g, go);
                skipD = true;
            }
        }

        if (!skip5) {
            float a5 = yAFlipMask1 + zAFlipMask1 + a1;
            if (a5 > 0) {
                float y5 = (yNMask | 1) + y1;
                float z5 = (zNMask | 1) + z1;
                value += contribution3D(seed2,
                        i + PrimeX, j + (yNMask & (PrimeY << 1)), k + (zNMask & (PrimeZ << 1)), a5, x1, y5, z5, g, go);
            }
        }

        if (!skip9) {
            float a9 = xAFlipMask1 + zAFlipMask1 + a1;
            if (a9 > 0) {
                float x9 = (xNMask | 1) + x1;
                float z9 = (zNMask | 1) + z1;
                value += contribution3D(seed2,
                        i + (xNMask & (PrimeX * 2)), j + PrimeY, k + (zNMask & (PrimeZ << 1)), a9, x9, y1, z9, g, go);
            }
        }

        if (!skipD) {
            float aD = xAFlipMask1 + yAFlipMask1 + a1;
            if (aD > 0) {
                float xD = (xNMask | 1) + x1;
                float yD = (yNMask | 1) + y1;
                value += contribution3D(seed2,
                        i + (xNMask & (PrimeX << 1)), j + (yNMask & (PrimeY << 1)), k + PrimeZ, aD, xD, yD, z1, g, go);
            }
        }

        g[go] *= 9.046026385208288f;
        g[go + 1] *= 9.046026385208288f;
        g[go + 2] *= 9.046026385208288f;
        return value * 9.046026385208288f;
    }
}
