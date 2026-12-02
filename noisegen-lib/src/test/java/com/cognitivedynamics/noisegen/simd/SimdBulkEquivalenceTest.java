package com.cognitivedynamics.noisegen.simd;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.NoiseTypes;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Proves that the SIMD kernels are bit-identical to the scalar path. Surefire runs this class
 * twice: with {@code --add-modules jdk.incubator.vector} (kernels active) and without (scalar
 * fallback); {@link #simdModeMatchesTheSurefireExecution()} checks that each run is in the
 * mode it claims, so the equivalence checks below exercise the kernels in the first run.
 */
class SimdBulkEquivalenceTest {

    private static final NoiseType[] KERNEL_TYPES = {NoiseType.OpenSimplex2, NoiseType.Perlin, NoiseType.Value};

    @AfterEach
    void restoreKernels() {
        SimdSupport.setEnabled(true);
    }

    @Test
    void simdModeMatchesTheSurefireExecution() {
        String expected = System.getProperty("noisegen.test.expectSimd");
        assumeTrue(expected != null, "Run by an IDE without the surefire property");
        boolean simd = Boolean.parseBoolean(expected);
        assertEquals(simd, ModuleLayer.boot().findModule("jdk.incubator.vector").isPresent());
        assertEquals(simd, SimdSupport.isModulePresent());
        assertEquals(simd, FastNoiseLite.isSimdActive(), SimdSupport.describe());
    }

    @Test
    void theKernelsCannotBeEnabledWithoutTheModule() {
        SimdSupport.setEnabled(true);
        assertEquals(SimdSupport.isModulePresent(), SimdSupport.isActive());
        SimdSupport.setEnabled(false);
        assertFalse(SimdSupport.isActive());
        assertFalse(FastNoiseLite.isSimdActive());
    }

    /** The kernels must actually write the samples, or the equivalence tests would only test the scalar path. */
    @ParameterizedTest
    @EnumSource(NoiseType.class)
    void supportedConfigurationsRunOnTheKernels(NoiseType type) {
        assumeTrue(SimdSupport.isActive(), "SIMD kernels inactive in this run");
        boolean kernel = Arrays.asList(KERNEL_TYPES).contains(type);
        for (FractalType fractal : FractalType.values()) {
            NoiseConfig config = config(type, fractal);
            float[] dest = new float[100];
            int written2D = SimdSupport.fill2D(config, 7, dest, 0, 100, 1.5, 0.75, true, -3, 0, false);
            int written3D = SimdSupport.fill3D(config, 7, dest, 0, 100,
                    1.5, 0.75, true, -3, 0, false, 9, 0.5, true);
            assertEquals(kernel ? 100 : 0, written2D, type + " " + fractal);
            assertEquals(kernel ? 100 : 0, written3D, type + " " + fractal);
        }
    }

    @ParameterizedTest
    @EnumSource(FractalType.class)
    void everyKernelMatchesTheScalarPathForEveryFractalType(FractalType fractal) {
        SplittableRandom random = new SplittableRandom(fractal.ordinal() * 7919L + 1);
        for (NoiseType type : KERNEL_TYPES) {
            for (RotationType3D rotation : RotationType3D.values()) {
                for (int trial = 0; trial < 6; trial++) {
                    FastNoiseLite noise = randomNoise(random, type, fractal, rotation);
                    checkRandomFills(noise, random, type + "/" + fractal + "/" + rotation + " trial " + trial);
                }
            }
        }
    }

    @Test
    void randomizedConfigurationsMatchTheScalarPath() {
        SplittableRandom random = new SplittableRandom(0x5EED);
        for (int trial = 0; trial < 3000; trial++) {
            NoiseType type = KERNEL_TYPES[random.nextInt(KERNEL_TYPES.length)];
            FractalType fractal = FractalType.values()[random.nextInt(FractalType.values().length)];
            RotationType3D rotation = RotationType3D.values()[random.nextInt(3)];
            FastNoiseLite noise = randomNoise(random, type, fractal, rotation);
            checkRandomFills(noise, random, "trial " + trial + " " + type + "/" + fractal + "/" + rotation);
        }
    }

    @Test
    void coordinatesNearOneBillionAndAcrossTheIntCellBoundaryMatch() {
        SplittableRandom random = new SplittableRandom(99);
        double[] centres = {1e9, -1e9, 2147483647.5, -2147483648.5, 4294967296.25, 3.3e12, -7.7e13};
        for (NoiseType type : KERNEL_TYPES) {
            for (FractalType fractal : new FractalType[] {FractalType.None, FractalType.FBm, FractalType.HybridMulti}) {
                for (double centre : centres) {
                    FastNoiseLite noise = new FastNoiseLite(random.nextInt());
                    noise.SetNoiseType(type);
                    noise.SetFractalType(fractal);
                    noise.SetFrequency(1f);
                    noise.SetFractalOctaves(4);
                    String label = type + "/" + fractal + " at " + centre;
                    checkGrid2D(noise, noise.GetSeed(), 37, 5, centre, -centre * 0.5, 0.37, -0.29, 3, label);
                    checkGrid3D(noise, noise.GetSeed(), 19, 3, 2, centre, centre * 0.25, -centre, 0.41, 0.13, -0.77, 1, label);
                    noise.SetFrequency(0.01f);
                    checkGrid2D(noise, noise.GetSeed(), 37, 5, centre, centre, 13.7, 7.1, 0, label + " f=0.01");
                }
            }
        }
    }

    @Test
    void latticeBoundariesHalfIntegersAndSignedZerosMatch() {
        // Exact integers and halves hit the floor and round-half-away branches; -0.0 and
        // zero steps check that signed zeros pass through the double pipeline unchanged.
        double[] starts = {0.0, -0.0, -1.0, -0.5, 0.5, -2.5, 3.5, -1e-300, 1e-300};
        double[] steps = {0.5, -0.5, 0.25, 0.0, 1.0};
        for (NoiseType type : KERNEL_TYPES) {
            for (RotationType3D rotation : RotationType3D.values()) {
                FastNoiseLite noise = new FastNoiseLite(31);
                noise.SetNoiseType(type);
                noise.SetRotationType3D(rotation);
                noise.SetFrequency(1f);
                for (FractalType fractal : new FractalType[] {FractalType.None, FractalType.PingPong}) {
                    noise.SetFractalType(fractal);
                    for (double start : starts) {
                        for (double step : steps) {
                            String label = type + "/" + rotation + "/" + fractal + " start " + start + " step " + step;
                            checkLine2D(noise, 9, 23, start, -start, step, -step, 0, label);
                            checkLine3D(noise, 9, 23, start, start, -start, step, step * 0.5, -step, 0, label);
                            checkGrid3D(noise, 9, 7, 2, 2, start, -0.0, start, step, step, 0.5, 0, label);
                        }
                    }
                }
            }
        }
    }

    @Test
    void manyOctavesAndExtremeFractalSettingsMatch() {
        SplittableRandom random = new SplittableRandom(4242);
        for (NoiseType type : KERNEL_TYPES) {
            for (FractalType fractal : FractalType.values()) {
                FastNoiseLite noise = new FastNoiseLite(-77);
                noise.SetNoiseType(type);
                noise.SetFractalType(fractal);
                noise.SetFractalOctaves(12);
                noise.SetFractalLacunarity(2.75f);
                noise.SetFractalGain(-0.8f);
                noise.SetFractalWeightedStrength(-1.5f);
                noise.SetFractalPingPongStrength(7.25f);
                noise.SetFrequency(0.37f);
                checkRandomFills(noise, random, type + "/" + fractal + " extreme settings");
            }
        }
    }

    @Test
    void everyRowLengthUpToTwoChunksMatches() {
        // Lengths that are not multiples of the lane counts exercise the padded tail lanes.
        for (NoiseType type : KERNEL_TYPES) {
            FastNoiseLite noise = new FastNoiseLite(1234);
            noise.SetNoiseType(type);
            noise.SetFractalType(FractalType.FBm);
            noise.SetFrequency(0.37f);
            for (int width = 0; width <= 130; width++) {
                checkGrid2D(noise, 5, width, 2, -17.25, 3.5, 0.61, 1.3, width % 5, type + " width " + width);
                checkLine3D(noise, 6, width, -9.5, 11.25, 2.5, 0.31, -0.47, 0.83, width % 3, type + " width " + width);
            }
        }
    }

    @Test
    void zeroAndNegativeFrequenciesMatch() {
        for (NoiseType type : KERNEL_TYPES) {
            for (float frequency : new float[] {0f, -0.05f, -3.5f, Float.MIN_VALUE}) {
                FastNoiseLite noise = new FastNoiseLite(77);
                noise.SetNoiseType(type);
                noise.SetFractalType(FractalType.Ridged);
                noise.SetFrequency(frequency);
                checkGrid2D(noise, 1, 21, 3, -40, 25, 1.75, -0.5, 1, type + " f=" + frequency);
                checkGrid3D(noise, 2, 9, 3, 3, 8, -6, 2, 0.75, 1.5, -2.25, 0, type + " f=" + frequency);
            }
        }
    }

    @Test
    void outOfRangeSamplesFailAtTheSameIndexWithTheSamePrefix() {
        for (NoiseType type : KERNEL_TYPES) {
            FastNoiseLite noise = new FastNoiseLite(3);
            noise.SetNoiseType(type);
            noise.SetFrequency(1f);
            noise.SetFractalType(FractalType.FBm);
            noise.SetFractalOctaves(3);
            // Octave 2 scales by 4 (and OpenSimplex2 skews by about 1.37), so its lattice
            // coordinate leaves the 64-bit range part way along the line.
            double start = 1.5e18;
            double step = 2e16;
            int count = 100;
            int expectedFailure = -1;
            float[] expected = new float[count];
            Arrays.fill(expected, Float.NaN);
            for (int i = 0; i < count; i++) {
                try {
                    expected[i] = noise.getNoiseWithSeed(3, start + i * step, 1.5);
                } catch (IllegalArgumentException e) {
                    expectedFailure = i;
                    break;
                }
            }
            assertTrue(expectedFailure > 0, "the probe line must leave the range part way");
            for (boolean simd : new boolean[] {true, false}) {
                SimdSupport.setEnabled(simd);
                float[] dest = new float[count];
                Arrays.fill(dest, Float.NaN);
                assertThrows(IllegalArgumentException.class,
                        () -> noise.fillLine2D(3, dest, 0, count, start, 1.5, step, 0));
                assertArrayEquals(bits(expected), bits(dest), type + " simd=" + simd);
            }
        }
    }

    @Test
    void kernelsAndScalarPathAgreeOnALargeGrid() {
        assumeTrue(SimdSupport.isModulePresent(), "Needs the Vector API module");
        for (NoiseType type : KERNEL_TYPES) {
            FastNoiseLite noise = new FastNoiseLite(2024);
            noise.SetNoiseType(type);
            noise.SetFractalType(FractalType.FBm);
            noise.SetFractalOctaves(5);
            float[] simd = new float[300 * 200];
            float[] scalar = new float[simd.length];
            SimdSupport.setEnabled(true);
            noise.fillGrid2D(simd, 0, 300, 200, -1500, 800, 3.3, 2.7);
            SimdSupport.setEnabled(false);
            noise.fillGrid2D(scalar, 0, 300, 200, -1500, 800, 3.3, 2.7);
            assertArrayEquals(bits(scalar), bits(simd), type.toString());
        }
    }

    // ---- Helpers ------------------------------------------------------------------------------

    private static NoiseConfig config(NoiseType type, FractalType fractal) {
        NoiseConfig config = new NoiseConfig();
        config.setNoiseType(NoiseTypes.NoiseType.valueOf(type.name()));
        config.setFractalType(NoiseTypes.FractalType.valueOf(fractal.name()));
        return config;
    }

    private static FastNoiseLite randomNoise(SplittableRandom random, NoiseType type, FractalType fractal,
                                             RotationType3D rotation) {
        FastNoiseLite noise = new FastNoiseLite(random.nextInt());
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetRotationType3D(rotation);
        noise.SetFrequency(randomFrequency(random));
        noise.SetFractalOctaves(1 + random.nextInt(6));
        noise.SetFractalLacunarity((float) (0.5 + random.nextDouble() * 3));
        noise.SetFractalGain((float) (random.nextDouble() * 1.6 - 0.3));
        noise.SetFractalWeightedStrength((float) random.nextDouble());
        noise.SetFractalPingPongStrength((float) (0.5 + random.nextDouble() * 3));
        return noise;
    }

    private static float randomFrequency(SplittableRandom random) {
        return switch (random.nextInt(6)) {
            case 0 -> 1f;
            case 1 -> (float) -Math.pow(10, random.nextDouble(-4, 1));
            default -> (float) Math.pow(10, random.nextDouble(-4, 1.3));
        };
    }

    private static double randomCoordinate(SplittableRandom random) {
        return switch (random.nextInt(5)) {
            case 0 -> random.nextDouble(-50, 50);
            case 1 -> random.nextDouble(-1e9 - 1e4, -1e9 + 1e4);
            case 2 -> random.nextDouble(1e9 - 1e4, 1e9 + 1e4);
            case 3 -> random.nextDouble(-1e5, 1e5);
            default -> Math.rint(random.nextDouble(-1000, 1000)) + 0.5;
        };
    }

    private static double randomStep(SplittableRandom random) {
        return switch (random.nextInt(6)) {
            case 0 -> 0;
            case 1 -> 1;
            case 2 -> -random.nextDouble(0.01, 5);
            default -> random.nextDouble(0.001, 7);
        };
    }

    private static void checkRandomFills(FastNoiseLite noise, SplittableRandom random, String label) {
        int seed = random.nextInt();
        int width = 1 + random.nextInt(40);
        int height = 1 + random.nextInt(4);
        int depth = 1 + random.nextInt(3);
        int offset = random.nextInt(5);
        checkGrid2D(noise, seed, width, height, randomCoordinate(random), randomCoordinate(random),
                randomStep(random), randomStep(random), offset, label);
        checkGrid3D(noise, seed, width, height, depth, randomCoordinate(random), randomCoordinate(random),
                randomCoordinate(random), randomStep(random), randomStep(random), randomStep(random), offset, label);
        checkLine2D(noise, seed, width * height, randomCoordinate(random), randomCoordinate(random),
                randomStep(random), randomStep(random), offset, label);
        checkLine3D(noise, seed, width * height, randomCoordinate(random), randomCoordinate(random),
                randomCoordinate(random), randomStep(random), randomStep(random), randomStep(random), offset, label);
    }

    static void checkGrid2D(FastNoiseLite noise, int seed, int width, int height, double startX, double startY,
                            double stepX, double stepY, int offset, String label) {
        float[] dest = new float[offset + width * height + 3];
        Arrays.fill(dest, Float.NaN);
        noise.fillGrid2D(seed, dest, offset, width, height, startX, startY, stepX, stepY);
        float[] expected = new float[dest.length];
        Arrays.fill(expected, Float.NaN);
        for (int j = 0; j < height; j++) {
            for (int i = 0; i < width; i++) {
                expected[offset + j * width + i] = noise.getNoiseWithSeed(seed, startX + i * stepX, startY + j * stepY);
            }
        }
        assertArrayEquals(bits(expected), bits(dest), () -> label + " grid2D " + width + "x" + height
                + " start (" + startX + ", " + startY + ") step (" + stepX + ", " + stepY + ")");
    }

    static void checkGrid3D(FastNoiseLite noise, int seed, int width, int height, int depth,
                            double startX, double startY, double startZ,
                            double stepX, double stepY, double stepZ, int offset, String label) {
        float[] dest = new float[offset + width * height * depth + 3];
        Arrays.fill(dest, Float.NaN);
        noise.fillGrid3D(seed, dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
        float[] expected = new float[dest.length];
        Arrays.fill(expected, Float.NaN);
        for (int k = 0; k < depth; k++) {
            for (int j = 0; j < height; j++) {
                for (int i = 0; i < width; i++) {
                    expected[offset + (k * height + j) * width + i] = noise.getNoiseWithSeed(seed,
                            startX + i * stepX, startY + j * stepY, startZ + k * stepZ);
                }
            }
        }
        assertArrayEquals(bits(expected), bits(dest), () -> label + " grid3D " + width + "x" + height + "x" + depth
                + " start (" + startX + ", " + startY + ", " + startZ + ")");
    }

    static void checkLine2D(FastNoiseLite noise, int seed, int count, double startX, double startY,
                            double stepX, double stepY, int offset, String label) {
        float[] dest = new float[offset + count];
        noise.fillLine2D(seed, dest, offset, count, startX, startY, stepX, stepY);
        float[] expected = new float[dest.length];
        for (int i = 0; i < count; i++) {
            expected[offset + i] = noise.getNoiseWithSeed(seed, startX + i * stepX, startY + i * stepY);
        }
        assertArrayEquals(bits(expected), bits(dest), () -> label + " line2D");
    }

    static void checkLine3D(FastNoiseLite noise, int seed, int count, double startX, double startY, double startZ,
                            double stepX, double stepY, double stepZ, int offset, String label) {
        float[] dest = new float[offset + count];
        noise.fillLine3D(seed, dest, offset, count, startX, startY, startZ, stepX, stepY, stepZ);
        float[] expected = new float[dest.length];
        for (int i = 0; i < count; i++) {
            expected[offset + i] = noise.getNoiseWithSeed(seed, startX + i * stepX, startY + i * stepY, startZ + i * stepZ);
        }
        assertArrayEquals(bits(expected), bits(dest), () -> label + " line3D");
    }

    static int[] bits(float[] values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < values.length; i++) bits[i] = Float.floatToRawIntBits(values[i]);
        return bits;
    }
}
