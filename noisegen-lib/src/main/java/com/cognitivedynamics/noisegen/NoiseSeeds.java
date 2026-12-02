package com.cognitivedynamics.noisegen;

/**
 * [EXT] Derives the library's 32-bit seeds from 64-bit world seeds and keys.
 *
 * <p>Every sampler in this library takes an {@code int} seed, while games and tools usually keep
 * a 64-bit world seed. Truncating with {@code (int) seed} discards the upper half, so two worlds
 * whose seeds differ only above bit 31 would generate identical terrain. These methods instead
 * mix all 64 bits so that every input bit affects every output bit with probability close to
 * one half.
 *
 * <pre>{@code
 * long worldSeed = 0x5DEECE66DL;
 * FastNoiseLite terrain = new FastNoiseLite(NoiseSeeds.fromLong(worldSeed));
 *
 * // Independent, reproducible sub-seeds per feature and per region:
 * int caveSeed = NoiseSeeds.derive(worldSeed, CAVE_LAYER);
 * int regionSeed = NoiseSeeds.derive(worldSeed, regionX, regionZ);
 * }</pre>
 *
 * <h2>Definition</h2>
 * <p>Let {@code mix64} be the SplitMix64 finalizer (Stafford's "Mix13", the same function as
 * {@link java.util.SplittableRandom}'s output mix), {@code G = 0x9E3779B97F4A7C15} and
 * {@code K = 0xD1B54A32D192ED03}, with all arithmetic wrapping modulo 2<sup>64</sup>:
 * <ul>
 *   <li>{@code fromLong(s) = fold(mix64(s + G))}, which is the first output of a SplitMix64
 *       generator seeded with {@code s} (equivalently {@code new SplittableRandom(s).nextLong()}),
 *       xor-folded to 32 bits;</li>
 *   <li>{@code derive(s, k) = fold(absorb(mix64(s + G), k))};</li>
 *   <li>{@code derive(s, k1, k2) = fold(absorb(absorb(mix64(s + G), k1), k2))};</li>
 * </ul>
 * where {@code absorb(h, k) = mix64(h + mix64(k + K))} and {@code fold(h) = (int) (h ^ (h >>> 32))}.
 * Because the seed and the keys enter through different constants, {@code derive} is
 * order-sensitive: {@code derive(a, b) != derive(b, a)} in general, and likewise for the keys.
 *
 * <h2>Stability</h2>
 * <p>These functions are covered by the output stability policy (see
 * {@code docs/COMPATIBILITY.md}): for given inputs they return the same value on every platform,
 * and the value changes only together with {@link NoiseVersion#ALGORITHM_VERSION}. The methods
 * use only integer arithmetic and never allocate.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public final class NoiseSeeds {

    /** The SplitMix64 increment, 2<sup>64</sup> divided by the golden ratio, rounded to odd. */
    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    /** Key offset, distinct from {@link #GOLDEN_GAMMA} so that seed and keys are not interchangeable. */
    private static final long KEY_OFFSET = 0xD1B54A32D192ED03L;

    private NoiseSeeds() {
    }

    /**
     * Mixes a 64-bit seed down to a 32-bit seed for the samplers of this library.
     *
     * <p>Unlike a cast, every bit of {@code seed} influences the result, and nearby seeds give
     * unrelated results.
     *
     * @param seed any 64-bit seed
     * @return a well-mixed 32-bit seed
     */
    public static int fromLong(long seed) {
        return fold(mix64(seed + GOLDEN_GAMMA));
    }

    /**
     * Derives an independent 32-bit seed from a 64-bit seed and one key, such as a layer id,
     * a chunk index or a hashed name.
     *
     * @param seed the base 64-bit seed
     * @param key the key that distinguishes this derived seed
     * @return a well-mixed 32-bit seed; swapping {@code seed} and {@code key} gives a different value
     */
    public static int derive(long seed, long key) {
        return fold(absorb(mix64(seed + GOLDEN_GAMMA), key));
    }

    /**
     * Derives an independent 32-bit seed from a 64-bit seed and two keys, such as the two
     * coordinates of a region.
     *
     * @param seed the base 64-bit seed
     * @param key1 the first key
     * @param key2 the second key
     * @return a well-mixed 32-bit seed; reordering the arguments gives a different value
     */
    public static int derive(long seed, long key1, long key2) {
        return fold(absorb(absorb(mix64(seed + GOLDEN_GAMMA), key1), key2));
    }

    private static long absorb(long state, long key) {
        return mix64(state + mix64(key + KEY_OFFSET));
    }

    /** Stafford's Mix13 finalizer as used by SplitMix64; a bijection on 64-bit values. */
    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int fold(long h) {
        return (int) (h ^ (h >>> 32));
    }
}
