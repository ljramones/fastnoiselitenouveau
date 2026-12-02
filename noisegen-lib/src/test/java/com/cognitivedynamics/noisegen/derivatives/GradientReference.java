package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;

import java.util.Arrays;
import java.util.Random;

/**
 * Independent finite-difference reference for analytic gradients.
 *
 * <p>The reference samples {@link FastNoiseLite#getNoiseWithSeed} at double-precision world
 * coordinates, so it shares nothing with the analytic kernels. For each axis it samples the
 * field at offsets {@code -h, -h/2, 0, h/2, h}, takes the central differences {@code D(h)} and
 * {@code D(h/2)}, and combines them by Richardson extrapolation, {@code (4 D(h/2) - D(h)) / 3},
 * which cancels the {@code h^2} error term.
 *
 * <p><b>Crease detection.</b> The field is also sampled at {@code ±3h/4} and {@code ±3h/8}.
 * Where it is smooth across the stencil, three quantities are tiny:
 * <ul>
 *   <li>{@code C = D(h) - D(h/2)}, about {@code h^2 f'''/8};</li>
 *   <li>{@code K(H) = (S(H) - 4 S(H/2)) / H} for {@code H = h} and {@code H = 3h/4}, of order
 *       {@code H^3 f''''}, where {@code S(H) = f(H) - 2 f(0) + f(-H)}.</li>
 * </ul>
 * A value step or a slope change inside the stencil makes at least one of them large. A step
 * {@code J} between {@code h/2} and {@code h} from the sample adds {@code J/(2h)} to {@code C}.
 * A slope change {@code s} at distance {@code u < H/2} from the sample adds about
 * {@code s u/(2h)} to {@code C} and {@code s |1 - 3u/H|} to {@code K(H)}. So a crease right at
 * the sample, which central differences cannot see, shows up in both {@code K}s, and where one
 * {@code K} vanishes ({@code u = H/3}) the other is at least {@code s/4}. When detection is on,
 * a point where any of them exceeds {@code detectTolerance} times the median gradient length on any
 * axis is counted as straddling a crease and left out of the error statistics. The decision
 * uses only the reference samples, never the analytic result, so it cannot hide an analytic
 * error at a smooth point.
 */
final class GradientReference {

    /** Error statistics for one configuration. */
    record Stats(String name, int points, int excluded, double max, double p99, double median) {
        double excludedFraction() {
            return excluded / (double) (points + excluded);
        }

        @Override
        public String toString() {
            return String.format("%-50s n=%5d excluded=%4d (%5.2f%%)  rel.err max=%.2e p99=%.2e median=%.2e",
                    name, points, excluded, 100 * excludedFraction(), max, p99, median);
        }
    }

    private GradientReference() {
    }

    /**
     * Compares analytic and reference gradients at {@code count} random points.
     *
     * @param noise configured field
     * @param dimensions 2 or 3
     * @param latticeStep finite-difference step {@code h} in lattice units (world units times
     *        the frequency)
     * @param detectTolerance crease detection threshold relative to the median gradient length,
     *        or a non-positive value to disable detection
     */
    static Stats measure(String name, FastNoiseLite noise, int dimensions, int count, long randomSeed,
                         double latticeStep, double detectTolerance) {
        Random random = new Random(randomSeed);
        NoiseDerivatives analytic = NoiseDerivatives.snapshot(noise);
        double frequency = Math.abs(noise.GetFrequency());
        double h = latticeStep / frequency;
        int seed = noise.GetSeed();

        double[][] reference = new double[count][];
        double[][] smoothness = new double[count][];
        float[][] computed = new float[count][];
        double[][] points = new double[count][];
        double[] lengths = new double[count];
        for (int i = 0; i < count; i++) {
            double[] p = new double[dimensions];
            for (int a = 0; a < dimensions; a++) {
                // Mostly within 500 lattice cells of the origin, one point in ten near 1e6 cells.
                double lattice = i % 10 == 9 ? 1e6 + random.nextDouble() * 1e3 : random.nextDouble() * 1e3 - 500;
                p[a] = (random.nextBoolean() ? lattice : -lattice) / frequency;
            }
            points[i] = p;
            reference[i] = new double[dimensions];
            smoothness[i] = new double[dimensions];
            double center = sample(noise, seed, p);
            for (int a = 0; a < dimensions; a++) {
                double minusFull = sample(noise, seed, shifted(p, a, -h));
                double minusHalf = sample(noise, seed, shifted(p, a, -h / 2));
                double plusHalf = sample(noise, seed, shifted(p, a, h / 2));
                double plusFull = sample(noise, seed, shifted(p, a, h));
                double minusThreeQuarters = sample(noise, seed, shifted(p, a, -0.75 * h));
                double minusThreeEighths = sample(noise, seed, shifted(p, a, -0.375 * h));
                double plusThreeEighths = sample(noise, seed, shifted(p, a, 0.375 * h));
                double plusThreeQuarters = sample(noise, seed, shifted(p, a, 0.75 * h));
                double coarse = (plusFull - minusFull) / (2 * h);
                double fine = (plusHalf - minusHalf) / h;
                reference[i][a] = (4 * fine - coarse) / 3;
                double sFull = plusFull - 2 * center + minusFull;
                double sHalf = plusHalf - 2 * center + minusHalf;
                double sThreeQuarters = plusThreeQuarters - 2 * center + minusThreeQuarters;
                double sThreeEighths = plusThreeEighths - 2 * center + minusThreeEighths;
                double c = coarse - fine;
                double k = (sFull - 4 * sHalf) / h;
                double k2 = (sThreeQuarters - 4 * sThreeEighths) / (0.75 * h);
                smoothness[i][a] = Math.max(Math.abs(c), Math.max(Math.abs(k), Math.abs(k2)));
                lengths[i] += reference[i][a] * reference[i][a];
            }
            lengths[i] = Math.sqrt(lengths[i]);
            float[] g = new float[dimensions];
            if (dimensions == 2) analytic.getGradient2D(p[0], p[1], g, 0);
            else analytic.getGradient3D(p[0], p[1], p[2], g, 0);
            computed[i] = g;
        }

        double[] sortedLengths = lengths.clone();
        Arrays.sort(sortedLengths);
        // Median gradient length: a typical scale that a few huge differences across steps cannot inflate.
        double scale = sortedLengths[count / 2];
        double floor = 0.05 * scale;
        double[] errors = new double[count];
        int kept = 0;
        int excluded = 0;
        for (int i = 0; i < count; i++) {
            if (detectTolerance > 0) {
                boolean crease = false;
                for (int a = 0; a < dimensions; a++) {
                    crease |= smoothness[i][a] > detectTolerance * scale;
                }
                if (crease) {
                    excluded++;
                    continue;
                }
            }
            double diff = 0;
            double length = 0;
            for (int a = 0; a < dimensions; a++) {
                double d = computed[i][a] - reference[i][a];
                diff += d * d;
                length += reference[i][a] * reference[i][a];
            }
            errors[kept++] = Math.sqrt(diff) / Math.max(Math.sqrt(length), floor);
            if (Boolean.getBoolean("gradref.debug") && errors[kept - 1] > Double.parseDouble(System.getProperty("gradref.debugLimit", "0.02"))) {
                System.out.println("DEBUG " + name + " p=" + Arrays.toString(points[i]) + " analytic="
                        + Arrays.toString(computed[i]) + " ref=" + Arrays.toString(reference[i])
                        + " smoothness/scale=" + Arrays.stream(smoothness[i]).map(v -> v / scale).boxed().toList());
            }
        }
        double[] sorted = Arrays.copyOf(errors, kept);
        Arrays.sort(sorted);
        double max = kept == 0 ? 0 : sorted[kept - 1];
        double p99 = kept == 0 ? 0 : sorted[Math.min(kept - 1, (int) Math.ceil(0.99 * kept) - 1)];
        double median = kept == 0 ? 0 : sorted[kept / 2];
        return new Stats(name, kept, excluded, max, p99, median);
    }

    private static double[] shifted(double[] p, int axis, double offset) {
        double[] q = p.clone();
        q[axis] += offset;
        return q;
    }

    private static double sample(FastNoiseLite noise, int seed, double[] p) {
        return p.length == 2 ? noise.getNoiseWithSeed(seed, p[0], p[1]) : noise.getNoiseWithSeed(seed, p[0], p[1], p[2]);
    }
}
