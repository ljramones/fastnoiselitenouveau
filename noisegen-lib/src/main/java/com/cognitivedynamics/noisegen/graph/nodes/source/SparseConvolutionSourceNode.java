package com.cognitivedynamics.noisegen.graph.nodes.source;

import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.spatial.SparseConvolutionNoise;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * [EXT] Sparse convolution noise source node, wrapping {@link SparseConvolutionNoise}.
 *
 * <p>The evaluation seed is the generator seed:
 * {@code evaluate2D(seed, x, y)} equals
 * {@code new SparseConvolutionNoise(seed, density, kernelRadius).getNoise(x * frequency, y * frequency)}
 * bit for bit, and likewise in 3D. 4D is not supported.
 *
 * <p>Generators are immutable and are kept in a small cache indexed by the low bits of the
 * seed, so steady-state sampling does not allocate, including under fractal nodes, which use
 * consecutive seeds. A cache miss allocates one generator.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class SparseConvolutionSourceNode implements NoiseNode {

    /** Default impulse density, matching {@link SparseConvolutionNoise#SparseConvolutionNoise(int)}. */
    public static final float DEFAULT_DENSITY = 0.2f;

    /** Default kernel radius, matching {@link SparseConvolutionNoise#SparseConvolutionNoise(int)}. */
    public static final float DEFAULT_KERNEL_RADIUS = 2.5f;

    private static final int CACHE_SIZE = 16;

    private final float density;
    private final float kernelRadius;
    private final double frequency;
    private final AtomicReferenceArray<SparseConvolutionNoise> cache = new AtomicReferenceArray<>(CACHE_SIZE);

    /**
     * Create a sparse convolution source with the default density and kernel radius.
     */
    public SparseConvolutionSourceNode() {
        this(DEFAULT_DENSITY, DEFAULT_KERNEL_RADIUS, 1.0);
    }

    /**
     * Create a sparse convolution source.
     *
     * @param density Mean impulses per unit cell, from 0 to 64
     * @param kernelRadius Influence radius of each impulse, finite and positive
     * @param frequency The frequency multiplier
     * @throws IllegalArgumentException if the density or kernel radius is out of range, or the
     *         frequency is not finite
     */
    public SparseConvolutionSourceNode(float density, float kernelRadius, double frequency) {
        if (!Double.isFinite(frequency)) {
            throw new IllegalArgumentException("Frequency must be finite: " + frequency);
        }
        // Validates density and radius with the generator's own rules.
        SparseConvolutionNoise first = new SparseConvolutionNoise(0, density, kernelRadius);
        this.density = density;
        this.kernelRadius = kernelRadius;
        this.frequency = frequency;
        cache.set(0, first);
    }

    /**
     * Get the impulse density.
     *
     * @return Mean impulses per unit cell
     */
    public float getDensity() {
        return density;
    }

    /**
     * Get the kernel radius.
     *
     * @return The influence radius of each impulse
     */
    public float getKernelRadius() {
        return kernelRadius;
    }

    /**
     * Get the frequency.
     *
     * @return The frequency multiplier
     */
    public double getFrequency() {
        return frequency;
    }

    /**
     * Create a copy of this node with a different frequency.
     *
     * @param newFrequency The new frequency multiplier
     * @return A new SparseConvolutionSourceNode
     */
    public SparseConvolutionSourceNode frequency(double newFrequency) {
        return new SparseConvolutionSourceNode(density, kernelRadius, newFrequency);
    }

    private SparseConvolutionNoise generator(int seed) {
        int slot = seed & (CACHE_SIZE - 1);
        SparseConvolutionNoise noise = cache.get(slot);
        if (noise == null || noise.getSeed() != seed) {
            noise = new SparseConvolutionNoise(seed, density, kernelRadius);
            cache.set(slot, noise);
        }
        return noise;
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        return generator(seed).getNoise(x * frequency, y * frequency);
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        return generator(seed).getNoise(x * frequency, y * frequency, z * frequency);
    }

    @Override
    public String getNodeType() {
        return "SparseConvolution";
    }

    @Override
    public String toString() {
        return String.format("SparseConvolutionSourceNode(density=%.3f, kernelRadius=%.3f, frequency=%.4f)",
            density, kernelRadius, frequency);
    }
}
