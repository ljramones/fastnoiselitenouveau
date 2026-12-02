package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;

import static com.cognitivedynamics.noisegen.NoiseGradients.*;
import static com.cognitivedynamics.noisegen.NoiseUtils.*;

/**
 * Unit-frequency OpenSimplex2 values and gradients. The 2D implementation
 * differentiates the simplex kernel analytically. The 3D implementation
 * uses central differences of the same field as FastNoiseLite.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 *
 * @deprecated Use {@link NoiseDerivatives}, which has analytic gradients for every noise type,
 *     fractal and 3D rotation, and returns values equal to {@code GetNoise} bit for bit. This
 *     class keeps its earlier outputs: its 2D value can differ from {@code GetNoise} in the
 *     last few bits, and its 3D gradient uses central differences. For the equivalent of
 *     {@code evaluate2D(seed, x, y)}, configure a {@link FastNoiseLite} with that seed and
 *     frequency 1 and call {@link NoiseDerivatives#getNoiseWithGradient2D(double, double, float[], int)}.
 */
@Deprecated(since = "1.3.0")
public class SimplexDerivatives {

    private final FastNoiseLite field;
    private static final float G2 = (3.0f - (float) Math.sqrt(3.0)) / 6.0f;

    public SimplexDerivatives(int seed) {
        field = new FastNoiseLite(seed);
        field.SetFrequency(1);
    }

    /**
     * Evaluate 2D simplex noise with analytical derivatives.
     *
     * @param seed Noise seed
     * @param x X coordinate
     * @param y Y coordinate
     * @return NoiseWithGradient2D containing value and partial derivatives
     */
    public NoiseDerivatives.NoiseWithGradient2D evaluate2D(int seed, float x, float y) {
        return evaluate2D(seed, x, y, 99.83685446303647f);
    }

    NoiseDerivatives.NoiseWithGradient2D evaluate2D(int seed, double x, double y, float scale) {
        double skew = SimplexNoiseGen.skew2D(x, y);
        double sx = x + skew;
        double sy = y + skew;
        long cellX = floorCell(sx);
        long cellY = floorCell(sy);
        int i = (int) cellX, j = (int) cellY;
        float fx = (float) (sx - cellX), fy = (float) (sy - cellY);
        float unskew = (fx + fy) * G2;
        float x0 = fx - unskew, y0 = fy - unskew;

        // Determine which simplex we're in
        int i1, j1;
        if (x0 > y0) {
            i1 = 1;
            j1 = 0;
        } else {
            i1 = 0;
            j1 = 1;
        }

        // Offsets for other corners
        float x1 = x0 - i1 + G2;
        float y1 = y0 - j1 + G2;
        float x2 = x0 - 1.0f + 2.0f * G2;
        float y2 = y0 - 1.0f + 2.0f * G2;

        // Calculate contributions and derivatives from each corner
        float value = 0f;
        float dx = 0f;
        float dy = 0f;

        // Corner 0
        float t0 = 0.5f - x0 * x0 - y0 * y0;
        if (t0 > 0) {
            int gi0 = gradientIndex2D(seed, i, j);
            float gx0 = gradient2D(gi0);
            float gy0 = gradient2D(gi0 + 1);

            float t02 = t0 * t0;
            float t04 = t02 * t02;
            float gdot0 = gx0 * x0 + gy0 * y0;

            value += t04 * gdot0;

            // Derivative contribution
            // d/dx[t^4 * (g.x)] = 4*t^3 * dt/dx * (g.x) + t^4 * g.x
            // dt/dx = -2*x0, so d/dx = t^3 * (-8*x0*(g.x) + t*g.x) = t^3 * (g.x*(t - 8*x0*x0) - 8*x0*y0*g.y)
            // Simplified: derivative = t^3 * (g - 8 * (g.x) * x)
            float t03 = t02 * t0;
            dx += t03 * (-8.0f * x0 * gdot0 + t0 * gx0);
            dy += t03 * (-8.0f * y0 * gdot0 + t0 * gy0);
        }

        // Corner 1
        float t1 = 0.5f - x1 * x1 - y1 * y1;
        if (t1 > 0) {
            int gi1 = gradientIndex2D(seed, i + i1, j + j1);
            float gx1 = gradient2D(gi1);
            float gy1 = gradient2D(gi1 + 1);

            float t12 = t1 * t1;
            float t14 = t12 * t12;
            float gdot1 = gx1 * x1 + gy1 * y1;

            value += t14 * gdot1;

            float t13 = t12 * t1;
            dx += t13 * (-8.0f * x1 * gdot1 + t1 * gx1);
            dy += t13 * (-8.0f * y1 * gdot1 + t1 * gy1);
        }

        // Corner 2
        float t2 = 0.5f - x2 * x2 - y2 * y2;
        if (t2 > 0) {
            int gi2 = gradientIndex2D(seed, i + 1, j + 1);
            float gx2 = gradient2D(gi2);
            float gy2 = gradient2D(gi2 + 1);

            float t22 = t2 * t2;
            float t24 = t22 * t22;
            float gdot2 = gx2 * x2 + gy2 * y2;

            value += t24 * gdot2;

            float t23 = t22 * t2;
            dx += t23 * (-8.0f * x2 * gdot2 + t2 * gx2);
            dy += t23 * (-8.0f * y2 * gdot2 + t2 * gy2);
        }

        // Scale to [-1, 1] range (approximate)
        return new NoiseDerivatives.NoiseWithGradient2D(
            value * scale,
            dx * scale,
            dy * scale
        );
    }

    /**
     * Evaluate unit-frequency OpenSimplex2 in 3D with central differences.
     *
     * @param seed Noise seed
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return NoiseWithGradient3D containing value and partial derivatives
     */
    public NoiseDerivatives.NoiseWithGradient3D evaluate3D(int seed, float x, float y, float z) {
        float value = field.getNoiseWithSeed(seed, x, y, z);
        float dx = centralDifference(x, 0.001, v -> field.getNoiseWithSeed(seed, v, y, z));
        float dy = centralDifference(y, 0.001, v -> field.getNoiseWithSeed(seed, x, v, z));
        float dz = centralDifference(z, 0.001, v -> field.getNoiseWithSeed(seed, x, y, v));
        return new NoiseDerivatives.NoiseWithGradient3D(value, dx, dy, dz);
    }

    /**
     * Get gradient index for 2D coordinates.
     * Uses same hashing as NoiseUtils.GradCoord for consistency.
     */
    private int gradientIndex2D(int seed, int x, int y) {
        int hash = seed;
        hash ^= x * PrimeX;
        hash ^= y * PrimeY;
        hash *= 0x27d4eb2d;
        hash ^= hash >> 15;
        // 128 gradients with 2 components each: indices 0, 2, 4, ..., 254
        return hash & (127 << 1);
    }

}
