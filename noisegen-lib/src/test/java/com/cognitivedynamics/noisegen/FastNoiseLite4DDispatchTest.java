package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.generators.CellularNoiseGen;
import com.cognitivedynamics.noisegen.generators.NoiseGenerator;
import com.cognitivedynamics.noisegen.generators.PerlinNoiseGen;
import com.cognitivedynamics.noisegen.generators.Simplex4DNoiseGen;
import com.cognitivedynamics.noisegen.generators.ValueNoiseGen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The facade's 4D path samples the configured noise type, for every fractal type, and leaves
 * the simplex types bit-identical to their output before per-type 4D dispatch.
 */
class FastNoiseLite4DDispatchTest {

    private static final float FREQUENCY = 0.05f;

    private static FastNoiseLite noise(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFrequency(FREQUENCY);
        return noise;
    }

    private static NoiseGenerator expectedGenerator(FastNoiseLite.NoiseType type) {
        return switch (type) {
            case OpenSimplex2, OpenSimplex2S -> new Simplex4DNoiseGen();
            case Perlin -> new PerlinNoiseGen();
            case Value -> new ValueNoiseGen(false);
            case ValueCubic -> new ValueNoiseGen(true);
            case Cellular -> new CellularNoiseGen(NoiseTypes.CellularDistanceFunction.EuclideanSq,
                    NoiseTypes.CellularReturnType.Distance, 1f);
        };
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void singleOctaveSamplesTheConfiguredGenerator(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = noise(type, FastNoiseLite.FractalType.None);
        NoiseGenerator expected = expectedGenerator(type);
        Simplex4DNoiseGen simplex = new Simplex4DNoiseGen();
        SplittableRandom random = new SplittableRandom(1);
        int differsFromSimplex = 0;
        for (int i = 0; i < 2000; i++) {
            double x = random.nextDouble(-2000, 2000), y = random.nextDouble(-2000, 2000);
            double z = random.nextDouble(-2000, 2000), w = random.nextDouble(-2000, 2000);
            float actual = noise.getNoiseWithSeed(77, x, y, z, w);
            double f = FREQUENCY;
            assertEquals(Float.floatToRawIntBits(expected.single4D(77, x * f, y * f, z * f, w * f)),
                    Float.floatToRawIntBits(actual), type + " at " + x + ", " + y + ", " + z + ", " + w);
            if (actual != simplex.single4D(77, x * f, y * f, z * f, w * f)) differsFromSimplex++;
        }
        boolean simplexType = type == FastNoiseLite.NoiseType.OpenSimplex2 || type == FastNoiseLite.NoiseType.OpenSimplex2S;
        if (simplexType) {
            assertEquals(0, differsFromSimplex);
        } else {
            // Before per-type dispatch every type silently returned 4D simplex noise.
            assertTrue(differsFromSimplex > 1990, type + " matched simplex in " + (2000 - differsFromSimplex) + " samples");
        }
    }

    @Test
    void cellularSettingsReachThe4DGenerator() {
        FastNoiseLite noise = noise(FastNoiseLite.NoiseType.Cellular, FastNoiseLite.FractalType.None);
        noise.SetCellularDistanceFunction(FastNoiseLite.CellularDistanceFunction.Manhattan);
        noise.SetCellularReturnType(FastNoiseLite.CellularReturnType.Distance2Sub);
        noise.SetCellularJitter(0.5f);
        var expected = new CellularNoiseGen(NoiseTypes.CellularDistanceFunction.Manhattan,
                NoiseTypes.CellularReturnType.Distance2Sub, 0.5f);
        double f = FREQUENCY;
        assertEquals(expected.single4D(5, 13 * f, -7 * f, 2.5 * f, 99 * f), noise.getNoiseWithSeed(5, 13, -7, 2.5, 99));
    }

    @Test
    void simplexTypesStayBitIdenticalToTheirOutputBeforePerTypeDispatch() {
        // Captured from the facade before 4D dispatched by noise type.
        double[][] points = {{0.3, -1.7, 2.9, 4.1}, {123.25, 456.5, -789.75, 12.125}, {1e6 + 0.5, -2e5, 3.25, 7.5}};
        FastNoiseLite.FractalType[] fractals = {FastNoiseLite.FractalType.None, FastNoiseLite.FractalType.FBm,
                FastNoiseLite.FractalType.Ridged, FastNoiseLite.FractalType.HybridMulti};
        int[][] golden = {
                {0x3f0453dc, 0xbd6a021e, 0xbf60a908, 0x3d2515ce},
                {0x3ea52449, 0xbd53334c, 0xbf09b2ad, 0xbaeb7030},
                {0x3eb5b76e, 0x3f659998, 0xbe02d67b, 0x3f63441c},
                {0x3e788120, 0xbe0c2bdc, 0xbf64aa7c, 0xbda97360},
        };
        for (FastNoiseLite.NoiseType type : new FastNoiseLite.NoiseType[]{
                FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.NoiseType.OpenSimplex2S}) {
            for (int f = 0; f < fractals.length; f++) {
                FastNoiseLite noise = noise(type, fractals[f]);
                for (int p = 0; p < points.length; p++) {
                    double[] q = points[p];
                    assertEquals(golden[f][p], Float.floatToRawIntBits(noise.getNoiseWithSeed(99, q[0], q[1], q[2], q[3])),
                            type + " " + fractals[f] + " point " + p);
                }
                assertEquals(golden[f][3], Float.floatToRawIntBits(noise.GetNoise(10.5f, -3.25f, 7f, 100f)),
                        type + " " + fractals[f]);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void fbmCombinesOctavesOfTheConfiguredGenerator(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = noise(type, FastNoiseLite.FractalType.FBm);
        noise.SetFractalOctaves(2);
        noise.SetFractalGain(0.5f);
        noise.SetFractalLacunarity(2f);
        NoiseGenerator generator = expectedGenerator(type);
        SplittableRandom random = new SplittableRandom(2);
        for (int i = 0; i < 500; i++) {
            double x = random.nextDouble(-500, 500), y = random.nextDouble(-500, 500);
            double z = random.nextDouble(-500, 500), w = random.nextDouble(-500, 500);
            double f = FREQUENCY;
            double first = generator.single4D(40, x * f, y * f, z * f, w * f);
            double second = generator.single4D(41, x * f * 2, y * f * 2, z * f * 2, w * f * 2);
            // Bounding for two octaves at gain 0.5 is 1 / 1.5.
            double expected = (first + 0.5 * second) / 1.5;
            assertEquals(expected, noise.getNoiseWithSeed(40, x, y, z, w), 1e-6, type.toString());
        }
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void everyFractalTypeWorksIn4DForEveryNoiseType(FastNoiseLite.NoiseType type) {
        for (FastNoiseLite.FractalType fractal : new FastNoiseLite.FractalType[]{FastNoiseLite.FractalType.FBm,
                FastNoiseLite.FractalType.Ridged, FastNoiseLite.FractalType.PingPong, FastNoiseLite.FractalType.Billow,
                FastNoiseLite.FractalType.HybridMulti}) {
            FastNoiseLite fractalNoise = noise(type, fractal);
            FastNoiseLite single = noise(type, FastNoiseLite.FractalType.None);
            SplittableRandom random = new SplittableRandom(3);
            int differs = 0;
            for (int i = 0; i < 2000; i++) {
                double x = random.nextDouble(-500, 500), y = random.nextDouble(-500, 500);
                double z = random.nextDouble(-500, 500), w = random.nextDouble(-500, 500);
                float v = fractalNoise.getNoiseWithSeed(1, x, y, z, w);
                assertTrue(v >= -1 && v <= 1, type + " " + fractal + " = " + v);
                if (v != single.getNoiseWithSeed(1, x, y, z, w)) differs++;
            }
            assertTrue(differs > 1900, type + " " + fractal + " differs from one octave in " + differs + " samples");
        }
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void outOfRangeCoordinatesAreRejectedForEveryType(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = noise(type, FastNoiseLite.FractalType.None);
        assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(Float.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithSeed(1, 0, 0, 0, Double.POSITIVE_INFINITY));
        // 1e21 * 0.05 = 5e19 is beyond the signed 64-bit cell range.
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithSeed(1, 0, 1e21, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseAtFrequency(1, Double.NaN, 1, 2, 3, 4));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithOctaves(0, 1, 2, 3, 4));

        // Later octaves are checked after lacunarity scaling: 4e18 * 2^2 exceeds 2^63.
        FastNoiseLite fractal = noise(type, FastNoiseLite.FractalType.FBm);
        fractal.SetFrequency(1);
        fractal.SetFractalOctaves(3);
        assertThrows(IllegalArgumentException.class, () -> fractal.getNoiseWithSeed(1, 4e18, 0, 0, 0));
        assertDoesNotThrow(() -> fractal.getNoiseWithSeed(1, 1e18, 0, 0, 0));
    }
}
