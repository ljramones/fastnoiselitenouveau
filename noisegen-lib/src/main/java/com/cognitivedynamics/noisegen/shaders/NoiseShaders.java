package com.cognitivedynamics.noisegen.shaders;

import com.cognitivedynamics.noisegen.FastNoiseLite;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * The Slang port of the {@link FastNoiseLite} facade, shipped as source for a GPU toolchain to compile.
 *
 * <p>{@link #slangSource()} returns the module {@value #MODULE_FILE_NAME}: OpenSimplex2, OpenSimplex2S, Perlin,
 * Value, ValueCubic and Cellular noise in 2D and 3D, the facade's frequency scaling and 3D rotations, the FBm,
 * Ridged, PingPong, Billow and HybridMulti fractals, and single, progressive and independent domain warp. Write it to
 * a directory on the compiler's include path and {@code #include "fastnoiselite.slang"}. The module uses only 32-bit
 * integers and floats, so it builds for SPIR-V and Metal.
 *
 * <p>The shader takes its settings as an {@code FnlSettings} struct of {@value #SETTINGS_WORDS} 32-bit words;
 * {@link #settingsWords(FastNoiseLite)} produces them from a configured facade. This library only provides the
 * source; compiling and dispatching it is the job of the engine's GPU layer.
 *
 * <p>Precision: on the same lattice-space coordinates the generators and fractals reproduce the Java ones bit for
 * bit (built without floating-point contraction). The shader turns world coordinates into lattice coordinates in
 * float where the facade uses double, so world-space results differ by up to about 2e-5 at default settings for
 * coordinates up to 1e3, about 4e-4 up to 1e4, and more beyond, growing with coordinate times frequency.
 */
public final class NoiseShaders {

    /** File name of the Slang module, the name to {@code #include} or {@code import}. */
    public static final String MODULE_FILE_NAME = "fastnoiselite.slang";

    /** File name of the example compute kernel, which includes {@value #MODULE_FILE_NAME}. */
    public static final String EXAMPLE_KERNEL_FILE_NAME = "noise_fill_2d.slang";

    /** Number of 32-bit words in the shader's {@code FnlSettings} struct (64 bytes). */
    public static final int SETTINGS_WORDS = 16;

    private NoiseShaders() {
    }

    /**
     * Returns the source of the Slang module {@value #MODULE_FILE_NAME}.
     *
     * @return the module source, UTF-8 decoded
     * @throws UncheckedIOException if the resource cannot be read
     */
    public static String slangSource() {
        return resource(MODULE_FILE_NAME);
    }

    /**
     * Returns the source of the example kernel {@value #EXAMPLE_KERNEL_FILE_NAME}: entry point {@code noise_fill_2d},
     * which fills a row-major grid with {@code fnlGetNoise2D}. It follows the DynamisGPU kernel ABI (output buffer in
     * slot 0, then a 22-word push-constant block whose first {@value #SETTINGS_WORDS} words are the settings; local
     * size 64) and includes {@value #MODULE_FILE_NAME}, so write both files to the same directory.
     *
     * @return the kernel source, UTF-8 decoded
     * @throws UncheckedIOException if the resource cannot be read
     */
    public static String exampleKernelSource() {
        return resource(EXAMPLE_KERNEL_FILE_NAME);
    }

    private static String resource(String name) {
        // Class.getResourceAsStream reads a resource of this class's own module, which JPMS encapsulation allows.
        try (InputStream in = NoiseShaders.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new UncheckedIOException(new IOException("missing resource " + name));
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the shader settings equivalent to {@code noise}'s current settings: the {@value #SETTINGS_WORDS} words
     * of {@code FnlSettings} in field order. Enum settings are their ordinals; float settings are their
     * {@link Float#floatToRawIntBits raw bits}; the last word is padding (0). Write them little-endian to fill the
     * struct in a buffer or push-constant block.
     *
     * @param noise the configured facade
     * @return a new array of {@value #SETTINGS_WORDS} words
     */
    public static int[] settingsWords(FastNoiseLite noise) {
        return new int[] {
            noise.GetSeed(),
            Float.floatToRawIntBits(noise.GetFrequency()),
            noise.GetNoiseType().ordinal(),
            noise.GetRotationType3D().ordinal(),
            noise.GetFractalType().ordinal(),
            noise.GetFractalOctaves(),
            Float.floatToRawIntBits(noise.GetFractalLacunarity()),
            Float.floatToRawIntBits(noise.GetFractalGain()),
            Float.floatToRawIntBits(noise.GetFractalWeightedStrength()),
            Float.floatToRawIntBits(noise.GetFractalPingPongStrength()),
            noise.GetCellularDistanceFunction().ordinal(),
            noise.GetCellularReturnType().ordinal(),
            Float.floatToRawIntBits(noise.GetCellularJitter()),
            noise.GetDomainWarpType().ordinal(),
            Float.floatToRawIntBits(noise.GetDomainWarpAmp()),
            0
        };
    }
}
