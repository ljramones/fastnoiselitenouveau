package com.cognitivedynamics.noisegen;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UpstreamReferenceTest {
    // Recorded from Auburn/FastNoiseLite Java v1.1.1 with frequency 1/16 and default fractal settings.
    @ParameterizedTest
    @CsvFileSource(resources = "/upstream-v1.1.1.csv")
    void samplesMatchUpstream(FastNoiseLite.NoiseType type, FastNoiseLite.FractalType fractal,
                              int seed, float x, float y, float z, float expected2D, float expected3D) {
        FastNoiseLite noise = new FastNoiseLite(seed);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFrequency(0.0625f);
        assertEquals(expected2D, noise.GetNoise(x, y), 5e-6f);
        assertEquals(expected3D, noise.GetNoise(x, y, z), 5e-6f);
    }

    // Upstream v1.1.1, seed -12345, frequency 1/16, warp amplitude 8.
    @ParameterizedTest
    @CsvFileSource(resources = "/upstream-warp-v1.1.1.csv")
    void warpMatchesUpstream(FastNoiseLite.DomainWarpType type, FastNoiseLite.FractalType fractal,
                             float x2, float y2, float x3, float y3, float z3) {
        FastNoiseLite field = new FastNoiseLite(-12345);
        field.SetDomainWarpType(type);
        field.SetFractalType(fractal);
        field.SetFrequency(.0625f);
        field.SetDomainWarpAmp(8);
        var point = new FastNoiseLite.Vector2(13.375f, -21.75f);
        var volume = new FastNoiseLite.Vector3(point.x, point.y, 4.125f);
        field.DomainWarp(point);
        field.DomainWarp(volume);
        assertEquals(x2, point.x, 5e-6f);
        assertEquals(y2, point.y, 5e-6f);
        assertEquals(x3, volume.x, 5e-6f);
        assertEquals(y3, volume.y, 5e-6f);
        assertEquals(z3, volume.z, 5e-6f);
    }
}
