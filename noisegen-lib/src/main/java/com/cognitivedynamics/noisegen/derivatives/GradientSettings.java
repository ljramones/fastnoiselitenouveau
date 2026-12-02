package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;

/**
 * Immutable copy of the {@link FastNoiseLite} settings that the analytic gradient path needs.
 *
 * <p>A {@link NoiseDerivatives} snapshot reads the settings once. A live instance keeps its last
 * copy and reuses it while {@link #matches(FastNoiseLite)} holds, so it allocates only after the
 * facade is reconfigured.
 */
final class GradientSettings {

    /** 3D domain transforms, mirroring the facade's internal {@code TransformType3D}. */
    static final int TRANSFORM_NONE = 0;
    static final int TRANSFORM_XY = 1;
    static final int TRANSFORM_XZ = 2;
    static final int TRANSFORM_DEFAULT = 3;

    final int seed;
    final float frequency;
    final NoiseType noiseType;
    final FractalType fractalType;
    /** Whether {@code GetNoise} routes this fractal type through the fractal processor. */
    final boolean fractal;
    /** Whether an analytic kernel exists for the noise type. */
    final boolean analytic;
    final int transform3D;
    final int octaves;
    final float lacunarity;
    final float gain;
    final float weightedStrength;
    final float pingPongStrength;
    /** Equals the facade's cached fractal bounding for the configured octaves and gain. */
    final float bounding;
    final CellularDistanceFunction cellularDistance;
    // Raw facade values, kept so matches() compares exactly what the constructor read.
    private final RotationType3D rotation;
    private final CellularDistanceFunction rawCellularDistance;
    private final CellularReturnType rawCellularReturn;
    final CellularReturnType cellularReturn;
    final float cellularJitter;

    private GradientSettings(FastNoiseLite noise) {
        seed = noise.GetSeed();
        frequency = noise.GetFrequency();
        noiseType = noise.GetNoiseType();
        fractalType = noise.GetFractalType();
        fractal = switch (fractalType) {
            case FBm, Ridged, PingPong, Billow, HybridMulti -> true;
            default -> false;
        };
        analytic = switch (noiseType) {
            case OpenSimplex2, OpenSimplex2S, Cellular, Perlin, ValueCubic, Value -> true;
            default -> false;
        };
        rotation = noise.GetRotationType3D();
        if (rotation == RotationType3D.ImproveXYPlanes) {
            transform3D = TRANSFORM_XY;
        } else if (rotation == RotationType3D.ImproveXZPlanes) {
            transform3D = TRANSFORM_XZ;
        } else if (noiseType == NoiseType.OpenSimplex2 || noiseType == NoiseType.OpenSimplex2S) {
            transform3D = TRANSFORM_DEFAULT;
        } else {
            transform3D = TRANSFORM_NONE;
        }
        octaves = noise.GetFractalOctaves();
        lacunarity = noise.GetFractalLacunarity();
        gain = noise.GetFractalGain();
        weightedStrength = noise.GetFractalWeightedStrength();
        pingPongStrength = noise.GetFractalPingPongStrength();
        bounding = fractalBounding(gain, octaves);
        rawCellularDistance = noise.GetCellularDistanceFunction();
        rawCellularReturn = noise.GetCellularReturnType();
        if (noiseType == NoiseType.Cellular) {
            cellularDistance = noise.GetCellularDistanceFunction();
            cellularReturn = noise.GetCellularReturnType();
        } else {
            cellularDistance = CellularDistanceFunction.EuclideanSq;
            cellularReturn = CellularReturnType.Distance;
        }
        cellularJitter = noise.GetCellularJitter();
    }

    static GradientSettings capture(FastNoiseLite noise) {
        return new GradientSettings(noise);
    }

    /** Whether {@code noise} still has exactly the settings this copy was read from. Does not allocate. */
    boolean matches(FastNoiseLite noise) {
        return seed == noise.GetSeed()
                && Float.floatToRawIntBits(frequency) == Float.floatToRawIntBits(noise.GetFrequency())
                && noiseType == noise.GetNoiseType()
                && fractalType == noise.GetFractalType()
                && rotation == noise.GetRotationType3D()
                && octaves == noise.GetFractalOctaves()
                && Float.floatToRawIntBits(lacunarity) == Float.floatToRawIntBits(noise.GetFractalLacunarity())
                && Float.floatToRawIntBits(gain) == Float.floatToRawIntBits(noise.GetFractalGain())
                && Float.floatToRawIntBits(weightedStrength) == Float.floatToRawIntBits(noise.GetFractalWeightedStrength())
                && Float.floatToRawIntBits(pingPongStrength) == Float.floatToRawIntBits(noise.GetFractalPingPongStrength())
                && rawCellularDistance == noise.GetCellularDistanceFunction()
                && rawCellularReturn == noise.GetCellularReturnType()
                && Float.floatToRawIntBits(cellularJitter) == Float.floatToRawIntBits(noise.GetCellularJitter());
    }

    /** Repeats {@code NoiseConfig}'s bounding calculation with the same float operations. */
    static float fractalBounding(float gain, int octaves) {
        float g = gain < 0 ? -gain : gain;
        float amp = g;
        float ampFractal = 1.0f;
        for (int i = 1; i < octaves; i++) {
            ampFractal += amp;
            amp *= g;
        }
        return 1 / ampFractal;
    }

    /** Whether the 2D field applies the OpenSimplex skew before the generator. */
    boolean skews2D() {
        return noiseType == NoiseType.OpenSimplex2 || noiseType == NoiseType.OpenSimplex2S;
    }
}
