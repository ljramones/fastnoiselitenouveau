package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;

import static com.cognitivedynamics.noisegen.NoiseGradients.randomVector2D;
import static com.cognitivedynamics.noisegen.NoiseGradients.randomVector3D;
import static com.cognitivedynamics.noisegen.NoiseUtils.FastAbs;
import static com.cognitivedynamics.noisegen.NoiseUtils.FastSqrt;
import static com.cognitivedynamics.noisegen.NoiseUtils.Hash;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeX;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeY;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeZ;
import static com.cognitivedynamics.noisegen.NoiseUtils.roundLattice;

/**
 * Value-and-gradient kernels for cellular noise.
 *
 * <p>The kernels repeat {@code CellularNoiseGen}'s search over the 3x3 (or 3x3x3) neighbourhood
 * and return the same value bit for bit. They also remember the offset vector {@code v} from
 * the sample to the nearest and second-nearest feature points. Each feature point is fixed
 * within a cell, so {@code dv/dx} is minus the identity and the distance derivatives are:
 * <ul>
 *   <li>EuclideanSq {@code |v|^2}: {@code -2v}</li>
 *   <li>Euclidean {@code |v|}: {@code -v/|v|}, and zero at a feature point</li>
 *   <li>Manhattan {@code |v|_1}: {@code -sign(v)}</li>
 *   <li>Hybrid {@code |v|_1 + |v|^2}: {@code -sign(v) - 2v}</li>
 * </ul>
 * where {@code sign(0)} is taken as {@code +1}, the one-sided derivative from the positive side.
 * The return types combine the two distances with the product and quotient rules. The result is
 * piecewise smooth: it has creases where the nearest or second-nearest feature point changes and,
 * for Manhattan and Hybrid, where an offset component crosses zero. CellValue is piecewise
 * constant, so its gradient is zero everywhere except on cell borders, where it is undefined.
 */
final class CellularGradientKernels {

    private CellularGradientKernels() {
    }

    private static float distance(CellularDistanceFunction function, float vx, float vy) {
        return switch (function) {
            case Manhattan -> FastAbs(vx) + FastAbs(vy);
            case Hybrid -> (FastAbs(vx) + FastAbs(vy)) + (vx * vx + vy * vy);
            default -> vx * vx + vy * vy;
        };
    }

    private static float distance(CellularDistanceFunction function, float vx, float vy, float vz) {
        return switch (function) {
            case Manhattan -> FastAbs(vx) + FastAbs(vy) + FastAbs(vz);
            case Hybrid -> (FastAbs(vx) + FastAbs(vy) + FastAbs(vz)) + (vx * vx + vy * vy + vz * vz);
            default -> vx * vx + vy * vy + vz * vz;
        };
    }

    /**
     * Derivative of a distance with respect to the sample coordinate along one axis, given that
     * axis's offset component {@code v} and the final distance {@code d}.
     */
    private static float distanceSlope(CellularDistanceFunction function, float v, float d) {
        return switch (function) {
            case Euclidean -> d > 0 ? -v / d : 0;
            case Manhattan -> v < 0 ? 1 : -1;
            case Hybrid -> (v < 0 ? 1 : -1) - 2 * v;
            default -> -2 * v;
        };
    }

    /**
     * Combines the two distances, and their slopes along one axis, as the return type does.
     */
    private static float returnSlope(CellularReturnType returnType, float d0, float s0, float d1, float s1) {
        return switch (returnType) {
            case Distance -> s0;
            case Distance2 -> s1;
            case Distance2Add -> (s1 + s0) * 0.5f;
            case Distance2Sub -> s1 - s0;
            case Distance2Mul -> (s1 * d0 + d1 * s0) * 0.5f;
            case Distance2Div -> (s0 * d1 - d0 * s1) / (d1 * d1);
            default -> 0;
        };
    }

    private static float returnValue(CellularReturnType returnType, int closestHash, float distance0, float distance1) {
        return switch (returnType) {
            case CellValue -> closestHash * (1 / 2147483648.0f);
            case Distance -> distance0 - 1;
            case Distance2 -> distance1 - 1;
            case Distance2Add -> (distance1 + distance0) * 0.5f - 1;
            case Distance2Sub -> distance1 - distance0 - 1;
            case Distance2Mul -> distance1 * distance0 * 0.5f - 1;
            case Distance2Div -> distance0 / distance1 - 1;
        };
    }

    /** Cellular 2D at a lattice coordinate. */
    static float cellular(int seed, double x, double y, CellularDistanceFunction function,
                          CellularReturnType returnType, float jitterModifier, float[] g, int go) {
        long xr = roundLattice(x);
        long yr = roundLattice(y);
        float offsetX = (float) (xr - x);
        float offsetY = (float) (yr - y);

        float distance0 = Float.MAX_VALUE;
        float distance1 = Float.MAX_VALUE;
        int closestHash = 0;
        // Offsets from the sample to the nearest and second-nearest feature points.
        float v0x = 0, v0y = 0;
        float v1x = 0, v1y = 0;

        float cellularJitter = 0.43701595f * jitterModifier;

        int xPrimed = (int) (xr - 1) * PrimeX;
        int yPrimedBase = (int) (yr - 1) * PrimeY;

        for (int dx = -1; dx <= 1; dx++) {
            int yPrimed = yPrimedBase;

            for (int dy = -1; dy <= 1; dy++) {
                int hash = Hash(seed, xPrimed, yPrimed);
                int idx = hash & (255 << 1);

                float vecX = (dx + offsetX) + randomVector2D(idx) * cellularJitter;
                float vecY = (dy + offsetY) + randomVector2D(idx | 1) * cellularJitter;

                float newDistance = distance(function, vecX, vecY);

                // distance1 = FastMax(FastMin(distance1, newDistance), distance0), tracking the source.
                float lower;
                float lowerX;
                float lowerY;
                if (distance1 < newDistance) {
                    lower = distance1;
                    lowerX = v1x;
                    lowerY = v1y;
                } else {
                    lower = newDistance;
                    lowerX = vecX;
                    lowerY = vecY;
                }
                if (lower > distance0) {
                    distance1 = lower;
                    v1x = lowerX;
                    v1y = lowerY;
                } else {
                    distance1 = distance0;
                    v1x = v0x;
                    v1y = v0y;
                }
                if (newDistance < distance0) {
                    distance0 = newDistance;
                    closestHash = hash;
                    v0x = vecX;
                    v0y = vecY;
                }
                yPrimed += PrimeY;
            }
            xPrimed += PrimeX;
        }

        if (function == CellularDistanceFunction.Euclidean && returnType != CellularReturnType.CellValue) {
            distance0 = FastSqrt(distance0);
            if (returnType != CellularReturnType.Distance) {
                distance1 = FastSqrt(distance1);
            }
        }

        if (returnType == CellularReturnType.CellValue) {
            g[go] = 0;
            g[go + 1] = 0;
        } else {
            g[go] = returnSlope(returnType, distance0, distanceSlope(function, v0x, distance0),
                    distance1, distanceSlope(function, v1x, distance1));
            g[go + 1] = returnSlope(returnType, distance0, distanceSlope(function, v0y, distance0),
                    distance1, distanceSlope(function, v1y, distance1));
        }
        return returnValue(returnType, closestHash, distance0, distance1);
    }

    /** Cellular 3D at a lattice coordinate. */
    static float cellular(int seed, double x, double y, double z, CellularDistanceFunction function,
                          CellularReturnType returnType, float jitterModifier, float[] g, int go) {
        long xr = roundLattice(x);
        long yr = roundLattice(y);
        long zr = roundLattice(z);
        float offsetX = (float) (xr - x);
        float offsetY = (float) (yr - y);
        float offsetZ = (float) (zr - z);

        float distance0 = Float.MAX_VALUE;
        float distance1 = Float.MAX_VALUE;
        int closestHash = 0;
        float v0x = 0, v0y = 0, v0z = 0;
        float v1x = 0, v1y = 0, v1z = 0;

        float cellularJitter = 0.39614353f * jitterModifier;

        int xPrimed = (int) (xr - 1) * PrimeX;
        int yPrimedBase = (int) (yr - 1) * PrimeY;
        int zPrimedBase = (int) (zr - 1) * PrimeZ;

        for (int dx = -1; dx <= 1; dx++) {
            int yPrimed = yPrimedBase;

            for (int dy = -1; dy <= 1; dy++) {
                int zPrimed = zPrimedBase;

                for (int dz = -1; dz <= 1; dz++) {
                    int hash = Hash(seed, xPrimed, yPrimed, zPrimed);
                    int idx = hash & (255 << 2);

                    float vecX = (dx + offsetX) + randomVector3D(idx) * cellularJitter;
                    float vecY = (dy + offsetY) + randomVector3D(idx | 1) * cellularJitter;
                    float vecZ = (dz + offsetZ) + randomVector3D(idx | 2) * cellularJitter;

                    float newDistance = distance(function, vecX, vecY, vecZ);

                    float lower;
                    float lowerX;
                    float lowerY;
                    float lowerZ;
                    if (distance1 < newDistance) {
                        lower = distance1;
                        lowerX = v1x;
                        lowerY = v1y;
                        lowerZ = v1z;
                    } else {
                        lower = newDistance;
                        lowerX = vecX;
                        lowerY = vecY;
                        lowerZ = vecZ;
                    }
                    if (lower > distance0) {
                        distance1 = lower;
                        v1x = lowerX;
                        v1y = lowerY;
                        v1z = lowerZ;
                    } else {
                        distance1 = distance0;
                        v1x = v0x;
                        v1y = v0y;
                        v1z = v0z;
                    }
                    if (newDistance < distance0) {
                        distance0 = newDistance;
                        closestHash = hash;
                        v0x = vecX;
                        v0y = vecY;
                        v0z = vecZ;
                    }
                    zPrimed += PrimeZ;
                }
                yPrimed += PrimeY;
            }
            xPrimed += PrimeX;
        }

        if (function == CellularDistanceFunction.Euclidean && returnType != CellularReturnType.CellValue) {
            distance0 = FastSqrt(distance0);
            if (returnType != CellularReturnType.Distance) {
                distance1 = FastSqrt(distance1);
            }
        }

        if (returnType == CellularReturnType.CellValue) {
            g[go] = 0;
            g[go + 1] = 0;
            g[go + 2] = 0;
        } else {
            g[go] = returnSlope(returnType, distance0, distanceSlope(function, v0x, distance0),
                    distance1, distanceSlope(function, v1x, distance1));
            g[go + 1] = returnSlope(returnType, distance0, distanceSlope(function, v0y, distance0),
                    distance1, distanceSlope(function, v1y, distance1));
            g[go + 2] = returnSlope(returnType, distance0, distanceSlope(function, v0z, distance0),
                    distance1, distanceSlope(function, v1z, distance1));
        }
        return returnValue(returnType, closestHash, distance0, distance1);
    }
}
