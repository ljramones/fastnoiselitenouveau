package com.cognitivedynamics.noisegen;

/**
 * [EXT] 4D vector for domain warp operations.
 * Mutable for in-place warp modifications.
 *
 * <p>Use {@link Vector4d} for large coordinates. A float quantizes the warp displacement from
 * roughly 1e7 and drops it once its spacing exceeds the warp amplitude.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library, which has
 * no 4D domain warp.
 */
public class Vector4 {
    /** The x component. */
    public float x;
    /** The y component. */
    public float y;
    /** The z component. */
    public float z;
    /** The w component. */
    public float w;

    /**
     * Creates a vector.
     *
     * @param x the x component
     * @param y the y component
     * @param z the z component
     * @param w the w component
     */
    public Vector4(float x, float y, float z, float w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Vector4 v && Float.compare(x, v.x) == 0 && Float.compare(y, v.y) == 0
                && Float.compare(z, v.z) == 0 && Float.compare(w, v.w) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * Float.hashCode(x) + Float.hashCode(y)) + Float.hashCode(z)) + Float.hashCode(w);
    }

    @Override
    public String toString() {
        return "Vector4[" + x + ", " + y + ", " + z + ", " + w + "]";
    }
}
