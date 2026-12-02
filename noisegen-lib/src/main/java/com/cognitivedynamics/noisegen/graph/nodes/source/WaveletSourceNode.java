package com.cognitivedynamics.noisegen.graph.nodes.source;

import com.cognitivedynamics.noisegen.generators.NoiseGenerator;
import com.cognitivedynamics.noisegen.generators.WaveletNoiseGen;

/**
 * [EXT] Band-limited wavelet noise source node, wrapping {@link WaveletNoiseGen}.
 *
 * <p>Wavelet noise is built from a periodic tile whose generation is expensive (a 128-sample
 * 3D tile holds two million floats), so a node builds its tile once, from {@code tileSeed}, and
 * never per evaluation. The evaluation seed selects a deterministic whole-cell translation of
 * that tile instead:
 * <ul>
 *   <li>when the evaluation seed equals {@code tileSeed}, the node samples
 *       {@code new WaveletNoiseGen(tileSeed, tileSize)} exactly, with no translation;</li>
 *   <li>any other seed samples the same tile shifted by a hash of {@code seed - tileSeed}
 *       along each axis. Seeds therefore give decorrelated, but not independent, fields.</li>
 * </ul>
 * Fractal nodes, which increment the seed per octave, thus reuse one tile at no extra cost.
 *
 * <p>Coordinates are multiplied by the frequency, wrapped into the tile in double precision
 * and then passed to the generator as floats, so large coordinates keep their sub-cell
 * position. Inside the first tile, {@code [0, tileSize)} after scaling, the result is
 * bit-identical to the generator's {@code sample2D}/{@code sample3D}.
 *
 * <p>The 2D tile is built in the constructor; the 3D tile is built on first 3D use and needs
 * {@code 4 * tileSize^3} bytes, so 3D sampling supports tile sizes up to 256. 4D is not supported.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class WaveletSourceNode extends SourceNode {

    /** Default tile size, matching {@link WaveletNoiseGen#WaveletNoiseGen(int)}. */
    public static final int DEFAULT_TILE_SIZE = 128;

    private final WaveletNoiseGen generator;
    private final int tileSeed;
    private final int tileSize;

    /**
     * Create a wavelet source node with frequency 1.
     *
     * @param tileSeed Seed used to generate the noise tile
     * @param tileSize Tile size, a power of two from 2 to 2048
     * @throws IllegalArgumentException if the tile size is invalid
     */
    public WaveletSourceNode(int tileSeed, int tileSize) {
        this(tileSeed, tileSize, 1.0);
    }

    /**
     * Create a wavelet source node.
     *
     * @param tileSeed Seed used to generate the noise tile
     * @param tileSize Tile size, a power of two from 2 to 2048
     * @param frequency The frequency multiplier
     * @throws IllegalArgumentException if the tile size is invalid
     */
    public WaveletSourceNode(int tileSeed, int tileSize, double frequency) {
        super(frequency);
        this.generator = new WaveletNoiseGen(tileSeed, tileSize);
        this.tileSeed = tileSeed;
        this.tileSize = tileSize;
    }

    private WaveletSourceNode(WaveletSourceNode base, double frequency) {
        super(frequency);
        this.generator = base.generator;
        this.tileSeed = base.tileSeed;
        this.tileSize = base.tileSize;
    }

    /**
     * Get the seed the tile was generated from.
     *
     * @return The tile seed
     */
    public int getTileSeed() {
        return tileSeed;
    }

    /**
     * Get the tile size.
     *
     * @return The tile size
     */
    public int getTileSize() {
        return tileSize;
    }

    @Override
    protected NoiseGenerator getGenerator() {
        return generator;
    }

    /** Whole-cell tile translation for a seed; zero for the tile seed. */
    private int shift(int seed, int axis) {
        int h = seed - tileSeed;
        // murmur3 fmix32: maps 0 to 0 and spreads nearby seeds across the tile.
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return (h >>> (axis * 11)) & (tileSize - 1);
    }

    private float wrap(double coordinate, int shift) {
        double c = coordinate * frequency + shift;
        return (float) (c - Math.floor(c / tileSize) * tileSize);
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        return generator.sample2D(wrap(x, shift(seed, 0)), wrap(y, shift(seed, 1)));
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        return generator.sample3D(wrap(x, shift(seed, 0)), wrap(y, shift(seed, 1)), wrap(z, shift(seed, 2)));
    }

    @Override
    public boolean supports4D() {
        return false;
    }

    @Override
    public WaveletSourceNode frequency(double newFrequency) {
        return new WaveletSourceNode(this, newFrequency);
    }

    @Override
    public String getNodeType() {
        return "Wavelet";
    }

    @Override
    public String toString() {
        return String.format("WaveletSourceNode(tileSeed=%d, tileSize=%d, frequency=%.4f)",
            tileSeed, tileSize, frequency);
    }
}
