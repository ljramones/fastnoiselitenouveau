package com.cognitivedynamics.noisegen.generators;

import com.cognitivedynamics.noisegen.NoiseGradients;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularReturnType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.Stream;

import static com.cognitivedynamics.noisegen.NoiseUtils.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Proves the 4D Perlin, Value, ValueCubic and Cellular generators: range, continuity, agreement
 * with independently written references, determinism and precision.
 */
class Generator4DTest {

    private static final int SEED = 1337;

    record Named(String name, NoiseGenerator generator) {
        @Override
        public String toString() {
            return name;
        }

        float at(double x, double y, double z, double w) {
            return generator.single4D(SEED, x, y, z, w);
        }

        boolean piecewiseConstant() {
            return generator instanceof CellularNoiseGen c && c.getReturnType() == CellularReturnType.CellValue;
        }
    }

    static Stream<Named> generators() {
        List<Named> all = new ArrayList<>(List.of(
                new Named("Perlin", new PerlinNoiseGen()),
                new Named("Value", new ValueNoiseGen(false)),
                new Named("ValueCubic", new ValueNoiseGen(true))));
        for (CellularDistanceFunction function : CellularDistanceFunction.values()) {
            for (CellularReturnType type : CellularReturnType.values()) {
                all.add(new Named("Cellular " + function + " " + type, new CellularNoiseGen(function, type, 1f)));
            }
        }
        return all.stream();
    }

    static Stream<Named> continuousGenerators() {
        return generators().filter(g -> !g.piecewiseConstant());
    }

    // ==================== Range ====================

    @ParameterizedTest
    @MethodSource("generators")
    void staysInUnitRangeOverAMillionSamplesAndUnderHillClimbing(Named g) {
        SplittableRandom random = new SplittableRandom(11);
        int keep = 12;
        double[][] highest = new double[keep][];
        double[][] lowest = new double[keep][];
        float[] highestValue = new float[keep];
        float[] lowestValue = new float[keep];
        java.util.Arrays.fill(highestValue, -2);
        java.util.Arrays.fill(lowestValue, 2);
        for (int i = 0; i < 1_000_000; i++) {
            double x = random.nextDouble(-200, 200), y = random.nextDouble(-200, 200);
            double z = random.nextDouble(-200, 200), w = random.nextDouble(-200, 200);
            float v = g.at(x, y, z, w);
            assertTrue(v >= -1 && v <= 1, () -> g + " = " + v + " at " + x + ", " + y + ", " + z + ", " + w);
            int hi = argMin(highestValue), lo = argMax(lowestValue);
            if (v > highestValue[hi]) { highestValue[hi] = v; highest[hi] = new double[]{x, y, z, w}; }
            if (v < lowestValue[lo]) { lowestValue[lo] = v; lowest[lo] = new double[]{x, y, z, w}; }
        }
        // Climb from the most extreme samples in both directions.
        for (int i = 0; i < keep; i++) {
            float top = climb(g, highest[i], 1);
            float bottom = climb(g, lowest[i], -1);
            assertTrue(top <= 1, g + " climbed to " + top);
            assertTrue(bottom >= -1, g + " climbed to " + bottom);
        }
    }

    /** Coordinate-wise hill climbing on sign * f; returns the extreme value reached. */
    private static float climb(Named g, double[] start, int sign) {
        double[] p = start.clone();
        float best = g.at(p[0], p[1], p[2], p[3]);
        for (double step = 0.05; step > 1e-8; ) {
            boolean improved = false;
            for (int axis = 0; axis < 4; axis++) {
                for (int dir = -1; dir <= 1; dir += 2) {
                    double[] q = p.clone();
                    q[axis] += dir * step;
                    float v = g.at(q[0], q[1], q[2], q[3]);
                    if (sign * v > sign * best) {
                        best = v;
                        p = q;
                        improved = true;
                    }
                }
            }
            if (!improved) step *= 0.5;
        }
        return best;
    }

    private static int argMin(float[] values) {
        int index = 0;
        for (int i = 1; i < values.length; i++) if (values[i] < values[index]) index = i;
        return index;
    }

    private static int argMax(float[] values) {
        int index = 0;
        for (int i = 1; i < values.length; i++) if (values[i] > values[index]) index = i;
        return index;
    }

    @Test
    void perlinScaleIsTheReciprocalOfTheWorstCaseGradientBlend() {
        // For any gradient assignment, the blend at p is at most sum_c w_c(p) * max_g g.(p - c). Its
        // maximum over the cell bounds the noise; the generator's scale must not exceed its reciprocal.
        double best = 0;
        SplittableRandom random = new SplittableRandom(5);
        for (int start = 0; start < 40; start++) {
            double[] p = {random.nextDouble(.3, .7), random.nextDouble(.3, .7), random.nextDouble(.3, .7), random.nextDouble(.3, .7)};
            double value = worstCasePerlinBlend(p);
            for (double step = .05; step > 1e-10; ) {
                boolean improved = false;
                for (int axis = 0; axis < 4; axis++) {
                    for (int dir = -1; dir <= 1; dir += 2) {
                        double[] q = p.clone();
                        q[axis] = Math.min(1, Math.max(0, q[axis] + dir * step));
                        double v = worstCasePerlinBlend(q);
                        if (v > value) { value = v; p = q; improved = true; }
                    }
                }
                if (!improved) step *= .5;
            }
            best = Math.max(best, value);
        }
        double scale = 0.6507949f;
        assertTrue(scale * best <= 1, "scale too large: " + scale * best);
        assertTrue(scale * best > 0.99999, "scale wastes range: " + scale * best);
        // A unit gradient at every corner of a lattice point's cell gives exactly zero there.
        assertEquals(0f, new PerlinNoiseGen().single4D(SEED, 3, -7, 11, 2));
    }

    private static double worstCasePerlinBlend(double[] p) {
        double sum = 0;
        for (int corner = 0; corner < 16; corner++) {
            double weight = 1;
            double[] d = new double[4];
            for (int axis = 0; axis < 4; axis++) {
                int bit = (corner >> axis) & 1;
                double s = quintic(p[axis]);
                weight *= bit == 1 ? s : 1 - s;
                d[axis] = p[axis] - bit;
            }
            double bestDot = -Double.MAX_VALUE;
            for (int gradient = 0; gradient < 32; gradient++) {
                double dot = 0;
                for (int axis = 0; axis < 4; axis++) dot += NoiseGradients.gradient4D(gradient * 4 + axis) * d[axis];
                bestDot = Math.max(bestDot, dot);
            }
            sum += weight * bestDot;
        }
        return sum;
    }

    // ==================== Continuity ====================

    @ParameterizedTest
    @MethodSource("continuousGenerators")
    void largestStepShrinksWithTheStepAlongRandomLines(Named g) {
        // A continuous field's largest change between neighbouring samples is proportional to the
        // spacing; a jump keeps its size however fine the spacing. Each line of length 2 crosses
        // about four cell boundaries.
        SplittableRandom random = new SplittableRandom(3);
        double coarse = 0, fine = 0;
        for (int line = 0; line < 40; line++) {
            double[] p = {random.nextDouble(-50, 50), random.nextDouble(-50, 50), random.nextDouble(-50, 50), random.nextDouble(-50, 50)};
            double[] u = randomUnit(random);
            coarse = Math.max(coarse, largestStep(g, p, u, 1e-3, 2000));
            fine = Math.max(fine, largestStep(g, p, u, 1e-4, 20000));
        }
        assertTrue(coarse < 1e-3 * 20, g + " slope " + coarse / 1e-3);
        assertTrue(fine < coarse * 0.2, g + " coarse " + coarse + " fine " + fine);
    }

    private static double largestStep(Named g, double[] p, double[] u, double h, int steps) {
        double largest = 0;
        float previous = g.at(p[0], p[1], p[2], p[3]);
        for (int s = 1; s <= steps; s++) {
            double t = s * h;
            float v = g.at(p[0] + t * u[0], p[1] + t * u[1], p[2] + t * u[2], p[3] + t * u[3]);
            largest = Math.max(largest, Math.abs(v - previous));
            previous = v;
        }
        return largest;
    }

    @ParameterizedTest
    @MethodSource("generators")
    void hasNoJumpAcrossCellAndSearchBoundaries(Named g) {
        // Integer planes bound the Perlin/Value cells; half-integer planes are where the cellular
        // search block moves. Even CellValue, which only changes across Voronoi borders, must
        // match on both sides.
        SplittableRandom random = new SplittableRandom(9);
        for (int i = 0; i < 20000; i++) {
            double[] p = {random.nextDouble(-100, 100), random.nextDouble(-100, 100), random.nextDouble(-100, 100), random.nextDouble(-100, 100)};
            int axis = random.nextInt(4);
            p[axis] = Math.floor(p[axis]) + (i % 2 == 0 ? 0 : 0.5);
            double[] below = p.clone();
            double[] above = p.clone();
            below[axis] -= 1e-7;
            above[axis] += 1e-7;
            float a = g.at(below[0], below[1], below[2], below[3]);
            float b = g.at(above[0], above[1], above[2], above[3]);
            if (g.piecewiseConstant()) {
                assertEquals(a, b, g + " at " + java.util.Arrays.toString(p));
            } else {
                assertEquals(a, b, 1e-4, g + " at " + java.util.Arrays.toString(p));
            }
        }
    }

    // ==================== Independent references ====================

    @Test
    void perlinMatchesADirectSumOverTheSixteenCorners() {
        PerlinNoiseGen perlin = new PerlinNoiseGen();
        SplittableRandom random = new SplittableRandom(21);
        for (int i = 0; i < 20000; i++) {
            double[] p = randomPoint(random, 1000);
            double expected = 0;
            for (int corner = 0; corner < 16; corner++) {
                double weight = 1;
                int[] primed = new int[4];
                float[] offset = new float[4];
                for (int axis = 0; axis < 4; axis++) {
                    long cell = (long) Math.floor(p[axis]);
                    double t = p[axis] - cell;
                    int bit = (corner >> axis) & 1;
                    weight *= bit == 1 ? quintic(t) : 1 - quintic(t);
                    primed[axis] = (int) (cell + bit) * PRIMES[axis];
                    offset[axis] = (float) (t - bit);
                }
                expected += weight * GradCoord(SEED, primed[0], primed[1], primed[2], primed[3],
                        offset[0], offset[1], offset[2], offset[3]);
            }
            expected *= 0.6507949f;
            assertEquals(expected, perlin.single4D(SEED, p[0], p[1], p[2], p[3]), 2e-6);
        }
    }

    @Test
    void valueMatchesADirectSumOverTheSixteenCornersAndInterpolatesLatticeValues() {
        ValueNoiseGen value = new ValueNoiseGen(false);
        SplittableRandom random = new SplittableRandom(22);
        for (int i = 0; i < 20000; i++) {
            double[] p = randomPoint(random, 1000);
            double expected = 0;
            for (int corner = 0; corner < 16; corner++) {
                double weight = 1;
                int[] primed = new int[4];
                for (int axis = 0; axis < 4; axis++) {
                    long cell = (long) Math.floor(p[axis]);
                    double t = p[axis] - cell;
                    double s = t * t * (3 - 2 * t);
                    int bit = (corner >> axis) & 1;
                    weight *= bit == 1 ? s : 1 - s;
                    primed[axis] = (int) (cell + bit) * PRIMES[axis];
                }
                expected += weight * ValCoord(SEED, primed[0], primed[1], primed[2], primed[3]);
            }
            assertEquals(expected, value.single4D(SEED, p[0], p[1], p[2], p[3]), 2e-6);
        }
        assertEquals(ValCoord(SEED, 4 * PrimeX, -2 * PrimeY, 9 * PrimeZ, 1 * PrimeW), value.single4D(SEED, 4, -2, 9, 1));
    }

    @Test
    void valueCubicMatchesATensorProductOfCubicWeights() {
        ValueNoiseGen cubic = new ValueNoiseGen(true);
        SplittableRandom random = new SplittableRandom(23);
        for (int i = 0; i < 4000; i++) {
            double[] p = randomPoint(random, 1000);
            long[] cell = new long[4];
            double[][] weights = new double[4][];
            for (int axis = 0; axis < 4; axis++) {
                cell[axis] = (long) Math.floor(p[axis]);
                double t = (float) (p[axis] - cell[axis]);
                // Weights of NoiseUtils.CubicLerp for the values at offsets -1, 0, 1 and 2.
                weights[axis] = new double[]{-t * t * t + 2 * t * t - t, t * t * t - 2 * t * t + 1,
                        -t * t * t + t * t + t, t * t * t - t * t};
            }
            double expected = 0;
            for (int point = 0; point < 256; point++) {
                double weight = 1;
                int[] primed = new int[4];
                for (int axis = 0; axis < 4; axis++) {
                    int offset = (point >> (2 * axis)) & 3;
                    weight *= weights[axis][offset];
                    primed[axis] = (int) (cell[axis] + offset - 1) * PRIMES[axis];
                }
                expected += weight * ValCoord(SEED, primed[0], primed[1], primed[2], primed[3]);
            }
            expected /= 1.5 * 1.5 * 1.5 * 1.5;
            assertEquals(expected, cubic.single4D(SEED, p[0], p[1], p[2], p[3]), 2e-6);
        }
    }

    @ParameterizedTest
    @EnumSource(CellularDistanceFunction.class)
    void cellularMatchesABruteForceSearchOfFiveByFiveCells(CellularDistanceFunction function) {
        // The reference searches 625 cells around the floor cell in double precision, so it finds
        // the true nearest points. The generator searches 81 cells around the nearest lattice
        // point. Half the samples sit near hypercube centres, where the search margin is smallest.
        CellularNoiseGen[] generators = new CellularNoiseGen[CellularReturnType.values().length];
        for (CellularReturnType type : CellularReturnType.values()) {
            generators[type.ordinal()] = new CellularNoiseGen(function, type, 1f);
        }
        SplittableRandom random = new SplittableRandom(24 + function.ordinal());
        for (int i = 0; i < 40000; i++) {
            double[] p = randomPoint(random, 1000);
            if (i % 2 == 1) {
                for (int axis = 0; axis < 4; axis++) p[axis] = Math.floor(p[axis]) + 0.5 + random.nextDouble(-0.02, 0.02);
            }
            Reference ref = bruteForceCellular(function, p, 0.25);
            for (CellularReturnType type : CellularReturnType.values()) {
                float actual = generators[type.ordinal()].single4D(SEED, p[0], p[1], p[2], p[3]);
                String where = function + " " + type + " at " + java.util.Arrays.toString(p);
                if (type == CellularReturnType.CellValue) {
                    if (ref.distance1 - ref.distance0 > 1e-5) assertEquals(ref.closestHash * (1 / 2147483648.0f), actual, where);
                } else {
                    assertEquals(ref.expected(function, type, 0.25), actual, 2e-5, where);
                }
            }
        }
    }

    record Reference(double distance0, double distance1, int closestHash) {
        double expected(CellularDistanceFunction function, CellularReturnType type, double jitter) {
            double bound = switch (function) {
                case Euclidean -> 1 + jitter;
                case EuclideanSq -> (1 + jitter) * (1 + jitter);
                case Manhattan -> 2 + 2 * jitter;
                case Hybrid -> 3 + 4 * jitter + jitter * jitter;
            };
            double s = 2 / bound;
            return switch (type) {
                case CellValue -> closestHash * (1 / 2147483648.0);
                case Distance -> distance0 * s - 1;
                case Distance2 -> distance1 * s - 1;
                case Distance2Add -> (distance0 + distance1) * 0.5 * s - 1;
                case Distance2Sub -> (distance1 - distance0) * s - 1;
                case Distance2Mul -> distance0 * distance1 * s * s * 0.5 - 1;
                case Distance2Div -> distance0 / distance1 - 1;
            };
        }
    }

    private static Reference bruteForceCellular(CellularDistanceFunction function, double[] p, double jitter) {
        double d0 = Double.MAX_VALUE, d1 = Double.MAX_VALUE;
        int closest = 0;
        long[] base = new long[4];
        for (int axis = 0; axis < 4; axis++) base[axis] = (long) Math.floor(p[axis]);
        for (int cell = 0; cell < 625; cell++) {
            int[] primed = new int[4];
            double[] v = new double[4];
            int h0 = cell;
            long[] c = new long[4];
            for (int axis = 0; axis < 4; axis++) {
                c[axis] = base[axis] + (h0 % 5) - 2;
                h0 /= 5;
                primed[axis] = (int) c[axis] * PRIMES[axis];
            }
            int hash = Hash(SEED, primed[0], primed[1], primed[2], primed[3]);
            int idx = mixHash(hash) & (255 << 2);
            double l1 = 0, l2 = 0;
            for (int axis = 0; axis < 4; axis++) {
                v[axis] = (c[axis] - p[axis]) + randomVector4D(idx | axis) * jitter;
                l1 += Math.abs(v[axis]);
                l2 += v[axis] * v[axis];
            }
            double d = switch (function) {
                case Euclidean -> Math.sqrt(l2);
                case EuclideanSq -> l2;
                case Manhattan -> l1;
                case Hybrid -> l1 + l2;
            };
            if (d < d0) {
                d1 = d0;
                d0 = d;
                closest = hash;
            } else if (d < d1) {
                d1 = d;
            }
        }
        return new Reference(d0, d1, closest);
    }

    @Test
    void cellularJitterModifierScalesTheFeaturePointsAndZeroJitterGivesTheLattice() {
        // With no jitter every feature point sits on a lattice point, so F1 is the distance to
        // the nearest one: |offset| for Euclidean, scaled by 2 / (1 + 0).
        var flat = new CellularNoiseGen(CellularDistanceFunction.Euclidean, CellularReturnType.Distance, 0f);
        assertEquals(0.3 * 2 - 1, flat.single4D(SEED, 5.3, 2, -4, 7), 1e-6);
        assertEquals(Math.sqrt(4 * .25) * 2 - 1, flat.single4D(SEED, 5.5, 2.5, -4.5, 7.5), 1e-6);
        var full = new CellularNoiseGen(CellularDistanceFunction.Euclidean, CellularReturnType.Distance, 1f);
        assertNotEquals(flat.single4D(SEED, 5.3, 2.1, -4.2, 7.3), full.single4D(SEED, 5.3, 2.1, -4.2, 7.3));
    }

    // ==================== Table, determinism, precision, statistics ====================

    @Test
    void randomVectorTableHasUnitVectorsZeroMeanAndIsotropicSecondMoments() {
        double[] mean = new double[4];
        double[][] moment = new double[4][4];
        for (int k = 0; k < 256; k++) {
            double lengthSq = 0;
            for (int i = 0; i < 4; i++) {
                double a = randomVector4D(k * 4 + i);
                lengthSq += a * a;
                mean[i] += a / 256;
                for (int j = 0; j < 4; j++) moment[i][j] += a * randomVector4D(k * 4 + j) / 256;
            }
            assertEquals(1, lengthSq, 1e-6);
        }
        for (int i = 0; i < 4; i++) {
            assertEquals(0, mean[i], 1e-7);
            for (int j = 0; j < 4; j++) assertEquals(i == j ? 0.25 : 0, moment[i][j], 1e-7);
        }
    }

    @ParameterizedTest
    @MethodSource("generators")
    void supports4DIsDeterministicAndSeedSensitive(Named g) {
        assertTrue(g.generator().supports4D());
        SplittableRandom random = new SplittableRandom(31);
        int different = 0;
        for (int i = 0; i < 200; i++) {
            double[] p = randomPoint(random, 500);
            float a = g.at(p[0], p[1], p[2], p[3]);
            assertEquals(Float.floatToRawIntBits(a), Float.floatToRawIntBits(g.at(p[0], p[1], p[2], p[3])));
            if (a != g.generator().single4D(SEED + 1, p[0], p[1], p[2], p[3])) different++;
        }
        assertTrue(different > 180, g + " seed changed only " + different + " of 200 samples");
    }

    @ParameterizedTest
    @MethodSource("generators")
    void floatOverloadMatchesDoubleOverloadAndEveryAxisMatters(Named g) {
        SplittableRandom random = new SplittableRandom(32);
        int[] axisChanged = new int[4];
        for (int i = 0; i < 500; i++) {
            float x = (float) random.nextDouble(-300, 300), y = (float) random.nextDouble(-300, 300);
            float z = (float) random.nextDouble(-300, 300), w = (float) random.nextDouble(-300, 300);
            float v = g.generator().single4D(SEED, x, y, z, w);
            assertEquals(Float.floatToRawIntBits(g.at(x, y, z, w)), Float.floatToRawIntBits(v));
            if (v != g.at(x + 0.37, y, z, w)) axisChanged[0]++;
            if (v != g.at(x, y + 0.37, z, w)) axisChanged[1]++;
            if (v != g.at(x, y, z + 0.37, w)) axisChanged[2]++;
            if (v != g.at(x, y, z, w + 0.37)) axisChanged[3]++;
        }
        for (int axis = 0; axis < 4; axis++) {
            int changed = axisChanged[axis];
            int limit = g.piecewiseConstant() ? 100 : 450;
            assertTrue(changed > limit, g + " axis " + axis + " changed " + changed + " of 500 samples");
        }
    }

    @ParameterizedTest
    @MethodSource("continuousGenerators")
    void doublePathResolvesSubFloatOffsetsAtLargeCoordinates(Named g) {
        // At 1e11 a float step is 8192, so these samples would all collapse to one float point.
        double base = 1e11;
        float previous = g.at(base, base, -base, base);
        int changes = 0;
        for (int i = 1; i <= 400; i++) {
            double offset = i * 0.01;
            float v = g.at(base + offset, base, -base, base + offset * 0.5);
            assertEquals(previous, v, 0.2, g + " jumped at offset " + offset);
            if (v != previous) changes++;
            previous = v;
        }
        assertTrue(changes > 300, g + " changed only " + changes + " times");
    }

    @ParameterizedTest
    @MethodSource("continuousGenerators")
    void outputVariesAndIsNotDegenerate(Named g) {
        SplittableRandom random = new SplittableRandom(33);
        double sum = 0, sumSq = 0;
        int n = 50000;
        for (int i = 0; i < n; i++) {
            double[] p = randomPoint(random, 1000);
            double v = g.at(p[0], p[1], p[2], p[3]);
            sum += v;
            sumSq += v * v;
        }
        double mean = sum / n;
        double std = Math.sqrt(sumSq / n - mean * mean);
        assertTrue(std > 0.05, g + " std " + std);
        if (!(g.generator() instanceof CellularNoiseGen)) assertEquals(0, mean, 0.01, g + " mean");
    }

    @Test
    void outOfRangeCoordinatesAreRejected() {
        for (Named g : generators().toList()) {
            assertThrows(IllegalArgumentException.class, () -> g.at(Double.NaN, 0, 0, 0), g::toString);
            assertThrows(IllegalArgumentException.class, () -> g.at(0, 0, 0, 1e19), g::toString);
            assertThrows(IllegalArgumentException.class, () -> g.at(0, Double.NEGATIVE_INFINITY, 0, 0), g::toString);
        }
    }

    // ==================== Helpers ====================

    private static final int[] PRIMES = {PrimeX, PrimeY, PrimeZ, PrimeW};

    private static double quintic(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double[] randomPoint(SplittableRandom random, double extent) {
        return new double[]{random.nextDouble(-extent, extent), random.nextDouble(-extent, extent),
                random.nextDouble(-extent, extent), random.nextDouble(-extent, extent)};
    }

    private static double[] randomUnit(SplittableRandom random) {
        double[] u = new double[4];
        double length;
        do {
            length = 0;
            for (int i = 0; i < 4; i++) {
                u[i] = random.nextDouble(-1, 1);
                length += u[i] * u[i];
            }
        } while (length > 1 || length < 0.01);
        length = Math.sqrt(length);
        for (int i = 0; i < 4; i++) u[i] /= length;
        return u;
    }
}
