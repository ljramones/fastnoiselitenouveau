package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;

import static com.cognitivedynamics.noisegen.NoiseUtils.centralDifference;

/**
 * Advanced turbulence and curl noise utilities.
 *
 * <p>Provides various turbulence effects beyond simple FBm:
 * <ul>
 *   <li>Curl noise for incompressible flow fields</li>
 *   <li>Perlin turbulence (absolute value sum)</li>
 *   <li>Warped turbulence (domain warping + turbulence)</li>
 *   <li>Multiscale turbulence with independent parameters</li>
 * </ul>
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite base = new FastNoiseLite(1337);
 * base.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
 *
 * TurbulenceNoise turbulence = new TurbulenceNoise(base);
 *
 * // Classic Perlin turbulence
 * float turb = turbulence.perlinTurbulence(x, y, 4);
 *
 * // Curl noise for fluid-like motion
 * float[] curl2D = turbulence.curl2D(x, y);
 * float[] curl3D = turbulence.curl3D(x, y, z);
 *
 * // Warped turbulence
 * float warped = turbulence.warpedTurbulence(x, y, 4, 30f);
 * }</pre>
 *
 * <p>Curl vectors are central differences of the base field. The step is 1% of a noise
 * cell at each octave's frequency, so accuracy does not depend on the frequency. The 3D
 * OpenSimplex2 kernel inherited from upstream has small value steps at some cell boundaries,
 * and a difference that straddles one carries a small error. Configure the base generator
 * with {@code OpenSimplex2S} for the smoothest 3D curl fields.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class TurbulenceNoise {

    private final FastNoiseLite noise;
    private float frequency = 0.01f;
    private float lacunarity = 2.0f;
    private float persistence = 0.5f;

    // Derivative step as a fraction of one noise cell. A fixed world-space step shrinks
    // in noise space at low frequencies and magnifies lattice-boundary value steps.
    private static final double CELL_FRACTION_STEP = 0.01;

    private static double differenceStep(float sampleFrequency) {
        // A zero frequency samples a constant field, so any finite step gives a zero slope.
        return sampleFrequency == 0 ? 1.0 : CELL_FRACTION_STEP / Math.abs(sampleFrequency);
    }

    /**
     * Create turbulence noise with a base noise generator.
     *
     * @param noise Base FastNoiseLite instance
     */
    public TurbulenceNoise(FastNoiseLite noise) {
        this.noise = noise;
    }

    /**
     * Create turbulence noise with specified frequency.
     *
     * @param noise Base FastNoiseLite instance
     * @param frequency Base frequency for turbulence
     */
    public TurbulenceNoise(FastNoiseLite noise, float frequency) {
        this.noise = noise;
        if (!Float.isFinite(frequency)) throw new IllegalArgumentException("Frequency must be finite");
        this.frequency = frequency;
    }

    // ==================== Perlin Turbulence ====================

    /**
     * Classic Perlin turbulence (sum of absolute value noise).
     *
     * <p>Creates billowy, cloud-like patterns by summing the absolute
     * value of noise at multiple frequencies.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves
     * @return Turbulence value in range [0, 1]
     */
    public float perlinTurbulence(float x, float y, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        float sum = 0f;
        float amp = 1f;
        float freq = frequency;
        float maxValue = 0f;

        int seed = noise.GetSeed();

        for (int i = 0; i < octaves; i++) {
            float n = Math.abs(noise.getNoiseAtFrequency(seed + i * 31, freq, x, y));
            sum += n * amp;
            maxValue += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        return sum / maxValue;
    }

    /**
     * 3D Perlin turbulence.
     */
    public float perlinTurbulence(float x, float y, float z, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        float sum = 0f;
        float amp = 1f;
        float freq = frequency;
        float maxValue = 0f;

        int seed = noise.GetSeed();

        for (int i = 0; i < octaves; i++) {
            float n = Math.abs(noise.getNoiseAtFrequency(seed + i * 31, freq, x, y, z));
            sum += n * amp;
            maxValue += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        return sum / maxValue;
    }

    /** Four-dimensional turbulence for evolving volumetric fields. */
    public float perlinTurbulence(float x, float y, float z, float w, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        int seed = noise.GetSeed();
        float sum = 0, totalAmplitude = 0, amplitude = 1, freq = frequency;
        for (int i = 0; i < octaves; i++) {
            float n = noise.getNoiseAtFrequency(seed + i * 31, freq, x, y, z, w);
            sum += Math.abs(n) * amplitude;
            totalAmplitude += amplitude;
            amplitude *= persistence;
            freq *= lacunarity;
        }
        return sum / totalAmplitude;
    }

    // ==================== Curl Noise ====================

    /**
     * 2D curl noise for incompressible flow fields.
     *
     * <p>Returns a 2D vector that is always perpendicular to the gradient
     * of the potential field, creating divergence-free flow.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return float[2] containing (curl_x, curl_y)
     */
    public float[] curl2D(float x, float y) {
        return curl2D(x, y, frequency);
    }

    private float[] curl2D(float x, float y, float sampleFrequency) {
        int seed = noise.GetSeed();
        double h = differenceStep(sampleFrequency);
        float dndx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seed, sampleFrequency, sx, y));
        float dndy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seed, sampleFrequency, x, sy));

        // Curl is perpendicular to gradient
        return new float[] { dndy, -dndx };
    }

    /**
     * 3D curl noise for incompressible 3D flow fields.
     *
     * <p>Returns a 3D vector representing the curl of a potential field,
     * useful for fluid simulations, particle effects, and realistic flow.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return float[3] containing (curl_x, curl_y, curl_z)
     */
    public float[] curl3D(float x, float y, float z) {
        return curl3D(x, y, z, frequency);
    }

    private float[] curl3D(float x, float y, float z, float sampleFrequency) {
        int seedX = noise.GetSeed();
        int seedY = seedX + 1000;
        int seedZ = seedX + 2000;

        double h = differenceStep(sampleFrequency);
        float dPxDy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seedX, sampleFrequency, x, sy, z));
        float dPxDz = centralDifference(z, h, sz -> noise.getNoiseAtFrequency(seedX, sampleFrequency, x, y, sz));
        float dPyDx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seedY, sampleFrequency, sx, y, z));
        float dPyDz = centralDifference(z, h, sz -> noise.getNoiseAtFrequency(seedY, sampleFrequency, x, y, sz));
        float dPzDx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seedZ, sampleFrequency, sx, y, z));
        float dPzDy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seedZ, sampleFrequency, x, sy, z));

        return new float[] {dPzDy - dPyDz, dPxDz - dPzDx, dPyDx - dPxDy};
    }

    /**
     * Multi-octave curl noise for more detailed flow.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves
     * @return float[2] containing summed curl vector
     */
    public float[] curlFBm2D(float x, float y, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        float curlX = 0f, curlY = 0f;
        float amp = 1f;
        float freq = frequency;
        float totalAmp = 0f;

        for (int i = 0; i < octaves; i++) {
            float[] c = curl2D(x, y, freq);
            curlX += c[0] * amp;
            curlY += c[1] * amp;
            totalAmp += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        return new float[] { curlX / totalAmp, curlY / totalAmp };
    }

    /**
     * Multi-octave 3D curl noise.
     */
    public float[] curlFBm3D(float x, float y, float z, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        float curlX = 0f, curlY = 0f, curlZ = 0f;
        float amp = 1f;
        float freq = frequency;
        float totalAmp = 0f;

        for (int i = 0; i < octaves; i++) {
            float[] c = curl3D(x, y, z, freq);
            curlX += c[0] * amp;
            curlY += c[1] * amp;
            curlZ += c[2] * amp;
            totalAmp += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        return new float[] { curlX / totalAmp, curlY / totalAmp, curlZ / totalAmp };
    }

    // ==================== Warped Turbulence ====================

    /**
     * Turbulence with domain warping for organic distortion.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of turbulence octaves
     * @param warpAmplitude Amount of domain warping
     * @return Warped turbulence value
     */
    public float warpedTurbulence(float x, float y, int octaves, float warpAmplitude) {
        int seed = noise.GetSeed();

        // First pass: generate warp offsets
        float warpX = noise.getNoiseAtFrequency(seed + 100, frequency, x, y) * warpAmplitude;
        float warpY = noise.getNoiseAtFrequency(seed + 200, frequency, x, y) * warpAmplitude;

        // Second pass: sample turbulence at warped coordinates
        return perlinTurbulence(x + warpX, y + warpY, octaves);
    }

    /**
     * 3D warped turbulence.
     */
    public float warpedTurbulence(float x, float y, float z, int octaves, float warpAmplitude) {
        int seed = noise.GetSeed();

        float warpX = noise.getNoiseAtFrequency(seed + 100, frequency, x, y, z) * warpAmplitude;
        float warpY = noise.getNoiseAtFrequency(seed + 200, frequency, x, y, z) * warpAmplitude;
        float warpZ = noise.getNoiseAtFrequency(seed + 300, frequency, x, y, z) * warpAmplitude;

        return perlinTurbulence(x + warpX, y + warpY, z + warpZ, octaves);
    }

    // ==================== Marble/Wood Patterns ====================

    /**
     * Generate marble-like pattern using turbulence.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Turbulence octaves
     * @param turbulenceScale Amount of turbulence distortion
     * @return Value for marble pattern (apply sin for veins)
     */
    public float marble(float x, float y, int octaves, float turbulenceScale) {
        float turb = perlinTurbulence(x, y, octaves);
        return x * frequency + turb * turbulenceScale;
    }

    /**
     * Generate wood grain pattern using turbulence.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Turbulence octaves
     * @param ringFrequency Frequency of wood rings
     * @return Value for wood pattern (apply sin/fract for rings)
     */
    public float wood(float x, float y, int octaves, float ringFrequency) {
        float turb = perlinTurbulence(x, y, octaves);
        float dist = (float) Math.sqrt(x * x + y * y) * ringFrequency;
        return dist + turb * 5f;
    }

    // ==================== Configuration ====================

    /**
     * Set base frequency.
     */
    public TurbulenceNoise setFrequency(float frequency) {
        if (!Float.isFinite(frequency)) throw new IllegalArgumentException("Frequency must be finite");
        this.frequency = frequency;
        return this;
    }

    /**
     * Set lacunarity (frequency multiplier per octave).
     */
    public TurbulenceNoise setLacunarity(float lacunarity) {
        if (!Float.isFinite(lacunarity)) throw new IllegalArgumentException("Lacunarity must be finite");
        this.lacunarity = lacunarity;
        return this;
    }

    /**
     * Set persistence (amplitude multiplier per octave).
     */
    public TurbulenceNoise setPersistence(float persistence) {
        if (!(persistence >= 0 && persistence <= 1)) throw new IllegalArgumentException("Persistence must be between 0 and 1");
        this.persistence = persistence;
        return this;
    }

    /**
     * Get base frequency.
     */
    public float getFrequency() {
        return frequency;
    }

    /**
     * Get lacunarity.
     */
    public float getLacunarity() {
        return lacunarity;
    }

    /**
     * Get persistence.
     */
    public float getPersistence() {
        return persistence;
    }

    /**
     * Get underlying noise generator.
     */
    public FastNoiseLite getNoise() {
        return noise;
    }
}
