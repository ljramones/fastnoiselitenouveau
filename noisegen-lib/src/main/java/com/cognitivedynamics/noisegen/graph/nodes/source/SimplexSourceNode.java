package com.cognitivedynamics.noisegen.graph.nodes.source;

import com.cognitivedynamics.noisegen.NoiseTypes.RotationType3D;
import com.cognitivedynamics.noisegen.generators.NoiseGenerator;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;

/**
 * Simplex noise source node.
 *
 * <p>Wraps SimplexNoiseGen to provide OpenSimplex2 or OpenSimplex2S noise
 * as a graph node. OpenSimplex2S is smoother but slightly slower.
 *
 * <p>3D sampling applies the same domain rotation as {@code FastNoiseLite}. With
 * {@link RotationType3D#None}, the default, that is the standard OpenSimplex2 rotation;
 * {@link RotationType3D#ImproveXYPlanes} and {@link RotationType3D#ImproveXZPlanes} select the
 * rotations that reduce directional artifacts when a 2D plane is sampled in 3D. 2D sampling is
 * unaffected by the rotation.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class SimplexSourceNode extends SourceNode {

    private final SimplexNoiseGen generator;
    private final boolean useSmooth;
    private final RotationType3D rotation;

    /**
     * Create a simplex source node.
     *
     * @param useSmooth If true, use OpenSimplex2S (smoother). If false, use OpenSimplex2.
     */
    public SimplexSourceNode(boolean useSmooth) {
        this(useSmooth, 1.0);
    }

    /**
     * Create a simplex source node with specified frequency.
     *
     * @param useSmooth If true, use OpenSimplex2S (smoother). If false, use OpenSimplex2.
     * @param frequency The frequency multiplier
     */
    public SimplexSourceNode(boolean useSmooth, double frequency) {
        this(useSmooth, frequency, RotationType3D.None);
    }

    /**
     * [EXT] Create a simplex source node with a specified frequency and 3D rotation.
     *
     * @param useSmooth If true, use OpenSimplex2S (smoother). If false, use OpenSimplex2.
     * @param frequency The frequency multiplier
     * @param rotation The 3D domain rotation ({@link RotationType3D#None} for the default)
     * @throws IllegalArgumentException if {@code rotation} is null
     */
    public SimplexSourceNode(boolean useSmooth, double frequency, RotationType3D rotation) {
        super(frequency);
        if (rotation == null) {
            throw new IllegalArgumentException("Rotation cannot be null");
        }
        this.useSmooth = useSmooth;
        this.rotation = rotation;
        this.generator = new SimplexNoiseGen(useSmooth);
    }

    /**
     * Check if this node uses the smooth variant.
     *
     * @return true if using OpenSimplex2S
     */
    public boolean isSmooth() {
        return useSmooth;
    }

    /**
     * [EXT] Get the 3D domain rotation.
     *
     * @return The rotation type ({@link RotationType3D#None} for the default)
     */
    public RotationType3D getRotation() {
        return rotation;
    }

    /**
     * [EXT] Create a copy of this node with a different 3D domain rotation.
     *
     * @param newRotation The new rotation type
     * @return A new SimplexSourceNode
     * @throws IllegalArgumentException if {@code newRotation} is null
     */
    public SimplexSourceNode rotation(RotationType3D newRotation) {
        return new SimplexSourceNode(useSmooth, frequency, newRotation);
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        x *= frequency;
        y *= frequency;
        double skew = SimplexNoiseGen.skew2D(x, y);
        return generator.single2D(seed, x + skew, y + skew);
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        x *= frequency;
        y *= frequency;
        z *= frequency;
        // Same arithmetic as FastNoiseLite's 3D transform, so the two agree bit for bit.
        switch (rotation) {
            case ImproveXYPlanes -> {
                double xy = x + y;
                double s2 = xy * -0.211324865405187;
                z *= 0.577350269189626;
                x += s2 - z;
                y = y + s2 - z;
                z += xy * 0.577350269189626;
                return generator.single3D(seed, x, y, z);
            }
            case ImproveXZPlanes -> {
                double xz = x + z;
                double s2 = xz * -0.211324865405187;
                y *= 0.577350269189626;
                x += s2 - y;
                z += s2 - y;
                y += xz * 0.577350269189626;
                return generator.single3D(seed, x, y, z);
            }
            default -> {
                double r = SimplexNoiseGen.rotation3D(x, y, z);
                return generator.single3D(seed, r - x, r - y, r - z);
            }
        }
    }

    @Override
    protected NoiseGenerator getGenerator() {
        return generator;
    }

    @Override
    public SimplexSourceNode frequency(double newFrequency) {
        return new SimplexSourceNode(useSmooth, newFrequency, rotation);
    }

    @Override
    public String getNodeType() {
        return useSmooth ? "SimplexSmooth" : "Simplex";
    }

    @Override
    public String toString() {
        return String.format("SimplexSourceNode(smooth=%s, frequency=%.4f)", useSmooth, frequency);
    }
}
