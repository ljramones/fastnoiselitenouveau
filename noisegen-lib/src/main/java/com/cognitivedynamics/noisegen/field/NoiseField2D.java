package com.cognitivedynamics.noisegen.field;

/**
 * [EXT] A scalar field over two dimensions: one {@code float} value for each point.
 *
 * <p>{@link com.cognitivedynamics.noisegen.FastNoiseLite} implements this interface and samples
 * with its current seed. {@link NoiseFields} adapts graph nodes and fixed-seed generators.
 * {@link FieldSampler} fills grids and lines from any implementation.
 *
 * <p>An implementation should be deterministic: the same coordinates always give the same
 * value. To be used with a parallel fill, it must also be safe to call from several threads.
 */
@FunctionalInterface
public interface NoiseField2D {

    /**
     * Samples the field.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return the field value at {@code (x, y)}
     */
    float sample(double x, double y);
}
