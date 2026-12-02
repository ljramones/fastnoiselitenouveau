package com.cognitivedynamics.noisegen.graph.nodes.fractal;

import com.cognitivedynamics.noisegen.graph.NoiseNode;

/**
 * Fractional Brownian motion (FBm) fractal node.
 *
 * <p>FBm is the classic fractal noise type, summing octaves of noise with
 * decreasing amplitude. It produces smooth, organic-looking patterns suitable
 * for clouds, terrain, and other natural phenomena.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class FBmNode extends FractalNode {

    private final double weightedStrength;

    /**
     * Create an FBm node with default parameters.
     *
     * @param source The source noise node
     * @param octaves The number of octaves
     */
    public FBmNode(NoiseNode source, int octaves) {
        this(source, octaves, 2.0, 0.5, 0.0);
    }

    /**
     * Create an FBm node with full parameters.
     *
     * @param source The source noise node
     * @param octaves The number of octaves
     * @param lacunarity The frequency multiplier per octave
     * @param gain The amplitude multiplier per octave
     */
    public FBmNode(NoiseNode source, int octaves, double lacunarity, double gain) {
        this(source, octaves, lacunarity, gain, 0.0);
    }

    /**
     * [EXT] Create an FBm node with weighted strength, matching
     * {@code FastNoiseLite.SetFractalWeightedStrength}.
     *
     * <p>Each octave's amplitude is multiplied by {@code lerp(1, (noise + 1) / 2, weightedStrength)},
     * where {@code noise} is the previous octave's value; in 2D, {@code noise + 1} is first capped at 2,
     * as upstream does. A weighted strength of 0 disables the weighting and leaves the output
     * identical to the other constructors.
     *
     * @param source The source noise node
     * @param octaves The number of octaves
     * @param lacunarity The frequency multiplier per octave
     * @param gain The amplitude multiplier per octave
     * @param weightedStrength Octave weighting, typically in [0, 1] (0 = no weighting)
     * @throws IllegalArgumentException if the weighted strength is not finite, or for the
     *         conditions of {@link FractalNode}
     */
    public FBmNode(NoiseNode source, int octaves, double lacunarity, double gain, double weightedStrength) {
        super(source, octaves, lacunarity, gain);
        if (!Double.isFinite(weightedStrength)) {
            throw new IllegalArgumentException("Weighted strength must be finite: " + weightedStrength);
        }
        this.weightedStrength = weightedStrength;
    }

    /**
     * [EXT] Get the weighted strength.
     *
     * @return The weighted strength (0 = no weighting)
     */
    public double getWeightedStrength() {
        return weightedStrength;
    }

    /**
     * [EXT] Create a copy of this node with a different weighted strength.
     *
     * @param newWeightedStrength The new weighted strength
     * @return A new FBmNode
     */
    public FBmNode withWeightedStrength(double newWeightedStrength) {
        return new FBmNode(source, octaves, lacunarity, gain, newWeightedStrength);
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        double sum = 0;
        double amp = fractalBounding;

        for (int i = 0; i < octaves; i++) {
            double noise = source.evaluate2D(seed++, x, y);
            sum += noise * amp;
            if (weightedStrength != 0) {
                amp *= lerp(1.0, Math.min(noise + 1, 2) * 0.5, weightedStrength);
            }

            x *= lacunarity;
            y *= lacunarity;
            amp *= gain;
        }

        return sum;
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        double sum = 0;
        double amp = fractalBounding;

        for (int i = 0; i < octaves; i++) {
            double noise = source.evaluate3D(seed++, x, y, z);
            sum += noise * amp;
            if (weightedStrength != 0) {
                amp *= lerp(1.0, (noise + 1) * 0.5, weightedStrength);
            }

            x *= lacunarity;
            y *= lacunarity;
            z *= lacunarity;
            amp *= gain;
        }

        return sum;
    }

    @Override
    public double evaluate4D(int seed, double x, double y, double z, double w) {
        if (!supports4D()) {
            throw new UnsupportedOperationException("4D noise not supported by " + getNodeType());
        }

        double sum = 0;
        double amp = fractalBounding;

        for (int i = 0; i < octaves; i++) {
            double noise = source.evaluate4D(seed++, x, y, z, w);
            sum += noise * amp;
            if (weightedStrength != 0) {
                amp *= lerp(1.0, (noise + 1) * 0.5, weightedStrength);
            }

            x *= lacunarity;
            y *= lacunarity;
            z *= lacunarity;
            w *= lacunarity;
            amp *= gain;
        }

        return sum;
    }

    @Override
    public String getNodeType() {
        return "FBm";
    }

    @Override
    public String toString() {
        return String.format("FBmNode(%s, octaves=%d, lacunarity=%.2f, gain=%.2f)",
            source.getNodeType(), octaves, lacunarity, gain);
    }
}
