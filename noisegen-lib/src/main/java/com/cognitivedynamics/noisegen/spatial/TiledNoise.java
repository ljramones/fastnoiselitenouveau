package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;

/**
 * Seamlessly tileable noise generator.
 *
 * <p>Creates noise that tiles perfectly at specified intervals, useful for:
 * <ul>
 *   <li>Texture generation that wraps seamlessly</li>
 *   <li>Infinite scrolling backgrounds</li>
 *   <li>Procedural patterns that repeat</li>
 *   <li>Spherical/cylindrical mapping without seams</li>
 * </ul>
 *
 * <p>Uses the "sample on a torus" technique: maps 2D coordinates to a 4D torus
 * where the edges naturally connect. For 3D, uses 6D sampling (more expensive).
 *
 * <h2>Usage Example:</h2>
 * <pre>{@code
 * FastNoiseLite baseNoise = new FastNoiseLite(1337);
 * baseNoise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
 * baseNoise.SetFractalType(FastNoiseLite.FractalType.FBm);
 * baseNoise.SetFractalOctaves(4);
 *
 * // Create 256x256 tileable noise
 * TiledNoise tiled = new TiledNoise(baseNoise, 256, 256);
 *
 * // Sample - edges will match perfectly
 * float v1 = tiled.getNoise(0, 128);      // Left edge
 * float v2 = tiled.getNoise(256, 128);    // Right edge (same as left)
 * // v1 == v2 (seamless!)
 * }</pre>
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public class TiledNoise {

    private final FastNoiseLite noise;
    private final float tileWidth;
    private final float tileHeight;
    private final float tileDepth;
    private final float radiusX;
    private final float radiusY;
    private final float radiusZ;

    private static final float TWO_PI = (float) (2.0 * Math.PI);

    /**
     * Create 2D tileable noise with square tiles.
     *
     * @param noise The base FastNoiseLite instance
     * @param tileSize Size of the tile (width and height)
     */
    public TiledNoise(FastNoiseLite noise, float tileSize) {
        this(noise, tileSize, tileSize, 0);
    }

    /**
     * Create 2D tileable noise with rectangular tiles.
     *
     * @param noise The base FastNoiseLite instance
     * @param tileWidth Width of the tile
     * @param tileHeight Height of the tile
     */
    public TiledNoise(FastNoiseLite noise, float tileWidth, float tileHeight) {
        this(noise, tileWidth, tileHeight, 0);
    }

    /**
     * Create 3D tileable noise.
     *
     * @param noise The base FastNoiseLite instance
     * @param tileWidth Width of the tile (X)
     * @param tileHeight Height of the tile (Y)
     * @param tileDepth Depth of the tile (Z), use 0 for 2D-only
     */
    public TiledNoise(FastNoiseLite noise, float tileWidth, float tileHeight, float tileDepth) {
        if (!(tileWidth > 0 && Float.isFinite(tileWidth) && tileHeight > 0 && Float.isFinite(tileHeight)
                && tileDepth >= 0 && Float.isFinite(tileDepth))) {
            throw new IllegalArgumentException("Tile widths must be positive and finite, and depth finite and nonnegative");
        }
        this.noise = noise;
        this.tileWidth = tileWidth;
        this.tileHeight = tileHeight;
        this.tileDepth = tileDepth;

        // Calculate torus radii based on tile dimensions
        // Larger tiles need larger radii to maintain detail
        this.radiusX = tileWidth / TWO_PI;
        this.radiusY = tileHeight / TWO_PI;
        this.radiusZ = tileDepth > 0 ? tileDepth / TWO_PI : 0;
    }

    /**
     * Get seamlessly tileable 2D noise.
     *
     * <p>Maps 2D coordinates to a 4D torus, ensuring edges connect perfectly.
     *
     * @param x X coordinate (0 to tileWidth tiles seamlessly)
     * @param y Y coordinate (0 to tileHeight tiles seamlessly)
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(float x, float y) {
        return getNoise((double) x, y);
    }

    /** Sample a periodic field with double-precision world coordinates. */
    public float getNoise(double x, double y) {
        return getNoise(x, y, 0f, 0f);
    }

    /**
     * Get seamlessly tileable 3D noise.
     *
     * <p>Note: All three periodic coordinates jointly determine a point on a torus in 4D.
     *
     * @param x X coordinate (0 to tileWidth tiles seamlessly)
     * @param y Y coordinate (0 to tileHeight tiles seamlessly)
     * @param z Z coordinate (0 to tileDepth tiles seamlessly)
     * @return Noise value in range [-1, 1]
     */
    public float getNoise(float x, float y, float z) {
        return getNoise((double) x, y, z);
    }

    /** Sample a periodic field with double-precision world coordinates. */
    public float getNoise(double x, double y, double z) {
        if (tileDepth <= 0) {
            // Fall back to 2D tiling with Z as non-tiled dimension
            return getNoise(x, y, z, 0);
        }

        // Circle around the XY torus in its two independent radial directions.
        double ax = angle(x, tileWidth);
        double ay = angle(y, tileHeight);
        double az = angle(z, tileDepth);
        double rx = radiusX + radiusZ * (1 + StrictMath.cos(az));
        double ry = radiusY + radiusZ * (1 + StrictMath.sin(az));
        return noise.getNoiseWithSeed(noise.GetSeed(), rx * StrictMath.cos(ax), rx * StrictMath.sin(ax),
                ry * StrictMath.cos(ay), ry * StrictMath.sin(ay));
    }

    /**
     * Get 2D tileable noise with a non-tiling Z dimension.
     * Useful for animated 2D textures where time doesn't need to loop.
     *
     * @param x X coordinate (tiles)
     * @param y Y coordinate (tiles)
     * @param z Z coordinate (does not tile)
     * @return Noise value in range [-1, 1]
     */
    public float getNoise2DWithZ(float x, float y, float z) {
        return getNoise(x, y, z, 0f);
    }

    private static double angle(double coordinate, double period) {
        return (coordinate % period) * (2 * Math.PI / period);
    }

    /** Sample a tileable XY plane at the supplied depth and time offsets. */
    public float getNoise(float x, float y, float z, float w) {
        return getNoise((double) x, y, z, w);
    }

    /** Sample a periodic XY plane with double-precision depth and time offsets. */
    public float getNoise(double x, double y, double z, double w) {
        double angleX = angle(x, tileWidth);
        double angleY = angle(y, tileHeight);

        // Translate the XY torus through the last two dimensions.
        double nx = radiusX * StrictMath.cos(angleX);
        double ny = radiusX * StrictMath.sin(angleX);
        double nz = radiusY * StrictMath.cos(angleY) + z;
        double nw = radiusY * StrictMath.sin(angleY) + w;

        return noise.getNoiseWithSeed(noise.GetSeed(), nx, ny, nz, nw);
    }

    /**
     * Get tileable noise with normalized coordinates.
     * Input should be in range [0, 1] for one tile.
     *
     * @param u U coordinate (0 to 1)
     * @param v V coordinate (0 to 1)
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseNormalized(float u, float v) {
        return getNoise(u * tileWidth, v * tileHeight);
    }

    /**
     * Get 3D tileable noise with normalized coordinates.
     *
     * @param u U coordinate (0 to 1)
     * @param v V coordinate (0 to 1)
     * @param w W coordinate (0 to 1)
     * @return Noise value in range [-1, 1]
     */
    public float getNoiseNormalized(float u, float v, float w) {
        return getNoise(u * tileWidth, v * tileHeight, w * tileDepth);
    }

    /**
     * Generate a complete 2D tile as an array.
     *
     * @param width Width of the output array
     * @param height Height of the output array
     * @return 2D array of noise values in range [-1, 1]
     */
    public float[][] generateTile(int width, int height) {
        float[][] tile = new float[width][height];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                tile[x][y] = getNoise(x * scaleX, y * scaleY);
            }
        }

        return tile;
    }

    /**
     * Generate a complete 2D tile as a 1D array (row-major order).
     *
     * @param width Width of the output
     * @param height Height of the output
     * @return 1D array of noise values in range [-1, 1]
     */
    public float[] generateTileFlat(int width, int height) {
        float[] tile = new float[width * height];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                tile[index++] = getNoise(x * scaleX, y * scaleY);
            }
        }

        return tile;
    }

    /**
     * Get tile width.
     */
    public float getTileWidth() {
        return tileWidth;
    }

    /**
     * Get tile height.
     */
    public float getTileHeight() {
        return tileHeight;
    }

    /**
     * Get tile depth.
     */
    public float getTileDepth() {
        return tileDepth;
    }

    /**
     * Check if 3D tiling is enabled.
     */
    public boolean is3DTiling() {
        return tileDepth > 0;
    }

    /**
     * Get the underlying FastNoiseLite instance.
     */
    public FastNoiseLite getNoise() {
        return noise;
    }

    // ========================================================================
    // Seamless Image Generation (Godot-style convenience methods)
    // ========================================================================

    /**
     * Generate a seamless grayscale image.
     *
     * <p>Similar to Godot's {@code get_seamless_image()} - returns image data
     * ready for texture creation.
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @return Grayscale pixel data (width * height bytes, values 0-255)
     */
    public byte[] getSeamlessImage(int width, int height) {
        byte[] pixels = new byte[width * height];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float value = getNoise(x * scaleX, y * scaleY);
                // Map from [-1, 1] to [0, 255]
                int gray = (int) ((value + 1.0f) * 0.5f * 255.0f);
                pixels[index++] = (byte) Math.max(0, Math.min(255, gray));
            }
        }

        return pixels;
    }

    /**
     * Generate a seamless RGBA image.
     *
     * <p>Returns 4 bytes per pixel (R, G, B, A) with noise mapped to grayscale
     * and full opacity.
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @return RGBA pixel data (width * height * 4 bytes)
     */
    public byte[] getSeamlessImageRGBA(int width, int height) {
        byte[] pixels = new byte[width * height * 4];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float value = getNoise(x * scaleX, y * scaleY);
                int gray = (int) ((value + 1.0f) * 0.5f * 255.0f);
                gray = Math.max(0, Math.min(255, gray));

                pixels[index++] = (byte) gray;  // R
                pixels[index++] = (byte) gray;  // G
                pixels[index++] = (byte) gray;  // B
                pixels[index++] = (byte) 255;   // A (fully opaque)
            }
        }

        return pixels;
    }

    /**
     * Generate a seamless image with custom value mapping.
     *
     * <p>Allows custom transformation of noise values before conversion to pixels.
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @param mapper Function to map noise value [-1,1] to byte [0,255]
     * @return Grayscale pixel data (width * height bytes)
     */
    public byte[] getSeamlessImage(int width, int height, NoiseToByteMapper mapper) {
        byte[] pixels = new byte[width * height];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float value = getNoise(x * scaleX, y * scaleY);
                pixels[index++] = mapper.map(value);
            }
        }

        return pixels;
    }

    /**
     * Generate a seamless RGB image with custom color mapping.
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @param mapper Function to map noise value [-1,1] to RGB values
     * @return RGB pixel data (width * height * 3 bytes)
     */
    public byte[] getSeamlessImageRGB(int width, int height, NoiseToRGBMapper mapper) {
        byte[] pixels = new byte[width * height * 3];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float value = getNoise(x * scaleX, y * scaleY);
                byte[] rgb = mapper.map(value);
                pixels[index++] = rgb[0];  // R
                pixels[index++] = rgb[1];  // G
                pixels[index++] = rgb[2];  // B
            }
        }

        return pixels;
    }

    /**
     * Generate a seamless 3D texture slice.
     *
     * <p>Generates a 2D slice of seamlessly tiling 3D noise at a given Z depth.
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @param z Z coordinate for the slice
     * @return Grayscale pixel data (width * height bytes)
     */
    public byte[] getSeamlessImage3DSlice(int width, int height, float z) {
        byte[] pixels = new byte[width * height];
        float scaleX = tileWidth / width;
        float scaleY = tileHeight / height;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float value = getNoise(x * scaleX, y * scaleY, z);
                int gray = (int) ((value + 1.0f) * 0.5f * 255.0f);
                pixels[index++] = (byte) Math.max(0, Math.min(255, gray));
            }
        }

        return pixels;
    }

    /**
     * Generate seamless image as float array (for further processing).
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @return Float array with noise values in range [-1, 1]
     */
    public float[] getSeamlessImageFloat(int width, int height) {
        return generateTileFlat(width, height);
    }

    /**
     * Generate seamless image with normalized float values [0, 1].
     *
     * @param width Image width in pixels
     * @param height Image height in pixels
     * @return Float array with noise values in range [0, 1]
     */
    public float[] getSeamlessImageFloatNormalized(int width, int height) {
        float[] raw = generateTileFlat(width, height);
        for (int i = 0; i < raw.length; i++) {
            raw[i] = (raw[i] + 1.0f) * 0.5f;
        }
        return raw;
    }

    // ========================================================================
    // Functional Interfaces for Custom Mapping
    // ========================================================================

    /**
     * Maps a noise value to a single byte (grayscale).
     */
    @FunctionalInterface
    public interface NoiseToByteMapper {
        /**
         * Map noise value to byte.
         * @param noiseValue Noise value in range [-1, 1]
         * @return Byte value [0, 255] (returned as byte)
         */
        byte map(float noiseValue);
    }

    /**
     * Maps a noise value to RGB bytes.
     */
    @FunctionalInterface
    public interface NoiseToRGBMapper {
        /**
         * Map noise value to RGB.
         * @param noiseValue Noise value in range [-1, 1]
         * @return Array of 3 bytes [R, G, B]
         */
        byte[] map(float noiseValue);
    }

    // ========================================================================
    // Built-in Mappers
    // ========================================================================

    /**
     * Standard grayscale mapper: [-1,1] → [0,255].
     */
    public static final NoiseToByteMapper GRAYSCALE = value -> {
        int gray = (int) ((value + 1.0f) * 0.5f * 255.0f);
        return (byte) Math.max(0, Math.min(255, gray));
    };

    /**
     * Inverted grayscale mapper: [-1,1] → [255,0].
     */
    public static final NoiseToByteMapper GRAYSCALE_INVERTED = value -> {
        int gray = (int) ((1.0f - value) * 0.5f * 255.0f);
        return (byte) Math.max(0, Math.min(255, gray));
    };

    /**
     * High contrast mapper with adjustable threshold.
     */
    public static NoiseToByteMapper threshold(float threshold) {
        return value -> (byte) (value > threshold ? 255 : 0);
    }

    /**
     * Terrain color gradient mapper (blue → green → brown → white).
     */
    public static final NoiseToRGBMapper TERRAIN_GRADIENT = value -> {
        // Normalize to [0, 1]
        float t = (value + 1.0f) * 0.5f;

        byte r, g, b;
        if (t < 0.3f) {
            // Deep water to shallow water (dark blue to light blue)
            float lt = t / 0.3f;
            r = (byte) (int) (30 + lt * 50);
            g = (byte) (int) (60 + lt * 100);
            b = (byte) (int) (150 + lt * 50);
        } else if (t < 0.5f) {
            // Beach/lowland (tan to green)
            float lt = (t - 0.3f) / 0.2f;
            r = (byte) (int) (80 - lt * 40);
            g = (byte) (int) (160 + lt * 40);
            b = (byte) (int) (80 - lt * 30);
        } else if (t < 0.7f) {
            // Hills (green to brown)
            float lt = (t - 0.5f) / 0.2f;
            r = (byte) (int) (40 + lt * 100);
            g = (byte) (int) (200 - lt * 100);
            b = (byte) (int) (50 - lt * 20);
        } else if (t < 0.85f) {
            // Mountains (brown to gray)
            float lt = (t - 0.7f) / 0.15f;
            r = (byte) (int) (140 - lt * 20);
            g = (byte) (int) (100 + lt * 20);
            b = (byte) (int) (30 + lt * 70);
        } else {
            // Snow caps (gray to white)
            float lt = (t - 0.85f) / 0.15f;
            r = (byte) (int) (120 + lt * 135);
            g = (byte) (int) (120 + lt * 135);
            b = (byte) (int) (100 + lt * 155);
        }

        return new byte[]{r, g, b};
    };

    /**
     * Heat map gradient (blue → cyan → green → yellow → red).
     */
    public static final NoiseToRGBMapper HEAT_GRADIENT = value -> {
        float t = (value + 1.0f) * 0.5f;
        byte r, g, b;

        if (t < 0.25f) {
            float lt = t / 0.25f;
            r = 0;
            g = (byte) (int) (lt * 255);
            b = (byte) 255;
        } else if (t < 0.5f) {
            float lt = (t - 0.25f) / 0.25f;
            r = 0;
            g = (byte) 255;
            b = (byte) (int) ((1 - lt) * 255);
        } else if (t < 0.75f) {
            float lt = (t - 0.5f) / 0.25f;
            r = (byte) (int) (lt * 255);
            g = (byte) 255;
            b = 0;
        } else {
            float lt = (t - 0.75f) / 0.25f;
            r = (byte) 255;
            g = (byte) (int) ((1 - lt) * 255);
            b = 0;
        }

        return new byte[]{r, g, b};
    };
}
