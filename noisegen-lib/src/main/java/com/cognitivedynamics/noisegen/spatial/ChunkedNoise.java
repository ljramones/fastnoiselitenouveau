package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;

import static com.cognitivedynamics.noisegen.NoiseUtils.floorCell;

/**
 * Chunked noise wrapper for infinite worlds without float precision issues.
 *
 * <p>Terrain uses one seeded field in double-precision world coordinates. Chunk
 * indices and deterministic placement seeds let callers partition other content.
 * Distinct chunks can share a 32-bit placement seed. Use the full indices as keys.
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite baseNoise = new FastNoiseLite(1337);
 * baseNoise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
 * baseNoise.SetFractalType(FastNoiseLite.FractalType.FBm);
 * baseNoise.SetFractalOctaves(6);
 *
 * ChunkedNoise chunked = new ChunkedNoise(baseNoise, 1000.0); // 1000 unit chunks
 *
 * // Works correctly even at huge coordinates
 * double worldX = 1_000_000_000.0;
 * double worldY = 2_500_000_000.0;
 * float value = chunked.getNoise(worldX, worldY);
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class ChunkedNoise {

    private final FastNoiseLite noise;
    private final double chunkSize;
    private final int baseSeed;

    /**
     * Create a chunked noise wrapper with default chunk size (1000 units).
     *
     * @param noise The base FastNoiseLite instance to use
     */
    public ChunkedNoise(FastNoiseLite noise) {
        this(noise, 1000.0);
    }

    /**
     * Create a chunked noise wrapper with specified chunk size.
     *
     * @param noise The base FastNoiseLite instance to use
     * @param chunkSize Size of each chunk in world units (recommended: 100-10000)
     */
    public ChunkedNoise(FastNoiseLite noise, double chunkSize) {
        this(noise, chunkSize, noise.GetSeed());
    }

    /**
     * Create a chunked noise wrapper with specified chunk size and base seed.
     *
     * @param noise The base FastNoiseLite instance to use
     * @param chunkSize Size of each chunk in world units
     * @param baseSeed Base seed to combine with chunk coordinates
     */
    public ChunkedNoise(FastNoiseLite noise, double chunkSize, int baseSeed) {
        this.noise = noise;
        if (!Double.isFinite(chunkSize) || chunkSize <= 0) {
            throw new IllegalArgumentException("Chunk size must be finite and positive");
        }
        this.chunkSize = chunkSize;
        this.baseSeed = baseSeed;
    }

    /**
     * Get 2D noise at double-precision world coordinates.
     *
     * @param worldX X coordinate in world space (can be very large)
     * @param worldY Y coordinate in world space (can be very large)
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(double worldX, double worldY) {
        return noise.getNoiseWithSeed(baseSeed, worldX, worldY);
    }

    /**
     * Get 3D noise at double-precision world coordinates.
     *
     * @param worldX X coordinate in world space
     * @param worldY Y coordinate in world space
     * @param worldZ Z coordinate in world space
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(double worldX, double worldY, double worldZ) {
        return noise.getNoiseWithSeed(baseSeed, worldX, worldY, worldZ);
    }

    /**
     * Get 4D noise at double-precision world coordinates.
     *
     * @param worldX X coordinate in world space
     * @param worldY Y coordinate in world space
     * @param worldZ Z coordinate in world space
     * @param worldW W coordinate in world space
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(double worldX, double worldY, double worldZ, double worldW) {
        return noise.getNoiseWithSeed(baseSeed, worldX, worldY, worldZ, worldW);
    }

    /**
     * Get chunk coordinates for a world position.
     * Useful for chunk-based world generation systems.
     *
     * @param worldX X coordinate in world space
     * @param worldY Y coordinate in world space
     * @throws ArithmeticException if a chunk index requires more than 32 bits
     * @see #getChunkCoordsLong(double, double)
     * @return Array of [chunkX, chunkY]
     */
    public int[] getChunkCoords(double worldX, double worldY) {
        return new int[] {
            Math.toIntExact(floorCell(worldX / chunkSize)),
            Math.toIntExact(floorCell(worldY / chunkSize))
        };
    }

    /**
     * Get chunk coordinates for a 3D world position.
     *
     * @param worldX X coordinate in world space
     * @param worldY Y coordinate in world space
     * @param worldZ Z coordinate in world space
     * @throws ArithmeticException if a chunk index requires more than 32 bits
     * @see #getChunkCoordsLong(double, double, double)
     * @return Array of [chunkX, chunkY, chunkZ]
     */
    public int[] getChunkCoords(double worldX, double worldY, double worldZ) {
        return new int[] {
            Math.toIntExact(floorCell(worldX / chunkSize)),
            Math.toIntExact(floorCell(worldY / chunkSize)),
            Math.toIntExact(floorCell(worldZ / chunkSize))
        };
    }

    /**
     * Get a placement seed for a specific chunk.
     * Useful for debugging or pre-generating chunk data.
     *
     * @param chunkX Chunk X coordinate
     * @param chunkY Chunk Y coordinate
     * @return The mixed seed for this chunk
     */
    public int getChunkSeed(int chunkX, int chunkY) {
        return mixSeed(baseSeed, chunkX, chunkY, 0, 0);
    }

    /**
     * Get a placement seed for a specific 3D chunk.
     *
     * @param chunkX Chunk X coordinate
     * @param chunkY Chunk Y coordinate
     * @param chunkZ Chunk Z coordinate
     * @return The mixed seed for this chunk
     */
    public int getChunkSeed(int chunkX, int chunkY, int chunkZ) {
        return mixSeed(baseSeed, chunkX, chunkY, chunkZ, 0);
    }

    /** Signed 64-bit chunk indices used by the 2D sampler. */
    public long[] getChunkCoordsLong(double worldX, double worldY) {
        return new long[] {
            floorCell(worldX / chunkSize),
            floorCell(worldY / chunkSize)
        };
    }

    /** Placement seed for the 2D chunk at these signed 64-bit indices. */
    public int getChunkSeed(long chunkX, long chunkY) {
        return mixSeed(baseSeed, chunkX, chunkY, 0, 0);
    }

    /** Signed 64-bit chunk indices used by the 3D sampler. */
    public long[] getChunkCoordsLong(double worldX, double worldY, double worldZ) {
        return new long[] {
            floorCell(worldX / chunkSize),
            floorCell(worldY / chunkSize),
            floorCell(worldZ / chunkSize)
        };
    }

    /** Placement seed for the 3D chunk at these signed 64-bit indices. */
    public int getChunkSeed(long chunkX, long chunkY, long chunkZ) {
        return mixSeed(baseSeed, chunkX, chunkY, chunkZ, 0);
    }

    /** Signed 64-bit chunk indices used by the 4D sampler. */
    public long[] getChunkCoordsLong(double worldX, double worldY, double worldZ, double worldW) {
        return new long[] {
            floorCell(worldX / chunkSize),
            floorCell(worldY / chunkSize),
            floorCell(worldZ / chunkSize),
            floorCell(worldW / chunkSize)
        };
    }

    /** Placement seed for the 4D chunk at these signed 64-bit indices. */
    public int getChunkSeed(long chunkX, long chunkY, long chunkZ, long chunkW) {
        return mixSeed(baseSeed, chunkX, chunkY, chunkZ, chunkW);
    }

    /**
     * Get the chunk size.
     *
     * @return Chunk size in world units
     */
    public double getChunkSize() {
        return chunkSize;
    }

    /**
     * Get the base seed.
     *
     * @return The base seed used for mixing
     */
    public int getBaseSeed() {
        return baseSeed;
    }

    /**
     * Get the underlying FastNoiseLite instance.
     *
     * @return The noise generator
     */
    public FastNoiseLite getNoise() {
        return noise;
    }

    private static int mixSeed(int seed, long x, long y, long z, long w) {
        long hash = mix64(seed + 0x9e3779b97f4a7c15L);
        hash = mix64(hash + x);
        hash = mix64(hash + y);
        hash = mix64(hash + z);
        return (int) mix64(hash + w);
    }

    // SplitMix64 finalizer. Mix every coordinate before reducing to a placement seed.
    private static long mix64(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
