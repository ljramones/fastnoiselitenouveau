package com.cognitivedynamics.noisegen.benchmark;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.derivatives.NoiseDerivatives;

/**
 * Warmed-up timing of analytic against numerical gradients, in nanoseconds per point.
 *
 * <p>Run with
 * {@code java -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes
 * com.cognitivedynamics.noisegen.benchmark.DerivativeBenchmark}. Each figure is the best of
 * several rounds after a warm-up. "Value only" is {@code getNoiseWithSeed} alone, for scale.
 * The numerical gradient takes 5 samples in 2D and 7 in 3D (value plus two per axis).
 */
public final class DerivativeBenchmark {

    private static final int POINTS = 200_000;
    private static float sink;

    private DerivativeBenchmark() {
    }

    public static void main(String[] args) {
        System.out.printf("%-30s %4s %10s %10s %10s %8s%n", "Configuration", "Dim", "Value only", "Analytic", "Numerical",
                "Speedup");
        Object[][] configs = {
            {NoiseType.OpenSimplex2, FractalType.None},
            {NoiseType.OpenSimplex2S, FractalType.None},
            {NoiseType.Perlin, FractalType.None},
            {NoiseType.Value, FractalType.None},
            {NoiseType.ValueCubic, FractalType.None},
            {NoiseType.Cellular, FractalType.None},
            {NoiseType.OpenSimplex2, FractalType.FBm},
            {NoiseType.Perlin, FractalType.Ridged},
        };
        for (Object[] config : configs) {
            FastNoiseLite noise = new FastNoiseLite(1337);
            noise.SetNoiseType((NoiseType) config[0]);
            noise.SetFractalType((FractalType) config[1]);
            noise.SetFractalOctaves(4);
            noise.SetFrequency(0.02f);
            NoiseDerivatives analytic = NoiseDerivatives.snapshot(noise);
            NoiseDerivatives numerical = NoiseDerivatives.snapshot(noise);
            numerical.setUseAnalytical(false);
            String name = config[0] + (config[1] == FractalType.None ? "" : " " + config[1] + " x4");
            for (int dimensions = 2; dimensions <= 3; dimensions++) {
                double value = time(noise, null, dimensions);
                double a = time(noise, analytic, dimensions);
                double n = time(noise, numerical, dimensions);
                System.out.printf("%-30s %4d %10.1f %10.1f %10.1f %7.2fx%n", name, dimensions, value, a, n, n / a);
            }
        }
        if (sink == 12345) System.out.println();
    }

    /** Best time per point over several rounds after warm-up. */
    private static double time(FastNoiseLite noise, NoiseDerivatives derivatives, int dimensions) {
        float[] out = new float[4];
        for (int warm = 0; warm < 5; warm++) round(noise, derivatives, dimensions, out);
        double best = Double.MAX_VALUE;
        for (int r = 0; r < 7; r++) {
            long start = System.nanoTime();
            round(noise, derivatives, dimensions, out);
            best = Math.min(best, (System.nanoTime() - start) / (double) POINTS);
        }
        return best;
    }

    private static void round(FastNoiseLite noise, NoiseDerivatives derivatives, int dimensions, float[] out) {
        float sum = 0;
        int seed = noise.GetSeed();
        for (int i = 0; i < POINTS; i++) {
            double x = (i % 1000) * 0.731;
            double y = (i / 1000) * 0.917;
            double z = i * 0.013;
            if (derivatives == null) {
                sum += dimensions == 2 ? noise.getNoiseWithSeed(seed, x, y) : noise.getNoiseWithSeed(seed, x, y, z);
            } else if (dimensions == 2) {
                sum += derivatives.getNoiseWithGradient2D(x, y, out, 0) + out[1];
            } else {
                sum += derivatives.getNoiseWithGradient3D(x, y, z, out, 0) + out[1];
            }
        }
        sink += sum;
    }
}
