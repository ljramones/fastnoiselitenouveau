package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.DomainWarpType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;

/**
 * [EXT] Immutable snapshot of every {@link FastNoiseLite} setting.
 *
 * <p>A settings value can be captured from a facade, applied to one, turned into a new
 * configured facade, copied with one setting changed, and serialized with
 * {@code com.cognitivedynamics.noisegen.io.NoiseJson}:
 * <pre>{@code
 * NoiseSettings terrain = NoiseSettings.defaults()
 *     .withSeed(42)
 *     .withFrequency(0.005f)
 *     .withFractalType(FastNoiseLite.FractalType.FBm)
 *     .withFractalOctaves(5);
 *
 * FastNoiseLite noise = terrain.toNoise();
 * NoiseSettings same = NoiseSettings.from(noise);   // equals(terrain)
 * }</pre>
 *
 * <p>Validation mirrors the facade's setters: the frequency, lacunarity and gain must be
 * finite and the octave count at least 1; the other floats accept any value, as the facade
 * does. Enum components must not be null. Equality compares floats as {@link Float#equals}
 * does, so {@code NaN} equals {@code NaN} and {@code 0.0f} differs from {@code -0.0f}.
 *
 * @param seed seed for all noise types ({@code SetSeed})
 * @param frequency frequency for all noise types ({@code SetFrequency}); must be finite
 * @param noiseType noise algorithm ({@code SetNoiseType})
 * @param rotationType3D domain rotation for 3D noise and 3D warp ({@code SetRotationType3D})
 * @param fractalType octave combination method ({@code SetFractalType})
 * @param fractalOctaves octave count ({@code SetFractalOctaves}); at least 1
 * @param fractalLacunarity per-octave frequency multiplier ({@code SetFractalLacunarity}); finite
 * @param fractalGain per-octave amplitude multiplier ({@code SetFractalGain}); finite
 * @param fractalWeightedStrength octave weighting ({@code SetFractalWeightedStrength})
 * @param fractalPingPongStrength ping-pong strength ({@code SetFractalPingPongStrength})
 * @param cellularDistanceFunction cellular distance function ({@code SetCellularDistanceFunction})
 * @param cellularReturnType cellular return type ({@code SetCellularReturnType})
 * @param cellularJitter cellular jitter ({@code SetCellularJitter})
 * @param domainWarpType warp algorithm ({@code SetDomainWarpType})
 * @param domainWarpAmp warp amplitude ({@code SetDomainWarpAmp})
 */
public record NoiseSettings(
        int seed,
        float frequency,
        NoiseType noiseType,
        RotationType3D rotationType3D,
        FractalType fractalType,
        int fractalOctaves,
        float fractalLacunarity,
        float fractalGain,
        float fractalWeightedStrength,
        float fractalPingPongStrength,
        CellularDistanceFunction cellularDistanceFunction,
        CellularReturnType cellularReturnType,
        float cellularJitter,
        DomainWarpType domainWarpType,
        float domainWarpAmp) {

    private static final NoiseSettings DEFAULTS = new NoiseSettings(
            1337, 0.01f, NoiseType.OpenSimplex2, RotationType3D.None,
            FractalType.None, 3, 2.0f, 0.5f, 0.0f, 2.0f,
            CellularDistanceFunction.EuclideanSq, CellularReturnType.Distance, 1.0f,
            DomainWarpType.OpenSimplex2, 1.0f);

    /**
     * Validates every component.
     *
     * @throws IllegalArgumentException if an enum component is null, the frequency, lacunarity
     *         or gain is not finite, or the octave count is below 1
     */
    public NoiseSettings {
        requireNonNull(noiseType, "noiseType");
        requireNonNull(rotationType3D, "rotationType3D");
        requireNonNull(fractalType, "fractalType");
        requireNonNull(cellularDistanceFunction, "cellularDistanceFunction");
        requireNonNull(cellularReturnType, "cellularReturnType");
        requireNonNull(domainWarpType, "domainWarpType");
        // Same checks and messages as NoiseConfig's setters.
        if (!Float.isFinite(frequency)) throw new IllegalArgumentException("Invalid frequency: " + frequency);
        if (fractalOctaves < 1) throw new IllegalArgumentException("Invalid octaves: " + fractalOctaves);
        if (!Float.isFinite(fractalLacunarity)) {
            throw new IllegalArgumentException("Invalid lacunarity: " + fractalLacunarity);
        }
        if (!Float.isFinite(fractalGain)) throw new IllegalArgumentException("Invalid gain: " + fractalGain);
    }

    private static void requireNonNull(Object value, String name) {
        if (value == null) throw new IllegalArgumentException(name + " cannot be null");
    }

    /**
     * The settings of a newly constructed {@code new FastNoiseLite()}.
     *
     * @return the default settings
     */
    public static NoiseSettings defaults() {
        return DEFAULTS;
    }

    /**
     * Capture the current settings of a facade.
     *
     * @param noise the facade to read; it is not modified
     * @return a snapshot of every setting
     * @throws IllegalArgumentException if {@code noise} is null
     */
    public static NoiseSettings from(FastNoiseLite noise) {
        requireNonNull(noise, "noise");
        return new NoiseSettings(
                noise.GetSeed(),
                noise.GetFrequency(),
                noise.GetNoiseType(),
                noise.GetRotationType3D(),
                noise.GetFractalType(),
                noise.GetFractalOctaves(),
                noise.GetFractalLacunarity(),
                noise.GetFractalGain(),
                noise.GetFractalWeightedStrength(),
                noise.GetFractalPingPongStrength(),
                noise.GetCellularDistanceFunction(),
                noise.GetCellularReturnType(),
                noise.GetCellularJitter(),
                noise.GetDomainWarpType(),
                noise.GetDomainWarpAmp());
    }

    /**
     * Create a new facade configured with these settings.
     *
     * @return a new, independent {@code FastNoiseLite}
     */
    public FastNoiseLite toNoise() {
        FastNoiseLite noise = new FastNoiseLite();
        applyTo(noise);
        return noise;
    }

    /**
     * Apply every setting to an existing facade, replacing its configuration.
     *
     * <p>Like any configuration change, this must not run while other threads sample
     * {@code noise}.
     *
     * @param noise the facade to configure
     * @throws IllegalArgumentException if {@code noise} is null
     */
    public void applyTo(FastNoiseLite noise) {
        requireNonNull(noise, "noise");
        noise.SetSeed(seed);
        noise.SetFrequency(frequency);
        noise.SetNoiseType(noiseType);
        noise.SetRotationType3D(rotationType3D);
        noise.SetFractalType(fractalType);
        noise.SetFractalOctaves(fractalOctaves);
        noise.SetFractalLacunarity(fractalLacunarity);
        noise.SetFractalGain(fractalGain);
        noise.SetFractalWeightedStrength(fractalWeightedStrength);
        noise.SetFractalPingPongStrength(fractalPingPongStrength);
        noise.SetCellularDistanceFunction(cellularDistanceFunction);
        noise.SetCellularReturnType(cellularReturnType);
        noise.SetCellularJitter(cellularJitter);
        noise.SetDomainWarpType(domainWarpType);
        noise.SetDomainWarpAmp(domainWarpAmp);
    }

    /**
     * @param value the new seed
     * @return a copy with the seed replaced
     */
    public NoiseSettings withSeed(int value) {
        return new NoiseSettings(value, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new frequency; must be finite
     * @return a copy with the frequency replaced
     */
    public NoiseSettings withFrequency(float value) {
        return new NoiseSettings(seed, value, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new noise type
     * @return a copy with the noise type replaced
     */
    public NoiseSettings withNoiseType(NoiseType value) {
        return new NoiseSettings(seed, frequency, value, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new 3D rotation type
     * @return a copy with the rotation type replaced
     */
    public NoiseSettings withRotationType3D(RotationType3D value) {
        return new NoiseSettings(seed, frequency, noiseType, value, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new fractal type
     * @return a copy with the fractal type replaced
     */
    public NoiseSettings withFractalType(FractalType value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, value,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new octave count; at least 1
     * @return a copy with the octave count replaced
     */
    public NoiseSettings withFractalOctaves(int value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                value, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new lacunarity; must be finite
     * @return a copy with the lacunarity replaced
     */
    public NoiseSettings withFractalLacunarity(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, value, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new gain; must be finite
     * @return a copy with the gain replaced
     */
    public NoiseSettings withFractalGain(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, value, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new weighted strength
     * @return a copy with the weighted strength replaced
     */
    public NoiseSettings withFractalWeightedStrength(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, value, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new ping-pong strength
     * @return a copy with the ping-pong strength replaced
     */
    public NoiseSettings withFractalPingPongStrength(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, value,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new cellular distance function
     * @return a copy with the distance function replaced
     */
    public NoiseSettings withCellularDistanceFunction(CellularDistanceFunction value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                value, cellularReturnType, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new cellular return type
     * @return a copy with the return type replaced
     */
    public NoiseSettings withCellularReturnType(CellularReturnType value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, value, cellularJitter, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new cellular jitter
     * @return a copy with the jitter replaced
     */
    public NoiseSettings withCellularJitter(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, value, domainWarpType, domainWarpAmp);
    }

    /**
     * @param value the new domain warp type
     * @return a copy with the warp type replaced
     */
    public NoiseSettings withDomainWarpType(DomainWarpType value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, value, domainWarpAmp);
    }

    /**
     * @param value the new domain warp amplitude
     * @return a copy with the warp amplitude replaced
     */
    public NoiseSettings withDomainWarpAmp(float value) {
        return new NoiseSettings(seed, frequency, noiseType, rotationType3D, fractalType,
                fractalOctaves, fractalLacunarity, fractalGain, fractalWeightedStrength, fractalPingPongStrength,
                cellularDistanceFunction, cellularReturnType, cellularJitter, domainWarpType, value);
    }
}
