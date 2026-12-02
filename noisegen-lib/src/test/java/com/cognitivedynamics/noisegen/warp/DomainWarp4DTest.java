package com.cognitivedynamics.noisegen.warp;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.DomainWarpType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.Vector4;
import com.cognitivedynamics.noisegen.Vector4d;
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
 * 4D domain warp: every warp type in every mode is bounded by the amplitude, continuous,
 * consistent between float and double targets, precise at large coordinates, and follows the
 * same frequency, amplitude, octave, gain and lacunarity rules as 2D and 3D.
 */
class DomainWarp4DTest {

    private static final FractalType[] MODES = {FractalType.None, FractalType.DomainWarpProgressive,
            FractalType.DomainWarpIndependent};
    private static final float AMP = 10;
    private static final float FREQUENCY = 0.05f;

    static Stream<Arguments> everyTypeAndMode() {
        return Arrays.stream(DomainWarpType.values())
                .flatMap(type -> Arrays.stream(MODES).map(mode -> Arguments.of(type, mode)));
    }

    private static FastNoiseLite warp(DomainWarpType type, FractalType mode) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetDomainWarpType(type);
        noise.SetFractalType(mode);
        noise.SetDomainWarpAmp(AMP);
        noise.SetFrequency(FREQUENCY);
        return noise;
    }

    private static double[] displacement(FastNoiseLite noise, double x, double y, double z, double w) {
        Vector4d v = new Vector4d(x, y, z, w);
        noise.DomainWarp(v);
        return new double[]{v.x - x, v.y - y, v.z - z, v.w - w};
    }

    private static double length(double[] d) {
        return Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2] + d[3] * d[3]);
    }

    // ==================== Vectors ====================

    @Test
    void vectorsHaveValueSemantics() {
        assertEquals(new Vector4(1, 2, 3, 4), new Vector4(1, 2, 3, 4));
        assertEquals(new Vector4(1, 2, 3, 4).hashCode(), new Vector4(1, 2, 3, 4).hashCode());
        assertNotEquals(new Vector4(1, 2, 3, 4), new Vector4(1, 2, 3, 5));
        assertNotEquals(new Vector4(0f, 0, 0, 0), new Vector4(-0f, 0, 0, 0));
        assertEquals(new Vector4(Float.NaN, 0, 0, 0), new Vector4(Float.NaN, 0, 0, 0));
        assertEquals("Vector4[1.0, 2.5, -3.0, 4.0]", new Vector4(1, 2.5f, -3, 4).toString());

        assertEquals(new Vector4d(1, 2, 3, 4), new Vector4d(1, 2, 3, 4));
        assertEquals(new Vector4d(1, 2, 3, 4).hashCode(), new Vector4d(1, 2, 3, 4).hashCode());
        assertNotEquals(new Vector4d(1, 2, 3, 4), new Vector4d(1, 2, 4, 4));
        assertNotEquals(new Vector4d(1, 2, 3, 4), new Vector4(1, 2, 3, 4));
        assertEquals("Vector4d[1.0, 2.5, -3.0, 1.0E11]", new Vector4d(1, 2.5, -3, 1e11).toString());
    }

    // ==================== Bound ====================

    @ParameterizedTest
    @MethodSource("everyTypeAndMode")
    void displacementNeverExceedsTheAmplitude(DomainWarpType type, FractalType mode) {
        FastNoiseLite noise = warp(type, mode);
        SplittableRandom random = new SplittableRandom(1);
        for (int i = 0; i < 200_000; i++) {
            double[] d = displacement(noise, random.nextDouble(-400, 400), random.nextDouble(-400, 400),
                    random.nextDouble(-400, 400), random.nextDouble(-400, 400));
            assertTrue(length(d) <= AMP * (1 + 1e-6), type + " " + mode + " displaced " + length(d));
        }
    }

    @ParameterizedTest
    @EnumSource(DomainWarpType.class)
    void hillClimbingCannotPushOneOctavePastTheAmplitudeButGetsClose(DomainWarpType type) {
        // With one octave the fractal bounding is 1, so the bound is the amplitude itself.
        FastNoiseLite noise = warp(type, FractalType.None);
        noise.SetFractalOctaves(1);
        SplittableRandom random = new SplittableRandom(2);
        double[][] starts = new double[16][];
        double[] startLength = new double[16];
        for (int i = 0; i < 100_000; i++) {
            double[] p = {random.nextDouble(-400, 400), random.nextDouble(-400, 400), random.nextDouble(-400, 400), random.nextDouble(-400, 400)};
            double len = length(displacement(noise, p[0], p[1], p[2], p[3]));
            int weakest = 0;
            for (int k = 1; k < 16; k++) if (startLength[k] < startLength[weakest]) weakest = k;
            if (len > startLength[weakest]) { startLength[weakest] = len; starts[weakest] = p; }
        }
        double best = 0;
        for (double[] start : starts) {
            double[] p = start.clone();
            double value = length(displacement(noise, p[0], p[1], p[2], p[3]));
            for (double step = 1; step > 1e-7; ) {
                boolean improved = false;
                for (int axis = 0; axis < 4; axis++) {
                    for (int dir = -1; dir <= 1; dir += 2) {
                        double[] q = p.clone();
                        q[axis] += dir * step;
                        double v = length(displacement(noise, q[0], q[1], q[2], q[3]));
                        if (v > value) { value = v; p = q; improved = true; }
                    }
                }
                if (!improved) step *= 0.5;
            }
            best = Math.max(best, value);
        }
        assertTrue(best <= AMP * (1 + 1e-6), type + " climbed to " + best);
        assertTrue(best >= AMP * 0.95, type + " normalisation wastes range: best " + best);
    }

    // ==================== Continuity ====================

    @ParameterizedTest
    @MethodSource("everyTypeAndMode")
    void displacementIsContinuous(DomainWarpType type, FractalType mode) {
        // The largest change between neighbouring samples must shrink with their spacing.
        FastNoiseLite noise = warp(type, mode);
        SplittableRandom random = new SplittableRandom(3);
        double coarse = 0, fine = 0;
        for (int line = 0; line < 40; line++) {
            double[] p = {random.nextDouble(-400, 400), random.nextDouble(-400, 400), random.nextDouble(-400, 400), random.nextDouble(-400, 400)};
            double[] u = {random.nextDouble(-1, 1), random.nextDouble(-1, 1), random.nextDouble(-1, 1), random.nextDouble(-1, 1)};
            // Each line spans 40 world units, about two lattice cells at this frequency.
            coarse = Math.max(coarse, largestChange(noise, p, u, 0.02, 2000));
            fine = Math.max(fine, largestChange(noise, p, u, 0.002, 20000));
        }
        assertTrue(coarse < 0.02 * AMP, type + " " + mode + " slope " + coarse / 0.02);
        assertTrue(fine < 0.2 * coarse, type + " " + mode + " coarse " + coarse + " fine " + fine);
    }

    private static double largestChange(FastNoiseLite noise, double[] p, double[] u, double h, int steps) {
        double largest = 0;
        double[] previous = displacement(noise, p[0], p[1], p[2], p[3]);
        for (int s = 1; s <= steps; s++) {
            double t = s * h;
            double[] d = displacement(noise, p[0] + t * u[0], p[1] + t * u[1], p[2] + t * u[2], p[3] + t * u[3]);
            for (int i = 0; i < 4; i++) largest = Math.max(largest, Math.abs(d[i] - previous[i]));
            previous = d;
        }
        return largest;
    }

    // ==================== Precision ====================

    @ParameterizedTest
    @MethodSource("everyTypeAndMode")
    void floatAndDoubleTargetsAgreeForSmallCoordinates(DomainWarpType type, FractalType mode) {
        FastNoiseLite noise = warp(type, mode);
        SplittableRandom random = new SplittableRandom(4);
        for (int i = 0; i < 5000; i++) {
            Vector4 f = new Vector4((float) random.nextDouble(-100, 100), (float) random.nextDouble(-100, 100),
                    (float) random.nextDouble(-100, 100), (float) random.nextDouble(-100, 100));
            Vector4d d = new Vector4d(f.x, f.y, f.z, f.w);
            noise.DomainWarp(f);
            noise.DomainWarp(d);
            assertEquals(d.x, f.x, 1e-4);
            assertEquals(d.y, f.y, 1e-4);
            assertEquals(d.z, f.z, 1e-4);
            assertEquals(d.w, f.w, 1e-4);
        }
    }

    @ParameterizedTest
    @MethodSource("everyTypeAndMode")
    void doubleTargetKeepsItsDisplacementAt1e11(DomainWarpType type, FractalType mode) {
        FastNoiseLite noise = warp(type, mode);
        double far = 1e11;
        for (int axis = 0; axis < 4; axis++) {
            double[] p = {12.5, -7.25, 3.0, 40.0};
            p[axis] = far;
            double[] d = displacement(noise, p[0], p[1], p[2], p[3]);
            double[] q = p.clone();
            q[axis] += 0.01;
            double[] nearby = displacement(noise, q[0], q[1], q[2], q[3]);
            assertTrue(d[axis] != 0 && length(d) <= AMP * (1 + 1e-6), type + " " + mode + " axis " + axis + " " + Arrays.toString(d));
            for (int i = 0; i < 4; i++) assertEquals(d[i], nearby[i], 0.05, type + " " + mode + " axis " + axis);
        }
        // A float target cannot hold a displacement of at most 10 at 1e11, where its spacing is 8192.
        Vector4 f = new Vector4((float) far, 1, 2, 3);
        noise.DomainWarp(f);
        assertEquals((float) far, f.x);
    }

    // ==================== Parameters ====================

    @ParameterizedTest
    @EnumSource(DomainWarpType.class)
    void frequencyScalesTheCoordinatesAndAmplitudeScalesTheDisplacement(DomainWarpType type) {
        for (FractalType mode : new FractalType[]{FractalType.None, FractalType.DomainWarpIndependent}) {
            FastNoiseLite base = warp(type, mode);
            FastNoiseLite doubleFrequency = warp(type, mode);
            doubleFrequency.SetFrequency(FREQUENCY * 2);
            FastNoiseLite doubleAmplitude = warp(type, mode);
            doubleAmplitude.SetDomainWarpAmp(AMP * 2);
            SplittableRandom random = new SplittableRandom(5);
            for (int i = 0; i < 2000; i++) {
                // Multiples of 1/64 keep the halved coordinates and the sums exact.
                double x = random.nextInt(-20000, 20000) / 64.0, y = random.nextInt(-20000, 20000) / 64.0;
                double z = random.nextInt(-20000, 20000) / 64.0, w = random.nextInt(-20000, 20000) / 64.0;
                double[] d = displacement(base, x, y, z, w);
                assertArrayEquals(d, displacement(doubleFrequency, x / 2, y / 2, z / 2, w / 2), 1e-9, type + " " + mode);
                double[] amplified = displacement(doubleAmplitude, x, y, z, w);
                for (int k = 0; k < 4; k++) assertEquals(2 * d[k], amplified[k], 1e-9, type + " " + mode);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(DomainWarpType.class)
    void fractalModesCombineOctavesWithGainAndLacunarity(DomainWarpType type) {
        int octaves = 3;
        float gain = 0.6f;
        float lacunarity = 1.9f;
        // Fractal bounding as NoiseConfig computes it: 1 / (1 + gain + gain^2), in float.
        float octaveAmp = gain, ampSum = 1.0f;
        for (int i = 1; i < octaves; i++) {
            ampSum += octaveAmp;
            octaveAmp *= gain;
        }
        float bounding = 1 / ampSum;

        // One single-octave warp per fractal octave, configured as the processor configures it.
        FastNoiseLite[] octave = new FastNoiseLite[octaves];
        float amp = AMP * bounding;
        float freq = FREQUENCY;
        for (int i = 0; i < octaves; i++) {
            octave[i] = new FastNoiseLite(1337 + i);
            octave[i].SetDomainWarpType(type);
            octave[i].SetFractalOctaves(1);
            octave[i].SetDomainWarpAmp(amp);
            octave[i].SetFrequency(freq);
            amp *= gain;
            freq *= lacunarity;
        }

        FastNoiseLite progressive = warp(type, FractalType.DomainWarpProgressive);
        FastNoiseLite independent = warp(type, FractalType.DomainWarpIndependent);
        for (FastNoiseLite noise : new FastNoiseLite[]{progressive, independent}) {
            noise.SetFractalOctaves(octaves);
            noise.SetFractalGain(gain);
            noise.SetFractalLacunarity(lacunarity);
        }

        SplittableRandom random = new SplittableRandom(6);
        for (int i = 0; i < 2000; i++) {
            double x = random.nextDouble(-400, 400), y = random.nextDouble(-400, 400);
            double z = random.nextDouble(-400, 400), w = random.nextDouble(-400, 400);

            // Progressive: each octave warps the result of the previous one.
            Vector4d chained = new Vector4d(x, y, z, w);
            for (FastNoiseLite o : octave) o.DomainWarp(chained);
            Vector4d p = new Vector4d(x, y, z, w);
            progressive.DomainWarp(p);
            assertEquals(chained, p, type + " progressive");

            // Independent: every octave samples the original position.
            Vector4d summed = new Vector4d(x, y, z, w);
            for (FastNoiseLite o : octave) {
                double[] d = displacement(o, x, y, z, w);
                summed.x += d[0];
                summed.y += d[1];
                summed.z += d[2];
                summed.w += d[3];
            }
            Vector4d q = new Vector4d(x, y, z, w);
            independent.DomainWarp(q);
            assertEquals(summed.x, q.x, 1e-9, type + " independent");
            assertEquals(summed.y, q.y, 1e-9, type + " independent");
            assertEquals(summed.z, q.z, 1e-9, type + " independent");
            assertEquals(summed.w, q.w, 1e-9, type + " independent");
        }
    }

    // ==================== Determinism and statistics ====================

    @ParameterizedTest
    @MethodSource("everyTypeAndMode")
    void isDeterministicAndSeedSensitive(DomainWarpType type, FractalType mode) {
        FastNoiseLite noise = warp(type, mode);
        FastNoiseLite twin = warp(type, mode);
        FastNoiseLite other = warp(type, mode);
        other.SetSeed(1338);
        SplittableRandom random = new SplittableRandom(7);
        int changed = 0;
        for (int i = 0; i < 1000; i++) {
            double x = random.nextDouble(-400, 400), y = random.nextDouble(-400, 400);
            double z = random.nextDouble(-400, 400), w = random.nextDouble(-400, 400);
            double[] d = displacement(noise, x, y, z, w);
            assertArrayEquals(d, displacement(twin, x, y, z, w), 0);
            if (!Arrays.equals(d, displacement(other, x, y, z, w))) changed++;
        }
        assertTrue(changed > 990, type + " " + mode + " seed changed " + changed);
    }

    @ParameterizedTest
    @EnumSource(DomainWarpType.class)
    void everyAxisIsWarpedEquallyWithoutBias(DomainWarpType type) {
        FastNoiseLite noise = warp(type, FractalType.None);
        SplittableRandom random = new SplittableRandom(8);
        int n = 200_000;
        double[] sum = new double[4], sumSq = new double[4];
        for (int i = 0; i < n; i++) {
            double[] d = displacement(noise, random.nextDouble(-2000, 2000), random.nextDouble(-2000, 2000),
                    random.nextDouble(-2000, 2000), random.nextDouble(-2000, 2000));
            for (int k = 0; k < 4; k++) {
                sum[k] += d[k];
                sumSq[k] += d[k] * d[k];
            }
        }
        double[] std = new double[4];
        for (int k = 0; k < 4; k++) {
            double mean = sum[k] / n;
            std[k] = Math.sqrt(sumSq[k] / n - mean * mean);
            assertEquals(0, mean, 0.01 * AMP, type + " mean of axis " + k);
            assertTrue(std[k] > 0.03 * AMP, type + " axis " + k + " std " + std[k]);
        }
        double min = Arrays.stream(std).min().orElseThrow();
        double max = Arrays.stream(std).max().orElseThrow();
        assertTrue(max / min < 1.05, type + " axis spreads " + Arrays.toString(std));
    }

    @Test
    void warpedCoordinatesFeed4DNoise() {
        FastNoiseLite noise = warp(DomainWarpType.OpenSimplex2, FractalType.None);
        Vector4 coord = new Vector4(10, 20, 30, 40);
        noise.DomainWarp(coord);
        assertNotEquals(new Vector4(10, 20, 30, 40), coord);
        float value = noise.GetNoise(coord.x, coord.y, coord.z, coord.w);
        assertTrue(value >= -1 && value <= 1);
    }
}
