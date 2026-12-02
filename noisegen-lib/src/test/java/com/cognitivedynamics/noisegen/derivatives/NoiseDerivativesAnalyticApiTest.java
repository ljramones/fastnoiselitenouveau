package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Method;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Path selection, snapshots, array-writing variants and allocation behaviour. */
@DisplayName("NoiseDerivatives analytic API")
class NoiseDerivativesAnalyticApiTest {

    private static final FractalType[] FRACTALS = {
        FractalType.None, FractalType.FBm, FractalType.Ridged, FractalType.PingPong,
        FractalType.Billow, FractalType.HybridMulti
    };

    private static FastNoiseLite noise(NoiseType type, FractalType fractal) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFrequency(0.02f);
        return noise;
    }

    @ParameterizedTest
    @EnumSource(NoiseType.class)
    @DisplayName("Every noise type and fractal uses the analytic path in 2D and 3D")
    void analyticPathIsUsedForEveryConfiguration(NoiseType type) {
        for (FractalType fractal : FRACTALS) {
            FastNoiseLite field = noise(type, fractal);
            NoiseDerivatives derivatives = new NoiseDerivatives(field);
            assertTrue(derivatives.supportsAnalyticalDerivatives());
            assertTrue(derivatives.isUsingAnalytical());

            // The analytic result does not depend on the finite-difference step.
            float[] fine = new float[4];
            float[] coarse = new float[4];
            derivatives.setEpsilon(1e-3f);
            derivatives.getNoiseWithGradient3D(13.7, -42.1, 8.3, fine, 0);
            derivatives.setEpsilon(25f);
            derivatives.getNoiseWithGradient3D(13.7, -42.1, 8.3, coarse, 0);
            assertArrayEquals(fine, coarse, 0f, type + "/" + fractal + " 3D");
            derivatives.getNoiseWithGradient2D(13.7, -42.1, coarse, 0);
            derivatives.setEpsilon(1e-3f);
            derivatives.getNoiseWithGradient2D(13.7, -42.1, fine, 0);
            assertArrayEquals(fine, coarse, 0f, type + "/" + fractal + " 2D");

            // With the analytic path off, the numerical path follows the step.
            derivatives.setUseAnalytical(false);
            assertFalse(derivatives.isUsingAnalytical());
            float[] numerical = derivatives.getGradient3D(13.7f, -42.1f, 8.3f);
            derivatives.setEpsilon(25f);
            float[] wide = derivatives.getGradient3D(13.7f, -42.1f, 8.3f);
            if (!(type == NoiseType.Cellular && fractal == FractalType.None)) {
                assertNotEquals(numerical[0], wide[0], type + "/" + fractal);
            }
        }
    }

    @Test
    @DisplayName("The numerical fallback still matches central differences of GetNoise")
    void numericalFallbackMatchesCentralDifferences() {
        FastNoiseLite field = noise(NoiseType.OpenSimplex2S, FractalType.FBm);
        NoiseDerivatives derivatives = new NoiseDerivatives(field, 0.25f);
        derivatives.setUseAnalytical(false);
        float[] out = new float[4];
        double x = 3.5, y = -7.25, z = 11;
        derivatives.getNoiseWithGradient3D(x, y, z, out, 0);
        int seed = field.GetSeed();
        assertEquals(field.getNoiseWithSeed(seed, x, y, z), out[0]);
        assertEquals((float) ((field.getNoiseWithSeed(seed, x + .25, y, z) - field.getNoiseWithSeed(seed, x - .25, y, z)) / .5),
                out[1]);
        assertEquals((float) ((field.getNoiseWithSeed(seed, x, y, z + .25) - field.getNoiseWithSeed(seed, x, y, z - .25)) / .5),
                out[3]);
    }

    @Test
    @DisplayName("Finite differences spike at a 3D OpenSimplex2 value step; the analytic gradient does not")
    void analyticGradientIgnoresOpenSimplex2ValueSteps() {
        FastNoiseLite field = noise(NoiseType.OpenSimplex2, FractalType.None);
        field.SetFrequency(1);
        NoiseDerivatives analytic = NoiseDerivatives.snapshot(field);
        NoiseDerivatives numerical = new NoiseDerivatives(field, 1e-5f);
        numerical.setUseAnalytical(false);
        Random random = new Random(11);
        float[] g = new float[3];
        int stepsFound = 0;
        for (int line = 0; line < 400 && stepsFound < 5; line++) {
            double y = random.nextDouble() * 50;
            double z = random.nextDouble() * 50;
            double x0 = random.nextDouble() * 50;
            double previous = field.getNoiseWithSeed(1337, x0, y, z);
            for (int k = 1; k < 4000; k++) {
                double x = x0 + k * 2e-5;
                double value = field.getNoiseWithSeed(1337, x, y, z);
                // A smooth stretch changes by at most a few 1e-4 over 2e-5; a step changes by more.
                if (Math.abs(value - previous) > 2e-4) {
                    double mid = x - 1e-5;
                    float spike = numerical.getGradient3D((float) mid, (float) y, (float) z)[0];
                    analytic.getGradient3D(mid, y, z, g, 0);
                    assertTrue(Math.abs(spike) > 10, "finite difference across the step: " + spike);
                    assertTrue(Math.abs(g[0]) < 5, "analytic gradient at the step: " + g[0]);
                    stepsFound++;
                    break;
                }
                previous = value;
            }
        }
        assertTrue(stepsFound >= 3, "expected to find value steps, found " + stepsFound);
    }

    @Test
    @DisplayName("A snapshot keeps its settings; a live instance follows the noise")
    void snapshotKeepsSettings() {
        FastNoiseLite field = noise(NoiseType.Perlin, FractalType.FBm);
        NoiseDerivatives live = new NoiseDerivatives(field);
        NoiseDerivatives frozen = NoiseDerivatives.snapshot(field);
        assertFalse(live.isSnapshot());
        assertTrue(frozen.isSnapshot());
        float before = field.GetNoise(5, 6, 7);
        field.SetNoiseType(NoiseType.Value);
        field.SetSeed(99);
        float[] out = new float[4];
        assertEquals(before, frozen.getNoiseWithGradient3D(5, 6, 7, out, 0));
        assertEquals(field.GetNoise(5, 6, 7), live.getNoiseWithGradient3D(5, 6, 7, out, 0));
        assertNotEquals(before, field.GetNoise(5, 6, 7));
    }

    @Test
    @DisplayName("Array-writing variants agree with the allocating methods and respect the offset")
    void arrayVariantsMatchAllocatingMethods() {
        FastNoiseLite field = noise(NoiseType.OpenSimplex2S, FractalType.Ridged);
        NoiseDerivatives derivatives = new NoiseDerivatives(field);
        float x = 12.5f, y = -3.25f, z = 40f;
        float[] buffer = new float[10];
        java.util.Arrays.fill(buffer, Float.NaN);

        var two = derivatives.getNoiseWithGradient2D(x, y);
        assertEquals(two.value, derivatives.getNoiseWithGradient2D(x, y, buffer, 2));
        assertArrayEquals(new float[] {two.value, two.dx, two.dy}, java.util.Arrays.copyOfRange(buffer, 2, 5));
        assertTrue(Float.isNaN(buffer[1]) && Float.isNaN(buffer[5]), "writes only its own elements");

        derivatives.getGradient2D(x, y, buffer, 7);
        assertArrayEquals(derivatives.getGradient2D(x, y), java.util.Arrays.copyOfRange(buffer, 7, 9));

        var three = derivatives.getNoiseWithGradient3D(x, y, z);
        derivatives.getNoiseWithGradient3D(x, y, z, buffer, 6);
        assertArrayEquals(new float[] {three.value, three.dx, three.dy, three.dz},
                java.util.Arrays.copyOfRange(buffer, 6, 10));
        derivatives.getGradient3D(x, y, z, buffer, 1);
        assertArrayEquals(derivatives.getGradient3D(x, y, z), java.util.Arrays.copyOfRange(buffer, 1, 4));

        derivatives.computeNormal2D(x, y, 8f, buffer, 3);
        assertArrayEquals(derivatives.computeNormal2D(x, y, 8f), java.util.Arrays.copyOfRange(buffer, 3, 6));
        derivatives.computeNormal3D(x, y, z, buffer, 0);
        assertArrayEquals(derivatives.computeNormal3D(x, y, z), java.util.Arrays.copyOfRange(buffer, 0, 3));

        // The normal is (-h dx, -h dy, 1) normalized.
        float[] normal = derivatives.computeNormal2D(x, y, 8f);
        float length = (float) Math.sqrt(64 * two.dx * two.dx + 64 * two.dy * two.dy + 1);
        assertArrayEquals(new float[] {-8 * two.dx / length, -8 * two.dy / length, 1 / length}, normal, 1e-6f);
    }

    @Test
    @DisplayName("Normal maps use the analytic gradient")
    void normalMapsUseAnalyticGradient() {
        FastNoiseLite field = noise(NoiseType.Perlin, FractalType.Billow);
        NoiseDerivatives derivatives = new NoiseDerivatives(field);
        float[][][] map = derivatives.generateNormalMap(-3f, 4f, 5, 4, 0.75f, 6f);
        byte[] rgb = derivatives.generateNormalMapRGB(-3f, 4f, 5, 4, 0.75f, 6f);
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 4; j++) {
                float[] expected = derivatives.computeNormal2D(-3f + i * 0.75f, 4f + j * 0.75f, 6f);
                assertArrayEquals(expected, map[i][j]);
                int index = (j * 5 + i) * 3;
                assertEquals((byte) ((expected[0] + 1f) * 127.5f), rgb[index]);
                assertEquals((byte) ((expected[2] + 1f) * 127.5f), rgb[index + 2]);
            }
        }
    }

    @Test
    @DisplayName("Invalid destinations are rejected with IllegalArgumentException")
    void invalidDestinationsAreRejected() {
        NoiseDerivatives derivatives = NoiseDerivatives.snapshot(new FastNoiseLite());
        assertThrows(IllegalArgumentException.class, () -> derivatives.getNoiseWithGradient2D(0, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getNoiseWithGradient2D(0, 0, new float[2], 0));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getGradient2D(0, 0, new float[3], 2));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getGradient2D(0, 0, new float[3], -1));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getNoiseWithGradient3D(0, 0, 0, new float[4], 1));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getGradient3D(0, 0, 0, new float[2], 0));
        assertThrows(IllegalArgumentException.class, () -> derivatives.computeNormal2D(0, 0, 1, new float[5], 3));
        assertThrows(IllegalArgumentException.class, () -> derivatives.computeNormal3D(0, 0, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> derivatives.getGradient2D(0, 0, new float[2], Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> new NoiseDerivatives(null));
        assertThrows(IllegalArgumentException.class, () -> NoiseDerivatives.snapshot(null));
    }

    /**
     * Reads {@code com.sun.management.ThreadMXBean.getCurrentThreadAllocatedBytes()} through
     * reflection, because the library module, into which the tests are patched, does not read
     * the management modules. Returns {@code null} where the JVM does not support it.
     */
    private static Method allocatedBytesCounter(Object[] bean) {
        try {
            Object threads = Class.forName("java.lang.management.ManagementFactory")
                    .getMethod("getThreadMXBean").invoke(null);
            Class<?> extended = Class.forName("com.sun.management.ThreadMXBean");
            if (!extended.isInstance(threads)) return null;
            if (!(Boolean) extended.getMethod("isThreadAllocatedMemoryEnabled").invoke(threads)) return null;
            bean[0] = threads;
            return extended.getMethod("getCurrentThreadAllocatedBytes");
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    @Test
    @DisplayName("Snapshot array-writing variants do not allocate")
    void snapshotVariantsDoNotAllocate() throws ReflectiveOperationException {
        Object[] bean = new Object[1];
        Method allocatedBytes = allocatedBytesCounter(bean);
        assumeTrue(allocatedBytes != null, "per-thread allocation counter not available");

        NoiseDerivatives[] snapshots = new NoiseDerivatives[] {
            NoiseDerivatives.snapshot(noise(NoiseType.OpenSimplex2, FractalType.None)),
            NoiseDerivatives.snapshot(noise(NoiseType.OpenSimplex2S, FractalType.FBm)),
            NoiseDerivatives.snapshot(noise(NoiseType.Perlin, FractalType.Ridged)),
            NoiseDerivatives.snapshot(noise(NoiseType.ValueCubic, FractalType.PingPong)),
            NoiseDerivatives.snapshot(noise(NoiseType.Value, FractalType.HybridMulti)),
            NoiseDerivatives.snapshot(cellular()),
        };
        float[] out = new float[4];
        // Warm up so that the measured loop runs compiled code.
        for (int i = 0; i < 30_000; i++) {
            sampleAll(snapshots, i, out);
        }
        long before = (Long) allocatedBytes.invoke(bean[0]);
        float sink = 0;
        for (int i = 0; i < 20_000; i++) {
            sink += sampleAll(snapshots, i, out);
        }
        long allocated = (Long) allocatedBytes.invoke(bean[0]) - before;
        assertFalse(Float.isNaN(sink));
        // 20,000 iterations x 6 configurations x 6 calls. Allow a few hundred bytes for the
        // reflective calls that take the measurement.
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes");
    }

    @Test
    @DisplayName("The allocation counter sees the allocating API (control for the test above)")
    void allocationCounterSeesAllocatingApi() throws ReflectiveOperationException {
        Object[] bean = new Object[1];
        Method allocatedBytes = allocatedBytesCounter(bean);
        assumeTrue(allocatedBytes != null, "per-thread allocation counter not available");
        NoiseDerivatives live = new NoiseDerivatives(noise(NoiseType.Perlin, FractalType.None));
        float sink = 0;
        for (int i = 0; i < 30_000; i++) sink += live.getGradient2D(i, i)[0];
        long before = (Long) allocatedBytes.invoke(bean[0]);
        for (int i = 0; i < 1_000; i++) sink += live.getGradient2D(i, i)[0];
        long allocated = (Long) allocatedBytes.invoke(bean[0]) - before;
        assertFalse(Float.isNaN(sink));
        // getGradient2D(x, y) returns a new float[2] per call, at least 24 bytes each.
        assertTrue(allocated > 10_000, "the comparison above should be able to see allocation: " + allocated);
    }

    private static FastNoiseLite cellular() {
        FastNoiseLite noise = noise(NoiseType.Cellular, FractalType.None);
        noise.SetCellularDistanceFunction(CellularDistanceFunction.Euclidean);
        return noise;
    }

    private static float sampleAll(NoiseDerivatives[] snapshots, int i, float[] out) {
        float sum = 0;
        double x = i * 0.37;
        double y = i * -0.21;
        double z = i * 0.13;
        for (NoiseDerivatives d : snapshots) {
            sum += d.getNoiseWithGradient2D(x, y, out, 0);
            d.getGradient2D(x, y, out, 1);
            sum += d.getNoiseWithGradient3D(x, y, z, out, 0);
            d.getGradient3D(x, y, z, out, 1);
            d.computeNormal2D(x, y, 4f, out, 1);
            d.computeNormal3D(x, y, z, out, 1);
            sum += out[1];
        }
        return sum;
    }
}
