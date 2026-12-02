package com.cognitivedynamics.noisegen;

/**
 * Double-precision 2D vector for domain warp operations.
 * Mutable for in-place warp modifications.
 *
 * <p>Use this instead of {@link Vector2} for large coordinates. A float quantizes the warp
 * displacement from roughly 1e7 and drops it once its spacing exceeds the warp amplitude. Sample the
 * warped point with a double-precision method such as
 * {@link FastNoiseLite#getNoiseWithSeed(int, double, double)}.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class Vector2d {
    public double x;
    public double y;

    public Vector2d(double x, double y) {
        this.x = x;
        this.y = y;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Vector2d v && Double.compare(x, v.x) == 0 && Double.compare(y, v.y) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * Double.hashCode(x) + Double.hashCode(y);
    }

    @Override
    public String toString() {
        return "Vector2d[" + x + ", " + y + "]";
    }
}
