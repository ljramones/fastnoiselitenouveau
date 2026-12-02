package com.cognitivedynamics.noisegen.field;

/**
 * [EXT] A scalar field over four dimensions: one {@code float} value for each point.
 *
 * <p>The fourth coordinate is often time, for animated or looping effects. See
 * {@link NoiseField2D} for the determinism and thread-safety expectations.
 */
@FunctionalInterface
public interface NoiseField4D {

    /**
     * Samples the field.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @param w W coordinate
     * @return the field value at {@code (x, y, z, w)}
     */
    float sample(double x, double y, double z, double w);
}
