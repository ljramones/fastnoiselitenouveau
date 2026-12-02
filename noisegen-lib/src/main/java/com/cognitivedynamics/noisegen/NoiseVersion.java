package com.cognitivedynamics.noisegen;

/**
 * [EXT] Identifies the version of the library's seeded output.
 *
 * <p>{@link #ALGORITHM_VERSION} changes whenever any seeded output of any public sampling API
 * changes, for any settings, seed or coordinates. That covers {@link FastNoiseLite} in every
 * dimension, domain warp, fractal, transform, spatial, wavelet, graph and derivative values, and
 * {@link NoiseSeeds}. It does not change for releases that only add API, fix bugs that never
 * produced a value, or improve performance without changing a single output bit.
 *
 * <p>Store it next to anything you generate and persist, and compare it when loading:
 * <pre>{@code
 * save.putInt("noiseAlgorithmVersion", NoiseVersion.ALGORITHM_VERSION);
 * ...
 * if (save.getInt("noiseAlgorithmVersion") != NoiseVersion.ALGORITHM_VERSION) {
 *     // Terrain regenerated from the stored seed would differ from what was saved:
 *     // keep the stored data, migrate it, or pin the older library release.
 * }
 * }</pre>
 *
 * <p>The guarantee that goes with it is described in {@code docs/COMPATIBILITY.md}: the same
 * settings, seed, coordinates and {@code ALGORITHM_VERSION} give bit-identical output on every
 * JDK 25+ platform.
 *
 * <p><b>Extension:</b> This class is not part of the original FastNoiseLite library.
 */
public final class NoiseVersion {

    /**
     * The current output version. It starts at 1 and increases by one whenever any seeded
     * output changes. A patch release never changes it.
     *
     * <p>The value is computed at class initialization rather than written as a compile-time
     * constant, so javac cannot copy it into client class files: code compiled against one
     * release always reads the version of the library actually on its runtime path.
     */
    public static final int ALGORITHM_VERSION = runtimeValue(2);

    private NoiseVersion() {
    }

    private static int runtimeValue(int value) {
        return value;
    }
}
