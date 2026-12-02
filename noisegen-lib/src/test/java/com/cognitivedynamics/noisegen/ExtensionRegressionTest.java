package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.derivatives.NoiseDerivatives;
import com.cognitivedynamics.noisegen.derivatives.SimplexDerivatives;
import com.cognitivedynamics.noisegen.generators.CellularNoiseGen;
import com.cognitivedynamics.noisegen.generators.Simplex4DNoiseGen;
import com.cognitivedynamics.noisegen.generators.WaveletNoiseGen;
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.util.BulkEvaluator;
import com.cognitivedynamics.noisegen.spatial.*;
import com.cognitivedynamics.noisegen.transforms.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

class ExtensionRegressionTest {
    private final FastNoiseLite field = new FastNoiseLite(1337);
    private final NoiseGraph graph = NoiseGraph.create(1337);

    // Recorded from the 1.2.1 library jar, using its default octave settings.
    @ParameterizedTest
    @CsvSource({"1337,Billow,.08112391,-.3656714", "1337,HybridMulti,.52849317,-.4243467",
                "-12345,Billow,-.0915866,-.3766815", "-12345,HybridMulti,.22339249,-.43262708"})
    void publishedFractalsRemainStable(int seed, FastNoiseLite.FractalType type, float plane, float volume) {
        field.SetSeed(seed);
        field.SetFractalType(type);
        assertEquals(plane, field.GetNoise(23.5f, -7.25f), 1e-6f);
        assertEquals(volume, field.GetNoise(23.5f, -7.25f, 5.25f), 1e-6f);
    }

    // 1.3 seeded fields whose reconstruction or normalization changed.
    @ParameterizedTest
    @CsvSource({"1337,.31532824,-.06586803,-.06858826,-.015371873,-.5412349",
                "-12345,-.8103645,.23771343,.11528115,-.03652272,.47599393"})
    void correctedExtensionsHaveStableSeeds(int seed, float simplex, float wave2, float wave3,
                                           float sparse, float tiled) {
        field.SetSeed(seed);
        var wave = new WaveletNoiseGen(seed, 32);
        assertEquals(simplex, field.GetNoise(23.5f, -7.25f, 5.25f, 1.5f), 1e-6f);
        assertEquals(wave2, wave.sample2D(2.25f, 4.5f), 1e-6f);
        assertEquals(wave3, wave.sample3D(2.25f, 4.5f, 5.25f), 1e-6f);
        assertEquals(sparse, new SparseConvolutionNoise(seed).getNoise(2.25f, 4.5f), 1e-6f);
        assertEquals(tiled, new TiledNoise(field, 64, 32, 16).getNoise(23.5f, -7.25f, 5.25f), 1e-6f);
    }

    @Test
    void allChunkFacesUseOneContinuousField() {
        var chunks = new ChunkedNoise(field, 1000, 321);
        for (int edge = -10; edge <= 10; edge++) {
            for (double offset : new double[]{-.001, 0, .001}) {
                double p = edge * 1000 + offset;
                assertEquals(field.getNoiseWithSeed(321, p, 7), chunks.getNoise(p, 7));
                assertEquals(field.getNoiseWithSeed(321, 2, p, 4), chunks.getNoise(2, p, 4));
                assertEquals(field.getNoiseWithSeed(321, p, 7, p, 9), chunks.getNoise(p, 7, p, 9));
            }
        }
        assertNotEquals(chunks.getChunkSeed(1L << 32, 0), chunks.getChunkSeed(-1640531527L, 0));
    }

    @Test
    void distantTilesRepeatAndTheXZSliceHasMixedVariation() {
        var tiled = new TiledNoise(field, 64.25f, 31.5f, 16.25f);
        double x = 7.375, y = 4.5, z = -2.625;
        double n = tiled.getNoise(x, y, z);
        assertEquals(n, tiled.getNoise(x + 100_000_000 * 64.25, y - 100_000_000 * 31.5, z + 100_000_000 * 16.25), 1e-6);
        assertEquals(tiled.getNoise(x,y), tiled.getNoise(x - 100_000_000 * 64.25, y), 1e-6);
        double mixed = n - tiled.getNoise(x + 13, y, z) - tiled.getNoise(x, y, z + 6)
                         + tiled.getNoise(x + 13, y, z + 6);
        assertTrue(Math.abs(mixed) > .001);
    }

    @Test
    void lodInterpolatesAdjacentOctaveCounts() {
        field.SetFractalType(FastNoiseLite.FractalType.FBm);
        var lod = new LODNoise(field, 8, 1, 0, 700);
        float low = field.getNoiseWithOctaves(2, 31, 52), high = field.getNoiseWithOctaves(3, 31, 52);
        assertNotEquals(low, high);
        assertEquals((low + high) / 2, lod.getNoise(31, 52, 550), 1e-6f);
        assertEquals(8, lod.calculateOctavesByScale(.99f));
    }

    @Test
    void spatialSamplersUseWorldFrequencyOnce() {
        field.SetFrequency(.125f);
        var hierarchy = new HierarchicalNoise(field, 4, .0625f, 2, .5f);
        var reference = new FastNoiseLite(1337);
        reference.SetFrequency(.0625f);
        assertEquals(reference.getNoiseWithSeed(1337 + 198491317, 13, 27), hierarchy.sampleLevel(13, 27, 0));
        var turbulence = new TurbulenceNoise(field, .0625f);
        assertEquals(Math.abs(reference.GetNoise(13, 27)), turbulence.perlinTurbulence(13, 27, 1));
    }

    @Test
    void graphSnapshotsNestedTransformsAndDithersDeterministically() {
        var inner = new ChainedTransform();
        var chain = new ChainedTransform((NoiseTransform) inner);
        var node = graph.constant(.28).transform(chain);
        double expected = node.evaluate2D(1, 2, 3);
        inner.add(v -> -v);
        chain.add(v -> 0);
        assertEquals(expected, node.evaluate2D(1, 2, 3));
        var dither = QuantizeTransform.dithered(8);
        float sample = dither.apply(.28f);
        IntStream.range(0, 512).parallel().forEach(i -> {
            dither.apply(i / 512f);
            assertEquals(sample, dither.apply(.28f));
        });
    }

    @Test
    void negativeGainsMatchTheFacade() {
        var source = graph.simplex().frequency(.0625);
        field.SetFrequency(.0625f);
        field.SetFractalOctaves(2);
        for (float gain : new float[]{-.5f, -1}) {
            field.SetFractalGain(gain);
            for (var type : new FastNoiseLite.FractalType[]{FastNoiseLite.FractalType.FBm,
                    FastNoiseLite.FractalType.Ridged, FastNoiseLite.FractalType.Billow, FastNoiseLite.FractalType.HybridMulti}) {
                field.SetFractalType(type);
                NoiseNode node = fractal(type, source, gain);
                NoiseNode volume = fractal(type, graph.simplex4D().frequency(.0625), gain);
                assertEquals(field.GetNoise(11, 23, 17, 5), volume.evaluate4D(1337, 11, 23, 17, 5), 1e-5);
                assertEquals(field.GetNoise(11, 23), node.evaluate2D(1337, 11, 23), 1e-5);
                assertEquals(field.GetNoise(11, 23, 17), node.evaluate3D(1337, 11, 23, 17), 1e-5);
            }
        }
        var independent = source.withSeedOffset(43);
        assertEquals(source.evaluate2D(1380, 5, 7), independent.evaluate2D(1337, 5, 7));
    }

    private NoiseNode fractal(FastNoiseLite.FractalType type, NoiseNode source, float gain) {
        return switch (type) {
            case FBm -> graph.fbm(source, 2, 2, gain);
            case Ridged -> graph.ridged(source, 2, 2, gain);
            case Billow -> graph.billow(source, 2, 2, gain);
            case HybridMulti -> graph.hybridMulti(source, 2, 2, gain);
            default -> throw new AssertionError(type);
        };
    }

    @Test
    void smoothTerracesMeetAcrossBoundariesAndTransformsHandleInvalidValues() {
        for (boolean inverted : new boolean[]{false, true}) {
            var terrace = new TerraceTransform(8, .5f, inverted);
            assertTrue(Float.isNaN(terrace.apply(Float.NaN)));
            for (int step = 1; step < 14; step++) {
                float boundary = step / 7f - 1;
                assertEquals(terrace.apply(boundary - 1e-6f), terrace.apply(boundary + 1e-6f), 1e-5f);
            }
        }
        assertTrue(Float.isNaN(QuantizeTransform.dithered(8).apply(Float.NaN)));
        assertEquals(-.5f, new PowerTransform(.5f, false).apply(-1.5f));
        assertThrows(IllegalArgumentException.class, () -> new RangeTransform(1, 1, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> QuantizeTransform.exponential(8, -1));
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void configuredFieldCanBeSharedByWorkers(FastNoiseLite.NoiseType type) {
        var reference = new FastNoiseLite(1337);
        for (var generator : new FastNoiseLite[]{field, reference}) {
            generator.SetNoiseType(type);
            generator.SetFractalType(FastNoiseLite.FractalType.FBm);
        }
        float[] expected = new float[256];
        for (int i = 0; i < expected.length; i++) expected[i] = reference.GetNoise(11 + i, 23 - i, 17);
        IntStream.range(0, 4096).parallel().forEach(i -> {
            int k = i % expected.length;
            assertEquals(expected[k], field.GetNoise(11 + k, 23 - k, 17));
        });
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.DomainWarpType.class)
    void displacementStaysLocalBeyondIntLattice(FastNoiseLite.DomainWarpType type) {
        field.SetDomainWarpType(type);
        field.SetDomainWarpAmp(30);
        var point = new Vector2(1e13f, 123.4f);
        field.DomainWarp(point);
        assertTrue(Math.abs(point.y - 123.4f) > .01 && Math.abs(point.y - 123.4f) < 30);
        var volume = new Vector3(1e13f, 123.4f, 23.75f);
        field.DomainWarp(volume);
        double displacement = Math.hypot(volume.y - 123.4f, volume.z - 23.75f);
        assertTrue(displacement > .01 && displacement < 30);
    }

    @Test
    void derivativesDescribeTheConfiguredSurface() {
        field.SetFrequency(1);
        var derivatives = new SimplexDerivatives(1337);
        for (float x : new float[]{.375f, 3e11f}) {
            assertEquals(field.GetNoise(x, 7.25f), derivatives.evaluate2D(1337, x, 7.25f).value, 3e-6f);
            assertEquals(field.GetNoise(x, 7.25f, -4), derivatives.evaluate3D(1337, x, 7.25f, -4).value);
        }
        float[][] basis = new NoiseDerivatives(field).computeTBN(.375f, 7.25f, 20);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                float dot = 0;
                for (int k = 0; k < 3; k++) dot += basis[i][k] * basis[j][k];
                assertEquals(i == j ? 1 : 0, dot, 2e-6);
            }
        }
    }

    @Test
    void simplex4DIsContinuousAcrossRankBoundaries() {
        var noise = new Simplex4DNoiseGen();
        for (int i = 0; i < 2000; i++) {
            double x = i * .0078125;
            double a = noise.single4D(7, x - 1e-7, x, i * .0123, i * .03123);
            double b = noise.single4D(7, x + 1e-7, x, i * .0123, i * .03123);
            assertEquals(a, b, 5e-6);
        }
    }

    @Test
    void checksBoundsBeforeSamplingOrAllocating() {
        var bulk = new BulkEvaluator(1);
        assertThrows(ArithmeticException.class, () -> bulk.fill2DFlat(graph.simplex(), 65536, 65537, 0, 0, 1));
        assertThrows(ArithmeticException.class, () -> bulk.fill3DFlat(graph.simplex(), 2048, 2048, 1024, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> field.SetFrequency(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> field.getNoiseWithOctaves(0, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> NoiseUtils.roundLattice(0x1p63));
        assertThrows(IllegalArgumentException.class, () -> new SparseConvolutionNoise(1, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new TiledNoise(field, 0));
        assertThrows(IllegalArgumentException.class, () -> new QuantizeTransform(new float[]{1, 0}));
        assertThrows(IllegalArgumentException.class, () -> graph.simplex().clamp(Double.NaN, 1));
        var dense = new SparseConvolutionNoise(1234, 64, 2);
        for (int i = 0; i < 50; i++) {
            assertTrue(Math.abs(dense.getNoise(i * .17, i * .32, i * .25)) <= 1);
        }
    }

    @Test
    void powerTransformRejectsExponentsWithoutAFiniteValueAtMinusOne() {
        for (float exponent : new float[] {0f, -1f, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new PowerTransform(exponent));
            assertThrows(IllegalArgumentException.class, () -> new PowerTransform(exponent, false));
        }
        assertEquals(-1f, new PowerTransform(.25f).apply(-1f));
    }

    // 9.3e20 at the default frequency 0.01 scales to 9.3e18, just past 2^63.
    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void outOfRangeCoordinatesThrowForEveryNoiseTypeAndDimension(FastNoiseLite.NoiseType type) {
        for (var rotation : FastNoiseLite.RotationType3D.values()) {
            var noise = new FastNoiseLite(1337);
            noise.SetNoiseType(type);
            noise.SetRotationType3D(rotation);
            for (float bad : new float[] {Float.NaN, Float.NEGATIVE_INFINITY, 9.3e20f, -9.3e20f}) {
                assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(bad, .37f));
                assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(bad, .37f, .11f));
                assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(.37f, .11f, bad));
                assertThrows(IllegalArgumentException.class, () -> noise.GetNoise(bad, .37f, .11f, .2f));
            }
            assertTrue(Float.isFinite(noise.GetNoise(1e17f, .37f, .11f)));
        }
    }

    @Test
    void curlIsNotSpikedByOpenSimplex2LatticeSteps() {
        // The inherited 3D OpenSimplex2 kernel steps by about 1e-3 at z = 575 for this seed.
        var turbulence = new TurbulenceNoise(new FastNoiseLite(1337));
        float[] atStep = turbulence.curl3D(775f, 425f, 575f);
        float[] nearby = turbulence.curl3D(775f, 425f, 575.25f);
        assertArrayEquals(nearby, atStep, .01f);
    }

    @ParameterizedTest
    @CsvSource({"None,OpenSimplex2", "None,BasicGrid", "DomainWarpProgressive,OpenSimplex2Reduced",
                "DomainWarpIndependent,BasicGrid"})
    void doubleDomainWarpMatchesFloatNearOriginAndKeepsDisplacementFarAway(
            FastNoiseLite.FractalType fractal, FastNoiseLite.DomainWarpType type) {
        field.SetFractalType(fractal);
        field.SetDomainWarpType(type);
        field.SetDomainWarpAmp(30);
        var plane = new Vector2(13.375f, -21.75f);
        var planeD = new Vector2d(13.375, -21.75);
        var volume = new Vector3(13.375f, -21.75f, 4.125f);
        var volumeD = new Vector3d(13.375, -21.75, 4.125);
        field.DomainWarp(plane);
        field.DomainWarp(planeD);
        field.DomainWarp(volume);
        field.DomainWarp(volumeD);
        assertEquals(plane.x, planeD.x, 1e-4);
        assertEquals(plane.y, planeD.y, 1e-4);
        assertEquals(volume.z, volumeD.z, 1e-4);

        // A float cannot store a displacement of at most 30 at 1e11, so the float path leaves x unchanged.
        double far = 1e11;
        var farD = new Vector2d(far, 123.4);
        var nearbyD = new Vector2d(far + .01, 123.4);
        field.DomainWarp(farD);
        field.DomainWarp(nearbyD);
        double dx = farD.x - far;
        assertTrue(dx != 0 && Math.abs(dx) <= 30, "displacement " + dx);
        assertEquals(dx, nearbyD.x - (far + .01), .05);
    }

    @Test
    void cellularCopiesLeaveTheOriginalAndFacadeGeneratorsUnchanged() {
        var original = new CellularNoiseGen(NoiseTypes.CellularDistanceFunction.EuclideanSq,
                NoiseTypes.CellularReturnType.Distance, 1f);
        float before = original.single2D(7, 3.3, 4.4);
        var copy = original.withDistanceFunction(NoiseTypes.CellularDistanceFunction.Manhattan)
                .withReturnType(NoiseTypes.CellularReturnType.CellValue).withJitterModifier(.5f);
        assertEquals(before, original.single2D(7, 3.3, 4.4));
        assertEquals(NoiseTypes.CellularDistanceFunction.EuclideanSq, original.getDistanceFunction());
        assertEquals(.5f, copy.getJitterModifier());

        field.SetNoiseType(FastNoiseLite.NoiseType.Cellular);
        field.SetFrequency(1);
        field.SetCellularDistanceFunction(FastNoiseLite.CellularDistanceFunction.Manhattan);
        field.SetCellularReturnType(FastNoiseLite.CellularReturnType.CellValue);
        field.SetCellularJitter(.5f);
        assertEquals(copy.single2D(1337, 3.3, 4.4), field.getNoiseWithSeed(1337, 3.3, 4.4), 1e-6f);
    }
}
