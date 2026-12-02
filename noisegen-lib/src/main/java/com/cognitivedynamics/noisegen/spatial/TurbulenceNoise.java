package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.internal.BulkChecks;

import java.util.Objects;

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
 * // [EXT] The same without allocating, and a whole velocity grid (interleaved x, y, z)
 * float[] velocity = new float[3 * 32 * 32 * 32];
 * turbulence.curl3D(x, y, z, velocity, 0);
 * turbulence.fillCurl3D(velocity, 0, 32, 32, 32, 0, 0, 0, 1, 1, 1);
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
        float[] curl = new float[2];
        curl2D(x, y, curl, 0);
        return curl;
    }

    /**
     * [EXT] Zero-allocation 2D curl: writes {@code (curl_x, curl_y)} to {@code out[offset]}
     * and {@code out[offset + 1]}.
     *
     * <p>For float coordinates the result is bit-identical to {@link #curl2D(float, float)};
     * double coordinates keep sub-float precision at large magnitudes.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param out destination array
     * @param offset index of the X component
     * @throws NullPointerException if {@code out} is null
     * @throws IllegalArgumentException if {@code out} has no room for 2 values at {@code offset}
     */
    public void curl2D(double x, double y, float[] out, int offset) {
        checkOut(out, offset, 2);
        int seed = noise.GetSeed();
        out[offset] = curl2DX(seed, frequency, x, y);
        out[offset + 1] = curl2DY(seed, frequency, x, y);
    }

    // The curl of the scalar potential n is (dn/dy, -dn/dx).
    private float curl2DX(int seed, float sampleFrequency, double x, double y) {
        return slope2D(seed, sampleFrequency, x, y, 1);
    }

    private float curl2DY(int seed, float sampleFrequency, double x, double y) {
        return -slope2D(seed, sampleFrequency, x, y, 0);
    }

    /**
     * Central difference of the 2D field along {@code axis} (0 = x, 1 = y), computed as
     * {@link com.cognitivedynamics.noisegen.NoiseUtils#centralDifference} does but without a lambda.
     */
    private float slope2D(int seed, float sampleFrequency, double x, double y, int axis) {
        double h = differenceStep(sampleFrequency);
        double coordinate = axis == 0 ? x : y;
        if (h == 0) return Float.NaN;
        double step = Math.max(Math.abs(h), Math.ulp(coordinate));
        double lower = coordinate - step;
        double upper = coordinate + step;
        double high = axis == 0
                ? noise.getNoiseAtFrequency(seed, sampleFrequency, upper, y)
                : noise.getNoiseAtFrequency(seed, sampleFrequency, x, upper);
        double low = axis == 0
                ? noise.getNoiseAtFrequency(seed, sampleFrequency, lower, y)
                : noise.getNoiseAtFrequency(seed, sampleFrequency, x, lower);
        return (float) ((high - low) / (upper - lower));
    }

    /**
     * Central difference of the 3D field along {@code axis} (0 = x, 1 = y, 2 = z), computed as
     * {@link com.cognitivedynamics.noisegen.NoiseUtils#centralDifference} does but without a lambda.
     */
    private float slope3D(int seed, float sampleFrequency, double x, double y, double z, int axis) {
        double h = differenceStep(sampleFrequency);
        double coordinate = axis == 0 ? x : axis == 1 ? y : z;
        if (h == 0) return Float.NaN;
        double step = Math.max(Math.abs(h), Math.ulp(coordinate));
        double lower = coordinate - step;
        double upper = coordinate + step;
        double high = sampleAlong(seed, sampleFrequency, x, y, z, axis, upper);
        double low = sampleAlong(seed, sampleFrequency, x, y, z, axis, lower);
        return (float) ((high - low) / (upper - lower));
    }

    private float sampleAlong(int seed, float sampleFrequency, double x, double y, double z, int axis, double value) {
        return switch (axis) {
            case 0 -> noise.getNoiseAtFrequency(seed, sampleFrequency, value, y, z);
            case 1 -> noise.getNoiseAtFrequency(seed, sampleFrequency, x, value, z);
            default -> noise.getNoiseAtFrequency(seed, sampleFrequency, x, y, value);
        };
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
        float[] curl = new float[3];
        curl3D(x, y, z, curl, 0);
        return curl;
    }

    /**
     * [EXT] Zero-allocation 3D curl: writes {@code (curl_x, curl_y, curl_z)} to
     * {@code out[offset .. offset + 2]}.
     *
     * <p>For float coordinates the result is bit-identical to {@link #curl3D(float, float, float)}.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param out destination array
     * @param offset index of the X component
     * @throws NullPointerException if {@code out} is null
     * @throws IllegalArgumentException if {@code out} has no room for 3 values at {@code offset}
     */
    public void curl3D(double x, double y, double z, float[] out, int offset) {
        checkOut(out, offset, 3);
        int seed = noise.GetSeed();
        out[offset] = curl3DX(seed, frequency, x, y, z);
        out[offset + 1] = curl3DY(seed, frequency, x, y, z);
        out[offset + 2] = curl3DZ(seed, frequency, x, y, z);
    }

    // The potential has three components (Px, Py, Pz) sampled with seeds seed, seed + 1000
    // and seed + 2000. The curl is (dPz/dy - dPy/dz, dPx/dz - dPz/dx, dPy/dx - dPx/dy).
    private float curl3DX(int seed, float sampleFrequency, double x, double y, double z) {
        return slope3D(seed + 2000, sampleFrequency, x, y, z, 1) - slope3D(seed + 1000, sampleFrequency, x, y, z, 2);
    }

    private float curl3DY(int seed, float sampleFrequency, double x, double y, double z) {
        return slope3D(seed, sampleFrequency, x, y, z, 2) - slope3D(seed + 2000, sampleFrequency, x, y, z, 0);
    }

    private float curl3DZ(int seed, float sampleFrequency, double x, double y, double z) {
        return slope3D(seed + 1000, sampleFrequency, x, y, z, 0) - slope3D(seed, sampleFrequency, x, y, z, 1);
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
        float[] curl = new float[2];
        curlFBm2D(x, y, octaves, curl, 0);
        return curl;
    }

    /**
     * [EXT] Zero-allocation multi-octave 2D curl: writes the amplitude-weighted average of the
     * octave curls to {@code out[offset]} and {@code out[offset + 1]}. For float coordinates the
     * result is bit-identical to {@link #curlFBm2D(float, float, int)}.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves number of octaves, at least 1
     * @param out destination array
     * @param offset index of the X component
     * @throws NullPointerException if {@code out} is null
     * @throws IllegalArgumentException if {@code octaves < 1} or {@code out} has no room for 2
     *         values at {@code offset}
     */
    public void curlFBm2D(double x, double y, int octaves, float[] out, int offset) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        checkOut(out, offset, 2);
        int seed = noise.GetSeed();
        float curlX = 0f, curlY = 0f;
        float amp = 1f;
        float freq = frequency;
        float totalAmp = 0f;

        for (int i = 0; i < octaves; i++) {
            curlX += curl2DX(seed, freq, x, y) * amp;
            curlY += curl2DY(seed, freq, x, y) * amp;
            totalAmp += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        out[offset] = curlX / totalAmp;
        out[offset + 1] = curlY / totalAmp;
    }

    /**
     * Multi-octave 3D curl noise.
     */
    public float[] curlFBm3D(float x, float y, float z, int octaves) {
        float[] curl = new float[3];
        curlFBm3D(x, y, z, octaves, curl, 0);
        return curl;
    }

    /**
     * [EXT] Zero-allocation multi-octave 3D curl: writes the amplitude-weighted average of the
     * octave curls to {@code out[offset .. offset + 2]}. For float coordinates the result is
     * bit-identical to {@link #curlFBm3D(float, float, float, int)}.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param octaves number of octaves, at least 1
     * @param out destination array
     * @param offset index of the X component
     * @throws NullPointerException if {@code out} is null
     * @throws IllegalArgumentException if {@code octaves < 1} or {@code out} has no room for 3
     *         values at {@code offset}
     */
    public void curlFBm3D(double x, double y, double z, int octaves, float[] out, int offset) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        checkOut(out, offset, 3);
        int seed = noise.GetSeed();
        float curlX = 0f, curlY = 0f, curlZ = 0f;
        float amp = 1f;
        float freq = frequency;
        float totalAmp = 0f;

        for (int i = 0; i < octaves; i++) {
            curlX += curl3DX(seed, freq, x, y, z) * amp;
            curlY += curl3DY(seed, freq, x, y, z) * amp;
            curlZ += curl3DZ(seed, freq, x, y, z) * amp;
            totalAmp += amp;

            freq *= lacunarity;
            amp *= persistence;
        }

        out[offset] = curlX / totalAmp;
        out[offset + 1] = curlY / totalAmp;
        out[offset + 2] = curlZ / totalAmp;
    }

    // ==================== Bulk Curl Fields ====================

    /**
     * [EXT] Fills a 2D grid of curl vectors, interleaved as {@code x, y} pairs, without
     * allocating.
     *
     * <p>Sample {@code (i, j)} occupies {@code dest[offset + 2 * (j * width + i)]} and the next
     * index, and equals {@link #curl2D(double, double, float[], int)} at
     * {@code (startX + i * stepX, startY + j * stepY)}.
     *
     * @param dest destination array
     * @param offset index of the first component
     * @param width samples along X
     * @param height samples along Y
     * @param startX X coordinate of the first column
     * @param startY Y coordinate of the first row
     * @param stepX X distance between columns
     * @param stepY Y distance between rows
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException if a size or {@code offset} is negative, the value
     *         count overflows {@code int}, {@code dest} is too short, or a start or step is
     *         not finite
     */
    public void fillCurl2D(float[] dest, int offset, int width, int height,
                           double startX, double startY, double stepX, double stepY) {
        fillCurlGrid2D(dest, offset, width, height, startX, startY, stepX, stepY, 0);
    }

    /**
     * [EXT] Fills a 2D grid of multi-octave curl vectors, interleaved as {@code x, y} pairs,
     * with the layout of {@link #fillCurl2D}. Each pair equals
     * {@link #curlFBm2D(double, double, int, float[], int)} at the sample coordinates.
     *
     * @param dest destination array
     * @param offset index of the first component
     * @param width samples along X
     * @param height samples along Y
     * @param startX X coordinate of the first column
     * @param startY Y coordinate of the first row
     * @param stepX X distance between columns
     * @param stepY Y distance between rows
     * @param octaves number of octaves, at least 1
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for {@link #fillCurl2D}, or if {@code octaves < 1}
     */
    public void fillCurlFBm2D(float[] dest, int offset, int width, int height,
                              double startX, double startY, double stepX, double stepY, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        fillCurlGrid2D(dest, offset, width, height, startX, startY, stepX, stepY, octaves);
    }

    private void fillCurlGrid2D(float[] dest, int offset, int width, int height,
                                double startX, double startY, double stepX, double stepY, int octaves) {
        BulkChecks.grid(dest, offset, 2, width, height, 1);
        BulkChecks.finite(startX, "startX");
        BulkChecks.finite(startY, "startY");
        BulkChecks.finite(stepX, "stepX");
        BulkChecks.finite(stepY, "stepY");
        int pos = offset;
        for (int j = 0; j < height; j++) {
            double y = startY + j * stepY;
            for (int i = 0; i < width; i++, pos += 2) {
                double x = startX + i * stepX;
                if (octaves == 0) curl2D(x, y, dest, pos);
                else curlFBm2D(x, y, octaves, dest, pos);
            }
        }
    }

    /**
     * [EXT] Fills a 3D grid of curl vectors, interleaved as {@code x, y, z} triples, without
     * allocating.
     *
     * <p>Sample {@code (i, j, k)} occupies the three values from
     * {@code dest[offset + 3 * ((k * height + j) * width + i)]} and equals
     * {@link #curl3D(double, double, double, float[], int)} at
     * {@code (startX + i * stepX, startY + j * stepY, startZ + k * stepZ)}.
     *
     * @param dest destination array
     * @param offset index of the first component
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException if a size or {@code offset} is negative, the value
     *         count overflows {@code int}, {@code dest} is too short, or a start or step is
     *         not finite
     */
    public void fillCurl3D(float[] dest, int offset, int width, int height, int depth,
                           double startX, double startY, double startZ,
                           double stepX, double stepY, double stepZ) {
        fillCurlGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ, 0);
    }

    /**
     * [EXT] Fills a 3D grid of multi-octave curl vectors, interleaved as {@code x, y, z}
     * triples, with the layout of {@link #fillCurl3D}. Each triple equals
     * {@link #curlFBm3D(double, double, double, int, float[], int)} at the sample coordinates.
     *
     * @param dest destination array
     * @param offset index of the first component
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @param startX X coordinate of the first sample
     * @param startY Y coordinate of the first sample
     * @param startZ Z coordinate of the first sample
     * @param stepX X distance between samples
     * @param stepY Y distance between samples
     * @param stepZ Z distance between samples
     * @param octaves number of octaves, at least 1
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException as for {@link #fillCurl3D}, or if {@code octaves < 1}
     */
    public void fillCurlFBm3D(float[] dest, int offset, int width, int height, int depth,
                              double startX, double startY, double startZ,
                              double stepX, double stepY, double stepZ, int octaves) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        fillCurlGrid3D(dest, offset, width, height, depth, startX, startY, startZ, stepX, stepY, stepZ, octaves);
    }

    private void fillCurlGrid3D(float[] dest, int offset, int width, int height, int depth,
                                double startX, double startY, double startZ,
                                double stepX, double stepY, double stepZ, int octaves) {
        BulkChecks.grid(dest, offset, 3, width, height, depth);
        BulkChecks.finite(startX, "startX");
        BulkChecks.finite(startY, "startY");
        BulkChecks.finite(startZ, "startZ");
        BulkChecks.finite(stepX, "stepX");
        BulkChecks.finite(stepY, "stepY");
        BulkChecks.finite(stepZ, "stepZ");
        int pos = offset;
        for (int k = 0; k < depth; k++) {
            double z = startZ + k * stepZ;
            for (int j = 0; j < height; j++) {
                double y = startY + j * stepY;
                for (int i = 0; i < width; i++, pos += 3) {
                    double x = startX + i * stepX;
                    if (octaves == 0) curl3D(x, y, z, dest, pos);
                    else curlFBm3D(x, y, z, octaves, dest, pos);
                }
            }
        }
    }

    private static void checkOut(float[] out, int offset, int components) {
        Objects.requireNonNull(out, "out");
        if (offset < 0 || offset > out.length - components) {
            throw new IllegalArgumentException("out has length " + out.length + " but needs " + components
                    + " values from offset " + offset);
        }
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
