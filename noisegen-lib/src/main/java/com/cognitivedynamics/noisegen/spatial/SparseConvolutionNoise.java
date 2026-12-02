package com.cognitivedynamics.noisegen.spatial;

import static com.cognitivedynamics.noisegen.NoiseUtils.floorCell;
import static com.cognitivedynamics.noisegen.NoiseUtils.foldCoordinate;

/**
 * Sparse convolution noise generator.
 *
 * <p>Generates noise using the sparse convolution method: placing random
 * "impulses" at sparse locations and convolving with a smooth kernel.
 * This produces smooth, high-quality noise with predictable memory usage.
 *
 * <h2>Advantages over standard noise:</h2>
 * <ul>
 *   <li>Constant memory usage regardless of world size</li>
 *   <li>True infinite extent without tiling artifacts</li>
 *   <li>Controllable kernel shape for different effects</li>
 *   <li>Good for detail synthesis and particle-like features</li>
 * </ul>
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * SparseConvolutionNoise noise = new SparseConvolutionNoise(1337);
 *
 * // Sample smooth noise
 * float value = noise.getNoise(x, y);
 *
 * // FBm with sparse convolution
 * float fbmValue = noise.getFBm(x, y, 4, 2.0f, 0.5f);
 *
 * // Configure density (more impulses = more detail)
 * SparseConvolutionNoise dense = new SparseConvolutionNoise(1337, 0.3f, 2.0f);
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class SparseConvolutionNoise {

    private final int seed;
    private final float density;      // Impulses per unit area
    private final float kernelRadius; // Influence radius of each impulse
    private final int cellRadius;

    // Hash primes for pseudo-random impulse placement
    private static final int PRIME1 = 198491317;
    private static final int PRIME2 = 6542989;
    private static final int PRIME3 = 357239;
    private static final int PRIME4 = 1183186591;

    /**
     * Create sparse convolution noise with default parameters.
     *
     * @param seed Random seed
     */
    public SparseConvolutionNoise(int seed) {
        this(seed, 0.2f, 2.5f);
    }

    /**
     * Create sparse convolution noise with specified parameters.
     *
     * @param seed Random seed
     * @param density Mean impulses per unit cell, from 0 to 64
     * @param kernelRadius Influence radius of each impulse
     * @throws IllegalArgumentException if the radius is nonfinite, nonpositive,
     *         or its ceiling reaches {@link Integer#MAX_VALUE}
     */
    public SparseConvolutionNoise(int seed, float density, float kernelRadius) {
        if (!(density >= 0 && density <= 64)) throw new IllegalArgumentException("Density must be between 0 and 64");
        double roundedRadius = Math.ceil(kernelRadius);
        // The inclusive cell loops must be able to increment past their upper bound.
        if (!(roundedRadius >= 1 && roundedRadius < Integer.MAX_VALUE)) {
            throw new IllegalArgumentException("Kernel radius must be finite and positive with a ceiling below "
                    + Integer.MAX_VALUE + ", got " + kernelRadius);
        }
        this.seed = seed;
        this.density = density;
        this.kernelRadius = kernelRadius;
        this.cellRadius = (int) roundedRadius;
    }

    /**
     * Get 2D noise at the specified coordinates.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return Noise value in range approximately [-1, 1]
     */
    public float getNoise(float x, float y) {
        return sample2D(x, y);
    }

    /**
     * Get 3D noise at the specified coordinates.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return Noise value in range approximately [-1, 1]
     */
    public float getNoise(float x, float y, float z) {
        return sample3D(x, y, z);
    }

    /**
     * Get 2D FBm (fractal Brownian motion) noise.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave
     * @param gain Amplitude multiplier per octave
     * @return Noise value in range approximately [-1, 1]
     */
    public float getFBm(float x, float y, int octaves, float lacunarity, float gain) {
        if (octaves < 1 || !Float.isFinite(lacunarity) || !Float.isFinite(gain)) {
            throw new IllegalArgumentException("Octaves must be positive and lacunarity and gain finite");
        }
        float value = 0f;
        float amplitude = 1f;
        float frequency = 1f;
        float maxValue = 0f;

        for (int i = 0; i < octaves; i++) {
            value += amplitude * sample2D(x * frequency, y * frequency);
            maxValue += Math.abs(amplitude);
            amplitude *= gain;
            frequency *= lacunarity;
        }

        return value / maxValue;
    }

    /**
     * Get 3D FBm noise.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave
     * @param gain Amplitude multiplier per octave
     * @return Noise value in range approximately [-1, 1]
     */
    public float getFBm(float x, float y, float z, int octaves, float lacunarity, float gain) {
        if (octaves < 1 || !Float.isFinite(lacunarity) || !Float.isFinite(gain)) {
            throw new IllegalArgumentException("Octaves must be positive and lacunarity and gain finite");
        }
        float value = 0f;
        float amplitude = 1f;
        float frequency = 1f;
        float maxValue = 0f;

        for (int i = 0; i < octaves; i++) {
            value += amplitude * sample3D(x * frequency, y * frequency, z * frequency);
            maxValue += Math.abs(amplitude);
            amplitude *= gain;
            frequency *= lacunarity;
        }

        return value / maxValue;
    }

    /**
     * Get 2D noise with double-precision coordinates.
     *
     * @param x X coordinate (double precision)
     * @param y Y coordinate (double precision)
     * @return Noise value in range approximately [-1, 1]
     */
    public float getNoise(double x, double y) {
        return sample2D(x, y);
    }

    /** Get 3D noise at double-precision world coordinates. */
    public float getNoise(double x, double y, double z) {
        return sample3D(x, y, z);
    }

    private float sample2D(double x, double y) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        float localX = (float) (x - cellX);
        float localY = (float) (y - cellY);
        float sum = 0f;

        // Hash global cell indices and measure distances in cell-local coordinates.
        for (int dy = -cellRadius; dy <= cellRadius; dy++) {
            int hashY = foldCoordinate(cellY + dy);
            for (int dx = -cellRadius; dx <= cellRadius; dx++) {
                int hashX = foldCoordinate(cellX + dx);
                sum += evaluateCell2D(localX - dx, localY - dy, hashX, hashY);
            }
        }
        float value = sum * 0.5f;
        return value / (1 + Math.abs(value));
    }

    private float sample3D(double x, double y, double z) {
        long cellX = floorCell(x);
        long cellY = floorCell(y);
        long cellZ = floorCell(z);
        float localX = (float) (x - cellX);
        float localY = (float) (y - cellY);
        float localZ = (float) (z - cellZ);
        float sum = 0f;

        for (int dz = -cellRadius; dz <= cellRadius; dz++) {
            int hashZ = foldCoordinate(cellZ + dz);
            for (int dy = -cellRadius; dy <= cellRadius; dy++) {
                int hashY = foldCoordinate(cellY + dy);
                for (int dx = -cellRadius; dx <= cellRadius; dx++) {
                    int hashX = foldCoordinate(cellX + dx);
                    sum += evaluateCell3D(localX - dx, localY - dy, localZ - dz, hashX, hashY, hashZ);
                }
            }
        }
        float value = sum * 0.3f;
        return value / (1 + Math.abs(value));
    }

    private float evaluateCell2D(float x, float y, int cellX, int cellY) {
        int count = poissonCount(hash2D(cellX, cellY, seed), density);
        float contribution = 0f;
        for (int i = 0; i < count; i++) {
            int hash = hash2D(cellX, cellY, seed + i * PRIME4);
            float dx = x - hashToFloat(hash);
            float dy = y - hashToFloat(hash * PRIME1);
            float amplitude = hashToFloat(hash * PRIME2) * 2f - 1f;
            float distance = (float) Math.sqrt(dx * dx + dy * dy);
            contribution += amplitude * kernel(distance / kernelRadius);
        }
        return contribution;
    }

    private float evaluateCell3D(float x, float y, float z, int cellX, int cellY, int cellZ) {
        int count = poissonCount(hash3D(cellX, cellY, cellZ, seed), density);
        float contribution = 0f;
        for (int i = 0; i < count; i++) {
            int hash = hash3D(cellX, cellY, cellZ, seed + i * PRIME4);
            float dx = x - hashToFloat(hash);
            float dy = y - hashToFloat(hash * PRIME1);
            float dz = z - hashToFloat(hash * PRIME2);
            float amplitude = hashToFloat(hash * PRIME3) * 2f - 1f;
            float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            contribution += amplitude * kernel(distance / kernelRadius);
        }
        return contribution;
    }

    /**
     * Smooth kernel function (Wendland C2).
     * Has compact support (returns 0 for r >= 1).
     */
    private float kernel(float r) {
        if (r >= 1f) {
            return 0f;
        }
        // Wendland C2: (1-r)^4 * (4r + 1)
        float t = 1f - r;
        float t2 = t * t;
        return t2 * t2 * (4f * r + 1f);
    }

    /**
     * Invert the Poisson CDF at a uniform variate derived from the cell hash.
     */
    private int poissonCount(int hash, float mean) {
        double u = ((hash & 0x7fffffff) + 0.5) * 0x1p-31;
        int count = 0;
        double p = StrictMath.exp(-mean);
        double cdf = p;
        while (u > cdf) {
            count++;
            p *= (double) mean / count;
            cdf += p;
        }
        return count;
    }

    /**
     * Hash a 2D cell coordinate.
     */
    private int hash2D(int x, int y, int localSeed) {
        int h = localSeed;
        h ^= x * PRIME1;
        h ^= y * PRIME2;
        h = ((h >> 16) ^ h) * 0x45d9f3b;
        h = ((h >> 16) ^ h) * 0x45d9f3b;
        h = (h >> 16) ^ h;
        return h;
    }

    /**
     * Hash a 3D cell coordinate.
     */
    private int hash3D(int x, int y, int z, int localSeed) {
        int h = localSeed;
        h ^= x * PRIME1;
        h ^= y * PRIME2;
        h ^= z * PRIME3;
        h = ((h >> 16) ^ h) * 0x45d9f3b;
        h = ((h >> 16) ^ h) * 0x45d9f3b;
        h = (h >> 16) ^ h;
        return h;
    }

    /**
     * Convert hash to float in [0, 1).
     */
    private float hashToFloat(int hash) {
        return (hash & 0x7FFFFFFF) / (float) Integer.MAX_VALUE;
    }

    /**
     * Get the seed.
     */
    public int getSeed() {
        return seed;
    }

    /**
     * Get the density.
     */
    public float getDensity() {
        return density;
    }

    /**
     * Get the kernel radius.
     */
    public float getKernelRadius() {
        return kernelRadius;
    }

    /**
     * Create a new instance with different density.
     *
     * @param newDensity New density value
     * @return New SparseConvolutionNoise with the specified density
     */
    public SparseConvolutionNoise withDensity(float newDensity) {
        return new SparseConvolutionNoise(seed, newDensity, kernelRadius);
    }

    /**
     * Create a new instance with different kernel radius.
     *
     * @param newRadius New kernel radius
     * @return New SparseConvolutionNoise with the specified radius
     */
    public SparseConvolutionNoise withKernelRadius(float newRadius) {
        return new SparseConvolutionNoise(seed, density, newRadius);
    }
}
