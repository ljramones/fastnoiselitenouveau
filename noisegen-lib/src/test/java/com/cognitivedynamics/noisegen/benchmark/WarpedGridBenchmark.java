package com.cognitivedynamics.noisegen.benchmark;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ForkJoinPool;

/** Standalone JDK 25 benchmark for double-coordinate CPU warped fills. */
public final class WarpedGridBenchmark {
    private WarpedGridBenchmark() { }

    public static void main(String[] args) {
        var warp = new FastNoiseLite(4321);
        warp.SetDomainWarpAmp(30f);
        warp.SetFrequency(0.005f);
        var noise = new FastNoiseLite(1337);
        noise.SetFractalType(FastNoiseLite.FractalType.FBm);
        noise.SetFractalOctaves(4);
        try (var pool = new ForkJoinPool(Runtime.getRuntime().availableProcessors())) {
            System.out.println("JDK " + Runtime.version() + ", pool parallelism " + pool.getParallelism());
            System.out.println("dimensions,edge,samples,sequential_ns,parallel_ns");
            for (int n : new int[]{256, 1024, 2048}) {
                float[] seq = new float[n * n], par = new float[seq.length];
                double start = -0.5 * n;
                measure(2, n, seq, par,
                        () -> noise.fillWarpedGrid2D(warp, seq, 0, n, n, start, start, 1, 1),
                        () -> noise.fillWarpedGrid2D(warp, noise.GetSeed(), par, 0, n, n, start, start, 1, 1, pool));
            }
            for (int n : new int[]{32, 64, 128}) {
                float[] seq = new float[n * n * n], par = new float[seq.length];
                double start = -0.5 * n;
                measure(3, n, seq, par,
                        () -> noise.fillWarpedGrid3D(warp, seq, 0, n, n, n, start, start, start, 1, 1, 1),
                        () -> noise.fillWarpedGrid3D(warp, noise.GetSeed(), par, 0, n, n, n, start, start, start, 1, 1, 1, pool));
            }
        }
    }

    private static void measure(int dimensions, int n, float[] seq, float[] par, Runnable sequential, Runnable parallel) {
        long single = median(sequential), threaded = median(parallel);
        if (!Arrays.equals(seq, par)) throw new AssertionError("Warped fills differ");
        System.out.printf(Locale.ROOT, "%dD,%d,%d,%d,%d%n", dimensions, n, seq.length, single, threaded);
    }

    private static long median(Runnable fill) {
        for (int i = 0; i < 3; i++) fill.run();
        long[] times = new long[5];
        for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            fill.run();
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        return times[times.length / 2];
    }
}
