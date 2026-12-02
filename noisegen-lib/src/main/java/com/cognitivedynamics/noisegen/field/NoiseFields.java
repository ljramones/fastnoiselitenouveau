package com.cognitivedynamics.noisegen.field;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.graph.NoiseNode;

import java.util.Objects;

/**
 * [EXT] Adapters from the library's noise sources to the field interfaces.
 *
 * <p>Graph nodes take the seed on every call. These adapters fix the seed once, so a node can
 * be passed wherever a {@link NoiseField2D}, {@link NoiseField3D} or {@link NoiseField4D} is
 * expected:
 * <pre>{@code
 * NoiseGraph graph = NoiseGraph.create(1337);
 * NoiseNode terrain = graph.fbm(graph.simplex().frequency(0.01), 5);
 * NoiseField2D field = NoiseFields.of2D(terrain, graph.getSeed());
 * float[] heights = new float[256 * 256];
 * FieldSampler.fillGrid2D(field, heights, 0, 256, 256, 0, 0, 1, 1);
 * }</pre>
 *
 * <p>Graph nodes return {@code double}. The adapters narrow the result to {@code float}
 * with a plain cast, so {@code field.sample(x, y) == (float) node.evaluate2D(seed, x, y)}.
 */
public final class NoiseFields {

    private NoiseFields() {
    }

    /**
     * Adapts a graph node to a 2D field with a fixed seed.
     *
     * @param node the node to sample
     * @param seed the seed passed to every {@link NoiseNode#evaluate2D} call
     * @return a field whose sample is {@code (float) node.evaluate2D(seed, x, y)}
     * @throws NullPointerException if {@code node} is null
     */
    public static NoiseField2D of2D(NoiseNode node, int seed) {
        Objects.requireNonNull(node, "node");
        return (x, y) -> (float) node.evaluate2D(seed, x, y);
    }

    /**
     * Adapts a graph node to a 3D field with a fixed seed.
     *
     * @param node the node to sample
     * @param seed the seed passed to every {@link NoiseNode#evaluate3D} call
     * @return a field whose sample is {@code (float) node.evaluate3D(seed, x, y, z)}
     * @throws NullPointerException if {@code node} is null
     */
    public static NoiseField3D of3D(NoiseNode node, int seed) {
        Objects.requireNonNull(node, "node");
        return (x, y, z) -> (float) node.evaluate3D(seed, x, y, z);
    }

    /**
     * Adapts a graph node to a 4D field with a fixed seed.
     *
     * @param node the node to sample; it must report {@link NoiseNode#supports4D()}
     * @param seed the seed passed to every {@link NoiseNode#evaluate4D} call
     * @return a field whose sample is {@code (float) node.evaluate4D(seed, x, y, z, w)}
     * @throws NullPointerException if {@code node} is null
     * @throws IllegalArgumentException if the node does not support 4D evaluation
     */
    public static NoiseField4D of4D(NoiseNode node, int seed) {
        Objects.requireNonNull(node, "node");
        if (!node.supports4D()) {
            throw new IllegalArgumentException("Node " + node.getNodeType() + " does not support 4D evaluation");
        }
        return (x, y, z, w) -> (float) node.evaluate4D(seed, x, y, z, w);
    }

    /**
     * Views a generator as a 2D field with a fixed seed instead of its current seed.
     *
     * <p>The field reads the generator's other settings on every call, so later setting
     * changes are visible through it.
     *
     * @param noise the generator to sample
     * @param seed the seed for every sample
     * @return a field whose sample is {@code noise.getNoiseWithSeed(seed, x, y)}
     * @throws NullPointerException if {@code noise} is null
     */
    public static NoiseField2D seeded2D(FastNoiseLite noise, int seed) {
        Objects.requireNonNull(noise, "noise");
        return (x, y) -> noise.getNoiseWithSeed(seed, x, y);
    }

    /**
     * Views a generator as a 3D field with a fixed seed instead of its current seed.
     *
     * @param noise the generator to sample
     * @param seed the seed for every sample
     * @return a field whose sample is {@code noise.getNoiseWithSeed(seed, x, y, z)}
     * @throws NullPointerException if {@code noise} is null
     */
    public static NoiseField3D seeded3D(FastNoiseLite noise, int seed) {
        Objects.requireNonNull(noise, "noise");
        return (x, y, z) -> noise.getNoiseWithSeed(seed, x, y, z);
    }

    /**
     * Views a generator as a 4D field with a fixed seed instead of its current seed.
     *
     * @param noise the generator to sample
     * @param seed the seed for every sample
     * @return a field whose sample is {@code noise.getNoiseWithSeed(seed, x, y, z, w)}
     * @throws NullPointerException if {@code noise} is null
     */
    public static NoiseField4D seeded4D(FastNoiseLite noise, int seed) {
        Objects.requireNonNull(noise, "noise");
        return (x, y, z, w) -> noise.getNoiseWithSeed(seed, x, y, z, w);
    }
}
