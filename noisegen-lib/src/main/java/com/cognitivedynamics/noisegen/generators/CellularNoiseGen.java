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

import com.cognitivedynamics.noisegen.NoiseTypes.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularReturnType;

import static com.cognitivedynamics.noisegen.NoiseGradients.*;
import static com.cognitivedynamics.noisegen.NoiseUtils.*;

/**
 * Cellular (Voronoi/Worley) noise generator implementation.
 *
 * <p>Configure an instance through the constructor, or derive a reconfigured copy with the
 * {@code with*} methods. Treat instances as immutable. The deprecated setters change a
 * generator that other threads or a {@code FastNoiseLite} may be sampling.
 */
public class CellularNoiseGen implements NoiseGenerator {

    // Not final only because the deprecated setters still write them; remove with the setters.
    private CellularDistanceFunction distanceFunction;
    private CellularReturnType returnType;
    private float jitterModifier;

    public CellularNoiseGen(CellularDistanceFunction distanceFunction,
                           CellularReturnType returnType,
                           float jitterModifier) {
        this.distanceFunction = distanceFunction;
        this.returnType = returnType;
        this.jitterModifier = jitterModifier;
    }

    public CellularDistanceFunction getDistanceFunction() {
        return distanceFunction;
    }

    public CellularReturnType getReturnType() {
        return returnType;
    }

    public float getJitterModifier() {
        return jitterModifier;
    }

    /** Returns a copy of this generator that uses {@code distanceFunction}. */
    public CellularNoiseGen withDistanceFunction(CellularDistanceFunction distanceFunction) {
        return new CellularNoiseGen(distanceFunction, returnType, jitterModifier);
    }

    /** Returns a copy of this generator that uses {@code returnType}. */
    public CellularNoiseGen withReturnType(CellularReturnType returnType) {
        return new CellularNoiseGen(distanceFunction, returnType, jitterModifier);
    }

    /** Returns a copy of this generator that uses {@code jitterModifier}. */
    public CellularNoiseGen withJitterModifier(float jitterModifier) {
        return new CellularNoiseGen(distanceFunction, returnType, jitterModifier);
    }

    /**
     * @deprecated Mutates a generator that may be in use. Use
     *             {@link #withDistanceFunction(CellularDistanceFunction)} for a reconfigured copy.
     */
    @Deprecated(since = "1.3.0", forRemoval = true)
    public void setDistanceFunction(CellularDistanceFunction distanceFunction) {
        this.distanceFunction = distanceFunction;
    }

    /**
     * @deprecated Mutates a generator that may be in use. Use
     *             {@link #withReturnType(CellularReturnType)} for a reconfigured copy.
     */
    @Deprecated(since = "1.3.0", forRemoval = true)
    public void setReturnType(CellularReturnType returnType) {
        this.returnType = returnType;
    }

    /**
     * @deprecated Mutates a generator that may be in use. Use
     *             {@link #withJitterModifier(float)} for a reconfigured copy.
     */
    @Deprecated(since = "1.3.0", forRemoval = true)
    public void setJitterModifier(float jitterModifier) {
        this.jitterModifier = jitterModifier;
    }

    @Override
    public float single2D(int seed, float x, float y) {
        return single2D(seed, (double) x, y);
    }

    @Override
    public float single2D(int seed, double x, double y) {
        long xr = roundLattice(x);
        long yr = roundLattice(y);
        float offsetX = (float) (xr - x);
        float offsetY = (float) (yr - y);

        float distance0 = Float.MAX_VALUE;
        float distance1 = Float.MAX_VALUE;
        int closestHash = 0;

        float cellularJitter = 0.43701595f * jitterModifier;

        int xPrimed = (int) (xr - 1) * PrimeX;
        int yPrimedBase = (int) (yr - 1) * PrimeY;

        switch (distanceFunction) {
            default:
            case Euclidean:
            case EuclideanSq:
                for (int dx = -1; dx <= 1; dx++) {
                    int yPrimed = yPrimedBase;

                    for (int dy = -1; dy <= 1; dy++) {
                        int hash = Hash(seed, xPrimed, yPrimed);
                        int idx = hash & (255 << 1);

                        float vecX = (dx + offsetX) + randomVector2D(idx) * cellularJitter;
                        float vecY = (dy + offsetY) + randomVector2D(idx | 1) * cellularJitter;

                        float newDistance = vecX * vecX + vecY * vecY;

                        distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                        if (newDistance < distance0) {
                            distance0 = newDistance;
                            closestHash = hash;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
            case Manhattan:
                for (int dx = -1; dx <= 1; dx++) {
                    int yPrimed = yPrimedBase;

                    for (int dy = -1; dy <= 1; dy++) {
                        int hash = Hash(seed, xPrimed, yPrimed);
                        int idx = hash & (255 << 1);

                        float vecX = (dx + offsetX) + randomVector2D(idx) * cellularJitter;
                        float vecY = (dy + offsetY) + randomVector2D(idx | 1) * cellularJitter;

                        float newDistance = FastAbs(vecX) + FastAbs(vecY);

                        distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                        if (newDistance < distance0) {
                            distance0 = newDistance;
                            closestHash = hash;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
            case Hybrid:
                for (int dx = -1; dx <= 1; dx++) {
                    int yPrimed = yPrimedBase;

                    for (int dy = -1; dy <= 1; dy++) {
                        int hash = Hash(seed, xPrimed, yPrimed);
                        int idx = hash & (255 << 1);

                        float vecX = (dx + offsetX) + randomVector2D(idx) * cellularJitter;
                        float vecY = (dy + offsetY) + randomVector2D(idx | 1) * cellularJitter;

                        float newDistance = (FastAbs(vecX) + FastAbs(vecY)) + (vecX * vecX + vecY * vecY);

                        distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                        if (newDistance < distance0) {
                            distance0 = newDistance;
                            closestHash = hash;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
        }

        if (distanceFunction == CellularDistanceFunction.Euclidean && returnType != CellularReturnType.CellValue) {
            distance0 = FastSqrt(distance0);
            if (returnType != CellularReturnType.Distance) {
                distance1 = FastSqrt(distance1);
            }
        }

        switch (returnType) {
            case CellValue:
                return closestHash * (1 / 2147483648.0f);
            case Distance:
                return distance0 - 1;
            case Distance2:
                return distance1 - 1;
            case Distance2Add:
                return (distance1 + distance0) * 0.5f - 1;
            case Distance2Sub:
                return distance1 - distance0 - 1;
            case Distance2Mul:
                return distance1 * distance0 * 0.5f - 1;
            case Distance2Div:
                return distance0 / distance1 - 1;
            default:
                return 0;
        }
    }

    @Override
    public float single3D(int seed, float x, float y, float z) {
        return single3D(seed, (double) x, y, z);
    }

    @Override
    public float single3D(int seed, double x, double y, double z) {
        long xr = roundLattice(x);
        long yr = roundLattice(y);
        long zr = roundLattice(z);
        float offsetX = (float) (xr - x);
        float offsetY = (float) (yr - y);
        float offsetZ = (float) (zr - z);

        float distance0 = Float.MAX_VALUE;
        float distance1 = Float.MAX_VALUE;
        int closestHash = 0;

        float cellularJitter = 0.39614353f * jitterModifier;

        int xPrimed = (int) (xr - 1) * PrimeX;
        int yPrimedBase = (int) (yr - 1) * PrimeY;
        int zPrimedBase = (int) (zr - 1) * PrimeZ;

        switch (distanceFunction) {
            case Euclidean:
            case EuclideanSq:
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

                            float newDistance = vecX * vecX + vecY * vecY + vecZ * vecZ;

                            distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                            if (newDistance < distance0) {
                                distance0 = newDistance;
                                closestHash = hash;
                            }
                            zPrimed += PrimeZ;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
            case Manhattan:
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

                            float newDistance = FastAbs(vecX) + FastAbs(vecY) + FastAbs(vecZ);

                            distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                            if (newDistance < distance0) {
                                distance0 = newDistance;
                                closestHash = hash;
                            }
                            zPrimed += PrimeZ;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
            case Hybrid:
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

                            float newDistance = (FastAbs(vecX) + FastAbs(vecY) + FastAbs(vecZ)) + (vecX * vecX + vecY * vecY + vecZ * vecZ);

                            distance1 = FastMax(FastMin(distance1, newDistance), distance0);
                            if (newDistance < distance0) {
                                distance0 = newDistance;
                                closestHash = hash;
                            }
                            zPrimed += PrimeZ;
                        }
                        yPrimed += PrimeY;
                    }
                    xPrimed += PrimeX;
                }
                break;
            default:
                break;
        }

        if (distanceFunction == CellularDistanceFunction.Euclidean && returnType != CellularReturnType.CellValue) {
            distance0 = FastSqrt(distance0);
            if (returnType != CellularReturnType.Distance) {
                distance1 = FastSqrt(distance1);
            }
        }

        switch (returnType) {
            case CellValue:
                return closestHash * (1 / 2147483648.0f);
            case Distance:
                return distance0 - 1;
            case Distance2:
                return distance1 - 1;
            case Distance2Add:
                return (distance1 + distance0) * 0.5f - 1;
            case Distance2Sub:
                return distance1 - distance0 - 1;
            case Distance2Mul:
                return distance1 * distance0 * 0.5f - 1;
            case Distance2Div:
                return distance0 / distance1 - 1;
            default:
                return 0;
        }
    }
}
