package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;

import static com.cognitivedynamics.noisegen.NoiseUtils.Lerp;
import static com.cognitivedynamics.noisegen.NoiseUtils.PingPong;

/**
 * Analytic value and world-space gradient of a {@code FastNoiseLite} configuration.
 *
 * <p>This class repeats the facade's sampling pipeline: frequency scaling, the 2D OpenSimplex
 * skew or the 3D rotation, then either one generator call or {@code FractalProcessor}'s octave
 * loop. Each step repeats the original arithmetic, so the value matches {@code GetNoise} bit
 * for bit. The gradient follows the same steps with the chain rule:
 * <ul>
 *   <li>Frequency, skew and rotation are linear maps {@code u = J p}, so the world gradient is
 *       {@code frequency * J^T} times the lattice gradient.</li>
 *   <li>Octave {@code i} samples the lattice point times {@code lacunarity^i}, so its gradient is
 *       scaled by the same factor.</li>
 *   <li>Fractal weighting differentiates every operation of {@code FractalProcessor}, including
 *       the amplitude that weighted strength makes depend on earlier octaves.</li>
 * </ul>
 *
 * <p>Gradients accumulate in double precision and are rounded to float at the end.
 */
final class AnalyticSampler {

    /** {@code (sqrt(3) - 1) / 2}: the 2D skew adds this times {@code x + y} to each axis. */
    private static final double F2 = (Math.sqrt(3.0) - 1) * 0.5;
    /** Constants of the ImproveXYPlanes and ImproveXZPlanes rotations in the facade. */
    private static final double R3_SKEW = -0.211324865405187;
    private static final double R3_SCALE = 0.577350269189626;

    private AnalyticSampler() {
    }

    /** Same check and message as the facade's lattice range check. */
    static void checkCellRange(double coordinate) {
        if (!(coordinate >= -0x1p63 && coordinate < 0x1p63)) {
            throw new IllegalArgumentException("Cell coordinate outside the signed 64-bit range: " + coordinate);
        }
    }

    // ==================== World-space entry points ====================

    /**
     * Samples the 2D field at world coordinates. Writes {@code d/dx} and {@code d/dy} to
     * {@code g[go]} and {@code g[go + 1]} and returns the value.
     */
    static float sample2D(GradientSettings s, double x, double y, float[] g, int go) {
        double frequency = s.frequency;
        x *= frequency;
        y *= frequency;
        checkCellRange(x);
        checkCellRange(y);

        boolean skew = s.skews2D();
        if (skew) {
            double t = SimplexNoiseGen.skew2D(x, y);
            x += t;
            y += t;
        }

        float value = s.fractal
                ? fractal(s, 2, x, y, 0, g, go)
                : single2D(s, s.seed, x, y, g, go);

        double gx = g[go];
        double gy = g[go + 1];
        if (skew) {
            double shared = (gx + gy) * F2;
            gx += shared;
            gy += shared;
        }
        g[go] = (float) (gx * frequency);
        g[go + 1] = (float) (gy * frequency);
        return value;
    }

    /**
     * Samples the 3D field at world coordinates. Writes the three partial derivatives to
     * {@code g[go..go + 2]} and returns the value.
     */
    static float sample3D(GradientSettings s, double x, double y, double z, float[] g, int go) {
        double frequency = s.frequency;
        x *= frequency;
        y *= frequency;
        z *= frequency;
        checkCellRange(x);
        checkCellRange(y);
        checkCellRange(z);

        switch (s.transform3D) {
            case GradientSettings.TRANSFORM_XY: {
                double xy = x + y;
                double s2 = xy * -0.211324865405187;
                z *= 0.577350269189626;
                x += s2 - z;
                y = y + s2 - z;
                z += xy * 0.577350269189626;
            }
            break;
            case GradientSettings.TRANSFORM_XZ: {
                double xz = x + z;
                double s2 = xz * -0.211324865405187;
                y *= 0.577350269189626;
                x += s2 - y;
                z += s2 - y;
                y += xz * 0.577350269189626;
            }
            break;
            case GradientSettings.TRANSFORM_DEFAULT: {
                double r = SimplexNoiseGen.rotation3D(x, y, z);
                x = r - x;
                y = r - y;
                z = r - z;
            }
            break;
            default:
                break;
        }

        float value = s.fractal
                ? fractal(s, 3, x, y, z, g, go)
                : single3D(s, s.seed, x, y, z, g, go);

        double gx = g[go];
        double gy = g[go + 1];
        double gz = g[go + 2];
        double wx;
        double wy;
        double wz;
        switch (s.transform3D) {
            case GradientSettings.TRANSFORM_XY -> {
                // X = x + k(x+y) - r z, Y = y + k(x+y) - r z, Z = r(x+y+z)
                double k = R3_SKEW * (gx + gy);
                double rz = R3_SCALE * gz;
                wx = gx + k + rz;
                wy = gy + k + rz;
                wz = R3_SCALE * (gz - gx - gy);
            }
            case GradientSettings.TRANSFORM_XZ -> {
                // X = x + k(x+z) - r y, Y = r(x+y+z), Z = z + k(x+z) - r y
                double k = R3_SKEW * (gx + gz);
                double ry = R3_SCALE * gy;
                wx = gx + k + ry;
                wz = gz + k + ry;
                wy = R3_SCALE * (gy - gx - gz);
            }
            case GradientSettings.TRANSFORM_DEFAULT -> {
                // X = (2/3)(x+y+z) - x, and likewise for Y and Z
                double shared = (gx + gy + gz) * (2.0 / 3.0);
                wx = shared - gx;
                wy = shared - gy;
                wz = shared - gz;
            }
            default -> {
                wx = gx;
                wy = gy;
                wz = gz;
            }
        }
        g[go] = (float) (wx * frequency);
        g[go + 1] = (float) (wy * frequency);
        g[go + 2] = (float) (wz * frequency);
        return value;
    }

    // ==================== Single generator call ====================

    static float single2D(GradientSettings s, int seed, double x, double y, float[] g, int go) {
        return switch (s.noiseType) {
            case OpenSimplex2 -> SimplexGradientKernels.openSimplex2(seed, x, y, g, go);
            case OpenSimplex2S -> SimplexGradientKernels.openSimplex2S(seed, x, y, g, go);
            case Cellular -> CellularGradientKernels.cellular(seed, x, y,
                    s.cellularDistance, s.cellularReturn, s.cellularJitter, g, go);
            case Perlin -> LatticeGradientKernels.perlin(seed, x, y, g, go);
            case ValueCubic -> LatticeGradientKernels.valueCubic(seed, x, y, g, go);
            case Value -> LatticeGradientKernels.value(seed, x, y, g, go);
            default -> throw new IllegalStateException("No analytic kernel for " + s.noiseType);
        };
    }

    static float single3D(GradientSettings s, int seed, double x, double y, double z, float[] g, int go) {
        return switch (s.noiseType) {
            case OpenSimplex2 -> SimplexGradientKernels.openSimplex2(seed, x, y, z, g, go);
            case OpenSimplex2S -> SimplexGradientKernels.openSimplex2S(seed, x, y, z, g, go);
            case Cellular -> CellularGradientKernels.cellular(seed, x, y, z,
                    s.cellularDistance, s.cellularReturn, s.cellularJitter, g, go);
            case Perlin -> LatticeGradientKernels.perlin(seed, x, y, z, g, go);
            case ValueCubic -> LatticeGradientKernels.valueCubic(seed, x, y, z, g, go);
            case Value -> LatticeGradientKernels.value(seed, x, y, z, g, go);
            default -> throw new IllegalStateException("No analytic kernel for " + s.noiseType);
        };
    }

    // ==================== Fractals ====================

    private static float octave(GradientSettings s, int dimensions, int seed,
                                double x, double y, double z, double scale, float[] g, int go) {
        return dimensions == 2
                ? single2D(s, seed, x * scale, y * scale, g, go)
                : single3D(s, seed, x * scale, y * scale, z * scale, g, go);
    }

    /**
     * Repeats {@code FractalProcessor.accumulate} and differentiates it. Input and gradient are
     * in lattice space, after the skew or rotation.
     *
     * <p>Where the processor is not differentiable, the result is a one-sided derivative:
     * <ul>
     *   <li>Ridged and Billow use {@code |n|}. At {@code n = 0} the slope of {@code |n|} is taken
     *       as {@code +1}, the derivative from the positive side.</li>
     *   <li>PingPong folds its argument {@code t} at every whole number. At a fold the slope is
     *       the one for {@code t} slightly larger, which is the branch {@code PingPong(t)}
     *       itself takes there.</li>
     *   <li>2D FBm clamps the weight with {@code min(n + 1, 2)}, and HybridMulti clamps the
     *       running weight with {@code min(w, 1)}. Exactly at the clamp the unclamped slope is
     *       kept, because {@code Math.min} returns the unclamped operand on a tie.</li>
     * </ul>
     */
    private static float fractal(GradientSettings s, int dimensions,
                                 double x, double y, double z, float[] g, int go) {
        int seed = s.seed;
        int octaves = s.octaves;
        boolean three = dimensions == 3;

        if (s.fractalType == FractalType.HybridMulti) {
            float sum = octave(s, dimensions, seed++, x, y, z, 1, g, go) + 1;
            double sx = g[go];
            double sy = g[go + 1];
            double sz = three ? g[go + 2] : 0;
            float weight = sum;
            double wx = sx;
            double wy = sy;
            double wz = sz;
            float amplitude = s.gain;
            double scale = s.lacunarity;
            for (int i = 1; i < octaves; i++) {
                if (!(weight <= 1f)) {
                    wx = 0;
                    wy = 0;
                    wz = 0;
                }
                weight = Math.min(weight, 1f);
                float noise = octave(s, dimensions, seed++, x, y, z, scale, g, go);
                float signal = (noise + 1) * amplitude;
                double k = scale * amplitude;
                double qx = g[go] * k;
                double qy = g[go + 1] * k;
                double qz = three ? g[go + 2] * k : 0;

                sum += weight * signal;
                sx += wx * signal + weight * qx;
                sy += wy * signal + weight * qy;
                sz += wz * signal + weight * qz;

                wx = wx * signal + weight * qx;
                wy = wy * signal + weight * qy;
                wz = wz * signal + weight * qz;
                weight *= signal;

                amplitude *= s.gain;
                scale *= s.lacunarity;
            }
            float bounding = s.bounding;
            g[go] = (float) (sx * bounding);
            g[go + 1] = (float) (sy * bounding);
            if (three) g[go + 2] = (float) (sz * bounding);
            return sum * bounding - 1;
        }

        float sum = 0;
        double sx = 0;
        double sy = 0;
        double sz = 0;
        float amplitude = s.bounding;
        // Gradient of the amplitude, which weighted strength makes depend on earlier octaves.
        double ax = 0;
        double ay = 0;
        double az = 0;
        double scale = 1;
        for (int i = 0; i < octaves; i++) {
            float value = octave(s, dimensions, seed++, x, y, z, scale, g, go);
            double nx = g[go] * scale;
            double ny = g[go + 1] * scale;
            double nz = three ? g[go + 2] * scale : 0;

            float weight;
            // d(weight)/d(noise) and d(octave value)/d(noise).
            double weightSlope;
            double valueSlope;
            switch (s.fractalType) {
                case FBm -> {
                    if (three) {
                        weight = (value + 1) * 0.5f;
                        weightSlope = 0.5;
                    } else {
                        float shifted = value + 1;
                        weight = Math.min(shifted, 2) * 0.5f;
                        weightSlope = shifted <= 2 ? 0.5 : 0;
                    }
                    valueSlope = 1;
                }
                case Ridged -> {
                    double sign = value < 0 ? -1 : 1;
                    weight = 1 - Math.abs(value);
                    value = 1 - 2 * Math.abs(value);
                    weightSlope = -sign;
                    valueSlope = -2 * sign;
                }
                case PingPong -> {
                    float t = (value + 1) * s.pingPongStrength;
                    float folded = t - (int) (t * 0.5f) * 2;
                    weight = PingPong(t);
                    value = (weight - 0.5f) * 2;
                    weightSlope = (folded < 1 ? 1.0 : -1.0) * s.pingPongStrength;
                    valueSlope = 2 * weightSlope;
                }
                case Billow -> {
                    double sign = value < 0 ? -1 : 1;
                    weight = Math.abs(value);
                    value = weight * 2 - 1;
                    weightSlope = sign;
                    valueSlope = 2 * sign;
                }
                default -> throw new IllegalArgumentException("Unsupported fractal type " + s.fractalType);
            }

            sum += value * amplitude;
            sx += valueSlope * nx * amplitude + value * ax;
            sy += valueSlope * ny * amplitude + value * ay;
            sz += valueSlope * nz * amplitude + value * az;

            float lerp = Lerp(1, weight, s.weightedStrength);
            double lerpSlope = s.weightedStrength * weightSlope * amplitude;
            ax = ax * lerp + lerpSlope * nx;
            ay = ay * lerp + lerpSlope * ny;
            az = az * lerp + lerpSlope * nz;
            amplitude *= lerp;
            amplitude *= s.gain;
            ax *= s.gain;
            ay *= s.gain;
            az *= s.gain;
            scale *= s.lacunarity;
        }
        g[go] = (float) sx;
        g[go + 1] = (float) sy;
        if (three) g[go + 2] = (float) sz;
        return sum;
    }
}
