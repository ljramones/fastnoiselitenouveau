package com.cognitivedynamics.noisegen;

/**
 * [EXT] Double-precision 4D vector for domain warp operations.
 * Mutable for in-place warp modifications.
 *
 * <p>Use this instead of {@link Vector4} for large coordinates. A float quantizes the warp
 * displacement from roughly 1e7 and drops it once its spacing exceeds the warp amplitude. Sample the
 * warped point with a double-precision method such as
 * {@link FastNoiseLite#getNoiseWithSeed(int, double, double, double, double)}.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class Vector4d {
    /** The x component. */
    public double x;
    /** The y component. */
    public double y;
    /** The z component. */
    public double z;
    /** The w component. */
    public double w;

    /**
     * Creates a vector.
     *
     * @param x the x component
     * @param y the y component
     * @param z the z component
     * @param w the w component
     */
    public Vector4d(double x, double y, double z, double w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Vector4d v && Double.compare(x, v.x) == 0 && Double.compare(y, v.y) == 0
                && Double.compare(z, v.z) == 0 && Double.compare(w, v.w) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * Double.hashCode(x) + Double.hashCode(y)) + Double.hashCode(z)) + Double.hashCode(w);
    }

    @Override
    public String toString() {
        return "Vector4d[" + x + ", " + y + ", " + z + ", " + w + "]";
    }
}
