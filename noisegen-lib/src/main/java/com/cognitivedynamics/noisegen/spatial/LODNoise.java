package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;

/**
 * Level-of-Detail (LOD) aware noise that adjusts detail based on distance or scale.
 *
 * <p>Automatically reduces fractal octaves for distant/small features,
 * improving performance without visible quality loss. Near features get
 * full detail, distant features get fewer octaves.
 *
 * <h2>Use Cases:</h2>
 * <ul>
 *   <li>Terrain LOD - Less detail on distant mountains</li>
 *   <li>Cloud rendering - Simplified clouds at horizon</li>
 *   <li>Texture generation - Fewer octaves for mipmaps</li>
 *   <li>Real-time procedural - Adaptive quality for performance</li>
 * </ul>
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite baseNoise = new FastNoiseLite(1337);
 * baseNoise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
 * baseNoise.SetFractalType(FastNoiseLite.FractalType.FBm);
 * baseNoise.SetFractalOctaves(8);  // Maximum octaves
 *
 * LODNoise lod = new LODNoise(baseNoise, 8);  // 8 max octaves
 *
 * // Near terrain (full detail)
 * float nearValue = lod.getNoise(x, y, 0.0f);  // distance = 0, uses 8 octaves
 *
 * // Far terrain (reduced detail)
 * float farValue = lod.getNoise(x, y, 500.0f);  // distance = 500, uses fewer octaves
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class LODNoise {

    private final FastNoiseLite noise;
    private final int maxOctaves;
    private final int minOctaves;
    private final float nearDistance;
    private final float farDistance;

    /**
     * Create LOD noise with default distance settings.
     * Near distance: 0, Far distance: 1000
     *
     * @param noise The base FastNoiseLite instance
     * @param maxOctaves Maximum octaves at near distance
     */
    public LODNoise(FastNoiseLite noise, int maxOctaves) {
        this(noise, maxOctaves, 1, 0f, 1000f);
    }

    /**
     * Create LOD noise with specified octave range.
     *
     * @param noise The base FastNoiseLite instance
     * @param maxOctaves Maximum octaves at near distance
     * @param minOctaves Minimum octaves at far distance
     */
    public LODNoise(FastNoiseLite noise, int maxOctaves, int minOctaves) {
        this(noise, maxOctaves, minOctaves, 0f, 1000f);
    }

    /**
     * Create LOD noise with full configuration.
     *
     * @param noise The base FastNoiseLite instance
     * @param maxOctaves Maximum octaves at near distance
     * @param minOctaves Minimum octaves at far distance
     * @param nearDistance Distance at which max octaves are used
     * @param farDistance Distance at which min octaves are used. Short or reversed ranges
     *                    extend by one unit or to the next representable float above nearDistance.
     * @throws IllegalArgumentException if the endpoints are nonfinite or no larger finite far distance exists
     */
    public LODNoise(FastNoiseLite noise, int maxOctaves, int minOctaves,
                    float nearDistance, float farDistance) {
        this.noise = noise;
        this.maxOctaves = Math.max(1, maxOctaves);
        this.minOctaves = Math.max(1, Math.min(minOctaves, maxOctaves));
        if (!Float.isFinite(nearDistance) || !Float.isFinite(farDistance) || nearDistance == Float.MAX_VALUE) {
            throw new IllegalArgumentException("LOD requires finite distances and a representable far endpoint above nearDistance");
        }
        this.nearDistance = nearDistance;
        float minimumFar = Math.max(nearDistance + 1f, Math.nextUp(nearDistance));
        this.farDistance = Math.max(minimumFar, farDistance);
    }

    /**
     * Get 2D noise with LOD based on distance.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param distance Distance from viewer/camera
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(float x, float y, float distance) {
        return sampleBlended(distanceDetail(distance), x, y);
    }

    /**
     * Get 3D noise with LOD based on distance.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param distance Distance from viewer/camera
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(float x, float y, float z, float distance) {
        return sampleBlended(distanceDetail(distance), x, y, z);
    }

    /**
     * Get 4D noise with LOD based on distance.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param w W coordinate
     * @param distance Distance from viewer/camera
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(float x, float y, float z, float w, float distance) {
        return sampleBlended(distanceDetail(distance), x, y, z, w);
    }

    /**
     * Get 2D noise with LOD based on scale factor.
     * Smaller scale = less detail needed.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param scale Scale factor (1.0 = full size, 0.1 = 10% size)
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseByScale(float x, float y, float scale) {
        return sampleBlended(scaleDetail(scale), x, y);
    }

    /**
     * Get 3D noise with LOD based on scale factor.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param scale Scale factor (1.0 = full size, 0.1 = 10% size)
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseByScale(float x, float y, float z, float scale) {
        return sampleBlended(scaleDetail(scale), x, y, z);
    }

    private float sampleBlended(float detail, float x, float y) {
        int lower = (int) detail;
        float a = noise.getNoiseWithOctaves(lower, x, y);
        float fraction = detail - lower;
        if (fraction == 0) return a;
        float b = noise.getNoiseWithOctaves(lower + 1, x, y);
        return a + fraction * (b - a);
    }

    private float sampleBlended(float detail, float x, float y, float z) {
        int lower = (int) detail;
        float a = noise.getNoiseWithOctaves(lower, x, y, z);
        float fraction = detail - lower;
        if (fraction == 0) return a;
        float b = noise.getNoiseWithOctaves(lower + 1, x, y, z);
        return a + fraction * (b - a);
    }

    private float sampleBlended(float detail, float x, float y, float z, float w) {
        int lower = (int) detail;
        float a = noise.getNoiseWithOctaves(lower, x, y, z, w);
        float fraction = detail - lower;
        if (fraction == 0) return a;
        float b = noise.getNoiseWithOctaves(lower + 1, x, y, z, w);
        return a + fraction * (b - a);
    }

    /**
     * Get 2D noise with explicit octave count.
     * Useful when you've pre-calculated the LOD level.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves to use
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseWithOctaves(float x, float y, int octaves) {
        return noise.getNoiseWithOctaves(clampOctaves(octaves), x, y);
    }

    /**
     * Get 3D noise with explicit octave count.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param octaves Number of octaves to use
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseWithOctaves(float x, float y, float z, int octaves) {
        return noise.getNoiseWithOctaves(clampOctaves(octaves), x, y, z);
    }

    /**
     * Calculate octaves for a given distance.
     *
     * @param distance Distance from viewer
     * @return Number of octaves to use
     */
    public int calculateOctaves(float distance) {
        return Math.round(distanceDetail(distance));
    }

    private float distanceDetail(float distance) {
        if (Float.isNaN(distance)) throw new IllegalArgumentException("LOD distance must be a number");
        double span = (double) farDistance - nearDistance;
        double t = Math.clamp(((double) distance - nearDistance) / span, 0d, 1d);
        return (float) (maxOctaves - t * (maxOctaves - minOctaves));
    }

    /**
     * Calculate octaves based on scale factor.
     * Uses log2 relationship: halving scale removes ~1 octave.
     *
     * @param scale Scale factor (1.0 = full detail)
     * @return Number of octaves to use
     */
    public int calculateOctavesByScale(float scale) {
        return Math.round(scaleDetail(scale));
    }

    private float scaleDetail(float scale) {
        if (Float.isNaN(scale)) throw new IllegalArgumentException("LOD scale must be a number");
        if (scale <= 0) return minOctaves;
        return Math.clamp(maxOctaves + (float) (StrictMath.log(scale) / StrictMath.log(2)), minOctaves, maxOctaves);
    }

    /**
     * Get the LOD level (0 = max detail, higher = less detail).
     *
     * @param distance Distance from viewer
     * @return LOD level
     */
    public int getLODLevel(float distance) {
        return maxOctaves - calculateOctaves(distance);
    }

    /**
     * Get maximum octaves setting.
     */
    public int getMaxOctaves() {
        return maxOctaves;
    }

    /**
     * Get minimum octaves setting.
     */
    public int getMinOctaves() {
        return minOctaves;
    }

    /**
     * Get near distance setting.
     */
    public float getNearDistance() {
        return nearDistance;
    }

    /**
     * Get far distance setting.
     */
    public float getFarDistance() {
        return farDistance;
    }

    /**
     * Get the underlying FastNoiseLite instance.
     */
    public FastNoiseLite getNoise() {
        return noise;
    }

    private int clampOctaves(int octaves) {
        return Math.max(minOctaves, Math.min(maxOctaves, octaves));
    }

    /**
     * Builder for creating LODNoise with fluent API.
     */
    public static class Builder {
        private FastNoiseLite noise;
        private int maxOctaves = 8;
        private int minOctaves = 1;
        private float nearDistance = 0f;
        private float farDistance = 1000f;

        public Builder(FastNoiseLite noise) {
            this.noise = noise;
        }

        public Builder maxOctaves(int maxOctaves) {
            this.maxOctaves = maxOctaves;
            return this;
        }

        public Builder minOctaves(int minOctaves) {
            this.minOctaves = minOctaves;
            return this;
        }

        public Builder nearDistance(float nearDistance) {
            this.nearDistance = nearDistance;
            return this;
        }

        public Builder farDistance(float farDistance) {
            this.farDistance = farDistance;
            return this;
        }

        public Builder distanceRange(float near, float far) {
            this.nearDistance = near;
            this.farDistance = far;
            return this;
        }

        public LODNoise build() {
            return new LODNoise(noise, maxOctaves, minOctaves, nearDistance, farDistance);
        }
    }

    /**
     * Create a builder for fluent configuration.
     *
     * @param noise The base FastNoiseLite instance
     * @return A new Builder
     */
    public static Builder builder(FastNoiseLite noise) {
        return new Builder(noise);
    }
}
