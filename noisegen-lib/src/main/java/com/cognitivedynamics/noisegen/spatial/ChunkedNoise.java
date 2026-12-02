package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;

import static com.cognitivedynamics.noisegen.NoiseUtils.floorCell;
import static com.cognitivedynamics.noisegen.NoiseUtils.foldCoordinate;

/**
 * Chunked noise wrapper for infinite worlds without float precision issues.
 *
 * <p>Automatically divides world space into chunks, using local coordinates
 * within each chunk combined with chunk-based seed mixing. This avoids
 * float precision degradation far from the origin.
 *
 * <p>Without chunking, float precision degrades around 100,000+ units from origin.
 * With chunking, you can have coordinates in the billions with consistent quality.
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

    // Prime numbers for seed mixing (different from noise primes to avoid correlation)
    private static final int PRIME_X = 73856093;
    private static final int PRIME_Y = 19349663;
    private static final int PRIME_Z = 83492791;
    private static final int PRIME_W = 39916801;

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
        // Calculate chunk coordinates
        long chunkX = floorCell(worldX / chunkSize);
        long chunkY = floorCell(worldY / chunkSize);

        // Calculate local coordinates within chunk
        float localX = (float) (worldX - (chunkX * chunkSize));
        float localY = (float) (worldY - (chunkY * chunkSize));

        // Mix seed with chunk coordinates
        int chunkSeed = getChunkSeed(chunkX, chunkY);
        return noise.getNoiseWithSeed(chunkSeed, localX, localY);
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
        long chunkX = floorCell(worldX / chunkSize);
        long chunkY = floorCell(worldY / chunkSize);
        long chunkZ = floorCell(worldZ / chunkSize);

        float localX = (float) (worldX - (chunkX * chunkSize));
        float localY = (float) (worldY - (chunkY * chunkSize));
        float localZ = (float) (worldZ - (chunkZ * chunkSize));

        int chunkSeed = getChunkSeed(chunkX, chunkY, chunkZ);
        return noise.getNoiseWithSeed(chunkSeed, localX, localY, localZ);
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
        long chunkX = floorCell(worldX / chunkSize);
        long chunkY = floorCell(worldY / chunkSize);
        long chunkZ = floorCell(worldZ / chunkSize);
        long chunkW = floorCell(worldW / chunkSize);

        float localX = (float) (worldX - (chunkX * chunkSize));
        float localY = (float) (worldY - (chunkY * chunkSize));
        float localZ = (float) (worldZ - (chunkZ * chunkSize));
        float localW = (float) (worldW - (chunkW * chunkSize));

        int chunkSeed = getChunkSeed(chunkX, chunkY, chunkZ, chunkW);
        return noise.getNoiseWithSeed(chunkSeed, localX, localY, localZ, localW);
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
     * Get the seed that would be used for a specific chunk.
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
     * Get the seed that would be used for a specific 3D chunk.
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

    /** Seed used by the 2D sampler for these signed 64-bit chunk indices. */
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

    /** Seed used by the 3D sampler for these signed 64-bit chunk indices. */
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

    /** Seed used by the 4D sampler for these signed 64-bit chunk indices. */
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

    /**
     * Mix seed with chunk coordinates using prime multiplication.
     * This ensures different chunks have uncorrelated noise patterns.
     */
    private static int mixSeed(int seed, long chunkX, long chunkY, long chunkZ, long chunkW) {
        int hash = seed;
        hash ^= foldCoordinate(chunkX) * PRIME_X;
        hash ^= foldCoordinate(chunkY) * PRIME_Y;
        hash ^= foldCoordinate(chunkZ) * PRIME_Z;
        hash ^= foldCoordinate(chunkW) * PRIME_W;
        // Additional mixing for better distribution
        hash = ((hash >> 16) ^ hash) * 0x45d9f3b;
        hash = ((hash >> 16) ^ hash) * 0x45d9f3b;
        hash = (hash >> 16) ^ hash;
        return hash;
    }
}
