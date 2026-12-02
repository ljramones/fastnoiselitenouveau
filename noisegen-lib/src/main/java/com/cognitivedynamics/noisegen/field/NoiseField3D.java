package com.cognitivedynamics.noisegen.field;

/**
 * [EXT] A scalar field over three dimensions: one {@code float} value for each point.
 *
 * <p>See {@link NoiseField2D} for the determinism and thread-safety expectations.
 */
@FunctionalInterface
public interface NoiseField3D {

    /**
     * Samples the field.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param z Z coordinate
     * @return the field value at {@code (x, y, z)}
     */
    float sample(double x, double y, double z);
}
