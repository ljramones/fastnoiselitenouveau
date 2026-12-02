package com.cognitivedynamics.noisegen.graph.nodes.source;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.graph.NoiseNode;

/**
 * [EXT] Source node that evaluates a complete {@link FastNoiseLite} configuration.
 *
 * <p>The composable nodes cover the facade's features one at a time; this node embeds a whole
 * configuration (noise type, rotation, fractal, cellular and frequency settings) so any facade
 * output can join a graph unchanged. {@code evaluate2D(seed, x, y)} returns
 * {@code settings.toNoise().getNoiseWithSeed(seed, x, y)} bit for bit, and likewise in 3D and 4D.
 *
 * <p>The evaluation seed replaces {@link NoiseSettings#seed()}, which is kept only so the
 * settings round-trip unchanged. To reproduce {@code fnl.GetNoise(x, y)}, evaluate with
 * {@code fnl.GetSeed()}. Warp settings have no effect here; use
 * {@link com.cognitivedynamics.noisegen.graph.nodes.warp.GradientWarpNode} for domain warp.
 *
 * <p>The node holds a private facade that it configures once and never mutates or exposes,
 * so concurrent evaluation is safe and does not allocate.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class SettingsSourceNode implements NoiseNode {

    private final NoiseSettings settings;
    private final FastNoiseLite noise;

    /**
     * Create a node evaluating the given settings.
     *
     * @param settings The facade configuration
     * @throws IllegalArgumentException if {@code settings} is null
     */
    public SettingsSourceNode(NoiseSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("Settings cannot be null");
        }
        this.settings = settings;
        this.noise = settings.toNoise();
    }

    /**
     * Get the facade configuration.
     *
     * @return The settings
     */
    public NoiseSettings getSettings() {
        return settings;
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        return noise.getNoiseWithSeed(seed, x, y);
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        return noise.getNoiseWithSeed(seed, x, y, z);
    }

    @Override
    public double evaluate4D(int seed, double x, double y, double z, double w) {
        return noise.getNoiseWithSeed(seed, x, y, z, w);
    }

    @Override
    public boolean supports4D() {
        return true;
    }

    @Override
    public String getNodeType() {
        return "FastNoiseLite";
    }

    @Override
    public String toString() {
        return "SettingsSourceNode(" + settings + ")";
    }
}
