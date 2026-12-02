package com.cognitivedynamics.noisegen.transforms;

/**
 * Transform that quantizes noise values to discrete steps.
 *
 * <p>Similar to {@link TerraceTransform} but with more control over
 * the quantization process and step distribution.
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * // Quantize to 16 levels
 * NoiseTransform quant = new QuantizeTransform(16);
 *
 * // Quantize with dithering (reduces banding artifacts)
 * NoiseTransform dithered = new QuantizeTransform(8, true);
 *
 * // Custom step values
 * float[] customSteps = {-1f, -0.5f, 0f, 0.5f, 1f};
 * NoiseTransform custom = new QuantizeTransform(customSteps);
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class QuantizeTransform implements NoiseTransform {

    private final float[] steps;
    private final boolean dithering;
    private final float ditherAmount;


    /**
     * Create a quantize transform with uniform steps.
     *
     * @param levels Number of quantization levels
     */
    public QuantizeTransform(int levels) {
        this(levels, false, 0f);
    }

    /**
     * Create a quantize transform with optional dithering.
     *
     * @param levels Number of quantization levels
     * @param dithering If true, add small random offset to reduce banding
     */
    public QuantizeTransform(int levels, boolean dithering) {
        this(levels, dithering, 0.5f);
    }

    /**
     * Create a quantize transform with configurable dithering.
     *
     * @param levels Number of quantization levels
     * @param dithering If true, add small random offset
     * @param ditherAmount Dither strength (0 to 1)
     */
    public QuantizeTransform(int levels, boolean dithering, float ditherAmount) {
        this.steps = generateUniformSteps(Math.max(2, levels));
        this.dithering = dithering;
        this.ditherAmount = ditherAmount;
    }

    /**
     * Create a quantize transform with custom step values.
     *
     * @param steps Array of step values in ascending order (must span input range)
     */
    public QuantizeTransform(float[] steps) {
        this(steps, false, 0f);
    }

    /**
     * Create a quantize transform with custom steps and optional dithering.
     *
     * @param steps Array of step values in ascending order
     * @param dithering If true, add small random offset
     * @param ditherAmount Dither strength
     */
    public QuantizeTransform(float[] steps, boolean dithering, float ditherAmount) {
        if (steps == null || steps.length < 2) {
            throw new IllegalArgumentException("Steps array must have at least 2 values");
        }
        this.steps = steps.clone();
        for (int i = 0; i < this.steps.length; i++) {
            if (!Float.isFinite(this.steps[i]) || (i > 0 && this.steps[i] <= this.steps[i - 1])) {
                throw new IllegalArgumentException("Steps must be finite and strictly increasing");
            }
        }
        this.dithering = dithering;
        this.ditherAmount = ditherAmount;
    }

    @Override
    public float apply(float value) {
        return applyAt(value, 0, value, 0, 0, 0);
    }

    @Override
    public float applyAt(float value, int seed, double x, double y, double z, double w) {
        if (Float.isNaN(value)) return Float.NaN;
        if (!dithering) return findNearestStep(value);
        long hash = seed;
        hash = Long.rotateLeft(hash, 17) * 31 + Double.doubleToLongBits(x);
        hash = Long.rotateLeft(hash, 17) * 31 + Double.doubleToLongBits(y);
        hash = Long.rotateLeft(hash, 17) * 31 + Double.doubleToLongBits(z);
        hash = Long.rotateLeft(hash, 17) * 31 + Double.doubleToLongBits(w);
        hash ^= hash >>> 33;
        hash *= 0xff51afd7ed558ccdL;
        hash ^= hash >>> 33;
        hash *= 0xc4ceb9fe1a85ec53L;
        hash ^= hash >>> 33;
        float dither = (hash >>> 40) * 0x1.0p-24f - 0.5f;
        return quantizeWithDither(value, dither);
    }

    private float quantizeWithDither(float value, float dither) {
        float stepSize = (steps[steps.length - 1] - steps[0]) / (steps.length - 1);
        return findNearestStep(value + dither * stepSize * ditherAmount);
    }

    /**
     * Find the nearest step value for the given input.
     */
    private float findNearestStep(float value) {
        // Clamp to step range
        if (value <= steps[0]) {
            return steps[0];
        }
        if (value >= steps[steps.length - 1]) {
            return steps[steps.length - 1];
        }

        // Binary search for the appropriate step
        int low = 0;
        int high = steps.length - 1;

        while (low < high - 1) {
            int mid = (low + high) / 2;
            if (value < steps[mid]) {
                high = mid;
            } else {
                low = mid;
            }
        }

        // Return the nearest of the two bounding steps
        float distLow = Math.abs(value - steps[low]);
        float distHigh = Math.abs(value - steps[high]);
        return distLow <= distHigh ? steps[low] : steps[high];
    }

    /**
     * Generate uniform step values from -1 to 1.
     */
    private static float[] generateUniformSteps(int levels) {
        float[] steps = new float[levels];
        for (int i = 0; i < levels; i++) {
            steps[i] = -1f + (2f * i / (levels - 1));
        }
        return steps;
    }

    /**
     * Get the number of quantization levels.
     */
    public int getLevels() {
        return steps.length;
    }

    /**
     * Get a copy of the step values.
     */
    public float[] getSteps() {
        return steps.clone();
    }

    /**
     * Check if dithering is enabled.
     */
    public boolean isDithering() {
        return dithering;
    }

    /**
     * Create a posterize transform (for image-like effects).
     *
     * @param levels Number of levels (typical: 4, 8, 16)
     * @return QuantizeTransform configured for posterization
     */
    public static QuantizeTransform posterize(int levels) {
        return new QuantizeTransform(levels, false, 0f);
    }

    /**
     * Create a dithered quantize transform (reduces banding).
     *
     * @param levels Number of levels
     * @return QuantizeTransform with dithering enabled
     */
    public static QuantizeTransform dithered(int levels) {
        return new QuantizeTransform(levels, true, 0.5f);
    }

    /**
     * Create a quantize transform with exponential step distribution.
     * Useful for heightmaps where more detail is needed at lower values.
     *
     * @param levels Number of levels
     * @param exponent Exponent for step distribution (> 1 concentrates at low end)
     * @return QuantizeTransform with exponential steps
     */
    public static QuantizeTransform exponential(int levels, float exponent) {
        if (!(exponent > 0 && Float.isFinite(exponent))) throw new IllegalArgumentException("Exponent must be finite and positive");
        float[] steps = new float[levels];
        for (int i = 0; i < levels; i++) {
            float t = (float) i / (levels - 1);
            float curved = (float) StrictMath.pow(t, exponent);
            steps[i] = -1f + curved * 2f;
        }
        return new QuantizeTransform(steps, false, 0f);
    }

    /**
     * [EXT] Get the dither amount, as a fraction of the mean step size.
     *
     * @return The dither amount, as a fraction of the mean step size
     */
    public float getDitherAmount() {
        return ditherAmount;
    }
}
