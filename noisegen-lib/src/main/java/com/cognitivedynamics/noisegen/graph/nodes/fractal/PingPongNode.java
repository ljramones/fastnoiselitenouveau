package com.cognitivedynamics.noisegen.graph.nodes.fractal;

import com.cognitivedynamics.noisegen.graph.NoiseNode;

/**
 * Ping-pong fractal noise node, the graph form of {@code FractalType.PingPong}.
 *
 * <p>Each octave maps the source value {@code n} to {@code pingPong((n + 1) * strength)}, a
 * triangle wave with period 2 that folds the signal back and forth between 0 and 1, and
 * accumulates {@code (folded - 0.5) * 2} weighted by the octave amplitude. Higher strengths
 * produce more folds, giving banded, marble-like or terraced patterns.
 *
 * <p>Like the facade, the next octave's amplitude is scaled by
 * {@code lerp(1, folded, weightedStrength)}.
 *
 * <p>The arithmetic follows {@code FastNoiseLite}'s ping-pong fractal, but in double
 * precision, so results agree with the facade to float rounding (about 1e-7), not bit for bit.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class PingPongNode extends FractalNode {

    /** Default ping-pong strength, matching {@code FastNoiseLite}. */
    public static final double DEFAULT_PING_PONG_STRENGTH = 2.0;

    private final double pingPongStrength;
    private final double weightedStrength;

    /**
     * Create a ping-pong node with lacunarity 2, gain 0.5, strength 2 and no weighting.
     *
     * @param source The source noise node
     * @param octaves The number of octaves
     * @throws IllegalArgumentException if the source is null or octaves is below 1
     */
    public PingPongNode(NoiseNode source, int octaves) {
        this(source, octaves, 2.0, 0.5, DEFAULT_PING_PONG_STRENGTH, 0.0);
    }

    /**
     * Create a ping-pong node with full parameters.
     *
     * @param source The source noise node
     * @param octaves The number of octaves
     * @param lacunarity The frequency multiplier per octave
     * @param gain The amplitude multiplier per octave
     * @param pingPongStrength How many times the signal is folded per unit of input
     * @param weightedStrength Octave weighting, typically in [0, 1] (0 = no weighting)
     * @throws IllegalArgumentException if the source is null, octaves is below 1, or any
     *         numeric parameter is not finite
     */
    public PingPongNode(NoiseNode source, int octaves, double lacunarity, double gain,
                        double pingPongStrength, double weightedStrength) {
        super(source, octaves, lacunarity, gain);
        if (!Double.isFinite(pingPongStrength)) {
            throw new IllegalArgumentException("Ping-pong strength must be finite: " + pingPongStrength);
        }
        if (!Double.isFinite(weightedStrength)) {
            throw new IllegalArgumentException("Weighted strength must be finite: " + weightedStrength);
        }
        this.pingPongStrength = pingPongStrength;
        this.weightedStrength = weightedStrength;
    }

    /**
     * Get the ping-pong strength.
     *
     * @return The ping-pong strength
     */
    public double getPingPongStrength() {
        return pingPongStrength;
    }

    /**
     * Get the weighted strength.
     *
     * @return The weighted strength (0 = no weighting)
     */
    public double getWeightedStrength() {
        return weightedStrength;
    }

    /**
     * Create a copy of this node with a different ping-pong strength.
     *
     * @param newPingPongStrength The new ping-pong strength
     * @return A new PingPongNode
     */
    public PingPongNode withPingPongStrength(double newPingPongStrength) {
        return new PingPongNode(source, octaves, lacunarity, gain, newPingPongStrength, weightedStrength);
    }

    /**
     * Create a copy of this node with a different weighted strength.
     *
     * @param newWeightedStrength The new weighted strength
     * @return A new PingPongNode
     */
    public PingPongNode withWeightedStrength(double newWeightedStrength) {
        return new PingPongNode(source, octaves, lacunarity, gain, pingPongStrength, newWeightedStrength);
    }

    /**
     * Triangle wave with period 2 and range [0, 1] for non-negative input; matches upstream's
     * {@code t - (int) (t * 0.5f) * 2}, which truncates toward zero like {@code %}.
     */
    static double pingPong(double t) {
        t %= 2;
        return t < 1 ? t : 2 - t;
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        double sum = 0;
        double amp = fractalBounding;

        for (int i = 0; i < octaves; i++) {
            double noise = pingPong((source.evaluate2D(seed++, x, y) + 1) * pingPongStrength);
            sum += (noise - 0.5) * 2 * amp;
            amp *= lerp(1.0, noise, weightedStrength);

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
            double noise = pingPong((source.evaluate3D(seed++, x, y, z) + 1) * pingPongStrength);
            sum += (noise - 0.5) * 2 * amp;
            amp *= lerp(1.0, noise, weightedStrength);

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
            double noise = pingPong((source.evaluate4D(seed++, x, y, z, w) + 1) * pingPongStrength);
            sum += (noise - 0.5) * 2 * amp;
            amp *= lerp(1.0, noise, weightedStrength);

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
        return "PingPong";
    }

    @Override
    public String toString() {
        return String.format("PingPongNode(%s, octaves=%d, lacunarity=%.2f, gain=%.2f, strength=%.2f)",
            source.getNodeType(), octaves, lacunarity, gain, pingPongStrength);
    }
}
