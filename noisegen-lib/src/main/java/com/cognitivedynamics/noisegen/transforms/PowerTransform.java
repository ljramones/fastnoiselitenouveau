package com.cognitivedynamics.noisegen.transforms;

/**
 * Applies a power curve to noise values.
 *
 * <p>Power transforms are useful for:
 * <ul>
 *   <li>Sharpening features (exponent &gt; 1)</li>
 *   <li>Softening features (exponent &lt; 1)</li>
 *   <li>Creating more dramatic terrain variations</li>
 * </ul>
 *
 * <p>The transform first normalizes the input to [0, 1], applies the power,
 * then optionally remaps back to [-1, 1].
 *
 * <p>Example usage:
 * <pre>{@code
 * // Sharpen features (more extreme values)
 * NoiseTransform sharp = new PowerTransform(2.0f);
 *
 * // Soften features (more mid-range values)
 * NoiseTransform soft = new PowerTransform(0.5f);
 * }</pre>
 */
public class PowerTransform implements NoiseTransform {

    private final float exponent;
    private final boolean keepSignedRange;

    /**
     * Create a power transform with signed output (back to [-1, 1]).
     *
     * @param exponent The power exponent (1.0 = no change); must be finite and positive
     * @throws IllegalArgumentException if {@code exponent} is not finite and positive
     */
    public PowerTransform(float exponent) {
        this(exponent, true);
    }

    /**
     * Create a power transform.
     *
     * <p>The exponent must be positive: the input -1 normalizes to 0, and a zero or
     * negative power of 0 is undefined or infinite.
     *
     * @param exponent         The power exponent (1.0 = no change); must be finite and positive
     * @param keepSignedRange If true, output is in [-1, 1]; if false, output is in [0, 1]
     * @throws IllegalArgumentException if {@code exponent} is not finite and positive
     */
    public PowerTransform(float exponent, boolean keepSignedRange) {
        if (!(exponent > 0 && Float.isFinite(exponent))) {
            throw new IllegalArgumentException("Exponent must be finite and positive: " + exponent);
        }
        this.exponent = exponent;
        this.keepSignedRange = keepSignedRange;
    }

    @Override
    public float apply(float value) {
        // Normalize to [0, 1]
        float normalized = (value + 1f) * 0.5f;

        // Apply power (preserve sign for negative normalized values near 0)
        float powered = (float) Math.copySign(StrictMath.pow(Math.abs(normalized), exponent), normalized);

        if (keepSignedRange) {
            // Remap back to [-1, 1]
            return powered * 2f - 1f;
        } else {
            return powered;
        }
    }

    @Override
    public String getDescription() {
        return String.format("PowerTransform[exp=%.2f, signed=%b]", exponent, keepSignedRange);
    }

    /**
     * Get the exponent value.
     */
    public float getExponent() {
        return exponent;
    }

    /**
     * [EXT] Whether the result is remapped back to [-1, 1].
     *
     * @return True if the result is remapped back to [-1, 1]
     */
    public boolean isKeepSignedRange() {
        return keepSignedRange;
    }
}
