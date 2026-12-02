package com.cognitivedynamics.noisegen.shaders;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped shader sources and the settings packing; needs no shader tools (see SlangParityTest for those). */
class NoiseShadersTest {

    @Test
    void moduleSourceHasThePublicApi() {
        String src = NoiseShaders.slangSource();
        for (String fn : List.of("FnlSettings fnlDefaultSettings()", "float fnlGetNoise2D(FnlSettings s,",
                "float fnlGetNoise3D(FnlSettings s,", "float fnlGetNoiseWithSeed2D(FnlSettings s,",
                "float fnlGetNoiseWithSeed3D(FnlSettings s,", "float2 fnlDomainWarp2D(FnlSettings s,",
                "float3 fnlDomainWarp3D(FnlSettings s,", "struct FnlSettings")) {
            assertTrue(src.contains(fn), "missing " + fn);
        }
        // Builds for Metal: no FP64 or INT64 types in the code (comments stripped).
        String code = src.replaceAll("//[^\n]*", "");
        assertFalse(Pattern.compile("\\b(double|int64_t|uint64_t)\\b").matcher(code).find());
    }

    @Test
    void exampleKernelIncludesTheModule() {
        String src = NoiseShaders.exampleKernelSource();
        assertTrue(src.contains("#include \"" + NoiseShaders.MODULE_FILE_NAME + "\""));
        assertTrue(src.contains("void noise_fill_2d("));
        assertTrue(src.contains("[numthreads(64, 1, 1)]"));
    }

    @Test
    void settingsStructHasOneFieldPerWord() {
        String src = NoiseShaders.slangSource();
        int start = src.indexOf("struct FnlSettings");
        String body = src.substring(src.indexOf('{', start) + 1, src.indexOf("};", start));
        long fields = body.lines().map(String::strip).filter(l -> l.matches("(int|float) \\w+;.*")).count();
        assertEquals(NoiseShaders.SETTINGS_WORDS, fields);
    }

    @Test
    void defaultSettingsWords() {
        int[] w = NoiseShaders.settingsWords(new FastNoiseLite());
        assertArrayEquals(new int[] {1337, Float.floatToRawIntBits(0.01f), 0, 0, 0, 3, Float.floatToRawIntBits(2f),
            Float.floatToRawIntBits(0.5f), 0, Float.floatToRawIntBits(2f), 1, 1, Float.floatToRawIntBits(1f), 0,
            Float.floatToRawIntBits(1f), 0}, w);
    }

    @Test
    void settingsWordsFollowEverySetter() {
        FastNoiseLite n = new FastNoiseLite(-5);
        n.SetFrequency(0.037f);
        n.SetNoiseType(FastNoiseLite.NoiseType.Value);
        n.SetRotationType3D(FastNoiseLite.RotationType3D.ImproveXZPlanes);
        n.SetFractalType(FastNoiseLite.FractalType.HybridMulti);
        n.SetFractalOctaves(6);
        n.SetFractalLacunarity(2.5f);
        n.SetFractalGain(0.4f);
        n.SetFractalWeightedStrength(0.3f);
        n.SetFractalPingPongStrength(1.5f);
        n.SetCellularDistanceFunction(FastNoiseLite.CellularDistanceFunction.Hybrid);
        n.SetCellularReturnType(FastNoiseLite.CellularReturnType.Distance2Div);
        n.SetCellularJitter(0.75f);
        n.SetDomainWarpType(FastNoiseLite.DomainWarpType.BasicGrid);
        n.SetDomainWarpAmp(12f);
        assertArrayEquals(new int[] {-5, Float.floatToRawIntBits(0.037f), 5, 2, 7, 6, Float.floatToRawIntBits(2.5f),
            Float.floatToRawIntBits(0.4f), Float.floatToRawIntBits(0.3f), Float.floatToRawIntBits(1.5f), 3, 6,
            Float.floatToRawIntBits(0.75f), 2, Float.floatToRawIntBits(12f), 0}, NoiseShaders.settingsWords(n));
    }
}
