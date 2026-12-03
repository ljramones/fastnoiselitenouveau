package com.cognitivedynamics.noisegen.internal;

import java.util.Objects;

/**
 * Argument validation shared by the bulk fills. Internal: this package is not exported.
 */
public final class BulkChecks {

    private BulkChecks() {
    }

    /**
     * Validates a grid fill's destination and size.
     *
     * @param dest destination array
     * @param offset index of the first value written
     * @param components floats written per sample (1 for scalar fields)
     * @param width samples along X
     * @param height samples along Y
     * @param depth samples along Z
     * @return the number of samples, {@code width * height * depth}
     * @throws NullPointerException if {@code dest} is null
     * @throws IllegalArgumentException if a size or the offset is negative, the size
     *         overflows {@code int}, or {@code dest} cannot hold every value from {@code offset}
     */
    public static int grid(float[] dest, int offset, int components, int width, int height, int depth) {
        Objects.requireNonNull(dest, "dest");
        nonNegative(width, "width");
        nonNegative(height, "height");
        nonNegative(depth, "depth");
        if (offset < 0) throw new IllegalArgumentException("offset must be non-negative: " + offset);
        long plane = (long) width * height;
        if (depth != 0 && plane > Integer.MAX_VALUE / components / depth) {
            throw new IllegalArgumentException("Grid of " + width + " x " + height + " x " + depth
                    + (components == 1 ? "" : " x " + components) + " values overflows int");
        }
        long samples = plane * depth;
        long floats = samples * components;
        if (offset + floats > dest.length) {
            throw new IllegalArgumentException("dest has length " + dest.length + " but the fill writes "
                    + floats + " values from offset " + offset);
        }
        return (int) samples;
    }

    /**
     * Requires a grid start or step to be finite.
     *
     * @param value the coordinate value
     * @param name the parameter name for the message
     * @throws IllegalArgumentException if {@code value} is NaN or infinite
     */
    public static void finite(double value, String name) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException(name + " must be finite: " + value);
    }

    private static void nonNegative(int size, String name) {
        if (size < 0) throw new IllegalArgumentException(name + " must be non-negative: " + size);
    }
}
