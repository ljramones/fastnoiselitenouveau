package com.cognitivedynamics.noisegen.graph.nodes.modifier;

import com.cognitivedynamics.noisegen.graph.NoiseNode;

/** Samples a graph branch with a reproducible offset from the evaluation seed. */
public final class SeedOffsetNode extends ModifierNode {
    private final int offset;

    public SeedOffsetNode(NoiseNode source, int offset) {
        super(source);
        this.offset = offset;
    }

    /**
     * Get the offset added to the evaluation seed.
     *
     * @return The seed offset
     */
    public int getOffset() {
        return offset;
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        return source.evaluate2D(seed + offset, x, y);
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        return source.evaluate3D(seed + offset, x, y, z);
    }

    @Override
    public double evaluate4D(int seed, double x, double y, double z, double w) {
        return source.evaluate4D(seed + offset, x, y, z, w);
    }

    @Override
    public String getNodeType() {
        return "SeedOffset";
    }
}
