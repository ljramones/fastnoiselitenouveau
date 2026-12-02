package com.cognitivedynamics.noisegen.graph;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.NoiseTypes;
import com.cognitivedynamics.noisegen.Vector2d;
import com.cognitivedynamics.noisegen.Vector3d;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;
import com.cognitivedynamics.noisegen.generators.WaveletNoiseGen;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.FBmNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.PingPongNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SettingsSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SimplexSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SparseConvolutionSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.WaveletSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.warp.GradientWarpNode;
import com.cognitivedynamics.noisegen.spatial.SparseConvolutionNoise;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Proves that the graph nodes added for FastNoiseLite parity reproduce the facade.
 *
 * <p>Where the node performs the same arithmetic as the facade (source nodes, rotations,
 * gradient warp, settings node) results are compared bit for bit. Fractal nodes accumulate in
 * double precision while the facade accumulates octaves in float and scales coordinates once
 * per octave by {@code lacunarity^i} instead of repeatedly; those are compared within
 * {@link #FRACTAL_TOLERANCE}, which bounds the float rounding of a few octave sums.
 */
@DisplayName("Graph parity with FastNoiseLite")
class FastNoiseLiteParityTest {

    private static final double FRACTAL_TOLERANCE = 1e-6;
    private static final NoiseGraph G = NoiseGraph.create();

    /** Deterministic sample points spanning negative, small and large coordinates. */
    private static double[][] points(int count, int dims, long seed, double range) {
        Random random = new Random(seed);
        double[][] result = new double[count][dims];
        for (double[] p : result) {
            for (int d = 0; d < dims; d++) p[d] = (random.nextDouble() * 2 - 1) * range;
        }
        return result;
    }

    private static void assertBits(double expected, double actual, String where) {
        assertEquals(Double.doubleToLongBits(expected), Double.doubleToLongBits(actual),
                () -> where + ": expected " + expected + " but was " + actual);
    }

    @Nested
    @DisplayName("Simplex 3D rotation")
    class SimplexRotation {

        @ParameterizedTest
        @EnumSource(FastNoiseLite.RotationType3D.class)
        void matchesFacadeBitForBit(FastNoiseLite.RotationType3D rotation) {
            for (boolean smooth : new boolean[] {false, true}) {
                FastNoiseLite fnl = new FastNoiseLite(4242);
                fnl.SetNoiseType(smooth ? FastNoiseLite.NoiseType.OpenSimplex2S : FastNoiseLite.NoiseType.OpenSimplex2);
                fnl.SetFrequency(0.037f);
                fnl.SetRotationType3D(rotation);
                SimplexSourceNode node = new SimplexSourceNode(smooth, (double) 0.037f,
                        NoiseTypes.RotationType3D.values()[rotation.ordinal()]);
                for (double[] p : points(500, 3, 1, 1000)) {
                    assertBits(fnl.getNoiseWithSeed(4242, p[0], p[1], p[2]), node.evaluate3D(4242, p[0], p[1], p[2]),
                            rotation + " smooth=" + smooth);
                }
                for (double[] p : points(200, 2, 2, 1000)) {
                    assertBits(fnl.getNoiseWithSeed(4242, p[0], p[1]), node.evaluate2D(4242, p[0], p[1]),
                            "2D " + rotation);
                }
            }
        }

        @Test
        @DisplayName("default rotation keeps the pre-existing output")
        void defaultUnchanged() {
            SimplexSourceNode legacy = new SimplexSourceNode(false, 0.5);
            SimplexNoiseGen gen = new SimplexNoiseGen(false);
            for (double[] p : points(300, 3, 3, 200)) {
                double x = p[0] * 0.5, y = p[1] * 0.5, z = p[2] * 0.5;
                double r = SimplexNoiseGen.rotation3D(x, y, z);
                // The formula the node used before rotation became configurable.
                assertBits(gen.single3D(7, r - x, r - y, r - z), legacy.evaluate3D(7, p[0], p[1], p[2]), "legacy");
            }
            assertEquals(NoiseTypes.RotationType3D.None, legacy.getRotation());
            assertEquals(NoiseTypes.RotationType3D.None, legacy.frequency(2).getRotation());
        }

        @Test
        @DisplayName("rotation changes 3D output and survives frequency()")
        void rotationTakesEffect() {
            SimplexSourceNode xy = G.simplex(NoiseTypes.RotationType3D.ImproveXYPlanes).frequency(0.1);
            assertEquals(NoiseTypes.RotationType3D.ImproveXYPlanes, xy.getRotation());
            SimplexSourceNode none = xy.rotation(NoiseTypes.RotationType3D.None);
            int differing = 0;
            for (double[] p : points(100, 3, 4, 100)) {
                if (xy.evaluate3D(1, p[0], p[1], p[2]) != none.evaluate3D(1, p[0], p[1], p[2])) differing++;
            }
            assertTrue(differing > 90, "rotation should change nearly every 3D sample: " + differing);
            assertThrows(IllegalArgumentException.class, () -> new SimplexSourceNode(false, 1, null));
        }
    }

    @Nested
    @DisplayName("FBm weighted strength")
    class FBmWeighted {

        private FastNoiseLite facade(float weightedStrength, float lacunarity) {
            FastNoiseLite fnl = new FastNoiseLite(99);
            fnl.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
            fnl.SetFrequency(0.02f);
            fnl.SetFractalType(FastNoiseLite.FractalType.FBm);
            fnl.SetFractalOctaves(5);
            fnl.SetFractalLacunarity(lacunarity);
            fnl.SetFractalGain(0.6f);
            fnl.SetFractalWeightedStrength(weightedStrength);
            return fnl;
        }

        @Test
        void matchesFacadeWithinFloatRounding() {
            for (float lacunarity : new float[] {2.0f, 1.87f}) {
                FastNoiseLite fnl = facade(0.7f, lacunarity);
                FBmNode node = G.fbm(G.simplex().frequency((double) 0.02f), 5, lacunarity, (double) 0.6f, (double) 0.7f);
                double max2 = 0, max3 = 0;
                for (double[] p : points(2000, 3, 5, 3000)) {
                    max2 = Math.max(max2, Math.abs(fnl.getNoiseWithSeed(99, p[0], p[1]) - node.evaluate2D(99, p[0], p[1])));
                    max3 = Math.max(max3, Math.abs(fnl.getNoiseWithSeed(99, p[0], p[1], p[2])
                            - node.evaluate3D(99, p[0], p[1], p[2])));
                }
                assertTrue(max2 < FRACTAL_TOLERANCE, "2D max difference " + max2);
                assertTrue(max3 < FRACTAL_TOLERANCE, "3D max difference " + max3);
            }
        }

        @Test
        @DisplayName("weighting is applied: it moves the output, and the facade agrees")
        void weightingTakesEffect() {
            FBmNode unweighted = G.fbm(G.simplex().frequency((double) 0.02f), 5, 2.0, (double) 0.6f);
            FBmNode weighted = unweighted.withWeightedStrength(0.7);
            FastNoiseLite fnlUnweighted = facade(0f, 2f);
            double maxShift = 0;
            for (double[] p : points(500, 2, 6, 3000)) {
                double w = weighted.evaluate2D(99, p[0], p[1]);
                maxShift = Math.max(maxShift, Math.abs(w - unweighted.evaluate2D(99, p[0], p[1])));
                assertEquals(fnlUnweighted.getNoiseWithSeed(99, p[0], p[1]), unweighted.evaluate2D(99, p[0], p[1]),
                        FRACTAL_TOLERANCE);
            }
            assertTrue(maxShift > 0.05, "weighted strength 0.7 should visibly change FBm: " + maxShift);
        }

        @Test
        @DisplayName("default weighted strength 0 leaves output bit-identical")
        void zeroIsIdentity() {
            FBmNode legacy = new FBmNode(G.perlin().frequency(0.03), 4, 2.0, 0.5);
            FBmNode explicitZero = new FBmNode(G.perlin().frequency(0.03), 4, 2.0, 0.5, 0.0);
            assertEquals(0.0, legacy.getWeightedStrength());
            for (double[] p : points(300, 4, 7, 500)) {
                assertBits(legacy.evaluate2D(5, p[0], p[1]), explicitZero.evaluate2D(5, p[0], p[1]), "2D");
                assertBits(legacy.evaluate3D(5, p[0], p[1], p[2]), explicitZero.evaluate3D(5, p[0], p[1], p[2]), "3D");
            }
            assertThrows(IllegalArgumentException.class, () -> legacy.withWeightedStrength(Double.NaN));
        }
    }

    @Nested
    @DisplayName("PingPong")
    class PingPong {

        private FastNoiseLite facade(FastNoiseLite.NoiseType type, float strength, float weighted) {
            FastNoiseLite fnl = new FastNoiseLite(321);
            fnl.SetNoiseType(type);
            fnl.SetFrequency(0.015f);
            fnl.SetFractalType(FastNoiseLite.FractalType.PingPong);
            fnl.SetFractalOctaves(4);
            fnl.SetFractalLacunarity(2.0f);
            fnl.SetFractalGain(0.5f);
            fnl.SetFractalPingPongStrength(strength);
            fnl.SetFractalWeightedStrength(weighted);
            return fnl;
        }

        @Test
        void matchesFacade2D3DWithinFloatRounding() {
            float[][] params = {{2.0f, 0f}, {2.5f, 0.4f}, {1.3f, 1.0f}};
            for (float[] param : params) {
                FastNoiseLite fnl = facade(FastNoiseLite.NoiseType.OpenSimplex2, param[0], param[1]);
                PingPongNode node = G.pingPong(G.simplex().frequency((double) 0.015f), 4, 2.0, 0.5, param[0], param[1]);
                for (double[] p : points(2000, 3, 8, 5000)) {
                    assertEquals(fnl.getNoiseWithSeed(321, p[0], p[1]), node.evaluate2D(321, p[0], p[1]),
                            FRACTAL_TOLERANCE, "2D strength " + param[0]);
                    assertEquals(fnl.getNoiseWithSeed(321, p[0], p[1], p[2]), node.evaluate3D(321, p[0], p[1], p[2]),
                            FRACTAL_TOLERANCE, "3D strength " + param[0]);
                }
            }
        }

        @Test
        void matchesFacadeForPerlinAnd4D() {
            FastNoiseLite perlin = facade(FastNoiseLite.NoiseType.Perlin, 2.0f, 0.3f);
            PingPongNode perlinNode = G.pingPong(G.perlin().frequency((double) 0.015f), 4, 2.0, 0.5, 2.0, (double) 0.3f);
            // Facade 4D always samples 4D simplex.
            PingPongNode node4D = G.pingPong(G.simplex4D().frequency((double) 0.015f), 4, 2.0, 0.5, 2.0, (double) 0.3f);
            for (double[] p : points(1000, 4, 9, 2000)) {
                assertEquals(perlin.getNoiseWithSeed(321, p[0], p[1], p[2]), perlinNode.evaluate3D(321, p[0], p[1], p[2]),
                        FRACTAL_TOLERANCE);
                assertEquals(perlin.getNoiseWithSeed(321, p[0], p[1], p[2], p[3]),
                        node4D.evaluate4D(321, p[0], p[1], p[2], p[3]), FRACTAL_TOLERANCE);
            }
        }

        @Test
        void fluentDefaultsMatchFacadeDefaults() {
            PingPongNode node = G.simplex().frequency((double) 0.015f).pingPong(4);
            assertEquals(2.0, node.getPingPongStrength());
            assertEquals(0.0, node.getWeightedStrength());
            assertEquals("PingPong", node.getNodeType());
            FastNoiseLite fnl = facade(FastNoiseLite.NoiseType.OpenSimplex2, 2.0f, 0f);
            for (double[] p : points(200, 2, 10, 1000)) {
                assertEquals(fnl.getNoiseWithSeed(321, p[0], p[1]), node.evaluate2D(321, p[0], p[1]), FRACTAL_TOLERANCE);
            }
            assertEquals(3.0, node.withPingPongStrength(3).getPingPongStrength());
            assertEquals(0.5, node.withWeightedStrength(0.5).getWeightedStrength());
            assertThrows(IllegalArgumentException.class, () -> node.withPingPongStrength(Double.POSITIVE_INFINITY));
            assertThrows(IllegalArgumentException.class, () -> G.pingPong(G.simplex(), 0));
        }
    }

    @Nested
    @DisplayName("Gradient domain warp")
    class GradientWarp {

        private FastNoiseLite facade(int seed, FastNoiseLite.DomainWarpType type, GradientWarpNode.Mode mode,
                                     FastNoiseLite.RotationType3D rotation) {
            FastNoiseLite fnl = new FastNoiseLite(seed);
            fnl.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
            fnl.SetFrequency(0.013f);
            fnl.SetDomainWarpType(type);
            fnl.SetDomainWarpAmp(37.5f);
            fnl.SetFractalType(switch (mode) {
                case Single -> FastNoiseLite.FractalType.None;
                case Progressive -> FastNoiseLite.FractalType.DomainWarpProgressive;
                case Independent -> FastNoiseLite.FractalType.DomainWarpIndependent;
            });
            fnl.SetFractalOctaves(4);
            fnl.SetFractalLacunarity(2.3f);
            fnl.SetFractalGain(0.45f);
            fnl.SetRotationType3D(rotation);
            return fnl;
        }

        private GradientWarpNode node(FastNoiseLite.DomainWarpType type, GradientWarpNode.Mode mode,
                                      FastNoiseLite.RotationType3D rotation) {
            NoiseTypes.RotationType3D r = NoiseTypes.RotationType3D.values()[rotation.ordinal()];
            return G.gradientWarp(new SimplexSourceNode(false, (double) 0.013f, r),
                    NoiseTypes.DomainWarpType.values()[type.ordinal()], 37.5f, 0.013f,
                    mode, 4, 2.3f, 0.45f, r);
        }

        @ParameterizedTest
        @EnumSource(FastNoiseLite.DomainWarpType.class)
        void matchesFacadeBitForBit(FastNoiseLite.DomainWarpType type) {
            for (GradientWarpNode.Mode mode : GradientWarpNode.Mode.values()) {
                for (FastNoiseLite.RotationType3D rotation : FastNoiseLite.RotationType3D.values()) {
                    FastNoiseLite fnl = facade(77, type, mode, rotation);
                    GradientWarpNode node = node(type, mode, rotation);
                    String label = type + "/" + mode + "/" + rotation;
                    for (double[] p : points(150, 3, 11, 4000)) {
                        Vector2d v2 = new Vector2d(p[0], p[1]);
                        fnl.DomainWarp(v2);
                        assertBits(fnl.getNoiseWithSeed(77, v2.x, v2.y), node.evaluate2D(77, p[0], p[1]), label + " 2D");
                        Vector3d v3 = new Vector3d(p[0], p[1], p[2]);
                        fnl.DomainWarp(v3);
                        assertBits(fnl.getNoiseWithSeed(77, v3.x, v3.y, v3.z), node.evaluate3D(77, p[0], p[1], p[2]),
                                label + " 3D");
                    }
                }
            }
        }

        @Test
        @DisplayName("evaluation seed drives the warp, including colliding cache slots")
        void seedDrivesWarp() {
            GradientWarpNode node = node(FastNoiseLite.DomainWarpType.OpenSimplex2,
                    GradientWarpNode.Mode.Progressive, FastNoiseLite.RotationType3D.None);
            int[] seeds = {3, 19, 3, -13, 35, 19, Integer.MIN_VALUE, 3};   // 3, 19, -13 and 35 share a slot
            double[][] pts = points(40, 2, 12, 1000);
            for (int seed : seeds) {
                FastNoiseLite fnl = facade(seed, FastNoiseLite.DomainWarpType.OpenSimplex2,
                        GradientWarpNode.Mode.Progressive, FastNoiseLite.RotationType3D.None);
                for (double[] p : pts) {
                    Vector2d v = new Vector2d(p[0], p[1]);
                    fnl.DomainWarp(v);
                    assertBits(fnl.getNoiseWithSeed(seed, v.x, v.y), node.evaluate2D(seed, p[0], p[1]), "seed " + seed);
                }
            }
        }

        @Test
        @DisplayName("warping actually displaces the source, by at most the bounded amplitude")
        void warpDisplaces() {
            NoiseNode constantX = new NoiseNode() {
                @Override
                public double evaluate2D(int seed, double x, double y) {
                    return x;
                }

                @Override
                public double evaluate3D(int seed, double x, double y, double z) {
                    return x;
                }

                @Override
                public String getNodeType() {
                    return "X";
                }
            };
            GradientWarpNode warp = constantX.gradientWarp(NoiseTypes.DomainWarpType.BasicGrid, 20f, 0.05f);
            assertEquals(GradientWarpNode.Mode.Single, warp.getMode());
            double maxDisplacement = 0;
            for (double[] p : points(500, 2, 13, 1000)) {
                maxDisplacement = Math.max(maxDisplacement, Math.abs(warp.evaluate2D(1, p[0], p[1]) - p[0]));
            }
            // Single mode scales the amplitude by the default fractal bounding 1/1.75, as upstream does.
            assertTrue(maxDisplacement > 1, "warp should displace: " + maxDisplacement);
            assertTrue(maxDisplacement <= 20 / 1.75 + 1e-3, "warp exceeds bounded amplitude: " + maxDisplacement);
            assertFalse(warp.supports4D());
            assertThrows(UnsupportedOperationException.class, () -> warp.evaluate4D(1, 0, 0, 0, 0));
        }

        @Test
        void validatesArguments() {
            NoiseNode src = G.simplex();
            NoiseTypes.DomainWarpType t = NoiseTypes.DomainWarpType.OpenSimplex2;
            assertThrows(IllegalArgumentException.class, () -> new GradientWarpNode(null, t, 1f, 1f));
            assertThrows(IllegalArgumentException.class, () -> new GradientWarpNode(src, null, 1f, 1f));
            assertThrows(IllegalArgumentException.class, () -> new GradientWarpNode(src, t, Float.NaN, 1f));
            assertThrows(IllegalArgumentException.class, () -> new GradientWarpNode(src, t, 1f, Float.POSITIVE_INFINITY));
            GradientWarpNode ok = new GradientWarpNode(src, t, 1f, 1f);
            assertThrows(IllegalArgumentException.class, () -> ok.withFractal(GradientWarpNode.Mode.Single, 0, 2f, 0.5f));
            assertThrows(IllegalArgumentException.class, () -> ok.withFractal(null, 3, 2f, 0.5f));
            assertThrows(IllegalArgumentException.class, () -> ok.withFractal(GradientWarpNode.Mode.Single, 3, Float.NaN, 0.5f));
            assertThrows(IllegalArgumentException.class, () -> ok.withRotation(null));
        }

        @Test
        @DisplayName("concurrent evaluation matches sequential results")
        void threadSafe() throws Exception {
            GradientWarpNode node = node(FastNoiseLite.DomainWarpType.OpenSimplex2Reduced,
                    GradientWarpNode.Mode.Independent, FastNoiseLite.RotationType3D.ImproveXZPlanes);
            double[][] pts = points(400, 3, 14, 2000);
            double[] expected = new double[pts.length];
            for (int i = 0; i < pts.length; i++) expected[i] = node.evaluate3D(i % 40, pts[i][0], pts[i][1], pts[i][2]);
            GradientWarpNode fresh = node(FastNoiseLite.DomainWarpType.OpenSimplex2Reduced,
                    GradientWarpNode.Mode.Independent, FastNoiseLite.RotationType3D.ImproveXZPlanes);
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Future<?>> futures = new ArrayList<>();
                for (int t = 0; t < 8; t++) {
                    final int offset = t;
                    futures.add(pool.submit(() -> {
                        for (int rep = 0; rep < 5; rep++) {
                            for (int k = 0; k < pts.length; k++) {
                                int i = (k + offset * 37) % pts.length;
                                assertBits(expected[i], fresh.evaluate3D(i % 40, pts[i][0], pts[i][1], pts[i][2]), "thread");
                            }
                        }
                    }));
                }
                for (Future<?> f : futures) f.get();
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("Wavelet and sparse convolution sources")
    class ExtensionSources {

        @Test
        @DisplayName("wavelet node samples the generator exactly at the tile seed")
        void waveletMatchesGenerator() {
            WaveletSourceNode node = G.wavelet(555, 32).frequency(0.75);
            WaveletNoiseGen gen = new WaveletNoiseGen(555, 32);
            Random random = new Random(15);
            for (int i = 0; i < 500; i++) {
                // Scaled coordinates inside the first tile, where no wrapping occurs.
                double x = random.nextDouble() * 32 / 0.75, y = random.nextDouble() * 32 / 0.75;
                double z = random.nextDouble() * 32 / 0.75;
                assertBits(gen.sample2D((float) (x * 0.75), (float) (y * 0.75)), node.evaluate2D(555, x, y), "2D");
                assertBits(gen.sample3D((float) (x * 0.75), (float) (y * 0.75), (float) (z * 0.75)),
                        node.evaluate3D(555, x, y, z), "3D");
            }
            assertEquals(555, node.getTileSeed());
            assertEquals(32, node.getTileSize());
            assertFalse(node.supports4D());
            assertThrows(IllegalArgumentException.class, () -> G.wavelet(1, 33));
        }

        @Test
        @DisplayName("wavelet seeds translate the tile and keep precision at large coordinates")
        void waveletSeedsAndPeriodicity() {
            WaveletSourceNode node = G.wavelet(9, 64);
            int differing = 0;
            for (double[] p : points(200, 2, 16, 500)) {
                double base = node.evaluate2D(9, p[0], p[1]);
                if (base != node.evaluate2D(10, p[0], p[1])) differing++;
                // Periodic in the tile size for every seed.
                assertEquals(node.evaluate2D(10, p[0], p[1]), node.evaluate2D(10, p[0] + 64 * 1e6, p[1] - 64 * 3e5), 1e-4);
            }
            assertTrue(differing > 190, "a different seed should give a different field: " + differing);
            // Rebuilding the node reproduces the same field (deterministic tiles and shifts).
            WaveletSourceNode again = G.wavelet(9, 64);
            for (double[] p : points(50, 3, 17, 500)) {
                assertBits(node.evaluate3D(-4, p[0], p[1], p[2]), again.evaluate3D(-4, p[0], p[1], p[2]), "rebuild");
            }
        }

        @Test
        @DisplayName("sparse convolution node equals the generator for every seed")
        void sparseMatchesGenerator() {
            SparseConvolutionSourceNode node = new SparseConvolutionSourceNode(0.4f, 1.7f, 0.31);
            int[] seeds = {0, 16, 1, -1, 17, 0, 123456, 16};
            for (int seed : seeds) {
                SparseConvolutionNoise gen = new SparseConvolutionNoise(seed, 0.4f, 1.7f);
                for (double[] p : points(60, 3, 18 + seed, 300)) {
                    assertBits(gen.getNoise(p[0] * 0.31, p[1] * 0.31), node.evaluate2D(seed, p[0], p[1]), "2D " + seed);
                    assertBits(gen.getNoise(p[0] * 0.31, p[1] * 0.31, p[2] * 0.31),
                            node.evaluate3D(seed, p[0], p[1], p[2]), "3D " + seed);
                }
            }
            SparseConvolutionSourceNode defaults = G.sparseConvolution();
            assertEquals(0.2f, defaults.getDensity());
            assertEquals(2.5f, defaults.getKernelRadius());
            assertEquals(0.5, defaults.frequency(0.5).getFrequency());
            assertThrows(IllegalArgumentException.class, () -> G.sparseConvolution(-1f, 2f));
            assertThrows(IllegalArgumentException.class, () -> G.sparseConvolution(0.2f, 0f));
            assertThrows(IllegalArgumentException.class, () -> new SparseConvolutionSourceNode(0.2f, 2f, Double.NaN));
        }
    }

    @Nested
    @DisplayName("Settings source node")
    class SettingsNode {

        @Test
        @DisplayName("reproduces every noise type, fractal type and rotation bit for bit")
        void matchesFacadeForAllConfigurations() {
            for (FastNoiseLite.NoiseType noiseType : FastNoiseLite.NoiseType.values()) {
                for (FastNoiseLite.FractalType fractal : FastNoiseLite.FractalType.values()) {
                    for (FastNoiseLite.RotationType3D rotation : FastNoiseLite.RotationType3D.values()) {
                        NoiseSettings settings = NoiseSettings.defaults()
                                .withSeed(2024)
                                .withFrequency(0.021f)
                                .withNoiseType(noiseType)
                                .withFractalType(fractal)
                                .withRotationType3D(rotation)
                                .withFractalOctaves(3)
                                .withFractalWeightedStrength(0.3f)
                                .withCellularReturnType(FastNoiseLite.CellularReturnType.Distance2Sub);
                        FastNoiseLite fnl = settings.toNoise();
                        SettingsSourceNode node = G.fastNoiseLite(settings);
                        String label = noiseType + "/" + fractal + "/" + rotation;
                        for (double[] p : points(20, 4, 19, 800)) {
                            assertBits(fnl.GetNoise((float) p[0], (float) p[1]),
                                    node.evaluate2D(2024, (float) p[0], (float) p[1]), label);
                            assertBits(fnl.getNoiseWithSeed(2024, p[0], p[1], p[2]),
                                    node.evaluate3D(2024, p[0], p[1], p[2]), label);
                            assertBits(fnl.getNoiseWithSeed(2024, p[0], p[1], p[2], p[3]),
                                    node.evaluate4D(2024, p[0], p[1], p[2], p[3]), label);
                        }
                    }
                }
            }
        }

        @Test
        void evaluationSeedReplacesSettingsSeed() {
            SettingsSourceNode node = G.fastNoiseLite(NoiseSettings.defaults().withSeed(1));
            FastNoiseLite other = NoiseSettings.defaults().withSeed(500).toNoise();
            assertBits(other.GetNoise(12.5f, -3.25f), node.evaluate2D(500, 12.5f, -3.25f), "seed");
            assertTrue(node.supports4D());
            assertThrows(IllegalArgumentException.class, () -> G.fastNoiseLite(null));
        }
    }
}
