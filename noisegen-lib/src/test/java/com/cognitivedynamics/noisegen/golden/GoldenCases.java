package com.cognitivedynamics.noisegen.golden;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.DomainWarpType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import com.cognitivedynamics.noisegen.NoiseSeeds;
import com.cognitivedynamics.noisegen.NoiseTypes;
import com.cognitivedynamics.noisegen.Vector2;
import com.cognitivedynamics.noisegen.Vector2d;
import com.cognitivedynamics.noisegen.Vector3;
import com.cognitivedynamics.noisegen.Vector3d;
import com.cognitivedynamics.noisegen.Vector4;
import com.cognitivedynamics.noisegen.Vector4d;
import com.cognitivedynamics.noisegen.derivatives.NoiseDerivatives;
import com.cognitivedynamics.noisegen.generators.WaveletNoiseGen;
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.spatial.ChunkedNoise;
import com.cognitivedynamics.noisegen.spatial.DoublePrecisionNoise;
import com.cognitivedynamics.noisegen.spatial.HierarchicalNoise;
import com.cognitivedynamics.noisegen.spatial.LODNoise;
import com.cognitivedynamics.noisegen.spatial.SparseConvolutionNoise;
import com.cognitivedynamics.noisegen.spatial.TiledNoise;
import com.cognitivedynamics.noisegen.spatial.TurbulenceNoise;
import com.cognitivedynamics.noisegen.transforms.ChainedTransform;
import com.cognitivedynamics.noisegen.transforms.ClampTransform;
import com.cognitivedynamics.noisegen.transforms.InvertTransform;
import com.cognitivedynamics.noisegen.transforms.NoiseTransform;
import com.cognitivedynamics.noisegen.transforms.PowerTransform;
import com.cognitivedynamics.noisegen.transforms.QuantizeTransform;
import com.cognitivedynamics.noisegen.transforms.RangeTransform;
import com.cognitivedynamics.noisegen.transforms.RidgeTransform;
import com.cognitivedynamics.noisegen.transforms.TerraceTransform;
import com.cognitivedynamics.noisegen.transforms.TurbulenceTransform;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The single source of truth for every pinned (golden) output.
 *
 * <p>{@link GoldenOutputGenerator} runs these cases to write the CSV fixtures under
 * {@code src/test/resources/golden/}, and {@link GoldenOutputTest} runs the very same cases and
 * compares each result with its fixture by raw IEEE-754 bits. Because both sides share this
 * class, a case can never drift between generator and test.
 *
 * <p>Case ids are slash-separated paths, unique within a category, with no commas.
 */
final class GoldenCases {

    private GoldenCases() {
    }

    /** Seeds used across categories: the upstream default, zero, and a large negative value. */
    static final int[] SEEDS = {1337, 0, -987654321};

    /**
     * Sample points in {x, y, z, w}: two small, two around 1e4 and two around 1e9.
     * Values are chosen to avoid lattice-aligned inputs.
     */
    static final double[][] POINTS = {
        {0.37, -1.81, 2.53, 0.91},
        {13.375, -21.75, 4.125, 7.5},
        {10000.37, -9876.54, 12345.6, 7777.7},
        {-10240.125, 10007.75, -9999.5, 10123.25},
        {1.0e9 + 0.37, -1.0e9 + 123.45, 9.99e8 + 0.25, 1.0e9 - 77.5},
        {-1.23456789e9, 9.87654321e8, -1.0e9 - 0.625, 1.5e9},
    };

    /** One golden category, stored in its own fixture file. */
    enum Category {
        NOISE("noise.csv", GoldenCases::noise),
        NOISE_PARAMS("noise-params.csv", GoldenCases::noiseParams),
        CELLULAR("cellular.csv", GoldenCases::cellular),
        ROTATION("rotation.csv", GoldenCases::rotation),
        NOISE_4D("noise4d.csv", GoldenCases::noise4D),
        NOISE_1D("noise1d.csv", GoldenCases::noise1D),
        WARP("warp.csv", GoldenCases::warp),
        SPATIAL("spatial.csv", GoldenCases::spatial),
        TRANSFORMS("transforms.csv", GoldenCases::transforms),
        WAVELET("wavelet.csv", GoldenCases::wavelet),
        GRAPH("graph.csv", GoldenCases::graph),
        DERIVATIVES("derivatives.csv", GoldenCases::derivatives),
        SEEDS("seeds.csv", GoldenCases::seeds);

        final String fileName;
        private final Consumer<Recorder> cases;

        Category(String fileName, Consumer<Recorder> cases) {
            this.fileName = fileName;
            this.cases = cases;
        }

        /** Runs every case in this category and returns id to value, in definition order. */
        Map<String, Value> compute() {
            Recorder recorder = new Recorder();
            cases.accept(recorder);
            return recorder.values;
        }
    }

    /** A recorded output: its kind ({@code f} float, {@code d} double, {@code i} int) and raw bits. */
    record Value(char kind, long bits) {

        static Value ofFloat(float v) {
            return new Value('f', Float.floatToRawIntBits(v) & 0xFFFFFFFFL);
        }

        static Value ofDouble(double v) {
            return new Value('d', Double.doubleToRawLongBits(v));
        }

        static Value ofInt(int v) {
            return new Value('i', v & 0xFFFFFFFFL);
        }

        String hexBits() {
            return kind == 'd' ? String.format("%016x", bits) : String.format("%08x", bits);
        }

        /** Human-readable decimal, informational only (the bits are authoritative). */
        String decimal() {
            return switch (kind) {
                case 'f' -> Float.toString(Float.intBitsToFloat((int) bits));
                case 'd' -> Double.toString(Double.longBitsToDouble(bits));
                default -> Integer.toString((int) bits);
            };
        }
    }

    /** Collects outputs under unique ids. */
    static final class Recorder {
        final Map<String, Value> values = new LinkedHashMap<>();

        void f(String id, float v) {
            put(id, Value.ofFloat(v));
        }

        void d(String id, double v) {
            put(id, Value.ofDouble(v));
        }

        void i(String id, int v) {
            put(id, Value.ofInt(v));
        }

        void f2(String id, Vector2 v) {
            f(id + "/x", v.x);
            f(id + "/y", v.y);
        }

        void f3(String id, Vector3 v) {
            f(id + "/x", v.x);
            f(id + "/y", v.y);
            f(id + "/z", v.z);
        }

        void fa(String id, float[] v) {
            for (int k = 0; k < v.length; k++) {
                f(id + "/" + k, v[k]);
            }
        }

        private void put(String id, Value v) {
            if (id.indexOf(',') >= 0) {
                throw new IllegalArgumentException("Golden id contains a comma: " + id);
            }
            if (values.putIfAbsent(id, v) != null) {
                throw new IllegalStateException("Duplicate golden id: " + id);
            }
        }
    }

    private static String id(Object... parts) {
        StringBuilder sb = new StringBuilder();
        for (Object part : parts) {
            if (!sb.isEmpty()) sb.append('/');
            sb.append(part);
        }
        return sb.toString();
    }

    private static float fx(int p) {
        return (float) POINTS[p][0];
    }

    private static float fy(int p) {
        return (float) POINTS[p][1];
    }

    private static float fz(int p) {
        return (float) POINTS[p][2];
    }

    private static float fw(int p) {
        return (float) POINTS[p][3];
    }

    private static FastNoiseLite field(int seed, NoiseType type, FractalType fractal) {
        FastNoiseLite noise = new FastNoiseLite(seed);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        return noise;
    }

    // ==================== Core noise ====================

    /** Every noise type under every fractal type, 2D and 3D, default settings. */
    static void noise(Recorder r) {
        for (NoiseType type : NoiseType.values()) {
            for (FractalType fractal : FractalType.values()) {
                for (int seed : SEEDS) {
                    FastNoiseLite noise = field(seed, type, fractal);
                    for (int p = 0; p < POINTS.length; p++) {
                        double[] q = POINTS[p];
                        String base = id(type, fractal, "s" + seed, "p" + p);
                        r.f(base + "/2D", noise.getNoiseWithSeed(seed, q[0], q[1]));
                        r.f(base + "/3D", noise.getNoiseWithSeed(seed, q[0], q[1], q[2]));
                    }
                    // The float facade entry points used by upstream-style callers.
                    r.f(id(type, fractal, "s" + seed, "float", "2D"), noise.GetNoise(fx(1), fy(1)));
                    r.f(id(type, fractal, "s" + seed, "float", "3D"), noise.GetNoise(fx(1), fy(1), fz(1)));
                }
            }
        }
    }

    /** Non-default fractal parameters and the per-call octave/frequency entry points. */
    static void noiseParams(Recorder r) {
        for (NoiseType type : NoiseType.values()) {
            for (FractalType fractal : FractalType.values()) {
                FastNoiseLite noise = field(-24680, type, fractal);
                noise.SetFrequency(0.023f);
                noise.SetFractalOctaves(5);
                noise.SetFractalLacunarity(2.3f);
                noise.SetFractalGain(0.4f);
                noise.SetFractalWeightedStrength(0.7f);
                noise.SetFractalPingPongStrength(1.5f);
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    String base = id(type, fractal, "p" + p);
                    r.f(base + "/2D", noise.getNoiseWithSeed(-24680, q[0], q[1]));
                    r.f(base + "/3D", noise.getNoiseWithSeed(-24680, q[0], q[1], q[2]));
                    r.f(base + "/oct7/2D", noise.getNoiseWithOctaves(7, q[0], q[1]));
                    r.f(base + "/oct7/3D", noise.getNoiseWithOctaves(7, q[0], q[1], q[2]));
                    r.f(base + "/freq/2D", noise.getNoiseAtFrequency(99, 0.0317, q[0], q[1]));
                    r.f(base + "/freq/3D", noise.getNoiseAtFrequency(99, 0.0317, q[0], q[1], q[2]));
                }
            }
        }
    }

    /** Every cellular distance function and return type, at two jitter settings. */
    static void cellular(Recorder r) {
        for (CellularDistanceFunction distance : CellularDistanceFunction.values()) {
            for (CellularReturnType ret : CellularReturnType.values()) {
                for (float jitter : new float[]{1.0f, 0.45f}) {
                    for (int seed : SEEDS) {
                        FastNoiseLite noise = field(seed, NoiseType.Cellular, FractalType.None);
                        noise.SetCellularDistanceFunction(distance);
                        noise.SetCellularReturnType(ret);
                        noise.SetCellularJitter(jitter);
                        for (int p = 0; p < POINTS.length; p++) {
                            double[] q = POINTS[p];
                            String base = id(distance, ret, "j" + jitter, "s" + seed, "p" + p);
                            r.f(base + "/2D", noise.getNoiseWithSeed(seed, q[0], q[1]));
                            r.f(base + "/3D", noise.getNoiseWithSeed(seed, q[0], q[1], q[2]));
                        }
                    }
                }
            }
        }
    }

    /** Every 3D rotation type for every noise type, single and FBm. */
    static void rotation(Recorder r) {
        for (RotationType3D rotation : RotationType3D.values()) {
            for (NoiseType type : NoiseType.values()) {
                for (FractalType fractal : new FractalType[]{FractalType.None, FractalType.FBm}) {
                    for (int seed : SEEDS) {
                        FastNoiseLite noise = field(seed, type, fractal);
                        noise.SetRotationType3D(rotation);
                        for (int p = 0; p < POINTS.length; p++) {
                            double[] q = POINTS[p];
                            r.f(id(rotation, type, fractal, "s" + seed, "p" + p),
                                    noise.getNoiseWithSeed(seed, q[0], q[1], q[2]));
                        }
                    }
                }
            }
        }
    }

    /** Every noise type under every sampling fractal type, in 4D. */
    static void noise4D(Recorder r) {
        FractalType[] fractals = {FractalType.None, FractalType.FBm, FractalType.Ridged,
            FractalType.PingPong, FractalType.Billow, FractalType.HybridMulti};
        for (NoiseType type : NoiseType.values()) {
            for (FractalType fractal : fractals) {
                for (int seed : SEEDS) {
                    FastNoiseLite noise = field(seed, type, fractal);
                    for (int p = 0; p < POINTS.length; p++) {
                        double[] q = POINTS[p];
                        String base = id(type, fractal, "s" + seed, "p" + p);
                        r.f(base, noise.getNoiseWithSeed(seed, q[0], q[1], q[2], q[3]));
                        r.f(base + "/oct5", noise.getNoiseWithOctaves(5, q[0], q[1], q[2], q[3]));
                        r.f(base + "/freq", noise.getNoiseAtFrequency(7, 0.0417, q[0], q[1], q[2], q[3]));
                    }
                    r.f(id(type, fractal, "s" + seed, "float"), noise.GetNoise(fx(1), fy(1), fz(1), fw(1)));
                }
            }
        }
    }

    /** Every noise type under every sampling fractal type, in 1D. */
    static void noise1D(Recorder r) {
        FractalType[] fractals = {FractalType.None, FractalType.FBm, FractalType.Ridged,
            FractalType.PingPong, FractalType.Billow, FractalType.HybridMulti};
        for (NoiseType type : NoiseType.values()) {
            for (FractalType fractal : fractals) {
                for (int seed : SEEDS) {
                    FastNoiseLite noise = field(seed, type, fractal);
                    for (int p = 0; p < POINTS.length; p++) {
                        double x = POINTS[p][0];
                        String base = id(type, fractal, "s" + seed, "p" + p);
                        r.f(base, noise.getNoiseWithSeed(seed, x));
                        r.f(base + "/oct5", noise.getNoiseWithOctaves(5, x));
                        r.f(base + "/freq", noise.getNoiseAtFrequency(7, 0.0417, x));
                    }
                    r.f(id(type, fractal, "s" + seed, "float"), noise.GetNoise(fx(1)));
                }
            }
        }
    }

    /** Every domain warp type and mode, 2D and 3D, through float and double vectors. */
    static void warp(Recorder r) {
        FractalType[] modes = {FractalType.None, FractalType.DomainWarpProgressive,
            FractalType.DomainWarpIndependent};
        for (DomainWarpType warpType : DomainWarpType.values()) {
            for (FractalType mode : modes) {
                for (RotationType3D rotation : RotationType3D.values()) {
                    for (int seed : SEEDS) {
                        FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, mode);
                        noise.SetDomainWarpType(warpType);
                        noise.SetRotationType3D(rotation);
                        noise.SetDomainWarpAmp(25.5f);
                        noise.SetFrequency(0.0125f);
                        for (int p = 0; p < POINTS.length; p++) {
                            double[] q = POINTS[p];
                            String base = id(warpType, mode, rotation, "s" + seed, "p" + p);
                            Vector2 v2 = new Vector2((float) q[0], (float) q[1]);
                            noise.DomainWarp(v2);
                            r.f2(base + "/f2", v2);
                            Vector3 v3 = new Vector3((float) q[0], (float) q[1], (float) q[2]);
                            noise.DomainWarp(v3);
                            r.f3(base + "/f3", v3);
                            Vector2d d2 = new Vector2d(q[0], q[1]);
                            noise.DomainWarp(d2);
                            r.d(base + "/d2/x", d2.x);
                            r.d(base + "/d2/y", d2.y);
                            Vector3d d3 = new Vector3d(q[0], q[1], q[2]);
                            noise.DomainWarp(d3);
                            r.d(base + "/d3/x", d3.x);
                            r.d(base + "/d3/y", d3.y);
                            r.d(base + "/d3/z", d3.z);
                            Vector4 v4 = new Vector4((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                            noise.DomainWarp(v4);
                            r.f(base + "/f4/x", v4.x);
                            r.f(base + "/f4/y", v4.y);
                            r.f(base + "/f4/z", v4.z);
                            r.f(base + "/f4/w", v4.w);
                            Vector4d d4 = new Vector4d(q[0], q[1], q[2], q[3]);
                            noise.DomainWarp(d4);
                            r.d(base + "/d4/x", d4.x);
                            r.d(base + "/d4/y", d4.y);
                            r.d(base + "/d4/z", d4.z);
                            r.d(base + "/d4/w", d4.w);
                        }
                    }
                }
            }
        }
    }

    // ==================== Spatial ====================

    static void spatial(Recorder r) {
        chunked(r);
        doublePrecision(r);
        hierarchical(r);
        lod(r);
        sparse(r);
        tiled(r);
        turbulence(r);
    }

    private static void chunked(Recorder r) {
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.FBm);
            ChunkedNoise[] variants = {new ChunkedNoise(noise), new ChunkedNoise(noise, 1000.0),
                new ChunkedNoise(noise, 64.5, seed + 7)};
            for (int v = 0; v < variants.length; v++) {
                ChunkedNoise chunks = variants[v];
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    String base = id("Chunked", "v" + v, "s" + seed, "p" + p);
                    r.f(base + "/2D", chunks.getNoise(q[0], q[1]));
                    r.f(base + "/3D", chunks.getNoise(q[0], q[1], q[2]));
                    r.f(base + "/4D", chunks.getNoise(q[0], q[1], q[2], q[3]));
                }
                String base = id("Chunked", "v" + v, "s" + seed, "chunkSeed");
                r.i(base + "/i2", chunks.getChunkSeed(3, -7));
                r.i(base + "/i3", chunks.getChunkSeed(-12, 5, 99));
                r.i(base + "/l2", chunks.getChunkSeed(1L << 40, -3L));
                r.i(base + "/l3", chunks.getChunkSeed(-(1L << 35), 17L, 1L << 33));
                r.i(base + "/l4", chunks.getChunkSeed(2L, -(1L << 50), 0L, 123456789012L));
            }
        }
    }

    private static void doublePrecision(Recorder r) {
        double[][] far = {
            {1.5e15, -2.5e14, 7.77e13, 1.0e12},
            {1_000_000_000_000.5, 2_500_000_000_000.3, -3.25e11, 4.0e10},
        };
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.FBm);
            noise.SetFrequency(0.003f);
            DoublePrecisionNoise[] variants = {new DoublePrecisionNoise(noise),
                new DoublePrecisionNoise(noise, 4096.0)};
            for (int v = 0; v < variants.length; v++) {
                DoublePrecisionNoise dp = variants[v];
                for (int p = 0; p < POINTS.length + far.length; p++) {
                    double[] q = p < POINTS.length ? POINTS[p] : far[p - POINTS.length];
                    String base = id("DoublePrecision", "v" + v, "s" + seed, "p" + p);
                    r.f(base + "/2D", dp.getNoise(q[0], q[1]));
                    r.f(base + "/3D", dp.getNoise(q[0], q[1], q[2]));
                    r.f(base + "/4D", dp.getNoise(q[0], q[1], q[2], q[3]));
                    r.f(base + "/off2D", dp.getNoiseWithOffset(q[0], q[1], 0.125, -0.75));
                    r.f(base + "/off3D", dp.getNoiseWithOffset(q[0], q[1], q[2], 0.125, -0.75, 3.5));
                    r.f(base + "/local", dp.getLocalCoord(q[0]));
                }
            }
        }
    }

    private static void hierarchical(Recorder r) {
        float[] scales = {1f, 0.5f, 0.25f, 0.125f, 0.0625f, 0.3f, 0.16f, 0.064f, 0.01f, 0.0039f};
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.None);
            HierarchicalNoise[] variants = {new HierarchicalNoise(noise, 8),
                new HierarchicalNoise(noise, 6, 0.02f, 2.5f, 0.6f)};
            for (int v = 0; v < variants.length; v++) {
                HierarchicalNoise h = variants[v];
                String hv = id("Hierarchical", "v" + v, "s" + seed);
                for (int p = 0; p < POINTS.length; p++) {
                    float x = fx(p), y = fy(p), z = fz(p), w = fw(p);
                    String base = id(hv, "p" + p);
                    for (int level = 0; level < h.getMaxLevels(); level++) {
                        r.f(id(base, "level" + level, "2D"), h.sampleLevel(x, y, level));
                        r.f(id(base, "level" + level, "3D"), h.sampleLevel(x, y, z, level));
                        r.f(id(base, "delta" + level, "2D"), h.sampleLevelDelta(x, y, level));
                        r.f(id(base, "delta" + level, "3D"), h.sampleLevelDelta(x, y, z, level));
                    }
                    r.f(id(base, "cumulative", "2D"), h.sampleCumulative(x, y, 4));
                    r.f(id(base, "cumulative", "3D"), h.sampleCumulative(x, y, z, 5));
                    r.f(id(base, "cumulative", "4D"), h.sampleCumulative(x, y, z, w, 3));
                    for (float scale : new float[]{1f, 0.3f, 0.125f, 0.01f}) {
                        r.f(id(base, "adaptive" + scale, "2D"), h.sampleAdaptive(x, y, scale));
                        r.f(id(base, "adaptive" + scale, "3D"), h.sampleAdaptive(x, y, z, scale));
                    }
                    r.f(id(base, "quadtree"), h.sampleQuadtreeNode(x, y, 2, 5));
                    r.f(id(base, "octree"), h.sampleOctreeNode(x, y, z, 1, 4));
                }
                for (float scale : scales) {
                    r.i(id(hv, "scaleToLevel", scale), h.scaleToLevel(scale));
                }
                // Exact powers of the lacunarity sit on a truncation boundary of the logarithm.
                for (int k = 1; k <= 4; k++) {
                    float exact = (float) StrictMath.pow(1.0 / h.getLacunarity(), k);
                    r.i(id(hv, "scaleToLevel", "exact" + k), h.scaleToLevel(exact));
                }
                for (int level = 0; level < h.getMaxLevels(); level++) {
                    r.f(id(hv, "levelToScale", level), h.levelToScale(level));
                    r.f(id(hv, "frequency", level), h.getFrequency(level));
                    r.f(id(hv, "amplitude", level), h.getAmplitude(level));
                }
            }
        }
    }

    private static void lod(Recorder r) {
        float[] distances = {0f, 5f, 10f, 50f, 123.4f, 455f, 500f, 899f, 1e4f};
        float[] scales = {1f, 0.5f, 0.25f, 0.125f, 0.3f, 0.07f, 0.0009f, 0f};
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.FBm);
            LODNoise[] variants = {new LODNoise(noise, 8), new LODNoise(noise, 8, 2, 10f, 900f)};
            for (int v = 0; v < variants.length; v++) {
                LODNoise lod = variants[v];
                String lv = id("LOD", "v" + v, "s" + seed);
                for (int p = 0; p < POINTS.length; p++) {
                    float x = fx(p), y = fy(p), z = fz(p), w = fw(p);
                    String base = id(lv, "p" + p);
                    for (float d : distances) {
                        r.f(id(base, "dist" + d, "2D"), lod.getNoise(x, y, d));
                        r.f(id(base, "dist" + d, "3D"), lod.getNoise(x, y, z, d));
                        r.f(id(base, "dist" + d, "4D"), lod.getNoise(x, y, z, w, d));
                    }
                    for (float s : scales) {
                        r.f(id(base, "scale" + s, "2D"), lod.getNoiseByScale(x, y, s));
                        r.f(id(base, "scale" + s, "3D"), lod.getNoiseByScale(x, y, z, s));
                    }
                    for (int octaves = 1; octaves <= 8; octaves++) {
                        r.f(id(base, "oct" + octaves, "2D"), lod.getNoiseWithOctaves(x, y, octaves));
                        r.f(id(base, "oct" + octaves, "3D"), lod.getNoiseWithOctaves(x, y, z, octaves));
                    }
                }
                for (float d : distances) {
                    r.i(id(lv, "calculateOctaves", d), lod.calculateOctaves(d));
                    r.i(id(lv, "lodLevel", d), lod.getLODLevel(d));
                }
                for (float s : scales) {
                    r.i(id(lv, "calculateOctavesByScale", s), lod.calculateOctavesByScale(s));
                }
            }
        }
    }

    private static void sparse(Recorder r) {
        for (int seed : SEEDS) {
            SparseConvolutionNoise[] variants = {new SparseConvolutionNoise(seed),
                new SparseConvolutionNoise(seed, 0.05f, 1.5f), new SparseConvolutionNoise(seed, 3f, 4f),
                new SparseConvolutionNoise(seed, 64f, 1f)};
            for (int v = 0; v < variants.length; v++) {
                SparseConvolutionNoise sc = variants[v];
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    String base = id("Sparse", "v" + v, "s" + seed, "p" + p);
                    r.f(base + "/f2D", sc.getNoise(fx(p), fy(p)));
                    r.f(base + "/f3D", sc.getNoise(fx(p), fy(p), fz(p)));
                    r.f(base + "/d2D", sc.getNoise(q[0], q[1]));
                    r.f(base + "/d3D", sc.getNoise(q[0], q[1], q[2]));
                    r.f(base + "/fbm2D", sc.getFBm(fx(p), fy(p), 4, 2f, 0.5f));
                    r.f(base + "/fbm3D", sc.getFBm(fx(p), fy(p), fz(p), 3, 2.2f, 0.45f));
                }
            }
        }
    }

    private static void tiled(Recorder r) {
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.FBm);
            TiledNoise[] variants = {new TiledNoise(noise, 64f), new TiledNoise(noise, 64.25f, 31.5f),
                new TiledNoise(noise, 64.25f, 31.5f, 16.25f)};
            for (int v = 0; v < variants.length; v++) {
                TiledNoise tiled = variants[v];
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    String base = id("Tiled", "v" + v, "s" + seed, "p" + p);
                    r.f(base + "/f2D", tiled.getNoise(fx(p), fy(p)));
                    r.f(base + "/d2D", tiled.getNoise(q[0], q[1]));
                    r.f(base + "/f3D", tiled.getNoise(fx(p), fy(p), fz(p)));
                    r.f(base + "/d3D", tiled.getNoise(q[0], q[1], q[2]));
                    r.f(base + "/2DWithZ", tiled.getNoise2DWithZ(fx(p), fy(p), fz(p)));
                    r.f(base + "/f4D", tiled.getNoise(fx(p), fy(p), fz(p), fw(p)));
                    r.f(base + "/d4D", tiled.getNoise(q[0], q[1], q[2], q[3]));
                }
                String base = id("Tiled", "v" + v, "s" + seed);
                r.f(base + "/uv", tiled.getNoiseNormalized(0.3f, 0.85f));
                r.f(base + "/uvw", tiled.getNoiseNormalized(0.3f, 0.85f, 0.6f));
            }
        }
    }

    private static void turbulence(Recorder r) {
        for (int seed : SEEDS) {
            FastNoiseLite noise = field(seed, NoiseType.OpenSimplex2, FractalType.None);
            TurbulenceNoise custom = new TurbulenceNoise(noise, 0.037f);
            custom.setLacunarity(2.2f);
            custom.setPersistence(0.45f);
            TurbulenceNoise[] variants = {new TurbulenceNoise(noise), custom};
            for (int v = 0; v < variants.length; v++) {
                TurbulenceNoise t = variants[v];
                for (int p = 0; p < POINTS.length; p++) {
                    float x = fx(p), y = fy(p), z = fz(p), w = fw(p);
                    String base = id("Turbulence", "v" + v, "s" + seed, "p" + p);
                    r.f(base + "/perlin2D", t.perlinTurbulence(x, y, 4));
                    r.f(base + "/perlin3D", t.perlinTurbulence(x, y, z, 4));
                    r.f(base + "/perlin4D", t.perlinTurbulence(x, y, z, w, 3));
                    r.fa(base + "/curl2D", t.curl2D(x, y));
                    r.fa(base + "/curl3D", t.curl3D(x, y, z));
                    r.fa(base + "/curlFBm2D", t.curlFBm2D(x, y, 3));
                    r.fa(base + "/curlFBm3D", t.curlFBm3D(x, y, z, 3));
                    r.f(base + "/warped2D", t.warpedTurbulence(x, y, 4, 12.5f));
                    r.f(base + "/warped3D", t.warpedTurbulence(x, y, z, 3, 12.5f));
                    r.f(base + "/marble", t.marble(x, y, 4, 5f));
                    r.f(base + "/wood", t.wood(x, y, 3, 8f));
                }
            }
        }
    }

    // ==================== Transforms ====================

    static void transforms(Recorder r) {
        float[] inputs = {-1.5f, -1f, -0.999f, -0.75f, -0.5f, -1f / 3, -0.1f, -0f, 0f, 1e-6f,
            0.1f, 0.25f, 1f / 3, 0.5f, 0.6f, 0.75f, 0.999f, 1f, 1.5f};
        Map<String, NoiseTransform> transforms = new LinkedHashMap<>();
        transforms.put("Range()", new RangeTransform());
        transforms.put("Range(-1;1;0;255)", new RangeTransform(-1f, 1f, 0f, 255f));
        transforms.put("Range.normalize", RangeTransform.normalize());
        transforms.put("Range.toMax(10)", RangeTransform.toMax(10f));
        transforms.put("Range.fromNormalized(-3;7)", RangeTransform.fromNormalized(-3f, 7f));
        transforms.put("Power(2)", new PowerTransform(2f));
        transforms.put("Power(0.5)", new PowerTransform(0.5f));
        transforms.put("Power(2.2;signed)", new PowerTransform(2.2f, true));
        transforms.put("Power(0.37;unsigned)", new PowerTransform(0.37f, false));
        transforms.put("Power(3)", new PowerTransform(3f));
        transforms.put("Ridge()", new RidgeTransform());
        transforms.put("Ridge(invert)", new RidgeTransform(true));
        transforms.put("Ridge(false;2.5)", new RidgeTransform(false, 2.5f));
        transforms.put("Ridge(true;0.6)", new RidgeTransform(true, 0.6f));
        transforms.put("Turbulence()", new TurbulenceTransform());
        transforms.put("Turbulence(2;-1)", new TurbulenceTransform(2f, -1f));
        transforms.put("Clamp()", new ClampTransform());
        transforms.put("Clamp(-0.3;0.4)", new ClampTransform(-0.3f, 0.4f));
        transforms.put("Invert()", new InvertTransform());
        transforms.put("Terrace(5)", new TerraceTransform(5));
        transforms.put("Terrace(7;0.3)", new TerraceTransform(7, 0.3f));
        transforms.put("Terrace(4;0.5;inverted)", new TerraceTransform(4, 0.5f, true));
        transforms.put("Terrace.contours(6)", TerraceTransform.contours(6));
        transforms.put("Terrace.smooth(8)", TerraceTransform.smooth(8));
        transforms.put("Quantize(5)", new QuantizeTransform(5));
        transforms.put("Quantize(8;dither)", new QuantizeTransform(8, true));
        transforms.put("Quantize(6;dither;0.5)", new QuantizeTransform(6, true, 0.5f));
        transforms.put("Quantize(steps)", new QuantizeTransform(new float[]{-1f, -0.2f, 0.1f, 0.7f, 1f}));
        transforms.put("Quantize(steps;dither;0.8)",
                new QuantizeTransform(new float[]{-0.8f, 0f, 0.3f, 0.9f}, true, 0.8f));
        transforms.put("Quantize.posterize(4)", QuantizeTransform.posterize(4));
        transforms.put("Quantize.dithered(16)", QuantizeTransform.dithered(16));
        transforms.put("Quantize.exponential(8;2.5)", QuantizeTransform.exponential(8, 2.5f));
        transforms.put("Chained", new ChainedTransform(new RangeTransform(-1f, 1f, -0.9f, 0.9f),
                new PowerTransform(1.7f), new TerraceTransform(6, 0.25f),
                QuantizeTransform.dithered(12)));

        for (Map.Entry<String, NoiseTransform> e : transforms.entrySet()) {
            NoiseTransform t = e.getValue();
            for (int k = 0; k < inputs.length; k++) {
                r.f(id(e.getKey(), "apply", "in" + k), t.apply(inputs[k]));
            }
            for (int seed : SEEDS) {
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    float in = inputs[(p * 3 + 2) % inputs.length];
                    r.f(id(e.getKey(), "applyAt", "s" + seed, "p" + p),
                            t.applyAt(in, seed, q[0], q[1], q[2], q[3]));
                }
            }
        }
    }

    // ==================== Wavelet ====================

    static void wavelet(Recorder r) {
        for (int seed : SEEDS) {
            for (int tile : new int[]{32, 128}) {
                WaveletNoiseGen wave = new WaveletNoiseGen(seed, tile);
                for (int p = 0; p < POINTS.length; p++) {
                    float x = fx(p), y = fy(p), z = fz(p), w = fw(p);
                    String base = id("Wavelet", "t" + tile, "s" + seed, "p" + p);
                    r.f(base + "/2D", wave.sample2D(x, y));
                    r.f(base + "/3D", wave.sample3D(x, y, z));
                    for (int band = 0; band <= 2; band++) {
                        r.f(base + "/band" + band + "/2D", wave.sampleBand2D(x, y, band));
                        r.f(base + "/band" + band + "/3D", wave.sampleBand3D(x, y, z, band));
                    }
                    r.f(base + "/fbm2D", wave.sampleFBm2D(x, y, 4, 2f, 0.5f));
                    r.f(base + "/fbm3D", wave.sampleFBm3D(x, y, z, 3, 2.1f, 0.55f));
                    r.f(base + "/single2D", wave.single2D(seed + 1, x, y));
                    r.f(base + "/single3D", wave.single3D(seed + 1, x, y, z));
                    r.f(base + "/single4D", wave.single4D(seed + 1, x, y, z, w));
                }
            }
        }
    }

    // ==================== Graph ====================

    static void graph(Recorder r) {
        NoiseGraph g = NoiseGraph.create(1337);
        Map<String, NoiseNode> nodes = new LinkedHashMap<>();
        NoiseNode simplex = g.simplex().frequency(0.05);
        NoiseNode perlin = g.perlin().frequency(0.07);
        nodes.put("simplex", g.simplex());
        nodes.put("simplex(0.05)", simplex);
        nodes.put("simplexSmooth", g.simplexSmooth().frequency(0.05));
        nodes.put("perlin(0.07)", perlin);
        nodes.put("value", g.value().frequency(0.09));
        nodes.put("valueCubic", g.valueCubic().frequency(0.09));
        nodes.put("cellular", g.cellular().frequency(0.04));
        nodes.put("cellular(Euclidean;Distance2Add;0.8)",
                g.cellular(NoiseTypes.CellularDistanceFunction.Euclidean,
                        NoiseTypes.CellularReturnType.Distance2Add, 0.8).frequency(0.04));
        nodes.put("cellular(Manhattan;CellValue;1)",
                g.cellular(NoiseTypes.CellularDistanceFunction.Manhattan,
                        NoiseTypes.CellularReturnType.CellValue, 1.0).frequency(0.04));
        nodes.put("constant", g.constant(0.25));
        nodes.put("fbm(simplex;5)", g.fbm(simplex, 5));
        nodes.put("fbm(perlin;4;2.1;0.45)", g.fbm(perlin, 4, 2.1, 0.45));
        nodes.put("ridged(simplex;4)", g.ridged(simplex, 4));
        nodes.put("ridged(value;3;1.9;0.55)", g.ridged(g.value().frequency(0.03), 3, 1.9, 0.55));
        nodes.put("billow(perlin;4)", g.billow(perlin, 4));
        nodes.put("hybridMulti(simplex;5)", g.hybridMulti(simplex, 5));
        nodes.put("add", g.add(simplex, perlin));
        nodes.put("subtract", g.subtract(simplex, perlin));
        nodes.put("multiply", g.multiply(simplex, perlin));
        nodes.put("min", g.min(simplex, perlin));
        nodes.put("max", g.max(simplex, perlin));
        nodes.put("blend", g.blend(simplex, perlin, g.valueCubic().frequency(0.02)));
        nodes.put("scale", g.scale(simplex, 3.5));
        nodes.put("offset", g.offset(perlin, 10, 20, 30));
        nodes.put("clamp", g.clamp(g.fbm(simplex, 4), -0.3, 0.4));
        nodes.put("abs", g.abs(simplex));
        nodes.put("invert", g.invert(perlin));
        nodes.put("transform(Power2)", g.transform(simplex, new PowerTransform(2f)));
        nodes.put("seedOffset(17)", simplex.withSeedOffset(17));
        nodes.put("warp(simplex;perlin;15)", g.warp(simplex, perlin, 15));
        nodes.put("composite", g.hybridMulti(g.warp(simplex, g.fbm(perlin, 3), 8.5), 4)
                .multiply(0.8).add(g.abs(g.ridged(g.cellular().frequency(0.03), 2))));

        Map<String, NoiseNode> nodes4D = new LinkedHashMap<>();
        NoiseNode simplex4D = g.simplex4D().frequency(0.05);
        nodes4D.put("simplex4D", simplex4D);
        nodes4D.put("fbm(simplex4D;4)", g.fbm(simplex4D, 4));
        nodes4D.put("ridged(simplex4D;3)", g.ridged(simplex4D, 3));
        nodes4D.put("constant", g.constant(-0.5));

        for (Map.Entry<String, NoiseNode> e : nodes.entrySet()) {
            for (int seed : SEEDS) {
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    String base = id(e.getKey(), "s" + seed, "p" + p);
                    r.d(base + "/2D", e.getValue().evaluate2D(seed, q[0], q[1]));
                    r.d(base + "/3D", e.getValue().evaluate3D(seed, q[0], q[1], q[2]));
                }
            }
        }
        for (Map.Entry<String, NoiseNode> e : nodes4D.entrySet()) {
            for (int seed : SEEDS) {
                for (int p = 0; p < POINTS.length; p++) {
                    double[] q = POINTS[p];
                    r.d(id(e.getKey(), "s" + seed, "p" + p, "4D"),
                            e.getValue().evaluate4D(seed, q[0], q[1], q[2], q[3]));
                }
            }
        }
    }

    // ==================== Derivatives (values only) ====================

    /** Derivative VALUES only; gradient numerics are not yet frozen. */
    static void derivatives(Recorder r) {
        Object[][] configs = {
            {NoiseType.OpenSimplex2, FractalType.None},
            {NoiseType.OpenSimplex2S, FractalType.None},
            {NoiseType.Perlin, FractalType.FBm},
            {NoiseType.Cellular, FractalType.None},
            {NoiseType.Value, FractalType.Ridged},
            {NoiseType.ValueCubic, FractalType.Billow},
            {NoiseType.OpenSimplex2S, FractalType.PingPong},
            {NoiseType.Perlin, FractalType.HybridMulti},
        };
        for (Object[] config : configs) {
            NoiseType type = (NoiseType) config[0];
            FractalType fractal = (FractalType) config[1];
            for (int seed : SEEDS) {
                FastNoiseLite noise = field(seed, type, fractal);
                for (boolean analytical : new boolean[]{true, false}) {
                    NoiseDerivatives nd = new NoiseDerivatives(noise);
                    nd.setUseAnalytical(analytical);
                    for (int p = 0; p < POINTS.length; p++) {
                        float x = fx(p), y = fy(p), z = fz(p);
                        String base = id(type, fractal, analytical ? "analytical" : "numerical",
                                "s" + seed, "p" + p);
                        r.f(base + "/2D", nd.getNoiseWithGradient2D(x, y).value);
                        r.f(base + "/3D", nd.getNoiseWithGradient3D(x, y, z).value);
                        r.f(base + "/fbm2D", nd.getFBmWithGradient2D(x, y, 4, 2f, 0.5f).value);
                        r.f(base + "/fbm3D", nd.getFBmWithGradient3D(x, y, z, 3, 2.1f, 0.45f).value);
                        var g2 = nd.getNoiseWithGradient2D(x, y);
                        r.f(base + "/2D/dx", g2.dx);
                        r.f(base + "/2D/dy", g2.dy);
                        var g3 = nd.getNoiseWithGradient3D(x, y, z);
                        r.f(base + "/3D/dx", g3.dx);
                        r.f(base + "/3D/dy", g3.dy);
                        r.f(base + "/3D/dz", g3.dz);
                    }
                }
            }
        }
    }

    // ==================== 64-bit seeds ====================

    static void seeds(Recorder r) {
        long[] inputs = {0L, 1L, -1L, 1337L, -987654321L, Long.MIN_VALUE, Long.MAX_VALUE,
            0x9E3779B97F4A7C15L, 0x0123456789ABCDEFL, 1L << 32, (1L << 32) + 1};
        for (int a = 0; a < inputs.length; a++) {
            r.i(id("fromLong", "a" + a), NoiseSeeds.fromLong(inputs[a]));
            for (int b = 0; b < inputs.length; b++) {
                r.i(id("derive", "a" + a, "b" + b), NoiseSeeds.derive(inputs[a], inputs[b]));
                r.i(id("derive", "a" + a, "b" + b, "c" + (inputs.length - 1 - a)),
                        NoiseSeeds.derive(inputs[a], inputs[b], inputs[inputs.length - 1 - a]));
            }
        }
    }
}
