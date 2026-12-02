package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The analytic path must return exactly the value {@code getNoiseWithSeed} returns, for every
 * noise type, fractal, rotation and cellular setting, at small, negative and very large
 * coordinates.
 */
@DisplayName("Analytic derivative values equal GetNoise bit for bit")
class AnalyticValueIdentityTest {

    private static final FractalType[] FRACTALS = {
        FractalType.None, FractalType.FBm, FractalType.Ridged, FractalType.PingPong,
        FractalType.Billow, FractalType.HybridMulti, FractalType.DomainWarpProgressive
    };

    /** Randomizes every setting that affects GetNoise, except the noise type. */
    static void randomize(FastNoiseLite noise, Random random, FractalType fractal) {
        noise.SetSeed(random.nextInt());
        // Frequencies from 1e-3 to 2, sometimes negative.
        float frequency = (float) Math.pow(10, -3 + random.nextDouble() * 3.3);
        noise.SetFrequency(random.nextInt(8) == 0 ? -frequency : frequency);
        noise.SetRotationType3D(RotationType3D.values()[random.nextInt(3)]);
        noise.SetFractalType(fractal);
        noise.SetFractalOctaves(1 + random.nextInt(6));
        noise.SetFractalLacunarity(1.5f + random.nextFloat() * 1.5f);
        noise.SetFractalGain(0.25f + random.nextFloat() * 0.5f);
        noise.SetFractalWeightedStrength(random.nextInt(3) == 0 ? 0 : random.nextFloat());
        noise.SetFractalPingPongStrength(0.5f + random.nextFloat() * 2.5f);
        noise.SetCellularDistanceFunction(CellularDistanceFunction.values()[random.nextInt(4)]);
        noise.SetCellularReturnType(CellularReturnType.values()[random.nextInt(7)]);
        noise.SetCellularJitter(random.nextFloat() * 1.2f);
    }

    /** World coordinate: small, negative, or up to about 1e9 in magnitude. */
    static double coordinate(Random random) {
        return switch (random.nextInt(4)) {
            case 0 -> random.nextDouble() * 200 - 100;
            case 1 -> (random.nextDouble() * 2 - 1) * 1e5;
            case 2 -> (random.nextDouble() * 2 - 1) * 1e9;
            default -> (float) ((random.nextDouble() * 2 - 1) * 1e9);
        };
    }

    private static void assertSameBits(float expected, float actual, String context) {
        if (Float.floatToRawIntBits(expected) != Float.floatToRawIntBits(actual)) {
            fail(context + ": expected " + expected + " but analytic value was " + actual);
        }
    }

    private static String describe(FastNoiseLite noise, double... point) {
        return noise.GetNoiseType() + "/" + noise.GetFractalType() + "/" + noise.GetRotationType3D()
                + "/" + noise.GetCellularDistanceFunction() + "/" + noise.GetCellularReturnType()
                + " seed=" + noise.GetSeed() + " f=" + noise.GetFrequency()
                + " oct=" + noise.GetFractalOctaves() + " at " + java.util.Arrays.toString(point);
    }

    @ParameterizedTest
    @EnumSource(NoiseType.class)
    @DisplayName("Random settings and coordinates, 2D and 3D, live and snapshot")
    void valuesMatchGetNoiseBitForBit(NoiseType type) {
        Random random = new Random(type.ordinal() * 7919L + 17);
        FastNoiseLite noise = new FastNoiseLite();
        noise.SetNoiseType(type);
        NoiseDerivatives live = new NoiseDerivatives(noise);
        float[] out = new float[4];
        int checked = 0;
        for (FractalType fractal : FRACTALS) {
            for (int config = 0; config < 40; config++) {
                randomize(noise, random, fractal);
                NoiseDerivatives frozen = NoiseDerivatives.snapshot(noise);
                int seed = noise.GetSeed();
                for (int i = 0; i < 60; i++) {
                    double x = coordinate(random);
                    double y = coordinate(random);
                    double z = coordinate(random);

                    float expected2 = noise.getNoiseWithSeed(seed, x, y);
                    assertSameBits(expected2, frozen.getNoiseWithGradient2D(x, y, out, 0), describe(noise, x, y));
                    assertSameBits(expected2, out[0], describe(noise, x, y));
                    assertSameBits(expected2, live.getNoiseWithGradient2D(x, y, out, 0), describe(noise, x, y));

                    float expected3 = noise.getNoiseWithSeed(seed, x, y, z);
                    assertSameBits(expected3, frozen.getNoiseWithGradient3D(x, y, z, out, 0),
                            describe(noise, x, y, z));
                    assertSameBits(expected3, out[0], describe(noise, x, y, z));
                    checked += 2;
                }
            }
        }
        assertEquals(FRACTALS.length * 40 * 60 * 2, checked);
    }

    @Test
    @DisplayName("Every cellular distance function and return type")
    void everyCellularCombinationMatches() {
        Random random = new Random(99);
        FastNoiseLite noise = new FastNoiseLite();
        noise.SetNoiseType(NoiseType.Cellular);
        float[] out = new float[4];
        for (CellularDistanceFunction function : CellularDistanceFunction.values()) {
            for (CellularReturnType returnType : CellularReturnType.values()) {
                for (FractalType fractal : new FractalType[] {FractalType.None, FractalType.FBm, FractalType.Ridged}) {
                    randomize(noise, random, fractal);
                    noise.SetCellularDistanceFunction(function);
                    noise.SetCellularReturnType(returnType);
                    NoiseDerivatives frozen = NoiseDerivatives.snapshot(noise);
                    for (int i = 0; i < 200; i++) {
                        double x = coordinate(random);
                        double y = coordinate(random);
                        double z = coordinate(random);
                        assertSameBits(noise.getNoiseWithSeed(noise.GetSeed(), x, y),
                                frozen.getNoiseWithGradient2D(x, y, out, 0), describe(noise, x, y));
                        assertSameBits(noise.getNoiseWithSeed(noise.GetSeed(), x, y, z),
                                frozen.getNoiseWithGradient3D(x, y, z, out, 0), describe(noise, x, y, z));
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Default settings at float coordinates match GetNoise")
    void legacyFloatMethodsMatchGetNoise() {
        Random random = new Random(5);
        for (NoiseType type : NoiseType.values()) {
            FastNoiseLite noise = new FastNoiseLite(1337);
            noise.SetNoiseType(type);
            NoiseDerivatives derivatives = new NoiseDerivatives(noise);
            for (int i = 0; i < 500; i++) {
                float x = (float) coordinate(random);
                float y = (float) coordinate(random);
                float z = (float) coordinate(random);
                assertSameBits(noise.GetNoise(x, y), derivatives.getNoiseWithGradient2D(x, y).value, type + "");
                assertSameBits(noise.GetNoise(x, y, z), derivatives.getNoiseWithGradient3D(x, y, z).value, type + "");
            }
        }
    }

    @Test
    @DisplayName("Out-of-range coordinates are rejected like GetNoise")
    void outOfRangeCoordinatesAreRejected() {
        FastNoiseLite noise = new FastNoiseLite();
        noise.SetFrequency(1);
        NoiseDerivatives frozen = NoiseDerivatives.snapshot(noise);
        float[] out = new float[4];
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, 1e19, -1e19}) {
            assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithSeed(1, bad, 0));
            assertThrows(IllegalArgumentException.class, () -> frozen.getNoiseWithGradient2D(bad, 0, out, 0));
            assertThrows(IllegalArgumentException.class, () -> frozen.getNoiseWithGradient3D(0, bad, 0, out, 0));
            assertThrows(IllegalArgumentException.class, () -> frozen.getGradient3D(0, 0, bad, out, 0));
        }
    }
}
