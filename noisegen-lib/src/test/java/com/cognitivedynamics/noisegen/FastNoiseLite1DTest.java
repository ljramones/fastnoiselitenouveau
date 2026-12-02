package com.cognitivedynamics.noisegen;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1D noise for every noise type and fractal type: identity with the 2D x-axis, range,
 * continuity, determinism, seed sensitivity and input validation.
 */
class FastNoiseLite1DTest {

    private static final FastNoiseLite.FractalType[] FRACTALS = {FastNoiseLite.FractalType.None,
            FastNoiseLite.FractalType.FBm, FastNoiseLite.FractalType.Ridged, FastNoiseLite.FractalType.PingPong,
            FastNoiseLite.FractalType.Billow, FastNoiseLite.FractalType.HybridMulti};

    static Stream<Arguments> everyTypeAndFractal() {
        return Arrays.stream(FastNoiseLite.NoiseType.values())
                .flatMap(type -> Arrays.stream(FRACTALS).map(fractal -> Arguments.of(type, fractal)));
    }

    private static FastNoiseLite noise(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFrequency(1);
        return noise;
    }

    @ParameterizedTest
    @MethodSource("everyTypeAndFractal")
    void isTheTwoDimensionalFieldAlongTheXAxis(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal) {
        FastNoiseLite noise = noise(type, fractal);
        noise.SetFrequency(0.037f);
        SplittableRandom random = new SplittableRandom(1);
        for (int i = 0; i < 2000; i++) {
            float x = (float) random.nextDouble(-5000, 5000);
            assertEquals(Float.floatToRawIntBits(noise.GetNoise(x, 0f)), Float.floatToRawIntBits(noise.GetNoise(x)));
            double xd = random.nextDouble(-1e6, 1e6);
            assertEquals(noise.getNoiseWithSeed(9, xd, 0), noise.getNoiseWithSeed(9, xd));
            assertEquals(noise.getNoiseWithOctaves(5, xd, 0), noise.getNoiseWithOctaves(5, xd));
            assertEquals(noise.getNoiseAtFrequency(9, 0.21, xd, 0), noise.getNoiseAtFrequency(9, 0.21, xd));
        }
    }

    @ParameterizedTest
    @MethodSource("everyTypeAndFractal")
    void staysInUnitRangeAndIsContinuous(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal) {
        FastNoiseLite noise = noise(type, fractal);
        // The fractal sum is rounded in float. Where every octave is exactly 0, as at x = 0 for
        // every type and at integers for Perlin, Ridged, PingPong and Billow reach 1 ulp past 1.
        // The 2D field does the same at those points (see fractalRoundingIsInheritedFrom2D).
        float limit = fractal == FastNoiseLite.FractalType.None ? 1f : Math.nextUp(1f);
        // Walk 100 lattice cells. A continuous field's largest step shrinks with the spacing;
        // a jump keeps its size.
        double coarse = largestStep(noise, -50, 1e-3, 100_000, limit);
        double fine = largestStep(noise, -50, 1e-4, 1_000_000, Float.MAX_VALUE);
        assertTrue(coarse < 60 * 1e-3, type + " " + fractal + " slope " + coarse / 1e-3);
        assertTrue(fine < 0.2 * coarse, type + " " + fractal + " coarse " + coarse + " fine " + fine);
    }

    @Test
    void fractalRoundingIsInheritedFrom2D() {
        FastNoiseLite noise = noise(FastNoiseLite.NoiseType.Perlin, FastNoiseLite.FractalType.Ridged);
        assertEquals(Math.nextUp(1f), noise.GetNoise(0f, 0f));
        assertEquals(noise.GetNoise(0f, 0f), noise.GetNoise(0f));
        assertEquals(noise.GetNoise(7f, 0f), noise.GetNoise(7f));
    }

    private static double largestStep(FastNoiseLite noise, double start, double h, int steps, float limit) {
        double largest = 0;
        float previous = noise.getNoiseWithSeed(1337, start);
        for (int i = 1; i <= steps; i++) {
            float v = noise.getNoiseWithSeed(1337, start + i * h);
            if (v < -limit || v > limit) fail("value " + v + " at " + (start + i * h));
            largest = Math.max(largest, Math.abs(v - previous));
            previous = v;
        }
        return largest;
    }

    @ParameterizedTest
    @EnumSource(value = FastNoiseLite.CellularDistanceFunction.class, names = {"Euclidean", "EuclideanSq", "Manhattan"})
    void cellularStaysInUnitRangeForEveryReturnType(FastNoiseLite.CellularDistanceFunction function) {
        // Hybrid is excluded: the upstream 2D Hybrid field exceeds 1, and 1D inherits that range.
        for (FastNoiseLite.CellularReturnType returnType : FastNoiseLite.CellularReturnType.values()) {
            FastNoiseLite noise = noise(FastNoiseLite.NoiseType.Cellular, FastNoiseLite.FractalType.None);
            noise.SetCellularDistanceFunction(function);
            noise.SetCellularReturnType(returnType);
            for (int i = 0; i < 200_000; i++) {
                float v = noise.GetNoise(i * 0.01f - 1000);
                assertTrue(v >= -1 && v <= 1, function + " " + returnType + " = " + v);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("everyTypeAndFractal")
    void isDeterministicSeedSensitiveAndVaried(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal) {
        FastNoiseLite noise = noise(type, fractal);
        FastNoiseLite twin = noise(type, fractal);
        SplittableRandom random = new SplittableRandom(2);
        int seedChanged = 0;
        double sum = 0, sumSq = 0;
        int n = 5000;
        for (int i = 0; i < n; i++) {
            double x = random.nextDouble(-1e5, 1e5);
            float v = noise.getNoiseWithSeed(1337, x);
            assertEquals(Float.floatToRawIntBits(v), Float.floatToRawIntBits(twin.getNoiseWithSeed(1337, x)));
            if (Math.abs(v - noise.getNoiseWithSeed(1338, x)) > 1e-6) seedChanged++;
            sum += v;
            sumSq += v * v;
        }
        assertTrue(seedChanged > 0.95 * n, type + " " + fractal + " seed changed " + seedChanged + " of " + n);
        double mean = sum / n;
        double std = Math.sqrt(sumSq / n - mean * mean);
        assertTrue(std > 0.05, type + " " + fractal + " std " + std);
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void doublePathKeepsSubFloatDetailAtLargeCoordinates(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = noise(type, FastNoiseLite.FractalType.None);
        double base = 1e11;
        int distinct = 0;
        float previous = noise.getNoiseWithSeed(3, base);
        for (int i = 1; i <= 200; i++) {
            float v = noise.getNoiseWithSeed(3, base + i * 0.01);
            assertEquals(previous, v, 0.2, type + " jumped at step " + i);
            if (v != previous) distinct++;
            previous = v;
        }
        assertTrue(distinct > 150, type + " changed only " + distinct + " times");
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void rejectsOutOfRangeInput(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = noise(type, FastNoiseLite.FractalType.None);
        assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(Float.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithSeed(1, 1e19));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseAtFrequency(1, Double.POSITIVE_INFINITY, 1));
        assertThrows(IllegalArgumentException.class, () -> noise.getNoiseWithOctaves(0, 1));
        // The simplex skew multiplies x by about 1.37 before the lattice lookup.
        assertDoesNotThrow(() -> noise.getNoiseWithSeed(1, 6e18));
    }

    @Test
    void octaveOverrideAndFrequencyOverrideAreHonoured() {
        FastNoiseLite noise = noise(FastNoiseLite.NoiseType.Perlin, FastNoiseLite.FractalType.FBm);
        noise.SetFractalOctaves(1);
        FastNoiseLite five = noise(FastNoiseLite.NoiseType.Perlin, FastNoiseLite.FractalType.FBm);
        five.SetFractalOctaves(5);
        assertEquals(five.GetNoise(12.34f), noise.getNoiseWithOctaves(5, 12.34f));
        assertEquals(noise.getNoiseWithSeed(8, 3 * 12.5), noise.getNoiseAtFrequency(8, 3, 12.5));
    }
}
