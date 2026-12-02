package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.derivatives.NoiseDerivatives;
import com.cognitivedynamics.noisegen.generators.WaveletNoiseGen;
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.util.BulkEvaluator;
import com.cognitivedynamics.noisegen.spatial.ChunkedNoise;
import com.cognitivedynamics.noisegen.spatial.DoublePrecisionNoise;
import com.cognitivedynamics.noisegen.spatial.TurbulenceNoise;
import com.cognitivedynamics.noisegen.transforms.ChainedTransform;
import com.cognitivedynamics.noisegen.transforms.QuantizeTransform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class SamplingContractTest {
    @Test
    void everySeedBitCanChangeThe4DField() {
        var noise = new FastNoiseLite(1);
        for (int bit = 0; bit < 32; bit++) {
            int other = 1 ^ (1 << bit);
            boolean different = IntStream.range(0, 32).anyMatch(i ->
                    noise.getNoiseWithSeed(1, i + 0.25, -13, 28, i * 3.7)
                    != noise.getNoiseWithSeed(other, i + 0.25, -13, 28, i * 3.7));
            assertTrue(different, "Seed bit " + bit);
        }
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void derivativeValueAndSlopeFollowTheConfiguredField(FastNoiseLite.NoiseType type) {
        var noise = new FastNoiseLite(42);
        var derivatives = new NoiseDerivatives(noise, 0.01f);
        noise.SetNoiseType(type);
        float x = 12.5f, y = 23.25f, z = -11.5f, e = derivatives.getEpsilon();
        for (var fractal : List.of(FastNoiseLite.FractalType.None, FastNoiseLite.FractalType.FBm)) {
            noise.SetFractalType(fractal);
            var two = derivatives.getNoiseWithGradient2D(x, y);
            var three = derivatives.getNoiseWithGradient3D(x, y, z);
            assertEquals(noise.GetNoise(x, y), two.value, 1e-5);
            assertEquals((noise.GetNoise(x + e, y) - noise.GetNoise(x - e, y)) / (2 * e), two.dx, 3e-5);
            assertEquals((noise.GetNoise(x, y + e) - noise.GetNoise(x, y - e)) / (2 * e), two.dy, 3e-5);
            assertEquals(noise.GetNoise(x, y, z), three.value, 1e-6);
            assertEquals((noise.GetNoise(x, y, z + e) - noise.GetNoise(x, y, z - e)) / (2 * e), three.dz, 3e-5);
        }
        noise.SetFractalType(FastNoiseLite.FractalType.None);
        noise.SetFrequency(0);
        assertArrayEquals(new float[2], derivatives.getGradient2D(x,y), 0f);
    }

    @Test
    void numericalGradientsResolveSubFloatOffsets() {
        FastNoiseLite noise = new FastNoiseLite(1337);
        NoiseDerivatives derivatives = new NoiseDerivatives(noise);
        derivatives.setUseAnalytical(false);
        float x = 100_000, y = 100_004, z = 100_011;
        // A wider reference step is exactly representable in float at all three coordinates.
        float h = 0.125f;
        float[] expected2D = {
                (noise.GetNoise(x + h, y) - noise.GetNoise(x - h, y)) / (2 * h),
                (noise.GetNoise(x, y + h) - noise.GetNoise(x, y - h)) / (2 * h)
        };
        float[] expected3D = {
                (noise.GetNoise(x + h, y, z) - noise.GetNoise(x - h, y, z)) / (2 * h),
                (noise.GetNoise(x, y + h, z) - noise.GetNoise(x, y - h, z)) / (2 * h),
                (noise.GetNoise(x, y, z + h) - noise.GetNoise(x, y, z - h)) / (2 * h)
        };
        assertArrayEquals(expected2D, derivatives.getGradient2D(x, y), 0.0001f);
        assertArrayEquals(expected3D, derivatives.getGradient3D(x, y, z), 0.0001f);
    }

    @Test
    void curlResolvesSubFloatOffsetsForEachPotential() {
        FastNoiseLite noise = new FastNoiseLite(1337);
        TurbulenceNoise turbulence = new TurbulenceNoise(noise);
        float x = 100_000, y = 100_004, z = 100_011;
        NoiseDerivatives field = new NoiseDerivatives(noise, 0.125f);
        float[] planar = field.getGradient2D(x, y);
        assertArrayEquals(new float[] {planar[1], -planar[0]}, turbulence.curl2D(x, y), 0.0001f);

        float[] px = field.getGradient3D(x, y, z);
        float[] py = new NoiseDerivatives(new FastNoiseLite(2337), 0.125f).getGradient3D(x, y, z);
        float[] pz = new NoiseDerivatives(new FastNoiseLite(3337), 0.125f).getGradient3D(x, y, z);
        float[] expected = {pz[1] - py[2], px[2] - pz[0], py[0] - px[1]};
        assertArrayEquals(expected, turbulence.curl3D(x, y, z), 0.0001f);
    }

    @Test
    void numericalGradientUsesActualSpacingAtAstronomicalCoordinates() {
        // Subtract the center before converting the sample to float so the field has an exact unit slope.
        for (float center : new float[] {1e12f, -1e15f}) {
            FastNoiseLite linear = new FastNoiseLite() {
                @Override
                public float getNoiseWithSeed(int seed, double x, double y) {
                    return (float) (x - center);
                }
            };
            NoiseDerivatives derivatives = new NoiseDerivatives(linear);
            derivatives.setUseAnalytical(false);
            assertArrayEquals(new float[] {1f, 0f}, derivatives.getGradient2D(center, 0f));
        }
    }

    @Test
    void simplexGraphUsesTheSameWorldCoordinatesAsTheFacade() {
        var graph = NoiseGraph.create(42);
        var noise = new FastNoiseLite(42);
        noise.SetFrequency(1);
        for (boolean smooth : List.of(false, true)) {
            noise.SetNoiseType(smooth ? FastNoiseLite.NoiseType.OpenSimplex2S : FastNoiseLite.NoiseType.OpenSimplex2);
            NoiseNode node = smooth ? graph.simplexSmooth() : graph.simplex();
            for (int x = -8; x < 8; x++) {
                for (int y = -8; y < 8; y++) {
                    assertEquals(noise.GetNoise(x, y), node.evaluate2D(42, x, y), 8e-6);
                    assertEquals(noise.GetNoise(x, y, 0.25f), node.evaluate3D(42, x, y, 0.25), 8e-6);
                }
            }
        }
    }

    @Test
    void graphLatticesRetainFractionalCoordinatesAtLargeDistances() {
        var g = NoiseGraph.create(42);
        for (var node : List.of(g.simplex(), g.simplexSmooth(), g.simplex4D(), g.perlin(),
                g.value(), g.valueCubic(), g.cellular())) {
            var source = node.frequency(0.01);
            for (double origin : new double[]{-1e12, 1e12}) {
                assertTrue(IntStream.range(0, 32).mapToDouble(i ->
                        source.evaluate2D(42, origin + i, 23.25)).distinct().count() > 1, node.toString());
                assertTrue(IntStream.range(0, 32).mapToDouble(i ->
                        source.evaluate3D(42, origin + i, 23.25, -11.5)).distinct().count() > 1);
            }
        }
        assertNotEquals(g.simplex4D().evaluate4D(42, 1e12, 0.1, 0.2, 0.3),
                g.simplex4D().evaluate4D(42, 1e12 + 0.25, 0.1, 0.2, 0.3));
    }

    @Test
    void worldFieldCrossesDomainBoundariesContinuously() {
        var world = new DoublePrecisionNoise(new FastNoiseLite(42), 10000);
        assertNotEquals(world.getNoise(12.5, 23.25), world.getNoise(10012.5, 23.25));
        for (double edge : new double[]{-10000, 0, 10000, 1e12}) {
            assertEquals(world.getNoise(edge - .001, 23.25), world.getNoise(edge + .001, 23.25), .001);
            assertEquals(world.getNoise(edge - .001, 23.25, -1), world.getNoise(edge + .001, 23.25, -1), .001);
            assertEquals(world.getNoise(edge - .001, 23.25, -1, 4), world.getNoise(edge + .001, 23.25, -1, 4), .001);
        }
    }

    @Test
    void chunkSamplingPreservesTheParentSeedInEveryDimension() {
        var base = new FastNoiseLite(1);
        var chunk = new ChunkedNoise(base);
        var other = new ChunkedNoise(new FastNoiseLite(2));
        assertNotEquals(chunk.getNoise(1257.1, 38.2), other.getNoise(1257.1, 38.2));
        chunk.getNoise(1257.1, 38.2, 1);
        chunk.getNoise(1257.1, 38.2, 1, 2);
        assertEquals(1, base.GetSeed());
        base.SetFrequency(0);
        assertEquals(0, chunk.getNoise(1257.1, 38.2));
    }

    @Test
    void largeWaveletSeedsPreserveLocalVariation() {
        var wave = new WaveletNoiseGen(42, 16);
        for (int seed : new int[]{123456789, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            assertNotEquals(wave.single2D(seed, .25f, 2), wave.single2D(seed, .5f, 2));
            assertNotEquals(wave.single3D(seed, .25f, 2, 3), wave.single3D(seed, .5f, 2, 3));
        }
    }

    @Test
    void graphDitherIsSpatialAndIndependentOfTraversalAndThreads() {
        var g = NoiseGraph.create(42);
        var node = g.transform(g.constant(0), new ChainedTransform(QuantizeTransform.dithered(2)));
        var pixels = IntStream.range(0, 128).mapToDouble(i -> node.evaluate2D(42, i, 2)).toArray();
        assertEquals(2, Arrays.stream(pixels).distinct().count());
        IntStream.range(0, 128).parallel().forEach(i -> assertEquals(pixels[i], node.evaluate2D(42, i, 2)));
    }

    @ParameterizedTest
    @EnumSource(value = FastNoiseLite.FractalType.class, names = {"FBm", "Ridged", "PingPong"})
    void fourDimensionalOctavesRespondToWeight(FastNoiseLite.FractalType type) {
        var noise = new FastNoiseLite(42);
        noise.SetFractalType(type);
        float unweighted = noise.GetNoise(10, 20, 30, 40);
        noise.SetFractalWeightedStrength(1);
        assertNotEquals(unweighted, noise.GetNoise(10, 20, 30, 40));
    }

    @Test
    void singletonGridAxesSampleTheirMinimum() {
        var perlin = NoiseGraph.create().perlin();
        var bulk = new BulkEvaluator(42);
        double[][] column = bulk.fill2DRange(perlin, 1, 3, .2, .3, 20, 1.3);
        double[][] row = bulk.fill2DRange(perlin, 3, 1, .2, .3, 1.2, 20);
        for (int i = 0; i < 3; i++) {
            assertEquals(perlin.evaluate2D(42, .2, .3 + i * .5), column[i][0]);
            assertEquals(perlin.evaluate2D(42, .2 + i * .5, .3), row[0][i]);
        }
    }
}
