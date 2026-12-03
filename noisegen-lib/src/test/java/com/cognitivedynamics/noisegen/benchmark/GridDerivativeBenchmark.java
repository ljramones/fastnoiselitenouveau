package com.cognitivedynamics.noisegen.benchmark;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.derivatives.GridDerivatives;
import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;

/** Times derivatives of an existing FP32 grid in nanoseconds per complete operation. */
public final class GridDerivativeBenchmark {
    private GridDerivativeBenchmark() { }

    public static void main(String[] args) {
        var noise = new FastNoiseLite(1337);
        System.out.println("operation,edge,points,sequential_ns,parallel_ns");
        try (var pool = new ForkJoinPool(Runtime.getRuntime().availableProcessors())) {
            for (int n : new int[]{256, 1024}) {
                float[] src = new float[n * n], seq = new float[3 * src.length], par = seq.clone();
                noise.fillGrid2D(src, 0, n, n, 0, 0, 1, 1);
                run("gradients2D", n, src.length, seq, par,
                        () -> GridDerivatives.gradients2D(src, 0, n, n, 1, 1, seq, 0),
                        () -> GridDerivatives.gradients2D(src, 0, n, n, 1, 1, par, 0, pool));
                run("heightNormals2D", n, src.length, seq, par,
                        () -> GridDerivatives.heightNormals2D(src, 0, n, n, 1, 1, 16, seq, 0),
                        () -> GridDerivatives.heightNormals2D(src, 0, n, n, 1, 1, 16, par, 0, pool));
            }
            for (int n : new int[]{64, 128}) {
                float[] src = new float[n * n * n], seq = new float[3 * src.length], par = seq.clone();
                noise.fillGrid3D(src, 0, n, n, n, 0, 0, 0, 1, 1, 1);
                run("gradients3D", n, src.length, seq, par,
                        () -> GridDerivatives.gradients3D(src, 0, n, n, n, 1, 1, 1, seq, 0),
                        () -> GridDerivatives.gradients3D(src, 0, n, n, n, 1, 1, 1, par, 0, pool));
                run("surfaceNormals3D", n, src.length, seq, par,
                        () -> GridDerivatives.surfaceNormals3D(src, 0, n, n, n, 1, 1, 1, seq, 0),
                        () -> GridDerivatives.surfaceNormals3D(src, 0, n, n, n, 1, 1, 1, par, 0, pool));
            }
        }
    }

    private static void run(String name, int n, int points, float[] seq, float[] par, Runnable sequential, Runnable parallel) {
        long single = median(sequential), threaded = median(parallel);
        if (!Arrays.equals(seq, par)) throw new AssertionError("Results differ for " + name);
        System.out.printf("%s,%d,%d,%d,%d%n", name, n, points, single, threaded);
    }

    private static long median(Runnable fill) {
        long start = System.nanoTime();
        for (int i = 0; i < 10 || System.nanoTime() - start < 500_000_000L; i++) fill.run();
        long[] times = new long[1025];
        int n = 0;
        start = System.nanoTime();
        do {
            long tick = System.nanoTime();
            fill.run();
            times[n++] = System.nanoTime() - tick;
        } while (n < 11 || (n < times.length && System.nanoTime() - start < 300_000_000L));
        Arrays.sort(times, 0, n);
        return (times[n / 2] + times[(n - 1) / 2]) / 2;
    }
}
