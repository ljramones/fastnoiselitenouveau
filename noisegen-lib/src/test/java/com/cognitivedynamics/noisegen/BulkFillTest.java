package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import com.cognitivedynamics.noisegen.field.NoiseField2D;
import com.cognitivedynamics.noisegen.field.NoiseField3D;
import com.cognitivedynamics.noisegen.field.NoiseField4D;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bulk fills on the facade: every value must equal the single-point
 * {@code getNoiseWithSeed} call bit for bit. Surefire runs this class with and without the
 * Vector API module, so both the SIMD kernels and the scalar path are checked.
 */
class BulkFillTest {

    static Stream<Arguments> everyConfiguration() {
        List<Arguments> configurations = new ArrayList<>();
        for (NoiseType type : NoiseType.values()) {
            for (FractalType fractal : FractalType.values()) {
                configurations.add(Arguments.of(type, fractal));
            }
        }
        return configurations.stream();
    }

    private static FastNoiseLite noise(NoiseType type, FractalType fractal) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFrequency(0.043f);
        noise.SetFractalOctaves(4);
        noise.SetFractalWeightedStrength(0.3f);
        return noise;
    }

    private static int[] bits(float[] values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < values.length; i++) bits[i] = Float.floatToRawIntBits(values[i]);
        return bits;
    }

    private static float[] sentinel(int length) {
        float[] values = new float[length];
        Arrays.fill(values, -123.25f);
        return values;
    }

    @Nested
    class EveryNoiseAndFractalType {

        @ParameterizedTest
        @MethodSource("com.cognitivedynamics.noisegen.BulkFillTest#everyConfiguration")
        void grid2DMatchesSinglePointSampling(NoiseType type, FractalType fractal) {
            FastNoiseLite noise = noise(type, fractal);
            int width = 23, height = 7, offset = 5, seed = -42;
            double startX = -310.25, startY = 77.5, stepX = 1.75, stepY = -2.5;
            float[] dest = sentinel(offset + width * height + 4);
            noise.fillGrid2D(seed, dest, offset, width, height, startX, startY, stepX, stepY);
            float[] expected = sentinel(dest.length);
            for (int j = 0; j < height; j++) {
                for (int i = 0; i < width; i++) {
                    expected[offset + j * width + i] =
                            noise.getNoiseWithSeed(seed, startX + i * stepX, startY + j * stepY);
                }
            }
            assertArrayEquals(bits(expected), bits(dest));
        }

        @ParameterizedTest
        @MethodSource("com.cognitivedynamics.noisegen.BulkFillTest#everyConfiguration")
        void grid3DMatchesSinglePointSamplingForEveryRotation(NoiseType type, FractalType fractal) {
            for (RotationType3D rotation : RotationType3D.values()) {
                FastNoiseLite noise = noise(type, fractal);
                noise.SetRotationType3D(rotation);
                int width = 11, height = 4, depth = 3, offset = 2, seed = 99;
                double startX = 12.5, startY = -40.25, startZ = 3.0, stepX = 0.9, stepY = 1.3, stepZ = -2.2;
                float[] dest = sentinel(offset + width * height * depth + 3);
                noise.fillGrid3D(seed, dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ);
                float[] expected = sentinel(dest.length);
                for (int k = 0; k < depth; k++) {
                    for (int j = 0; j < height; j++) {
                        for (int i = 0; i < width; i++) {
                            expected[offset + (k * height + j) * width + i] = noise.getNoiseWithSeed(seed,
                                    startX + i * stepX, startY + j * stepY, startZ + k * stepZ);
                        }
                    }
                }
                assertArrayEquals(bits(expected), bits(dest), rotation.toString());
            }
        }

        @ParameterizedTest
        @MethodSource("com.cognitivedynamics.noisegen.BulkFillTest#everyConfiguration")
        void grid4DSliceMatchesSinglePointSampling(NoiseType type, FractalType fractal) {
            FastNoiseLite noise = noise(type, fractal);
            int width = 9, height = 3, depth = 2, offset = 1, seed = 5;
            double startX = -3, startY = 8.5, startZ = 0.25, w = 17.75, stepX = 0.6, stepY = 0.4, stepZ = 1.1;
            float[] dest = sentinel(offset + width * height * depth + 2);
            noise.fillGrid4D(seed, dest, offset, width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ);
            float[] expected = sentinel(dest.length);
            for (int k = 0; k < depth; k++) {
                for (int j = 0; j < height; j++) {
                    for (int i = 0; i < width; i++) {
                        expected[offset + (k * height + j) * width + i] = noise.getNoiseWithSeed(seed,
                                startX + i * stepX, startY + j * stepY, startZ + k * stepZ, w);
                    }
                }
            }
            assertArrayEquals(bits(expected), bits(dest));
        }

        @ParameterizedTest
        @MethodSource("com.cognitivedynamics.noisegen.BulkFillTest#everyConfiguration")
        void lineFillsMatchSinglePointSampling(NoiseType type, FractalType fractal) {
            FastNoiseLite noise = noise(type, fractal);
            int count = 75, offset = 3, seed = 2024;
            float[] line2 = sentinel(offset + count + 1);
            float[] line3 = sentinel(offset + count + 1);
            float[] line4 = sentinel(offset + count + 1);
            noise.fillLine2D(seed, line2, offset, count, 5.5, -9.25, 0.75, 1.125);
            noise.fillLine3D(seed, line3, offset, count, 5.5, -9.25, 40, 0.75, 1.125, -0.3);
            noise.fillLine4D(seed, line4, offset, count, 5.5, -9.25, 40, 2, 0.75, 1.125, -0.3, 0.05);
            float[] expected2 = sentinel(line2.length);
            float[] expected3 = sentinel(line3.length);
            float[] expected4 = sentinel(line4.length);
            for (int i = 0; i < count; i++) {
                expected2[offset + i] = noise.getNoiseWithSeed(seed, 5.5 + i * 0.75, -9.25 + i * 1.125);
                expected3[offset + i] = noise.getNoiseWithSeed(seed, 5.5 + i * 0.75, -9.25 + i * 1.125, 40 + i * -0.3);
                expected4[offset + i] = noise.getNoiseWithSeed(seed, 5.5 + i * 0.75, -9.25 + i * 1.125,
                        40 + i * -0.3, 2 + i * 0.05);
            }
            assertArrayEquals(bits(expected2), bits(line2));
            assertArrayEquals(bits(expected3), bits(line3));
            assertArrayEquals(bits(expected4), bits(line4));
        }
    }

    @Nested
    class Contract {

        @Test
        void overloadsWithoutASeedUseTheCurrentSeed() {
            FastNoiseLite noise = noise(NoiseType.Perlin, FractalType.FBm);
            noise.SetSeed(8080);
            float[] implicit = new float[60];
            float[] explicit = new float[60];
            noise.fillGrid2D(implicit, 0, 6, 10, 1, 2, 3, 4);
            noise.fillGrid2D(8080, explicit, 0, 6, 10, 1, 2, 3, 4);
            assertArrayEquals(bits(explicit), bits(implicit));
            noise.fillGrid3D(implicit, 0, 3, 4, 5, 1, 2, 3, 0.5, 0.5, 0.5);
            noise.fillGrid3D(8080, explicit, 0, 3, 4, 5, 1, 2, 3, 0.5, 0.5, 0.5);
            assertArrayEquals(bits(explicit), bits(implicit));
            noise.fillGrid4D(implicit, 0, 3, 4, 5, 1, 2, 3, 9, 0.5, 0.5, 0.5);
            noise.fillGrid4D(8080, explicit, 0, 3, 4, 5, 1, 2, 3, 9, 0.5, 0.5, 0.5);
            assertArrayEquals(bits(explicit), bits(implicit));
            noise.fillLine2D(implicit, 0, 60, 1, 2, 3, 4);
            noise.fillLine2D(8080, explicit, 0, 60, 1, 2, 3, 4);
            assertArrayEquals(bits(explicit), bits(implicit));
            noise.fillLine3D(implicit, 0, 60, 1, 2, 3, 4, 5, 6);
            noise.fillLine3D(8080, explicit, 0, 60, 1, 2, 3, 4, 5, 6);
            assertArrayEquals(bits(explicit), bits(implicit));
            noise.fillLine4D(implicit, 0, 60, 1, 2, 3, 4, 5, 6, 7, 8);
            noise.fillLine4D(8080, explicit, 0, 60, 1, 2, 3, 4, 5, 6, 7, 8);
            assertArrayEquals(bits(explicit), bits(implicit));
        }

        @Test
        void theGeneratorIsAFieldThatSamplesWithItsCurrentSeed() {
            FastNoiseLite noise = noise(NoiseType.OpenSimplex2S, FractalType.Ridged);
            noise.SetSeed(-9);
            NoiseField2D two = noise;
            NoiseField3D three = noise;
            NoiseField4D four = noise;
            assertEquals(noise.getNoiseWithSeed(-9, 1e7 + 0.3, -4.5), two.sample(1e7 + 0.3, -4.5));
            assertEquals(noise.getNoiseWithSeed(-9, 1.5, 2.5, 3.5), three.sample(1.5, 2.5, 3.5));
            assertEquals(noise.getNoiseWithSeed(-9, 1.5, 2.5, 3.5, 4.5), four.sample(1.5, 2.5, 3.5, 4.5));
            noise.SetSeed(10);
            assertEquals(noise.getNoiseWithSeed(10, 1.5, 2.5, 3.5), three.sample(1.5, 2.5, 3.5));
        }

        @Test
        void rowMajorLayoutPutsXFastestThenYThenZ() {
            // A zero-frequency field is constant, so use a field whose value encodes the coordinates
            // through the facade's own sampler: compare each slot with the expected coordinate's value.
            FastNoiseLite noise = noise(NoiseType.Value, FractalType.None);
            noise.SetFrequency(1f);
            float[] grid = new float[2 * 3 * 4];
            noise.fillGrid3D(1, grid, 0, 2, 3, 4, 0, 10, 100, 1, 1, 1);
            assertEquals(noise.getNoiseWithSeed(1, 1, 10, 100), grid[1]);   // (i=1, j=0, k=0)
            assertEquals(noise.getNoiseWithSeed(1, 0, 11, 100), grid[2]);   // (i=0, j=1, k=0)
            assertEquals(noise.getNoiseWithSeed(1, 0, 10, 101), grid[6]);   // (i=0, j=0, k=1)
            assertEquals(noise.getNoiseWithSeed(1, 1, 12, 103), grid[23]);  // last sample
        }

        @Test
        void coordinatesAreComputedFromTheIndexWithoutAccumulatedDrift() {
            FastNoiseLite noise = noise(NoiseType.OpenSimplex2, FractalType.None);
            noise.SetFrequency(1f);
            int count = 4096;
            double start = 1e6, step = 0.1;
            float[] dest = new float[count];
            noise.fillLine2D(7, dest, 0, count, start, 0.5, step, 0);
            double accumulated = start;
            int driftedSamples = 0;
            for (int i = 0; i < count; i++) {
                double exact = start + i * step;
                assertEquals(Float.floatToRawIntBits(noise.getNoiseWithSeed(7, exact, 0.5)),
                        Float.floatToRawIntBits(dest[i]), "sample " + i);
                if (accumulated != exact
                        && noise.getNoiseWithSeed(7, accumulated, 0.5) != dest[i]) {
                    driftedSamples++;
                }
                accumulated += step;
            }
            // The check above is meaningful: stepping by repeated addition would change many values.
            assertTrue(driftedSamples > 100, "accumulated stepping should drift: " + driftedSamples);
        }

        @Test
        void emptyFillsWriteNothing() {
            FastNoiseLite noise = new FastNoiseLite();
            float[] dest = sentinel(4);
            noise.fillGrid2D(1, dest, 4, 0, 10, 0, 0, 1, 1);
            noise.fillGrid3D(1, dest, 2, 5, 0, 3, 0, 0, 0, 1, 1, 1);
            noise.fillGrid4D(1, dest, 0, 5, 5, 0, 0, 0, 0, 0, 1, 1, 1);
            noise.fillLine2D(1, dest, 4, 0, 0, 0, 1, 1);
            noise.fillGrid2D(1, dest, 0, 0, 10, 0, 0, 1, 1, ForkJoinPool.commonPool());
            assertArrayEquals(bits(sentinel(4)), bits(dest));
        }

        @Test
        void anOutOfRangeSampleThrowsWithTheSinglePointMessage() {
            FastNoiseLite noise = new FastNoiseLite();
            noise.SetFrequency(1f);
            float[] dest = new float[8];
            IllegalArgumentException single = assertThrows(IllegalArgumentException.class,
                    () -> noise.getNoiseWithSeed(1, 1e19, 0));
            IllegalArgumentException bulk = assertThrows(IllegalArgumentException.class,
                    () -> noise.fillLine2D(1, dest, 0, 8, 1e19, 0, 1, 0));
            assertEquals(single.getMessage(), bulk.getMessage());
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid3D(1, dest, 0, 2, 2, 2, 0, 0, 1e19, 1, 1, 1));
        }
    }

    @Nested
    class Validation {

        private final FastNoiseLite noise = new FastNoiseLite();
        private final float[] dest = new float[100];

        @Test
        void negativeSizesAndOffsetsAreRejected() {
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid2D(1, dest, 0, -1, 2, 0, 0, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid2D(1, dest, 0, 2, -1, 0, 0, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid3D(1, dest, 0, 2, 2, -3, 0, 0, 0, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid2D(1, dest, -1, 2, 2, 0, 0, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillLine2D(1, dest, 0, -5, 0, 0, 1, 1));
        }

        @Test
        void aDestinationTooShortForTheFillIsRejectedBeforeWriting() {
            float[] small = sentinel(10);
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid2D(1, small, 2, 3, 3, 0, 0, 1, 1));
            assertTrue(e.getMessage().contains("length 10"), e.getMessage());
            assertThrows(IllegalArgumentException.class, () -> noise.fillLine3D(1, small, 11, 0, 0, 0, 0, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid4D(1, small, 0, 2, 2, 3, 0, 0, 0, 0, 1, 1, 1));
            assertArrayEquals(bits(sentinel(10)), bits(small));
            noise.fillGrid2D(1, small, 1, 3, 3, 0, 0, 1, 1.5); // exactly fits
        }

        @Test
        void sizesThatOverflowIntAreRejected() {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid2D(1, dest, 0, 70_000, 70_000, 0, 0, 1, 1));
            assertTrue(e.getMessage().contains("overflows"), e.getMessage());
            assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid3D(1, dest, 0, 2_000, 2_000, 2_000, 0, 0, 0, 1, 1, 1));
            assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid2D(1, dest, Integer.MAX_VALUE, 1, 1, 0, 0, 1, 1));
        }

        @Test
        void nonFiniteStartsAndStepsAreRejected() {
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid2D(1, dest, 0, 2, 2, Double.NaN, 0, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid2D(1, dest, 0, 2, 2, 0, 0, Double.POSITIVE_INFINITY, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid3D(1, dest, 0, 2, 2, 2, 0, 0, 0, 1, 1, Double.NaN));
            assertThrows(IllegalArgumentException.class, () -> noise.fillGrid4D(1, dest, 0, 2, 2, 2, 0, 0, 0, Double.NaN, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> noise.fillLine4D(1, dest, 0, 2, 0, 0, 0, 0, 1, 1, 1, Double.NaN));
        }

        @Test
        void nullArraysAndExecutorsAreRejected() {
            assertThrows(NullPointerException.class, () -> noise.fillGrid2D(1, null, 0, 2, 2, 0, 0, 1, 1));
            assertThrows(NullPointerException.class, () -> noise.fillLine3D(null, 0, 2, 0, 0, 0, 1, 1, 1));
            assertThrows(NullPointerException.class, () -> noise.fillGrid2D(1, dest, 0, 2, 2, 0, 0, 1, 1, null));
            assertThrows(NullPointerException.class, () -> noise.fillGrid3D(1, dest, 0, 2, 2, 2, 0, 0, 0, 1, 1, 1, null));
        }
    }

    @Nested
    class ParallelFills {

        private static final int WIDTH = 157, HEIGHT = 131, DEPTH = 5;

        private void assertParallelMatchesSequential(FastNoiseLite noise, Executor executor) {
            float[] sequential = new float[3 + WIDTH * HEIGHT];
            float[] parallel = new float[sequential.length];
            noise.fillGrid2D(11, sequential, 3, WIDTH, HEIGHT, -500, 250, 0.37, 0.61);
            noise.fillGrid2D(11, parallel, 3, WIDTH, HEIGHT, -500, 250, 0.37, 0.61, executor);
            assertArrayEquals(bits(sequential), bits(parallel), "2D");

            float[] sequential3 = new float[WIDTH * 40 * DEPTH];
            float[] parallel3 = new float[sequential3.length];
            noise.fillGrid3D(12, sequential3, 0, WIDTH, 40, DEPTH, 1, 2, 3, 0.5, 0.7, 0.9);
            noise.fillGrid3D(12, parallel3, 0, WIDTH, 40, DEPTH, 1, 2, 3, 0.5, 0.7, 0.9, executor);
            assertArrayEquals(bits(sequential3), bits(parallel3), "3D");

            noise.fillGrid4D(13, sequential3, 0, WIDTH, 40, DEPTH, 1, 2, 3, 4, 0.5, 0.7, 0.9);
            noise.fillGrid4D(13, parallel3, 0, WIDTH, 40, DEPTH, 1, 2, 3, 4, 0.5, 0.7, 0.9, executor);
            assertArrayEquals(bits(sequential3), bits(parallel3), "4D");
        }

        @ParameterizedTest
        @MethodSource("com.cognitivedynamics.noisegen.BulkFillTest#everyConfiguration")
        void parallelOutputIsBitIdenticalOnAForkJoinPool(NoiseType type, FractalType fractal) {
            ForkJoinPool pool = new ForkJoinPool(4);
            try {
                assertParallelMatchesSequential(noise(type, fractal), pool);
            } finally {
                pool.shutdown();
            }
        }

        @Test
        void parallelOutputIsBitIdenticalOnOtherExecutors() throws Exception {
            FastNoiseLite noise = noise(NoiseType.OpenSimplex2, FractalType.FBm);
            assertParallelMatchesSequential(noise, ForkJoinPool.commonPool());
            assertParallelMatchesSequential(noise, Runnable::run);
            ExecutorService single = Executors.newSingleThreadExecutor();
            try {
                assertParallelMatchesSequential(noise, single);
            } finally {
                single.shutdown();
            }
            // A saturated executor rejects the helpers; the caller does all the work.
            assertParallelMatchesSequential(noise, task -> {
                throw new RejectedExecutionException("full");
            });
        }

        @Test
        void helpersRunOnTheExecutorAndTheGridIsSplitIntoSeveralTiles() {
            FastNoiseLite noise = noise(NoiseType.Value, FractalType.None);
            AtomicInteger submitted = new AtomicInteger();
            ForkJoinPool pool = new ForkJoinPool(3);
            try {
                Executor counting = task -> {
                    submitted.incrementAndGet();
                    pool.execute(task);
                };
                float[] dest = new float[WIDTH * HEIGHT];
                noise.fillGrid2D(1, dest, 0, WIDTH, HEIGHT, 0, 0, 1, 1, counting);
                // 8192 / 157 = 52 rows per tile, so 131 rows make 3 tiles: the caller fills
                // one and two helper tasks are offered to the executor.
                assertEquals(2, submitted.get());
            } finally {
                pool.shutdown();
            }
        }

        @Test
        void aFailingRowPropagatesTheSequentialException() {
            FastNoiseLite noise = new FastNoiseLite();
            noise.SetFrequency(1f);
            float[] dest = new float[WIDTH * HEIGHT];
            // Rows from about the middle leave the 64-bit lattice range.
            double stepY = 2e17;
            IllegalArgumentException sequential = assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid2D(1, dest, 0, WIDTH, HEIGHT, 0, 0, 1, stepY));
            IllegalArgumentException parallel = assertThrows(IllegalArgumentException.class,
                    () -> noise.fillGrid2D(1, dest, 0, WIDTH, HEIGHT, 0, 0, 1, stepY, ForkJoinPool.commonPool()));
            assertEquals(sequential.getMessage(), parallel.getMessage());
        }
    }
}
