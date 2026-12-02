package com.cognitivedynamics.noisegen.benchmark;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.simd.SimdSupport;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;

/**
 * Compares scalar and SIMD bulk fills (and the parallel fill) for every configuration with a
 * SIMD kernel. A simple warmed-up harness, not JMH: each figure is the median of several timed
 * repetitions after warm-up, and every SIMD result is checked bit for bit against the scalar one.
 *
 * <p>Run after {@code mvn -pl noisegen-lib test-compile}:
 * <pre>{@code
 * java --add-modules jdk.incubator.vector \
 *      -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
 *      com.cognitivedynamics.noisegen.benchmark.BulkSimdBenchmark
 * }</pre>
 * Without {@code --add-modules} only the scalar figures are printed.
 */
public final class BulkSimdBenchmark {

    private static final int WARMUP = 15;
    private static final int RUNS = 15;
    private static final int SIZE_2D = 512;
    private static final int SIZE_3D = 64;

    private static volatile float sink;

    private BulkSimdBenchmark() {
    }

    public static void main(String[] args) {
        System.out.println("Bulk fill benchmark: " + SimdSupport.describe());
        System.out.println("JVM " + System.getProperty("java.vm.version") + " on " + System.getProperty("os.arch")
                + ", " + Runtime.getRuntime().availableProcessors() + " processors");
        System.out.printf("%-14s %-10s %-3s %12s %12s %8s %14s%n",
                "noise", "fractal", "dim", "scalar ns/pt", "simd ns/pt", "speedup", "parallel ns/pt");
        for (NoiseType type : new NoiseType[] {NoiseType.Value, NoiseType.Perlin, NoiseType.OpenSimplex2}) {
            for (FractalType fractal : new FractalType[] {FractalType.None, FractalType.FBm}) {
                for (int dims = 2; dims <= 3; dims++) {
                    run(type, fractal, dims);
                }
            }
        }
    }

    private static void run(NoiseType type, FractalType fractal, int dims) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFractalOctaves(4);
        noise.SetFrequency(0.02f);
        int samples = dims == 2 ? SIZE_2D * SIZE_2D : SIZE_3D * SIZE_3D * SIZE_3D;
        float[] scalar = new float[samples];
        float[] simd = new float[samples];
        float[] parallel = new float[samples];

        SimdSupport.setEnabled(false);
        double scalarNs = time(() -> fill(noise, dims, scalar)) / samples;
        double simdNs = Double.NaN;
        if (SimdSupport.isModulePresent()) {
            SimdSupport.setEnabled(true);
            simdNs = time(() -> fill(noise, dims, simd)) / samples;
            if (!Arrays.equals(scalar, simd)) throw new AssertionError("SIMD differs from scalar for " + type);
        }
        double parallelNs = time(() -> fillParallel(noise, dims, parallel)) / samples;
        if (!Arrays.equals(scalar, parallel)) throw new AssertionError("Parallel differs from scalar for " + type);
        SimdSupport.setEnabled(true);
        System.out.printf("%-14s %-10s %-3s %12.2f %12.2f %7.2fx %14.2f%n", type, fractal, dims + "D",
                scalarNs, simdNs, scalarNs / simdNs, parallelNs);
    }

    private static void fill(FastNoiseLite noise, int dims, float[] dest) {
        if (dims == 2) {
            noise.fillGrid2D(1337, dest, 0, SIZE_2D, SIZE_2D, -100.5, 40.25, 0.75, 0.75);
        } else {
            noise.fillGrid3D(1337, dest, 0, SIZE_3D, SIZE_3D, SIZE_3D, -10.5, 4.25, 7.0, 0.75, 0.75, 0.75);
        }
        sink += dest[dest.length / 2];
    }

    private static void fillParallel(FastNoiseLite noise, int dims, float[] dest) {
        ForkJoinPool pool = ForkJoinPool.commonPool();
        if (dims == 2) {
            noise.fillGrid2D(1337, dest, 0, SIZE_2D, SIZE_2D, -100.5, 40.25, 0.75, 0.75, pool);
        } else {
            noise.fillGrid3D(1337, dest, 0, SIZE_3D, SIZE_3D, SIZE_3D, -10.5, 4.25, 7.0, 0.75, 0.75, 0.75, pool);
        }
        sink += dest[dest.length / 2];
    }

    /** Median wall time of one call in nanoseconds, after warm-up. */
    private static double time(Runnable task) {
        for (int i = 0; i < WARMUP; i++) task.run();
        long[] times = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            long start = System.nanoTime();
            task.run();
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        return times[RUNS / 2];
    }
}
