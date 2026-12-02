package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;

/**
 * Noise derivatives and normal map generation utilities.
 *
 * <p>Provides gradient/derivative computation for noise, essential for:
 * <ul>
 *   <li>Terrain normal computation for lighting</li>
 *   <li>Bump/normal map generation</li>
 *   <li>Flow field computation</li>
 *   <li>Erosion simulation</li>
 * </ul>
 *
 * <h2>Analytic and numerical gradients</h2>
 * <p>[EXT] Every noise type has an analytic 2D and 3D path, which is used by default:
 * OpenSimplex2, OpenSimplex2S, Perlin, Value, ValueCubic and Cellular, alone or with the FBm,
 * Ridged, PingPong, Billow or HybridMulti fractal, including weighted strength. The analytic
 * path:
 * <ul>
 *   <li>returns the same value as {@link FastNoiseLite#getNoiseWithSeed(int, double, double)}
 *       bit for bit, because it repeats the generator's float operations;</li>
 *   <li>returns the gradient with respect to world coordinates, through the frequency, the 2D
 *       OpenSimplex skew and the 3D rotation;</li>
 *   <li>does not pick up the small value steps of 3D OpenSimplex2 and OpenSimplex2S, which
 *       make finite differences spike. The steps occur where a branch condition in the
 *       generator adds or drops a lattice point whose contribution has not faded to zero; the
 *       gradient there is that of the branch taken.</li>
 * </ul>
 *
 * <p>Some fields have creases where the gradient is not defined. There the analytic path
 * returns a one-sided derivative:
 * <ul>
 *   <li>Ridged and Billow at a zero of the octave noise ({@code |n|}): the slope for
 *       {@code n > 0};</li>
 *   <li>PingPong at a fold: the slope just past the fold;</li>
 *   <li>Cellular where the nearest or second-nearest feature point changes: the slope of the
 *       point the generator picked. Manhattan and Hybrid distances take {@code sign(0) = +1};
 *       Euclidean returns zero at a feature point.</li>
 * </ul>
 * Cellular CellValue is piecewise constant, so its gradient is zero (it is undefined on cell
 * borders).
 *
 * <p>The numerical path uses central differences of {@code getNoiseWithSeed} with step
 * {@link #getEpsilon()}. It is used when {@link #setUseAnalytical(boolean)} is {@code false} or
 * when the noise type has no analytic kernel. It always samples the wrapped
 * {@link FastNoiseLite} with its settings at call time.
 *
 * <h2>Live instances and snapshots</h2>
 * <p>An instance made with a constructor is live: every call uses the current settings of the
 * wrapped {@link FastNoiseLite}. It keeps its last copy of them and re-reads them only after the
 * facade changes, so the methods that write into a caller's array are allocation-free while the
 * settings stay the same. [EXT] {@link #snapshot(FastNoiseLite)} reads the settings once and
 * ignores later changes; take a new snapshot after changing the settings.
 *
 * <p>Sampling methods do not modify the instance, so threads can share one as long as nobody
 * calls {@link #setEpsilon(float)} or {@link #setUseAnalytical(boolean)} or reconfigures a
 * live instance's {@link FastNoiseLite} at the same time.
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite noise = new FastNoiseLite(1337);
 * noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
 *
 * NoiseDerivatives deriv = new NoiseDerivatives(noise);
 *
 * // Get noise value and gradient together (efficient)
 * NoiseDerivatives.NoiseWithGradient2D result = deriv.getNoiseWithGradient2D(x, y);
 * float value = result.value;
 * float dndx = result.dx;
 * float dndy = result.dy;
 *
 * // Compute surface normal for terrain
 * float[] normal = deriv.computeNormal2D(x, y, heightScale);
 *
 * // Generate normal map colors
 * int[] rgb = NoiseDerivatives.normalToRGB(normal);
 *
 * // Allocation-free: value, d/dx, d/dy written to out[0..2]
 * NoiseDerivatives frozen = NoiseDerivatives.snapshot(noise);
 * float[] out = new float[3];
 * frozen.getNoiseWithGradient2D(x, y, out, 0);
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class NoiseDerivatives {

    private final FastNoiseLite noise;
    /** Settings read once by {@link #snapshot(FastNoiseLite)}, or {@code null} for a live instance. */
    private final GradientSettings frozen;
    /** A live instance's last copy of the settings. Immutable, so a racy read is safe. */
    private GradientSettings cached;
    private float epsilon = 0.001f;
    private boolean useAnalytical = true;

    /**
     * Create noise derivatives calculator.
     *
     * @param noise Base FastNoiseLite instance
     * @throws IllegalArgumentException if {@code noise} is null
     */
    public NoiseDerivatives(FastNoiseLite noise) {
        this(noise, null);
    }

    /**
     * Create noise derivatives calculator with custom epsilon for numerical derivatives.
     *
     * @param noise Base FastNoiseLite instance
     * @param epsilon Step size for numerical differentiation
     * @throws IllegalArgumentException if {@code noise} is null
     */
    public NoiseDerivatives(FastNoiseLite noise, float epsilon) {
        this(noise, null);
        this.epsilon = epsilon;
    }

    private NoiseDerivatives(FastNoiseLite noise, GradientSettings frozen) {
        if (noise == null) throw new IllegalArgumentException("noise must not be null");
        this.noise = noise;
        this.frozen = frozen;
    }

    /**
     * [EXT] Create a calculator that reads {@code noise}'s settings now and keeps them.
     *
     * <p>Later changes to {@code noise} do not affect the analytic path, which does not
     * allocate. The numerical path still samples {@code noise} as configured at call time.
     *
     * @param noise Base FastNoiseLite instance
     * @return a calculator with frozen settings
     * @throws IllegalArgumentException if {@code noise} is null
     */
    public static NoiseDerivatives snapshot(FastNoiseLite noise) {
        if (noise == null) throw new IllegalArgumentException("noise must not be null");
        return new NoiseDerivatives(noise, GradientSettings.capture(noise));
    }

    /**
     * [EXT] Whether this calculator was made by {@link #snapshot(FastNoiseLite)}.
     *
     * @return {@code true} for a snapshot, {@code false} for a live instance
     */
    public boolean isSnapshot() {
        return frozen != null;
    }

    // ==================== 2D Derivatives ====================

    /**
     * Get 2D noise value and gradient together.
     *
     * <p>More efficient than separate calls when you need both.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return NoiseWithGradient2D containing value, dx, dy
     */
    public NoiseWithGradient2D getNoiseWithGradient2D(float x, float y) {
        float[] out = new float[3];
        getNoiseWithGradient2D(x, y, out, 0);
        return new NoiseWithGradient2D(out[0], out[1], out[2]);
    }

    /**
     * [EXT] Write the 2D noise value and gradient into {@code dest} without allocating.
     *
     * <p>Writes {@code value, d/dx, d/dy} to {@code dest[offset..offset + 2]}.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @return the noise value, also written to {@code dest[offset]}
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than three elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public float getNoiseWithGradient2D(double x, double y, float[] dest, int offset) {
        checkDestination(dest, offset, 3);
        float value = sample2D(settings(), x, y, dest, offset + 1);
        dest[offset] = value;
        return value;
    }

    /**
     * Get just the 2D gradient (partial derivatives).
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return float[2] containing {dx, dy}
     */
    public float[] getGradient2D(float x, float y) {
        float[] gradient = new float[2];
        getGradient2D(x, y, gradient, 0);
        return gradient;
    }

    /**
     * [EXT] Write the 2D gradient {@code d/dx, d/dy} to {@code dest[offset..offset + 1]}
     * without allocating.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than two elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public void getGradient2D(double x, double y, float[] dest, int offset) {
        checkDestination(dest, offset, 2);
        sample2D(settings(), x, y, dest, offset);
    }

    /**
     * Compute 2D surface normal for terrain.
     *
     * <p>Assumes noise represents a heightmap where z = noise(x, y) * heightScale.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param heightScale Scale factor for height values
     * @return float[3] containing normalized normal vector {nx, ny, nz}
     */
    public float[] computeNormal2D(float x, float y, float heightScale) {
        float[] normal = new float[3];
        computeNormal2D(x, y, heightScale, normal, 0);
        return normal;
    }

    /**
     * [EXT] Write the unit heightmap normal {@code nx, ny, nz} to {@code dest[offset..offset + 2]}
     * without allocating.
     *
     * <p>The surface is {@code z = noise(x, y) * heightScale}, so the normal is
     * {@code (-heightScale * d/dx, -heightScale * d/dy, 1)} normalized.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param heightScale Scale factor for height values
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than three elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public void computeNormal2D(double x, double y, float heightScale, float[] dest, int offset) {
        checkDestination(dest, offset, 3);
        computeNormal2D(settings(), x, y, heightScale, dest, offset);
    }

    private void computeNormal2D(GradientSettings s, double x, double y, float heightScale,
                                 float[] dest, int offset) {
        sample2D(s, x, y, dest, offset);
        float nx = -dest[offset] * heightScale;
        float ny = -dest[offset + 1] * heightScale;
        float nz = 1.0f;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        dest[offset] = nx / len;
        dest[offset + 1] = ny / len;
        dest[offset + 2] = nz / len;
    }

    // ==================== 3D Derivatives ====================

    /**
     * Get 3D noise value and gradient together.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return NoiseWithGradient3D containing value, dx, dy, dz
     */
    public NoiseWithGradient3D getNoiseWithGradient3D(float x, float y, float z) {
        float[] out = new float[4];
        getNoiseWithGradient3D(x, y, z, out, 0);
        return new NoiseWithGradient3D(out[0], out[1], out[2], out[3]);
    }

    /**
     * [EXT] Write the 3D noise value and gradient into {@code dest} without allocating.
     *
     * <p>Writes {@code value, d/dx, d/dy, d/dz} to {@code dest[offset..offset + 3]}.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param z Z coordinate in world units
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @return the noise value, also written to {@code dest[offset]}
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than four elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public float getNoiseWithGradient3D(double x, double y, double z, float[] dest, int offset) {
        checkDestination(dest, offset, 4);
        float value = sample3D(settings(), x, y, z, dest, offset + 1);
        dest[offset] = value;
        return value;
    }

    /**
     * Get just the 3D gradient.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return float[3] containing {dx, dy, dz}
     */
    public float[] getGradient3D(float x, float y, float z) {
        float[] gradient = new float[3];
        getGradient3D(x, y, z, gradient, 0);
        return gradient;
    }

    /**
     * [EXT] Write the 3D gradient {@code d/dx, d/dy, d/dz} to {@code dest[offset..offset + 2]}
     * without allocating.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param z Z coordinate in world units
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than three elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public void getGradient3D(double x, double y, double z, float[] dest, int offset) {
        checkDestination(dest, offset, 3);
        sample3D(settings(), x, y, z, dest, offset);
    }

    /**
     * Compute 3D surface normal at a point on an isosurface.
     *
     * <p>For density field where surface is at noise(x,y,z) = isoLevel.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return float[3] containing normalized normal vector
     */
    public float[] computeNormal3D(float x, float y, float z) {
        float[] normal = new float[3];
        computeNormal3D(x, y, z, normal, 0);
        return normal;
    }

    /**
     * [EXT] Write the unit isosurface normal to {@code dest[offset..offset + 2]} without
     * allocating.
     *
     * <p>The normal is the normalized gradient, or {@code (0, 1, 0)} where the gradient length is
     * below {@code 1e-4}.
     *
     * @param x X coordinate in world units
     * @param y Y coordinate in world units
     * @param z Z coordinate in world units
     * @param dest Destination array
     * @param offset Index of the first element to write
     * @throws IllegalArgumentException if {@code dest} is null, has fewer than three elements
     *         from {@code offset}, or a scaled coordinate is out of range
     */
    public void computeNormal3D(double x, double y, double z, float[] dest, int offset) {
        checkDestination(dest, offset, 3);
        sample3D(settings(), x, y, z, dest, offset);
        float dx = dest[offset];
        float dy = dest[offset + 1];
        float dz = dest[offset + 2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.0001f) {
            dest[offset] = 0f;
            dest[offset + 1] = 1f;
            dest[offset + 2] = 0f;
            return;
        }
        dest[offset] = dx / len;
        dest[offset + 1] = dy / len;
        dest[offset + 2] = dz / len;
    }

    // ==================== Normal Map Generation ====================

    /**
     * Generate a 2D normal map from noise.
     *
     * @param startX Starting X coordinate
     * @param startY Starting Y coordinate
     * @param width Width in samples
     * @param height Height in samples
     * @param step Distance between samples
     * @param heightScale Height scale for normal computation
     * @return 2D array of float[3] normals
     */
    public float[][][] generateNormalMap(float startX, float startY,
                                          int width, int height,
                                          float step, float heightScale) {
        float[][][] normalMap = new float[width][height][3];
        GradientSettings s = settings();

        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                float wx = startX + x * step;
                float wy = startY + y * step;
                computeNormal2D(s, wx, wy, heightScale, normalMap[x][y], 0);
            }
        }

        return normalMap;
    }

    /**
     * Generate a normal map as RGB byte array (for textures).
     *
     * <p>Encodes normals as RGB where:
     * - R = (nx + 1) * 127.5
     * - G = (ny + 1) * 127.5
     * - B = (nz + 1) * 127.5
     *
     * @param startX Starting X coordinate
     * @param startY Starting Y coordinate
     * @param width Width in pixels
     * @param height Height in pixels
     * @param step Distance between samples
     * @param heightScale Height scale for normal computation
     * @return byte array in RGB format (width * height * 3 bytes)
     */
    public byte[] generateNormalMapRGB(float startX, float startY,
                                        int width, int height,
                                        float step, float heightScale) {
        byte[] rgb = new byte[width * height * 3];
        float[] normal = new float[3];
        GradientSettings s = settings();
        int index = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float wx = startX + x * step;
                float wy = startY + y * step;
                computeNormal2D(s, wx, wy, heightScale, normal, 0);

                // Encode to RGB
                rgb[index++] = (byte) ((normal[0] + 1f) * 127.5f);
                rgb[index++] = (byte) ((normal[1] + 1f) * 127.5f);
                rgb[index++] = (byte) ((normal[2] + 1f) * 127.5f);
            }
        }

        return rgb;
    }

    /**
     * Convert a normal vector to RGB values.
     *
     * @param normal float[3] normal vector
     * @return int[3] containing {R, G, B} in range [0, 255]
     */
    public static int[] normalToRGB(float[] normal) {
        return new int[] {
            (int) ((normal[0] + 1f) * 127.5f),
            (int) ((normal[1] + 1f) * 127.5f),
            (int) ((normal[2] + 1f) * 127.5f)
        };
    }

    // ==================== Tangent Space ====================

    /**
     * Compute tangent and bitangent vectors for bump mapping.
     *
     * <p>Returns orthonormal TBN basis where:
     * - T (tangent) points in increasing X direction on surface
     * - B (bitangent) points in increasing Y direction on surface
     * - N (normal) is perpendicular to surface
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param heightScale Height scale
     * @return float[3][3] containing {tangent[3], bitangent[3], normal[3]}
     */
    public float[][] computeTBN(float x, float y, float heightScale) {
        float[] gradient = getGradient2D(x, y);

        // Tangent is (1, 0, dz/dx) normalized
        float tx = 1f;
        float ty = 0f;
        float tz = gradient[0] * heightScale;
        float tLen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        float[] tangent = { tx / tLen, ty / tLen, tz / tLen };

        float nx = -tz, ny = -gradient[1] * heightScale;
        float len = (float) Math.sqrt(nx * nx + ny * ny + 1);
        float[] normal = { nx / len, ny / len, 1 / len };
        // N and T are perpendicular unit vectors, so N cross T completes a right-handed basis.
        float[] bitangent = { normal[1] * tangent[2],
                normal[2] * tangent[0] - normal[0] * tangent[2], -normal[1] * tangent[0] };

        return new float[][] { tangent, bitangent, normal };
    }

    // ==================== FBm with Derivatives ====================

    /**
     * Compute FBm noise with accumulated derivatives.
     *
     * <p>Derivatives are properly scaled and accumulated across octaves. This sums octaves of
     * the configured field, including any fractal it already has, at frequencies
     * {@code lacunarity^i}, and normalizes by the total amplitude. It is not the facade's
     * {@code FractalType.FBm}; for that, configure the fractal on the {@link FastNoiseLite} and
     * use {@link #getNoiseWithGradient2D(float, float)}.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave
     * @param gain Amplitude multiplier per octave
     * @return NoiseWithGradient2D with accumulated values
     */
    public NoiseWithGradient2D getFBmWithGradient2D(float x, float y,
                                                     int octaves, float lacunarity, float gain) {
        GradientSettings s = settings();
        float[] octave = new float[2];
        float value = 0f;
        float dx = 0f;
        float dy = 0f;
        float amp = 1f;
        float freq = 1f;
        float maxValue = 0f;

        for (int i = 0; i < octaves; i++) {
            float octaveValue = sample2D(s, x * freq, y * freq, octave, 0);

            value += octaveValue * amp;
            // Derivatives scale with frequency
            dx += octave[0] * amp * freq;
            dy += octave[1] * amp * freq;

            maxValue += amp;
            amp *= gain;
            freq *= lacunarity;
        }

        return new NoiseWithGradient2D(value / maxValue, dx / maxValue, dy / maxValue);
    }

    /**
     * Compute 3D FBm noise with accumulated derivatives.
     *
     * <p>See {@link #getFBmWithGradient2D(float, float, int, float, float)}.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param octaves Number of octaves
     * @param lacunarity Frequency multiplier per octave
     * @param gain Amplitude multiplier per octave
     * @return NoiseWithGradient3D with accumulated values
     */
    public NoiseWithGradient3D getFBmWithGradient3D(float x, float y, float z,
                                                     int octaves, float lacunarity, float gain) {
        GradientSettings s = settings();
        float[] octave = new float[3];
        float value = 0f;
        float dx = 0f;
        float dy = 0f;
        float dz = 0f;
        float amp = 1f;
        float freq = 1f;
        float maxValue = 0f;

        for (int i = 0; i < octaves; i++) {
            float octaveValue = sample3D(s, x * freq, y * freq, z * freq, octave, 0);

            value += octaveValue * amp;
            dx += octave[0] * amp * freq;
            dy += octave[1] * amp * freq;
            dz += octave[2] * amp * freq;

            maxValue += amp;
            amp *= gain;
            freq *= lacunarity;
        }

        return new NoiseWithGradient3D(
            value / maxValue, dx / maxValue, dy / maxValue, dz / maxValue);
    }

    // ==================== Configuration ====================

    /**
     * Set epsilon for numerical differentiation.
     *
     * @param epsilon Step size in world units
     */
    public void setEpsilon(float epsilon) {
        this.epsilon = epsilon;
    }

    /**
     * Get current epsilon value.
     *
     * @return Step size for numerical differentiation
     */
    public float getEpsilon() {
        return epsilon;
    }

    /**
     * Enable or disable analytical derivatives.
     *
     * <p>When disabled, always uses numerical differentiation.
     *
     * @param useAnalytical {@code true} to use analytic gradients where supported
     */
    public void setUseAnalytical(boolean useAnalytical) {
        this.useAnalytical = useAnalytical;
    }

    /**
     * Check whether gradients are computed analytically for the configured field.
     *
     * @return {@code true} if analytic gradients are enabled and supported, in 2D and 3D
     */
    public boolean isUsingAnalytical() {
        return useAnalytical && supportsAnalyticalDerivatives();
    }

    /**
     * Check whether the configured field has analytic 2D and 3D gradients.
     *
     * <p>[EXT] True for every noise type and fractal type the facade samples.
     *
     * @return {@code true} if an analytic kernel exists for the configured noise type
     */
    public boolean supportsAnalyticalDerivatives() {
        return settings().analytic;
    }

    // ==================== Private Implementation ====================

    private GradientSettings settings() {
        if (frozen != null) return frozen;
        GradientSettings s = cached;
        if (s == null || !s.matches(noise)) {
            s = GradientSettings.capture(noise);
            cached = s;
        }
        return s;
    }

    private static void checkDestination(float[] dest, int offset, int length) {
        if (dest == null) throw new IllegalArgumentException("dest must not be null");
        if (offset < 0 || offset > dest.length - length) {
            throw new IllegalArgumentException("dest needs " + length + " elements from offset " + offset
                    + " but has length " + dest.length);
        }
    }

    /** Writes the 2D gradient to {@code g[go..go + 1]} and returns the value. */
    private float sample2D(GradientSettings s, double x, double y, float[] g, int go) {
        if (useAnalytical && s.analytic) {
            return AnalyticSampler.sample2D(s, x, y, g, go);
        }
        int seed = noise.GetSeed();
        float value = noise.getNoiseWithSeed(seed, x, y);
        g[go] = difference2D(seed, x, y, true);
        g[go + 1] = difference2D(seed, x, y, false);
        return value;
    }

    /** Writes the 3D gradient to {@code g[go..go + 2]} and returns the value. */
    private float sample3D(GradientSettings s, double x, double y, double z, float[] g, int go) {
        if (useAnalytical && s.analytic) {
            return AnalyticSampler.sample3D(s, x, y, z, g, go);
        }
        int seed = noise.GetSeed();
        float value = noise.getNoiseWithSeed(seed, x, y, z);
        g[go] = difference3D(seed, x, y, z, 0);
        g[go + 1] = difference3D(seed, x, y, z, 1);
        g[go + 2] = difference3D(seed, x, y, z, 2);
        return value;
    }

    /**
     * Step for a central difference at {@code coordinate}: the epsilon, or one ulp of the
     * coordinate if that is larger, as in {@code NoiseUtils.centralDifference}.
     */
    private double step(double coordinate) {
        return Math.max(Math.abs((double) epsilon), Math.ulp(coordinate));
    }

    /** Central difference along x or y, divided by the actual distance between the samples. */
    private float difference2D(int seed, double x, double y, boolean alongX) {
        if (epsilon == 0) return Float.NaN;
        double coordinate = alongX ? x : y;
        double h = step(coordinate);
        double lower = coordinate - h;
        double upper = coordinate + h;
        double high = alongX ? noise.getNoiseWithSeed(seed, upper, y) : noise.getNoiseWithSeed(seed, x, upper);
        double low = alongX ? noise.getNoiseWithSeed(seed, lower, y) : noise.getNoiseWithSeed(seed, x, lower);
        return (float) ((high - low) / (upper - lower));
    }

    /** Central difference along axis 0 (x), 1 (y) or 2 (z). */
    private float difference3D(int seed, double x, double y, double z, int axis) {
        if (epsilon == 0) return Float.NaN;
        double coordinate = axis == 0 ? x : axis == 1 ? y : z;
        double h = step(coordinate);
        double lower = coordinate - h;
        double upper = coordinate + h;
        double high;
        double low;
        if (axis == 0) {
            high = noise.getNoiseWithSeed(seed, upper, y, z);
            low = noise.getNoiseWithSeed(seed, lower, y, z);
        } else if (axis == 1) {
            high = noise.getNoiseWithSeed(seed, x, upper, z);
            low = noise.getNoiseWithSeed(seed, x, lower, z);
        } else {
            high = noise.getNoiseWithSeed(seed, x, y, upper);
            low = noise.getNoiseWithSeed(seed, x, y, lower);
        }
        return (float) ((high - low) / (upper - lower));
    }

    // ==================== Result Classes ====================

    /**
     * 2D noise value with gradient.
     */
    public static class NoiseWithGradient2D {
        public final float value;
        public final float dx;
        public final float dy;

        public NoiseWithGradient2D(float value, float dx, float dy) {
            this.value = value;
            this.dx = dx;
            this.dy = dy;
        }

        /**
         * Get gradient magnitude.
         *
         * @return length of {@code (dx, dy)}
         */
        public float gradientMagnitude() {
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        /**
         * Get gradient direction in radians.
         *
         * @return {@code atan2(dy, dx)}, computed with {@link StrictMath} so it is reproducible
         */
        public float gradientDirection() {
            return (float) StrictMath.atan2(dy, dx);
        }
    }

    /**
     * 3D noise value with gradient.
     */
    public static class NoiseWithGradient3D {
        public final float value;
        public final float dx;
        public final float dy;
        public final float dz;

        public NoiseWithGradient3D(float value, float dx, float dy, float dz) {
            this.value = value;
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
        }

        /**
         * Get gradient magnitude.
         *
         * @return length of {@code (dx, dy, dz)}
         */
        public float gradientMagnitude() {
            return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /**
         * Get gradient as array.
         *
         * @return a new {@code float[3]} containing {dx, dy, dz}
         */
        public float[] toArray() {
            return new float[] { dx, dy, dz };
        }
    }
}
