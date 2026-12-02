package com.cognitivedynamics.noisegen;

/**
 * Double-precision 3D vector for domain warp operations.
 * Mutable for in-place warp modifications.
 *
 * <p>Use this instead of {@link Vector3} for large coordinates. A float quantizes the warp
 * displacement from roughly 1e7 and drops it once its spacing exceeds the warp amplitude. Sample the
 * warped point with a double-precision method such as
 * {@link FastNoiseLite#getNoiseWithSeed(int, double, double, double)}.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class Vector3d {
    public double x;
    public double y;
    public double z;

    public Vector3d(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Vector3d v && Double.compare(x, v.x) == 0
                && Double.compare(y, v.y) == 0 && Double.compare(z, v.z) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * Double.hashCode(x) + Double.hashCode(y)) + Double.hashCode(z);
    }

    @Override
    public String toString() {
        return "Vector3d[" + x + ", " + y + ", " + z + "]";
    }
}
