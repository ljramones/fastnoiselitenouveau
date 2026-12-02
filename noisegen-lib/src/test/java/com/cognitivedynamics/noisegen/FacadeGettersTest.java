package com.cognitivedynamics.noisegen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FacadeGettersTest {

    @Test
    void everyEnumSettingRoundTrips() {
        var noise = new FastNoiseLite();
        for (var v : FastNoiseLite.NoiseType.values()) { noise.SetNoiseType(v); assertEquals(v, noise.GetNoiseType()); }
        for (var v : FastNoiseLite.RotationType3D.values()) { noise.SetRotationType3D(v); assertEquals(v, noise.GetRotationType3D()); }
        for (var v : FastNoiseLite.FractalType.values()) { noise.SetFractalType(v); assertEquals(v, noise.GetFractalType()); }
        for (var v : FastNoiseLite.CellularDistanceFunction.values()) {
            noise.SetCellularDistanceFunction(v);
            assertEquals(v, noise.GetCellularDistanceFunction());
        }
        for (var v : FastNoiseLite.CellularReturnType.values()) {
            noise.SetCellularReturnType(v);
            assertEquals(v, noise.GetCellularReturnType());
        }
        for (var v : FastNoiseLite.DomainWarpType.values()) { noise.SetDomainWarpType(v); assertEquals(v, noise.GetDomainWarpType()); }
    }

    @Test
    void everyNumericSettingRoundTrips() {
        var noise = new FastNoiseLite(42);
        noise.SetFrequency(.037f);
        noise.SetFractalOctaves(5);
        noise.SetFractalLacunarity(2.3f);
        noise.SetFractalGain(.41f);
        noise.SetFractalWeightedStrength(.6f);
        noise.SetFractalPingPongStrength(2.5f);
        noise.SetCellularJitter(.75f);
        noise.SetDomainWarpAmp(12f);
        assertEquals(42, noise.GetSeed());
        assertEquals(.037f, noise.GetFrequency());
        assertEquals(5, noise.GetFractalOctaves());
        assertEquals(2.3f, noise.GetFractalLacunarity());
        assertEquals(.41f, noise.GetFractalGain());
        assertEquals(.6f, noise.GetFractalWeightedStrength());
        assertEquals(2.5f, noise.GetFractalPingPongStrength());
        assertEquals(.75f, noise.GetCellularJitter());
        assertEquals(12f, noise.GetDomainWarpAmp());
    }
}
