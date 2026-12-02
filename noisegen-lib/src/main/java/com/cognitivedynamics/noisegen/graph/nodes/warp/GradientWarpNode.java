package com.cognitivedynamics.noisegen.graph.nodes.warp;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseTypes.DomainWarpType;
import com.cognitivedynamics.noisegen.NoiseTypes.RotationType3D;
import com.cognitivedynamics.noisegen.Vector2d;
import com.cognitivedynamics.noisegen.Vector3d;
import com.cognitivedynamics.noisegen.graph.NoiseNode;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * [EXT] Gradient domain warp node reproducing {@code FastNoiseLite.DomainWarp}.
 *
 * <p>The node warps the input coordinates exactly as a {@link FastNoiseLite} configured with
 * the same warp type, amplitude, frequency, fractal settings and 3D rotation would, then
 * evaluates its source at the warped position. For a facade {@code fnl} with seed {@code s}
 * whose warp settings match this node:
 * <pre>{@code
 * Vector2d p = new Vector2d(x, y);
 * fnl.DomainWarp(p);
 * double expected = source.evaluate2D(s, p.x, p.y);
 * double actual = warpNode.evaluate2D(s, x, y);   // bit-identical
 * }</pre>
 * The evaluation seed is used as the warp seed, so the same graph seed drives the warp and its
 * source, as with a single {@code FastNoiseLite}.
 *
 * <p>Notes that follow from matching the facade:
 * <ul>
 *   <li>Like upstream, every mode scales the amplitude by the fractal bounding
 *       {@code 1 / (1 + gain + gain^2 + ...)} over {@code octaves} terms. With the defaults
 *       (3 octaves, gain 0.5) a {@link Mode#Single} warp displaces by at most
 *       {@code amplitude / 1.75}.</li>
 *   <li>{@code lacunarity} and {@code gain} also drive the per-octave frequency and amplitude in
 *       {@link Mode#Progressive} and {@link Mode#Independent}.</li>
 *   <li>The rotation only affects 3D warping. 4D is not supported.</li>
 * </ul>
 *
 * <p>Implementation: the node holds private {@code FastNoiseLite} instances, one per seed in a
 * small cache indexed by the low bits of the seed. Each is configured once and never mutated
 * or exposed, so concurrent sampling is safe. Steady-state evaluation does not allocate: the
 * warp vector is a per-thread scratch object. A cache miss allocates one configured facade.
 *
 * <p>This class is immutable and thread-safe.
 */
public final class GradientWarpNode implements NoiseNode {

    /** How octaves of warp are combined, matching the facade's domain-warp fractal types. */
    public enum Mode {
        /** One warp evaluation; {@code FractalType.None} on the facade. */
        Single,
        /** Each octave warps the output of the previous one; {@code FractalType.DomainWarpProgressive}. */
        Progressive,
        /** Every octave warps the original position; {@code FractalType.DomainWarpIndependent}. */
        Independent
    }

    private static final int CACHE_SIZE = 16;

    private static final class Scratch {
        final Vector2d v2 = new Vector2d(0, 0);
        final Vector3d v3 = new Vector3d(0, 0, 0);
    }

    // Each thread reads the warped coordinates back before evaluating the source, so nested
    // warp nodes can share one scratch object per thread.
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private final NoiseNode source;
    private final DomainWarpType warpType;
    private final float amplitude;
    private final float frequency;
    private final Mode mode;
    private final int octaves;
    private final float lacunarity;
    private final float gain;
    private final RotationType3D rotation;
    private final AtomicReferenceArray<FastNoiseLite> cache = new AtomicReferenceArray<>(CACHE_SIZE);

    /**
     * Create a single-octave gradient warp with facade defaults for the fractal settings
     * (3 octaves, lacunarity 2, gain 0.5) and no 3D rotation.
     *
     * @param source The node evaluated at the warped position
     * @param warpType The warp algorithm
     * @param amplitude The warp amplitude ({@code SetDomainWarpAmp})
     * @param frequency The warp frequency ({@code SetFrequency})
     * @throws IllegalArgumentException if an argument is null or not finite
     */
    public GradientWarpNode(NoiseNode source, DomainWarpType warpType, float amplitude, float frequency) {
        this(source, warpType, amplitude, frequency, Mode.Single, 3, 2.0f, 0.5f, RotationType3D.None);
    }

    /**
     * Create a gradient warp node with every facade warp setting.
     *
     * @param source The node evaluated at the warped position
     * @param warpType The warp algorithm
     * @param amplitude The warp amplitude ({@code SetDomainWarpAmp})
     * @param frequency The warp frequency ({@code SetFrequency})
     * @param mode How octaves are combined
     * @param octaves Octave count ({@code SetFractalOctaves}); also sets the amplitude bounding
     * @param lacunarity Per-octave frequency multiplier ({@code SetFractalLacunarity})
     * @param gain Per-octave amplitude multiplier ({@code SetFractalGain})
     * @param rotation 3D domain rotation ({@code SetRotationType3D})
     * @throws IllegalArgumentException if an argument is null, a float is not finite, or
     *         {@code octaves < 1}
     */
    public GradientWarpNode(NoiseNode source, DomainWarpType warpType, float amplitude, float frequency,
                            Mode mode, int octaves, float lacunarity, float gain, RotationType3D rotation) {
        if (source == null || warpType == null || mode == null || rotation == null) {
            throw new IllegalArgumentException("Source, warp type, mode and rotation cannot be null");
        }
        requireFinite("Amplitude", amplitude);
        requireFinite("Frequency", frequency);
        requireFinite("Lacunarity", lacunarity);
        requireFinite("Gain", gain);
        if (octaves < 1) {
            throw new IllegalArgumentException("Octaves must be at least 1: " + octaves);
        }
        this.source = source;
        this.warpType = warpType;
        this.amplitude = amplitude;
        this.frequency = frequency;
        this.mode = mode;
        this.octaves = octaves;
        this.lacunarity = lacunarity;
        this.gain = gain;
        this.rotation = rotation;
    }

    private static void requireFinite(String name, float value) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite: " + value);
        }
    }

    /**
     * Create a copy of this node with different fractal settings.
     *
     * @param newMode How octaves are combined
     * @param newOctaves Octave count
     * @param newLacunarity Per-octave frequency multiplier
     * @param newGain Per-octave amplitude multiplier
     * @return A new GradientWarpNode
     */
    public GradientWarpNode withFractal(Mode newMode, int newOctaves, float newLacunarity, float newGain) {
        return new GradientWarpNode(source, warpType, amplitude, frequency,
            newMode, newOctaves, newLacunarity, newGain, rotation);
    }

    /**
     * Create a copy of this node with a different 3D rotation.
     *
     * @param newRotation The 3D domain rotation
     * @return A new GradientWarpNode
     */
    public GradientWarpNode withRotation(RotationType3D newRotation) {
        return new GradientWarpNode(source, warpType, amplitude, frequency,
            mode, octaves, lacunarity, gain, newRotation);
    }

    /** @return The node evaluated at the warped position */
    public NoiseNode getSource() {
        return source;
    }

    /** @return The warp algorithm */
    public DomainWarpType getWarpType() {
        return warpType;
    }

    /** @return The warp amplitude */
    public float getAmplitude() {
        return amplitude;
    }

    /** @return The warp frequency */
    public float getFrequency() {
        return frequency;
    }

    /** @return How octaves are combined */
    public Mode getMode() {
        return mode;
    }

    /** @return The octave count */
    public int getOctaves() {
        return octaves;
    }

    /** @return The per-octave frequency multiplier */
    public float getLacunarity() {
        return lacunarity;
    }

    /** @return The per-octave amplitude multiplier */
    public float getGain() {
        return gain;
    }

    /** @return The 3D domain rotation */
    public RotationType3D getRotation() {
        return rotation;
    }

    private FastNoiseLite warper(int seed) {
        int slot = seed & (CACHE_SIZE - 1);
        FastNoiseLite fnl = cache.get(slot);
        if (fnl == null || fnl.GetSeed() != seed) {
            fnl = configure(seed);
            cache.set(slot, fnl);
        }
        return fnl;
    }

    private FastNoiseLite configure(int seed) {
        FastNoiseLite fnl = new FastNoiseLite(seed);
        fnl.SetFrequency(frequency);
        fnl.SetDomainWarpType(FastNoiseLite.DomainWarpType.values()[warpType.ordinal()]);
        fnl.SetDomainWarpAmp(amplitude);
        fnl.SetFractalType(switch (mode) {
            case Single -> FastNoiseLite.FractalType.None;
            case Progressive -> FastNoiseLite.FractalType.DomainWarpProgressive;
            case Independent -> FastNoiseLite.FractalType.DomainWarpIndependent;
        });
        fnl.SetFractalOctaves(octaves);
        fnl.SetFractalLacunarity(lacunarity);
        fnl.SetFractalGain(gain);
        fnl.SetRotationType3D(FastNoiseLite.RotationType3D.values()[rotation.ordinal()]);
        return fnl;
    }

    @Override
    public double evaluate2D(int seed, double x, double y) {
        Vector2d p = SCRATCH.get().v2;
        p.x = x;
        p.y = y;
        warper(seed).DomainWarp(p);
        return source.evaluate2D(seed, p.x, p.y);
    }

    @Override
    public double evaluate3D(int seed, double x, double y, double z) {
        Vector3d p = SCRATCH.get().v3;
        p.x = x;
        p.y = y;
        p.z = z;
        warper(seed).DomainWarp(p);
        return source.evaluate3D(seed, p.x, p.y, p.z);
    }

    @Override
    public String getNodeType() {
        return "GradientWarp";
    }

    @Override
    public String toString() {
        return String.format("GradientWarpNode(%s, type=%s, amplitude=%.2f, frequency=%.4f, mode=%s, octaves=%d)",
            source.getNodeType(), warpType, amplitude, frequency, mode, octaves);
    }
}
