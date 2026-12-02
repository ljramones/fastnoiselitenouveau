package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.DomainWarpType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Random;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("NoiseSettings")
class NoiseSettingsTest {

    /** A settings value with every component away from its default. */
    private static final NoiseSettings CUSTOM = new NoiseSettings(
            -77, 0.0371f, NoiseType.Cellular, RotationType3D.ImproveXZPlanes,
            FractalType.PingPong, 5, 1.83f, 0.47f, 0.35f, 2.75f,
            CellularDistanceFunction.Hybrid, CellularReturnType.Distance2Div, 0.81f,
            DomainWarpType.BasicGrid, 42.5f);

    private static NoiseSettings random(Random r) {
        return new NoiseSettings(
                r.nextInt(),
                (float) (r.nextDouble() * 0.2),
                NoiseType.values()[r.nextInt(NoiseType.values().length)],
                RotationType3D.values()[r.nextInt(RotationType3D.values().length)],
                FractalType.values()[r.nextInt(FractalType.values().length)],
                1 + r.nextInt(6),
                1.5f + r.nextFloat(),
                r.nextFloat(),
                r.nextFloat(),
                1 + 3 * r.nextFloat(),
                CellularDistanceFunction.values()[r.nextInt(CellularDistanceFunction.values().length)],
                CellularReturnType.values()[r.nextInt(CellularReturnType.values().length)],
                r.nextFloat(),
                DomainWarpType.values()[r.nextInt(DomainWarpType.values().length)],
                r.nextFloat() * 50);
    }

    /** Configure a facade through its setters, independently of NoiseSettings.applyTo. */
    private static FastNoiseLite viaSetters(NoiseSettings s) {
        FastNoiseLite fnl = new FastNoiseLite();
        fnl.SetDomainWarpAmp(s.domainWarpAmp());
        fnl.SetDomainWarpType(s.domainWarpType());
        fnl.SetCellularJitter(s.cellularJitter());
        fnl.SetCellularReturnType(s.cellularReturnType());
        fnl.SetCellularDistanceFunction(s.cellularDistanceFunction());
        fnl.SetFractalPingPongStrength(s.fractalPingPongStrength());
        fnl.SetFractalWeightedStrength(s.fractalWeightedStrength());
        fnl.SetFractalGain(s.fractalGain());
        fnl.SetFractalLacunarity(s.fractalLacunarity());
        fnl.SetFractalOctaves(s.fractalOctaves());
        fnl.SetFractalType(s.fractalType());
        fnl.SetRotationType3D(s.rotationType3D());
        fnl.SetNoiseType(s.noiseType());
        fnl.SetFrequency(s.frequency());
        fnl.SetSeed(s.seed());
        return fnl;
    }

    private static void assertSameOutput(FastNoiseLite expected, FastNoiseLite actual, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < 64; i++) {
            float x = (r.nextFloat() - 0.5f) * 2000, y = (r.nextFloat() - 0.5f) * 2000, z = (r.nextFloat() - 0.5f) * 2000;
            assertEquals(Float.floatToIntBits(expected.GetNoise(x, y)), Float.floatToIntBits(actual.GetNoise(x, y)));
            assertEquals(Float.floatToIntBits(expected.GetNoise(x, y, z)), Float.floatToIntBits(actual.GetNoise(x, y, z)));
            assertEquals(Float.floatToIntBits(expected.GetNoise(x, y, z, x - y)),
                    Float.floatToIntBits(actual.GetNoise(x, y, z, x - y)));
            Vector2d e2 = new Vector2d(x, y), a2 = new Vector2d(x, y);
            expected.DomainWarp(e2);
            actual.DomainWarp(a2);
            assertEquals(e2, a2);
            Vector3d e3 = new Vector3d(x, y, z), a3 = new Vector3d(x, y, z);
            expected.DomainWarp(e3);
            actual.DomainWarp(a3);
            assertEquals(e3, a3);
        }
    }

    @Test
    @DisplayName("defaults() equals a new facade's settings")
    void defaultsMatchNewFacade() {
        assertEquals(NoiseSettings.from(new FastNoiseLite()), NoiseSettings.defaults());
        assertSameOutput(new FastNoiseLite(), NoiseSettings.defaults().toNoise(), 1);
    }

    @Test
    @DisplayName("settings -> noise -> settings round-trips with identical output")
    void roundTrip() {
        Random r = new Random(2);
        for (int i = 0; i < 200; i++) {
            NoiseSettings settings = i == 0 ? CUSTOM : random(r);
            FastNoiseLite noise = settings.toNoise();
            assertEquals(settings, NoiseSettings.from(noise));
            assertSameOutput(viaSetters(settings), noise, i);
        }
    }

    @Test
    @DisplayName("from() captures a facade configured through its setters")
    void fromFacade() {
        FastNoiseLite fnl = viaSetters(CUSTOM);
        assertEquals(CUSTOM, NoiseSettings.from(fnl));
        assertSameOutput(fnl, NoiseSettings.from(fnl).toNoise(), 3);
    }

    @Test
    @DisplayName("applyTo() replaces every setting of an existing facade")
    void applyToOverwrites() {
        FastNoiseLite target = viaSetters(CUSTOM);
        NoiseSettings other = NoiseSettings.defaults().withSeed(9).withNoiseType(NoiseType.Perlin);
        other.applyTo(target);
        assertEquals(other, NoiseSettings.from(target));
        assertSameOutput(viaSetters(other), target, 4);
        assertThrows(IllegalArgumentException.class, () -> other.applyTo(null));
        assertThrows(IllegalArgumentException.class, () -> NoiseSettings.from(null));
    }

    @Test
    @DisplayName("each with* method changes exactly its own component")
    void withMethods() {
        NoiseSettings d = NoiseSettings.defaults();
        check(d, s -> s.withSeed(CUSTOM.seed()), NoiseSettings::seed);
        check(d, s -> s.withFrequency(CUSTOM.frequency()), NoiseSettings::frequency);
        check(d, s -> s.withNoiseType(CUSTOM.noiseType()), NoiseSettings::noiseType);
        check(d, s -> s.withRotationType3D(CUSTOM.rotationType3D()), NoiseSettings::rotationType3D);
        check(d, s -> s.withFractalType(CUSTOM.fractalType()), NoiseSettings::fractalType);
        check(d, s -> s.withFractalOctaves(CUSTOM.fractalOctaves()), NoiseSettings::fractalOctaves);
        check(d, s -> s.withFractalLacunarity(CUSTOM.fractalLacunarity()), NoiseSettings::fractalLacunarity);
        check(d, s -> s.withFractalGain(CUSTOM.fractalGain()), NoiseSettings::fractalGain);
        check(d, s -> s.withFractalWeightedStrength(CUSTOM.fractalWeightedStrength()),
                NoiseSettings::fractalWeightedStrength);
        check(d, s -> s.withFractalPingPongStrength(CUSTOM.fractalPingPongStrength()),
                NoiseSettings::fractalPingPongStrength);
        check(d, s -> s.withCellularDistanceFunction(CUSTOM.cellularDistanceFunction()),
                NoiseSettings::cellularDistanceFunction);
        check(d, s -> s.withCellularReturnType(CUSTOM.cellularReturnType()), NoiseSettings::cellularReturnType);
        check(d, s -> s.withCellularJitter(CUSTOM.cellularJitter()), NoiseSettings::cellularJitter);
        check(d, s -> s.withDomainWarpType(CUSTOM.domainWarpType()), NoiseSettings::domainWarpType);
        check(d, s -> s.withDomainWarpAmp(CUSTOM.domainWarpAmp()), NoiseSettings::domainWarpAmp);

        NoiseSettings all = d.withSeed(CUSTOM.seed()).withFrequency(CUSTOM.frequency())
                .withNoiseType(CUSTOM.noiseType()).withRotationType3D(CUSTOM.rotationType3D())
                .withFractalType(CUSTOM.fractalType()).withFractalOctaves(CUSTOM.fractalOctaves())
                .withFractalLacunarity(CUSTOM.fractalLacunarity()).withFractalGain(CUSTOM.fractalGain())
                .withFractalWeightedStrength(CUSTOM.fractalWeightedStrength())
                .withFractalPingPongStrength(CUSTOM.fractalPingPongStrength())
                .withCellularDistanceFunction(CUSTOM.cellularDistanceFunction())
                .withCellularReturnType(CUSTOM.cellularReturnType()).withCellularJitter(CUSTOM.cellularJitter())
                .withDomainWarpType(CUSTOM.domainWarpType()).withDomainWarpAmp(CUSTOM.domainWarpAmp());
        assertEquals(CUSTOM, all);
        assertEquals(NoiseSettings.defaults(), d, "with* must not mutate the receiver");
    }

    private static void check(NoiseSettings base, UnaryOperator<NoiseSettings> with,
                              java.util.function.Function<NoiseSettings, Object> component) {
        NoiseSettings changed = with.apply(base);
        assertEquals(component.apply(CUSTOM), component.apply(changed));
        Object[] before = components(base), after = components(changed);
        int differing = 0;
        for (int i = 0; i < before.length; i++) if (!before[i].equals(after[i])) differing++;
        assertEquals(1, differing, "exactly one component should change, setting " + component.apply(changed));
    }

    private static Object[] components(NoiseSettings s) {
        return new Object[] {s.seed(), s.frequency(), s.noiseType(), s.rotationType3D(), s.fractalType(),
                s.fractalOctaves(), s.fractalLacunarity(), s.fractalGain(), s.fractalWeightedStrength(),
                s.fractalPingPongStrength(), s.cellularDistanceFunction(), s.cellularReturnType(), s.cellularJitter(),
                s.domainWarpType(), s.domainWarpAmp()};
    }

    @Test
    @DisplayName("validation mirrors the facade's setters")
    void validationMirrorsFacade() {
        NoiseSettings d = NoiseSettings.defaults();
        FastNoiseLite fnl = new FastNoiseLite();
        expectSameRejection(() -> d.withFrequency(Float.NaN), () -> fnl.SetFrequency(Float.NaN));
        expectSameRejection(() -> d.withFrequency(Float.POSITIVE_INFINITY), () -> fnl.SetFrequency(Float.POSITIVE_INFINITY));
        expectSameRejection(() -> d.withFractalOctaves(0), () -> fnl.SetFractalOctaves(0));
        expectSameRejection(() -> d.withFractalLacunarity(Float.NEGATIVE_INFINITY),
                () -> fnl.SetFractalLacunarity(Float.NEGATIVE_INFINITY));
        expectSameRejection(() -> d.withFractalGain(Float.NaN), () -> fnl.SetFractalGain(Float.NaN));

        // Values the facade accepts are accepted too, and round-trip through it.
        NoiseSettings unusual = d.withFractalWeightedStrength(Float.NaN).withCellularJitter(Float.POSITIVE_INFINITY)
                .withDomainWarpAmp(-0.0f).withFractalPingPongStrength(-3f).withFrequency(-0.5f);
        assertEquals(unusual, NoiseSettings.from(unusual.toNoise()));

        assertThrows(IllegalArgumentException.class, () -> d.withNoiseType(null));
        assertThrows(IllegalArgumentException.class, () -> d.withRotationType3D(null));
        assertThrows(IllegalArgumentException.class, () -> d.withFractalType(null));
        assertThrows(IllegalArgumentException.class, () -> d.withCellularDistanceFunction(null));
        assertThrows(IllegalArgumentException.class, () -> d.withCellularReturnType(null));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> d.withDomainWarpType(null));
        assertTrue(e.getMessage().contains("domainWarpType"), e.getMessage());
    }

    private static void expectSameRejection(Executable settings, Executable facade) {
        IllegalArgumentException fromSettings = assertThrows(IllegalArgumentException.class, settings);
        IllegalArgumentException fromFacade = assertThrows(IllegalArgumentException.class, facade);
        assertEquals(fromFacade.getMessage(), fromSettings.getMessage());
    }

    @Test
    @DisplayName("records compare floats by bit pattern class, so NaN equals NaN and -0 differs from 0")
    void floatEquality() {
        NoiseSettings d = NoiseSettings.defaults();
        assertEquals(d.withFractalWeightedStrength(Float.NaN), d.withFractalWeightedStrength(Float.NaN));
        assertNotEquals(d.withDomainWarpAmp(0.0f), d.withDomainWarpAmp(-0.0f));
    }
}
