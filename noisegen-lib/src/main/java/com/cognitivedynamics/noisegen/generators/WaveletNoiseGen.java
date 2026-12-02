package com.cognitivedynamics.noisegen.generators;

import java.util.Random;

/**
 * Band-limited wavelet noise generator.
 *
 * <p>Wavelet noise is a coherent noise with a controlled frequency spectrum,
 * making it ideal for:
 * <ul>
 *   <li>Texture synthesis without aliasing</li>
 *   <li>Procedural detail that mipmaps cleanly</li>
 *   <li>Fluid simulations requiring specific frequency bands</li>
 *   <li>Procedural terrain at multiple scales</li>
 * </ul>
 *
 * <p>Uses the periodic analysis and reconstruction filters of Cook and DeRose,
 * "Wavelet Noise" (2005), followed by quadratic B-spline reconstruction.
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * WaveletNoiseGen wavelet = new WaveletNoiseGen(1337, 128);
 *
 * // Sample band-limited noise
 * float value = wavelet.sample2D(x, y);
 *
 * // Get noise at specific band (0 = base, 1 = coarser, etc.)
 * float bandValue = wavelet.sampleBand2D(x, y, 2);
 *
 * // Multi-octave sampling with automatic band selection
 * float fbmValue = wavelet.sampleFBm2D(x, y, octaves, lacunarity, gain);
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class WaveletNoiseGen implements NoiseGenerator {

    private final int tileSize;
    private final int tileMask;
    private final float[] noiseTile;
    private volatile float[] noiseTile3D;
    private volatile WaveletNoiseGen alternate;
    private final int seed;

    // Cook and DeRose's 32-tap analysis filter, centered between samples -1 and 0.
    private static final float[] ANALYSIS = {
        .000334f, -.001528f, .000410f, .003545f, -.000938f, -.008233f, .002172f, .019120f,
        -.005040f, -.044412f, .011655f, .103311f, -.025936f, -.243780f, .033979f, .655340f,
        .655340f, .033979f, -.243780f, -.025936f, .103311f, .011655f, -.044412f, -.005040f,
        .019120f, .002172f, -.008233f, -.000938f, .003545f, .000410f, -.001528f, .000334f
    };

    /**
     * Create wavelet noise with default tile size (128).
     *
     * @param seed Random seed
     */
    public WaveletNoiseGen(int seed) {
        this(seed, 128);
    }

    /**
     * Create wavelet noise with specified tile size.
     *
     * <p>Larger tiles provide more detail but use more memory.
     * Tile size must be a power of two from 2 to 2048. 3D sampling supports sizes up to 256.
     *
     * @param seed Random seed
     * @param tileSize Size of the noise tile (must be power of 2)
     */
    public WaveletNoiseGen(int seed, int tileSize) {
        // Ensure power of 2
        if (tileSize < 2 || tileSize > 2048 || (tileSize & (tileSize - 1)) != 0) {
            throw new IllegalArgumentException("Tile size must be a power of two from 2 to 2048");
        }

        this.seed = seed;
        this.tileSize = tileSize;
        this.tileMask = tileSize - 1;
        this.noiseTile = generateTile(seed, 2);
    }

    /**
     * Sample 2D wavelet noise at the given coordinates.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return Noise value in range [-1, 1]
     */
    public float sample2D(float x, float y) {
        return evaluate2D(noiseTile, x, y);
    }

    /**
     * Sample 3D wavelet noise at the given coordinates.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return Noise value in range [-1, 1]
     */
    public float sample3D(float x, float y, float z) {
        return evaluate3D(tile3D(), x, y, z);
    }

    /**
     * Sample noise at a specific frequency band.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param band Band index (0 = base frequency, 1 = half frequency, etc.)
     * @return Noise value in range [-1, 1]
     */
    public float sampleBand2D(float x, float y, int band) {
        float scale = Math.scalb(1.0f, -Math.max(0, band));
        return evaluate2D(noiseTile, x * scale, y * scale);
    }

    /**
     * Sample 3D noise at a specific frequency band.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param band Band index (0 = base frequency, 1 = half frequency, etc.)
     * @return Noise value in range [-1, 1]
     */
    public float sampleBand3D(float x, float y, float z, int band) {
        float scale = Math.scalb(1.0f, -Math.max(0, band));
        return evaluate3D(tile3D(), x * scale, y * scale, z * scale);
    }

    /**
     * Sample FBm (fractional Brownian motion) using wavelet noise bands.
     *
     * <p>Unlike standard FBm, wavelet FBm uses band-limited octaves
     * that don't alias when downsampled.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave (typically 2.0)
     * @param gain Amplitude multiplier per octave (typically 0.5)
     * @return Noise value (approximately in range [-1, 1])
     */
    public float sampleFBm2D(float x, float y, int octaves, float lacunarity, float gain) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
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
     * Sample 3D FBm using wavelet noise bands.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave
     * @param gain Amplitude multiplier per octave
     * @return Noise value (approximately in range [-1, 1])
     */
    public float sampleFBm3D(float x, float y, float z, int octaves, float lacunarity, float gain) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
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
     * Get the tile size.
     */
    public int getTileSize() {
        return tileSize;
    }

    /**
     * Get the seed.
     */
    public int getSeed() {
        return seed;
    }

    // NoiseGenerator interface implementation

    @Override
    public float single2D(int seed, float x, float y) {
        return forSeed(seed).sample2D(x, y);
    }

    @Override
    public float single3D(int seed, float x, float y, float z) {
        return forSeed(seed).sample3D(x, y, z);
    }

    @Override
    public float single4D(int seed, float x, float y, float z, float w) {
        return forSeed(seed).sample3D(x + w * 0.7071f, y + w * 0.7071f, z);
    }

    private WaveletNoiseGen forSeed(int requested) {
        if (seed == requested) return this;
        WaveletNoiseGen tile = alternate;
        if (tile != null && tile.seed == requested) return tile;
        synchronized (this) {
            if (alternate == null || alternate.seed != requested) alternate = new WaveletNoiseGen(requested, tileSize);
            return alternate;
        }
    }

    private float[] tile3D() {
        float[] tile = noiseTile3D;
        if (tile != null) return tile;
        if (tileSize > 256) throw new IllegalArgumentException("3D wavelet tiles support sizes up to 256");
        synchronized (this) {
            if (noiseTile3D == null) noiseTile3D = generateTile((long) seed + 12345, 3);
            return noiseTile3D;
        }
    }

    @Override
    public boolean supports4D() {
        return false; // True 4D not implemented, approximated via 3D
    }

    private float[] generateTile(long tileSeed, int dimensions) {
        int count = dimensions == 2 ? tileSize * tileSize : tileSize * tileSize * tileSize;
        Random random = new Random(tileSeed);
        float[] tile = new float[count];
        for (int i = 0; i < count; i++) tile[i] = random.nextFloat() * 2 - 1;
        float[] coarse = tile.clone();
        float[] down = new float[tileSize / 2];
        for (int axis = 0, stride = 1; axis < dimensions; axis++, stride *= tileSize) {
            for (int start = 0; start < count; start += stride * tileSize) {
                for (int offset = 0; offset < stride; offset++) {
                    projectLine(coarse, start + offset, stride, down);
                }
            }
        }
        float peak = 0;
        for (int i = 0; i < count; i++) {
            tile[i] -= coarse[i];
            peak = Math.max(peak, Math.abs(tile[i]));
        }
        if (peak > 0) {
            for (int i = 0; i < count; i++) tile[i] /= peak;
        }
        return tile;
    }

    private void projectLine(float[] data, int start, int stride, float[] down) {
        for (int i = 0; i < down.length; i++) {
            float sum = 0;
            for (int k = 0; k < ANALYSIS.length; k++) {
                sum += ANALYSIS[k] * data[start + ((2 * i + k - 16) & tileMask) * stride];
            }
            down[i] = sum;
        }
        for (int i = 0; i < down.length; i++) {
            float left = down[i], right = down[(i + 1) & (down.length - 1)];
            data[start + 2 * i * stride] = .75f * left + .25f * right;
            data[start + (2 * i + 1) * stride] = .25f * left + .75f * right;
        }
    }

    private float evaluate2D(float[] tile, float x, float y) {
        // Wrap to tile coordinates
        float tx = x - (float) Math.floor(x / tileSize) * tileSize;
        float ty = y - (float) Math.floor(y / tileSize) * tileSize;

        // Get integer and fractional parts
        int ix = (int) tx;
        int iy = (int) ty;
        float fx = tx - ix;
        float fy = ty - iy;

        // Quadratic B-spline reconstruction
        float result = 0f;
        for (int j = -1; j <= 2; j++) {
            float cy = splineWeight(fy - j);
            int py = (iy + j) & tileMask;
            for (int i = -1; i <= 2; i++) {
                float cx = splineWeight(fx - i);
                int px = (ix + i) & tileMask;
                result += tile[py * tileSize + px] * cx * cy;
            }
        }

        return result;
    }

    /**
     * Evaluate 3D noise at the given coordinates using quadratic B-spline reconstruction.
     */
    private float evaluate3D(float[] tile, float x, float y, float z) {
        // Wrap to tile coordinates
        float tx = x - (float) Math.floor(x / tileSize) * tileSize;
        float ty = y - (float) Math.floor(y / tileSize) * tileSize;
        float tz = z - (float) Math.floor(z / tileSize) * tileSize;

        // Get integer and fractional parts
        int ix = (int) tx;
        int iy = (int) ty;
        int iz = (int) tz;
        float fx = tx - ix;
        float fy = ty - iy;
        float fz = tz - iz;

        int tileSize2 = tileSize * tileSize;

        // Quadratic B-spline reconstruction
        float result = 0f;
        for (int k = -1; k <= 2; k++) {
            float cz = splineWeight(fz - k);
            int pz = (iz + k) & tileMask;
            for (int j = -1; j <= 2; j++) {
                float cy = splineWeight(fy - j);
                int py = (iy + j) & tileMask;
                for (int i = -1; i <= 2; i++) {
                    float cx = splineWeight(fx - i);
                    int px = (ix + i) & tileMask;
                    result += tile[pz * tileSize2 + py * tileSize + px] * cx * cy * cz;
                }
            }
        }

        return result;
    }

    // Nonnegative quadratic B-spline weights sum to one, preserving the tile's bounds.
    private static float splineWeight(float distance) {
        float x = Math.abs(distance);
        if (x < 0.5f) return 0.75f - x * x;
        if (x >= 1.5f) return 0;
        float t = 1.5f - x;
        return 0.5f * t * t;
    }
}
