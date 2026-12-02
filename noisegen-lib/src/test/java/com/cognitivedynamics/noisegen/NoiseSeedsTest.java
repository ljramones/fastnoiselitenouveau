package com.cognitivedynamics.noisegen;

import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoiseSeedsTest {

    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;
    private static final long KEY_OFFSET = 0xD1B54A32D192ED03L;

    // ---- Independent reference built on the JDK's own SplitMix64 (java.util.SplittableRandom) ----

    /** SplittableRandom(s).nextLong() returns mix64(s + GOLDEN_GAMMA); invert the increment. */
    private static long jdkMix64(long z) {
        return new SplittableRandom(z - GOLDEN_GAMMA).nextLong();
    }

    private static int fold(long h) {
        return (int) (h ^ (h >>> 32));
    }

    private static int referenceDerive(long seed, long... keys) {
        long h = jdkMix64(seed + GOLDEN_GAMMA);
        for (long key : keys) {
            h = jdkMix64(h + jdkMix64(key + KEY_OFFSET));
        }
        return fold(h);
    }

    @Nested
    @DisplayName("exact values")
    class ExactValues {

        // Expected values were computed with java.util.SplittableRandom alone (see referenceDerive).
        // Seed 0 is SplitMix64's published first output 0xE220A8397B1DCDAF, folded to 0x993D6596.
        @ParameterizedTest
        @CsvSource({
            "0, -1724029546",
            "1, 403206445",
            "-1, -4432553",
            "1337, -1520301640",
            "-9223372036854775808, 1521955705",
            "9223372036854775807, 73681394",
        })
        void fromLongGolden(long seed, int expected) {
            assertEquals(expected, NoiseSeeds.fromLong(seed));
        }

        @ParameterizedTest
        @CsvSource({
            "0, 0, -197027716",
            "1337, 1, -1956467964",
            "1, 1337, -1571686479",
            "-987654321, 42, -1602385215",
        })
        void deriveGolden(long seed, long key, int expected) {
            assertEquals(expected, NoiseSeeds.derive(seed, key));
        }

        @ParameterizedTest
        @CsvSource({
            "0, 0, 0, -1031562248",
            "1337, 3, -7, -1016023351",
            "1337, -7, 3, -737577928",
            "-987654321, 1099511627776, -5, 741960659",
        })
        void derive2Golden(long seed, long key1, long key2, int expected) {
            assertEquals(expected, NoiseSeeds.derive(seed, key1, key2));
        }

        @Test
        void fromLongIsTheFirstSplitMix64OutputFolded() {
            SplittableRandom inputs = new SplittableRandom(20261202L);
            for (int i = 0; i < 10_000; i++) {
                long seed = i < 64 ? 1L << i : inputs.nextLong();
                assertEquals(fold(new SplittableRandom(seed).nextLong()), NoiseSeeds.fromLong(seed), "seed " + seed);
            }
        }

        @Test
        void deriveMatchesItsDocumentedDefinition() {
            SplittableRandom inputs = new SplittableRandom(99L);
            for (int i = 0; i < 10_000; i++) {
                long s = inputs.nextLong(), a = inputs.nextLong(), b = inputs.nextLong();
                assertEquals(referenceDerive(s, a), NoiseSeeds.derive(s, a));
                assertEquals(referenceDerive(s, a, b), NoiseSeeds.derive(s, a, b));
            }
        }
    }

    // ---- Avalanche ----

    @FunctionalInterface
    private interface SeedFunction {
        int apply(long[] in);
    }

    /**
     * Flips each input bit of random inputs and returns {mean flipped fraction over everything,
     * worst per-input-bit mean deviation from 0.5, worst single input-to-output-bit deviation}.
     */
    private static double[] avalanche(SeedFunction f, int words, int samples) {
        SplittableRandom random = new SplittableRandom(0xA5A5L + words);
        int inputBits = 64 * words;
        long[][] flips = new long[inputBits][32];
        long total = 0;
        long[] in = new long[words];
        for (int s = 0; s < samples; s++) {
            for (int w = 0; w < words; w++) in[w] = random.nextLong();
            int base = f.apply(in);
            for (int bit = 0; bit < inputBits; bit++) {
                in[bit >>> 6] ^= 1L << (bit & 63);
                int diff = base ^ f.apply(in);
                in[bit >>> 6] ^= 1L << (bit & 63);
                total += Integer.bitCount(diff);
                for (int o = 0; o < 32; o++) flips[bit][o] += (diff >>> o) & 1;
            }
        }
        double worstBit = 0;
        double worstPair = 0;
        for (int bit = 0; bit < inputBits; bit++) {
            long sum = 0;
            for (int o = 0; o < 32; o++) {
                sum += flips[bit][o];
                worstPair = Math.max(worstPair, Math.abs(flips[bit][o] / (double) samples - 0.5));
            }
            worstBit = Math.max(worstBit, Math.abs(sum / (32.0 * samples) - 0.5));
        }
        return new double[]{total / (32.0 * inputBits * samples), worstBit, worstPair};
    }

    /*
     * With 4000 samples a fair coin's per-input-bit mean has standard deviation 0.0014 and a single
     * input/output pair 0.0079, so the bounds below sit roughly ten standard deviations out.
     */
    private static void assertAvalanche(String name, double[] stats) {
        assertEquals(0.5, stats[0], 0.005, name + ": average fraction of output bits flipped");
        assertTrue(stats[1] < 0.02, name + ": worst input bit deviates by " + stats[1]);
        assertTrue(stats[2] < 0.08, name + ": worst input/output bit pair deviates by " + stats[2]);
    }

    @Nested
    @DisplayName("avalanche")
    class Avalanche {

        @Test
        void fromLongAvalanches() {
            assertAvalanche("fromLong", avalanche(in -> NoiseSeeds.fromLong(in[0]), 1, 4000));
        }

        @Test
        void deriveAvalanchesOnSeedAndKey() {
            assertAvalanche("derive(seed, key)", avalanche(in -> NoiseSeeds.derive(in[0], in[1]), 2, 4000));
        }

        @Test
        void derive2AvalanchesOnSeedAndBothKeys() {
            assertAvalanche("derive(seed, key1, key2)",
                    avalanche(in -> NoiseSeeds.derive(in[0], in[1], in[2]), 3, 4000));
        }

        @Test
        void harnessRejectsAWeakFold() {
            // Negative control: the plain xor-fold that fromLong improves on must fail the same checks.
            double[] weak = avalanche(in -> (int) (in[0] ^ (in[0] >>> 32)), 1, 4000);
            assertFalse(weak[1] < 0.02 && weak[2] < 0.08, "a non-mixing fold passed the avalanche checks");
        }
    }

    // ---- Distinctness and order ----

    @Nested
    @DisplayName("distinctness and order")
    class Distinctness {

        @Test
        void adjacentSeedsGiveDistinctOutputs() {
            Set<Integer> seen = new HashSet<>();
            for (long s = -2048; s < 2048; s++) {
                assertTrue(seen.add(NoiseSeeds.fromLong(s)), "collision at seed " + s);
            }
            for (long hi = 0; hi < 64; hi++) {
                // Seeds that differ only above bit 31 must not collide, unlike an int cast.
                assertNotEquals(NoiseSeeds.fromLong(hi << 32), NoiseSeeds.fromLong((hi + 1) << 32));
            }
        }

        @Test
        void adjacentKeysAndGridCellsGiveDistinctOutputs() {
            long world = 0x5DEECE66DL;
            Set<Integer> keys = new HashSet<>();
            Set<Integer> seeds = new HashSet<>();
            for (long k = -2048; k < 2048; k++) {
                assertTrue(keys.add(NoiseSeeds.derive(world, k)), "key collision at " + k);
                assertTrue(seeds.add(NoiseSeeds.derive(k, 7L)), "seed collision at " + k);
            }
            Set<Integer> cells = new HashSet<>();
            for (long x = -32; x < 32; x++) {
                for (long z = -32; z < 32; z++) {
                    assertTrue(cells.add(NoiseSeeds.derive(world, x, z)), "cell collision at " + x + "," + z);
                }
            }
        }

        @Test
        void deriveIsOrderSensitive() {
            SplittableRandom random = new SplittableRandom(5L);
            for (int i = 0; i < 10_000; i++) {
                long a = i < 100 ? i : random.nextLong();
                long b = i < 100 ? i + 1 : random.nextLong();
                long c = random.nextLong();
                assertNotEquals(NoiseSeeds.derive(a, b), NoiseSeeds.derive(b, a));
                assertNotEquals(NoiseSeeds.derive(c, a, b), NoiseSeeds.derive(c, b, a));
                assertNotEquals(NoiseSeeds.derive(a, c, b), NoiseSeeds.derive(c, a, b));
            }
            // Small symmetric inputs are the classic failure of additive or xor combiners.
            assertNotEquals(NoiseSeeds.derive(0, 1), NoiseSeeds.derive(1, 0));
            assertNotEquals(NoiseSeeds.derive(5, 1, 2), NoiseSeeds.derive(5, 2, 1));
        }

        @Test
        void derivedSeedsDifferFromTheBaseSeedAndFromEachOther() {
            for (long s = -100; s < 100; s++) {
                int base = NoiseSeeds.fromLong(s);
                assertNotEquals(base, NoiseSeeds.derive(s, 0));
                assertNotEquals(NoiseSeeds.derive(s, 0), NoiseSeeds.derive(s, 0, 0));
                assertNotEquals((int) s, base);
            }
        }
    }
}
