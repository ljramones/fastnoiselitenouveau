package com.cognitivedynamics.noisegen.shaders;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.NoiseGradients;
import com.cognitivedynamics.noisegen.NoiseTypes;
import com.cognitivedynamics.noisegen.fractal.FractalProcessor;
import com.cognitivedynamics.noisegen.generators.CellularNoiseGen;
import com.cognitivedynamics.noisegen.generators.NoiseGenerator;
import com.cognitivedynamics.noisegen.generators.PerlinNoiseGen;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;
import com.cognitivedynamics.noisegen.generators.ValueNoiseGen;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Parity of the Slang port ({@code fastnoiselite.slang}) with the Java implementation.
 *
 * <p>Needs slangc and clang++; without them every test is skipped (aborted) with the reason. slangc is looked up as
 * DynamisGPU's ShaderBuild does: {@code $SLANGC}, {@code $VULKAN_SDK/bin/slangc}, the newest
 * {@code ~/VulkanSDK/<version>/macOS/bin/slangc}, then {@code PATH}; a candidate must run {@code slangc -v}.
 *
 * <p>The module is compiled to C++ ({@code slangc -target cpp -O0}), linked with a small driver
 * ({@code clang++ -O0 -std=c++20 -fwrapv -ffp-contract=off}: wrapping int arithmetic like the GPU, no fused
 * multiply-add like Java and like DynamisGPU's ShaderBuild) and fed bit patterns on stdin. Three levels:
 * <ul>
 * <li>tables, defaults, generators and fractals on lattice-space float coordinates must match Java bit for bit
 *     (no float/double difference arises there: Java's double path is exact on float inputs and lacunarity 2);</li>
 * <li>the facade (frequency, 2D skew, 3D rotations, fractals) and domain warp at world coordinates must agree within
 *     tolerances that follow from float rounding of the scaled coordinates (see {@link #NOISE_TOL_1E3}); the 1e5
 *     band is reported but not asserted;</li>
 * <li>the module, the example kernel and an every-function kernel compile to SPIR-V, pass spirv-val, and compile to
 *     Metal source.</li>
 * </ul>
 * Measured maxima print to stdout (kept in the surefire report).
 */
class SlangParityTest {

    // Why the world-space results differ at all: generators and fractals match Java bit for bit on the same lattice
    // coordinates (the exact tests below), so every difference comes from turning world coordinates into lattice
    // coordinates in float rather than double. Each rounded step (frequency multiply, 2D skew or 3D rotation: up to
    // four steps, octave scaling for lacunarity other than 2) errs by up to half an ulp of the lattice coordinate:
    // ulp(16)/2 ≈ 1e-6 at |x·f| ≈ 10 (|x| = 1e3, f = 0.01). The output error is that times the field's slope, which
    // is a few units per cell for single noise, about twice that for PingPong at strength 2 and for Ridged, and adds
    // per octave because gain × lacunarity ≈ 1. The bounds below are about twice the maxima measured with
    // slangc 2026.1 on arm64 (in brackets), and scale with the coordinate band.

    /** Defaults (P0: f = 0.01, 3 octaves, lacunarity 2), |coordinate| ≤ 1e3 [1.78e-5, OpenSimplex2 PingPong 3D]. */
    static final double NOISE_TOL_1E3_DEFAULTS = 2.5e-5;
    /** All parameter sets, |coordinate| ≤ 1e3 [5.16e-5: P1, f = 0.023, 5 octaves, lacunarity 2.13]. */
    static final double NOISE_TOL_1E3 = 1e-4;
    /** All parameter sets, |coordinate| ≤ 1e4 [4.18e-4]. */
    static final double NOISE_TOL_1E4 = 1e-3;
    /**
     * Domain warp, as |Δ position| / warp amplitude: the displacement is amplitude × noise, so its error is amplitude
     * times the noise error, plus the float rounding of the output position; |coordinate| ≤ 1e3 [2.57e-5].
     */
    static final double WARP_TOL_1E3 = 5e-5;
    /** Domain warp / amplitude, |coordinate| ≤ 1e4 [2.47e-4]. */
    static final double WARP_TOL_1E4 = 5e-4;

    /** Coordinate ranges of the world-space bands: |x|, |y|, |z| up to 1e3, 1e4 and 1e5. */
    private static final float[] BAND_RANGES = {1e3f, 1e4f, 1e5f};

    private static final String RES = "/com/cognitivedynamics/noisegen/shaders/";

    @TempDir
    static Path work;

    private static Path slangc;
    private static Path harness;
    /** Why the tools are unavailable, or null. Each test aborts with it, so reports list them as skipped. */
    private static String missingTools;

    @BeforeAll
    static void buildHarness() throws Exception {
        Optional<Path> s = findSlangc();
        if (s.isEmpty()) {
            missingTools = "slangc not found or not runnable (tried $SLANGC, $VULKAN_SDK/bin/slangc, "
                    + "~/VulkanSDK/*/macOS/bin/slangc, PATH); skipping Slang parity";
        } else if (!runs(List.of("clang++", "--version"))) {
            missingTools = "clang++ not on PATH; skipping Slang parity";
        }
        if (missingTools != null) {
            System.out.println("[slang-parity] " + missingTools);
            return;
        }
        slangc = s.get();

        Files.writeString(work.resolve(NoiseShaders.MODULE_FILE_NAME), NoiseShaders.slangSource());
        Files.writeString(work.resolve(NoiseShaders.EXAMPLE_KERNEL_FILE_NAME), NoiseShaders.exampleKernelSource());
        for (String name : List.of("fnl_parity.slang", "fnl_parity_main.cpp", "fnl_api_check.slang")) {
            try (InputStream in = SlangParityTest.class.getResourceAsStream(RES + name)) {
                if (in == null) throw new IllegalStateException("missing test resource " + name);
                Files.write(work.resolve(name), in.readAllBytes());
            }
        }
        run(List.of(slangc.toString(), "fnl_parity.slang", "-I", work.toString(), "-target", "cpp", "-O0",
                "-o", "fnl_parity.cpp"));
        run(List.of("clang++", "-std=c++20", "-O0", "-fwrapv", "-ffp-contract=off", "-w",
                "fnl_parity.cpp", "fnl_parity_main.cpp", "-o", "fnl_parity"));
        harness = work.resolve("fnl_parity");
        System.out.println("[slang-parity] slangc " + slangc + " (" + firstLine(slangc + " -v") + ")");
    }

    @BeforeEach
    void requireTools() {
        if (missingTools != null) Assumptions.abort(missingTools);
    }

    // ==================== Exact levels ====================

    @Test
    void tablesAndDefaultSettingsMatchJavaExactly() throws Exception {
        Batch b = new Batch();
        int[][] sizes = {{0, 256}, {1, 512}, {2, 256}, {3, 1024}};
        for (int[] t : sizes) {
            for (int i = 0; i < t[1]; i++) {
                int[] w = new int[16];
                w[0] = t[0];
                w[1] = i;
                float expected = switch (t[0]) {
                    case 0 -> NoiseGradients.gradient2D(i);
                    case 1 -> NoiseGradients.randomVector2D(i);
                    case 2 -> NoiseGradients.gradient3D(i);
                    default -> NoiseGradients.randomVector3D(i);
                };
                b.add("table " + t[0], 7, w, 0, 0, 0, Float.floatToRawIntBits(expected), 1f);
            }
        }
        int[] defaults = NoiseShaders.settingsWords(new FastNoiseLite());
        for (int i = 0; i < NoiseShaders.SETTINGS_WORDS; i++) {
            int[] w = new int[16];
            w[0] = i;
            b.add("default settings", 8, w, 0, 0, 0, defaults[i], 1f);
        }
        b.run().assertExact();
    }

    @Test
    void generatorsMatchJavaBitForBit() throws Exception {
        Batch b = new Batch();
        SplittableRandom rnd = new SplittableRandom(11);
        float[][] points = latticePoints(rnd, 160, 300f);
        for (FastNoiseLite.NoiseType type : FastNoiseLite.NoiseType.values()) {
            if (type == FastNoiseLite.NoiseType.Cellular) continue;
            for (int seed : new int[] {1337, -9081, Integer.MIN_VALUE}) {
                FastNoiseLite n = new FastNoiseLite(seed);
                n.SetNoiseType(type);
                addGenerator(b, "gen " + type, n, javaGenerator(n), points);
            }
        }
        for (FastNoiseLite.CellularDistanceFunction d : FastNoiseLite.CellularDistanceFunction.values()) {
            for (FastNoiseLite.CellularReturnType r : FastNoiseLite.CellularReturnType.values()) {
                for (float jitter : new float[] {1.0f, 0.6f, 1.3f}) {
                    FastNoiseLite n = new FastNoiseLite(4242);
                    n.SetNoiseType(FastNoiseLite.NoiseType.Cellular);
                    n.SetCellularDistanceFunction(d);
                    n.SetCellularReturnType(r);
                    n.SetCellularJitter(jitter);
                    addGenerator(b, "gen Cellular " + d + " " + r, n, javaGenerator(n), points);
                }
            }
        }
        b.run().report("generators, lattice space").assertExact();
    }

    @Test
    void fractalsMatchJavaBitForBitAtLacunarityTwo() throws Exception {
        Batch b = new Batch();
        SplittableRandom rnd = new SplittableRandom(12);
        float[][] points = latticePoints(rnd, 48, 60f);
        FastNoiseLite.FractalType[] fractals = {FastNoiseLite.FractalType.FBm, FastNoiseLite.FractalType.Ridged,
            FastNoiseLite.FractalType.PingPong, FastNoiseLite.FractalType.Billow, FastNoiseLite.FractalType.HybridMulti};
        for (FastNoiseLite.NoiseType type : FastNoiseLite.NoiseType.values()) {
            for (FastNoiseLite.FractalType fractal : fractals) {
                for (int p = 0; p < 2; p++) {
                    FastNoiseLite n = new FastNoiseLite(p == 0 ? 1337 : Integer.MAX_VALUE - 1);
                    n.SetNoiseType(type);
                    n.SetFractalType(fractal);
                    n.SetFractalOctaves(p == 0 ? 3 : 5);
                    n.SetFractalGain(p == 0 ? 0.5f : 0.61f);
                    n.SetFractalWeightedStrength(p == 0 ? 0f : 0.45f);
                    n.SetFractalPingPongStrength(p == 0 ? 2f : 2.7f);
                    NoiseConfig cfg = new NoiseConfig();
                    cfg.setOctaves(n.GetFractalOctaves());
                    cfg.setGain(n.GetFractalGain());
                    cfg.setLacunarity(2f);
                    cfg.setWeightedStrength(n.GetFractalWeightedStrength());
                    cfg.setPingPongStrength(n.GetFractalPingPongStrength());
                    FractalProcessor fp = new FractalProcessor(cfg, javaGenerator(n));
                    NoiseTypes.FractalType ft = NoiseTypes.FractalType.values()[fractal.ordinal()];
                    int[] w = NoiseShaders.settingsWords(n);
                    String g = "fractal " + type + " " + fractal;
                    for (float[] q : points) {
                        b.add(g + " 2D", 11, w, q[0], q[1], 0,
                                bits(fp.sample2D(ft, n.GetSeed(), n.GetFractalOctaves(), q[0], q[1])), 1f);
                        b.add(g + " 3D", 12, w, q[0], q[1], q[2],
                                bits(fp.sample3D(ft, n.GetSeed(), n.GetFractalOctaves(), q[0], q[1], q[2])), 1f);
                    }
                }
            }
        }
        b.run().report("fractals, lattice space, lacunarity 2").assertExact();
    }

    // ==================== Facade and warp, float vs double coordinates ====================

    @Test
    void facadeNoiseMatchesJavaWithinFloatCoordinateTolerance() throws Exception {
        FastNoiseLite.FractalType[] fractals = {FastNoiseLite.FractalType.None, FastNoiseLite.FractalType.FBm,
            FastNoiseLite.FractalType.Ridged, FastNoiseLite.FractalType.PingPong, FastNoiseLite.FractalType.Billow,
            FastNoiseLite.FractalType.HybridMulti};
        Map<String, FastNoiseLite> configs = new TreeMap<>();
        for (FastNoiseLite.NoiseType type : FastNoiseLite.NoiseType.values()) {
            for (FastNoiseLite.FractalType fractal : fractals) {
                for (FastNoiseLite.RotationType3D rotation : FastNoiseLite.RotationType3D.values()) {
                    for (int p = 0; p < PARAMS.length; p++) {
                        FastNoiseLite n = PARAMS[p].make();
                        n.SetNoiseType(type);
                        n.SetFractalType(fractal);
                        n.SetRotationType3D(rotation);
                        configs.put("P" + p + " noise " + type + " " + fractal + " " + rotation, n);
                    }
                }
            }
        }
        for (FastNoiseLite.CellularDistanceFunction d : FastNoiseLite.CellularDistanceFunction.values()) {
            for (FastNoiseLite.CellularReturnType r : FastNoiseLite.CellularReturnType.values()) {
                for (float jitter : new float[] {1.0f, 0.6f}) {
                    for (int p = 0; p < 2; p++) {
                        FastNoiseLite n = PARAMS[p].make();
                        n.SetNoiseType(FastNoiseLite.NoiseType.Cellular);
                        n.SetCellularDistanceFunction(d);
                        n.SetCellularReturnType(r);
                        n.SetCellularJitter(jitter);
                        configs.put("P" + p + " cellular " + d + " " + r + " jitter " + jitter, n);
                    }
                }
            }
        }
        Result[] bands = new Result[BAND_RANGES.length];
        for (int band = 0; band < bands.length; band++) {
            Batch b = new Batch();
            SplittableRandom rnd = new SplittableRandom(100 + band);
            for (Map.Entry<String, FastNoiseLite> e : configs.entrySet()) {
                FastNoiseLite n = e.getValue();
                int[] w = NoiseShaders.settingsWords(n);
                // one group per parameter set, noise type, fractal and dimension (rotations merged)
                String g = e.getKey().replaceAll(" (None|ImproveXYPlanes|ImproveXZPlanes)$", "");
                for (int k = 0; k < 24; k++) {
                    float x = coord(rnd, BAND_RANGES[band]);
                    float y = coord(rnd, BAND_RANGES[band]);
                    float z = coord(rnd, BAND_RANGES[band]);
                    if (n.GetRotationType3D() == FastNoiseLite.RotationType3D.None) {
                        b.add(g + " 2D", 0, w, x, y, 0, bits(n.GetNoise(x, y)), 1f);
                    }
                    b.add(g + " 3D", 1, w, x, y, z, bits(n.GetNoise(x, y, z)), 1f);
                }
            }
            bands[band] = b.run().report(String.format("facade noise, |coordinate| <= %.0e", BAND_RANGES[band]));
        }
        bands[0].assertWithin(NOISE_TOL_1E3_DEFAULTS, "P0 ");
        bands[0].assertWithin(NOISE_TOL_1E3, "");
        bands[1].assertWithin(NOISE_TOL_1E4, "");
        // The 1e5 band is reported only: it documents where the float path diverges.
    }

    @Test
    void domainWarpMatchesJavaWithinFloatCoordinateTolerance() throws Exception {
        FastNoiseLite.FractalType[] modes = {FastNoiseLite.FractalType.None,
            FastNoiseLite.FractalType.DomainWarpProgressive, FastNoiseLite.FractalType.DomainWarpIndependent};
        Result[] bands = new Result[BAND_RANGES.length];
        for (int band = 0; band < bands.length; band++) {
            Batch b = new Batch();
            SplittableRandom rnd = new SplittableRandom(200 + band);
            for (FastNoiseLite.DomainWarpType warp : FastNoiseLite.DomainWarpType.values()) {
                for (FastNoiseLite.FractalType mode : modes) {
                    for (FastNoiseLite.RotationType3D rotation : FastNoiseLite.RotationType3D.values()) {
                        for (int p = 0; p < PARAMS.length; p++) {
                            FastNoiseLite n = PARAMS[p].make();
                            float amp = p == 0 ? 30f : 47.5f;
                            n.SetDomainWarpType(warp);
                            n.SetDomainWarpAmp(amp);
                            n.SetFractalType(mode);
                            n.SetRotationType3D(rotation);
                            int[] w = NoiseShaders.settingsWords(n);
                            String g = "P" + p + " warp " + warp + " " + mode;
                            for (int k = 0; k < 24; k++) {
                                float x = coord(rnd, BAND_RANGES[band]);
                                float y = coord(rnd, BAND_RANGES[band]);
                                float z = coord(rnd, BAND_RANGES[band]);
                                if (rotation == FastNoiseLite.RotationType3D.None) {
                                    FastNoiseLite.Vector2 v = new FastNoiseLite.Vector2(x, y);
                                    n.DomainWarp(v);
                                    b.add(g + " 2D", 2, w, x, y, 0, bits(v.x), amp);
                                    b.add(g + " 2D", 3, w, x, y, 0, bits(v.y), amp);
                                }
                                FastNoiseLite.Vector3 v = new FastNoiseLite.Vector3(x, y, z);
                                n.DomainWarp(v);
                                b.add(g + " 3D", 4, w, x, y, z, bits(v.x), amp);
                                b.add(g + " 3D", 5, w, x, y, z, bits(v.y), amp);
                                b.add(g + " 3D", 6, w, x, y, z, bits(v.z), amp);
                            }
                        }
                    }
                }
            }
            bands[band] = b.run().report(String.format("domain warp / amplitude, |coordinate| <= %.0e",
                    BAND_RANGES[band]));
        }
        bands[0].assertWithin(WARP_TOL_1E3, "");
        bands[1].assertWithin(WARP_TOL_1E4, "");
    }

    // ==================== SPIR-V and Metal ====================

    @Test
    void kernelsCompileToValidSpirvAndToMetal() throws Exception {
        Optional<Path> spirvVal = exists(slangc.resolveSibling("spirv-val")).or(() -> which("spirv-val"));
        Assumptions.assumeTrue(spirvVal.isPresent(), "spirv-val not found next to slangc or on PATH");
        // fnl_api_check reaches every public function through `import`; noise_fill_2d is the shipped example and
        // uses #include. Both at -O0, as DynamisGPU's ShaderBuild compiles.
        for (String kernel : List.of("fnl_api_check", "noise_fill_2d")) {
            Path spv = work.resolve(kernel + ".spv");
            run(List.of(slangc.toString(), kernel + ".slang", "-I", work.toString(), "-entry", kernel,
                    "-stage", "compute", "-O0", "-target", "spirv", "-fvk-use-entrypoint-name", "-o", spv.toString()));
            run(List.of(spirvVal.get().toString(), spv.toString()));
            Path metal = work.resolve(kernel + ".metal");
            run(List.of(slangc.toString(), kernel + ".slang", "-I", work.toString(), "-entry", kernel,
                    "-stage", "compute", "-O0", "-target", "metal", "-o", metal.toString()));
            String msl = Files.readString(metal);
            assertTrue(msl.contains("[[kernel]] void " + kernel + "("), kernel + ": no Metal kernel function");
            assertTrue(!Pattern.compile("\\bdouble\\b").matcher(msl).find(), kernel + ": Metal output uses double");
            System.out.printf("[slang-parity] %s: SPIR-V %d bytes (spirv-val OK), Metal %d chars%n", kernel,
                    Files.size(spv), msl.length());
        }
    }

    // ==================== Configurations and points ====================

    /** A parameter set for the facade. */
    private record Params(int seed, float frequency, int octaves, float lacunarity, float gain, float weighted,
                          float pingPong) {
        FastNoiseLite make() {
            FastNoiseLite n = new FastNoiseLite(seed);
            n.SetFrequency(frequency);
            n.SetFractalOctaves(octaves);
            n.SetFractalLacunarity(lacunarity);
            n.SetFractalGain(gain);
            n.SetFractalWeightedStrength(weighted);
            n.SetFractalPingPongStrength(pingPong);
            return n;
        }
    }

    private static final Params[] PARAMS = {
        new Params(1337, 0.01f, 3, 2.0f, 0.5f, 0.0f, 2.0f),
        new Params(-77, 0.023f, 5, 2.13f, 0.47f, 0.4f, 1.7f),
        new Params(Integer.MAX_VALUE - 1, 0.0137f, 4, 1.87f, 0.62f, 0.8f, 2.6f),
    };

    private static NoiseGenerator javaGenerator(FastNoiseLite n) {
        return switch (n.GetNoiseType()) {
            case OpenSimplex2 -> new SimplexNoiseGen(false);
            case OpenSimplex2S -> new SimplexNoiseGen(true);
            case Perlin -> new PerlinNoiseGen();
            case Value -> new ValueNoiseGen(false);
            case ValueCubic -> new ValueNoiseGen(true);
            case Cellular -> new CellularNoiseGen(
                    NoiseTypes.CellularDistanceFunction.values()[n.GetCellularDistanceFunction().ordinal()],
                    NoiseTypes.CellularReturnType.values()[n.GetCellularReturnType().ordinal()],
                    n.GetCellularJitter());
        };
    }

    private static void addGenerator(Batch b, String group, FastNoiseLite n, NoiseGenerator gen, float[][] points) {
        int[] w = NoiseShaders.settingsWords(n);
        for (float[] q : points) {
            b.add(group + " 2D", 9, w, q[0], q[1], 0, bits(gen.single2D(n.GetSeed(), (double) q[0], q[1])), 1f);
            b.add(group + " 3D", 10, w, q[0], q[1], q[2],
                    bits(gen.single3D(n.GetSeed(), (double) q[0], q[1], q[2])), 1f);
        }
    }

    /** Lattice-space points: lattice corners, half-way ties of the rounding, signed zeros, and random points. */
    private static float[][] latticePoints(SplittableRandom rnd, int random, float range) {
        float[] special = {0f, -0f, 1f, -1f, 0.5f, -0.5f, 1.5f, -1.5f, 2.5f, -2.5f, 0.49999997f, -0.49999997f,
            Math.nextDown(1f), 7.25f, -13.75f, 255.5f, -1024f};
        List<float[]> pts = new ArrayList<>();
        for (int i = 0; i < special.length; i++) {
            pts.add(new float[] {special[i], special[(i * 5 + 3) % special.length], special[(i * 7 + 1) % special.length]});
        }
        for (int i = 0; i < random; i++) {
            pts.add(new float[] {coord(rnd, range), coord(rnd, range), coord(rnd, range)});
        }
        return pts.toArray(new float[0][]);
    }

    private static float coord(SplittableRandom rnd, float range) {
        return (float) ((rnd.nextDouble() * 2 - 1) * range);
    }

    private static int bits(float f) {
        return Float.floatToRawIntBits(f);
    }

    // ==================== Batches ====================

    /** Requests for one harness run and the Java value each must reproduce. */
    private static final class Batch {
        final List<String> groups = new ArrayList<>();
        final List<int[]> requests = new ArrayList<>();
        final List<Integer> expected = new ArrayList<>();
        final List<Float> scales = new ArrayList<>();

        /** Adds a request; its error is measured as |slang - java| / scale. */
        void add(String group, int mode, int[] words, float x, float y, float z, int expectedBits, float scale) {
            int[] r = new int[20];
            r[0] = mode;
            System.arraycopy(words, 0, r, 1, 16);
            r[17] = bits(x);
            r[18] = bits(y);
            r[19] = bits(z);
            groups.add(group);
            requests.add(r);
            expected.add(expectedBits);
            scales.add(scale);
        }

        Result run() throws Exception {
            Path in = Files.createTempFile(work, "requests", ".txt");
            Path out = Files.createTempFile(work, "results", ".txt");
            StringBuilder sb = new StringBuilder(requests.size() * 180);
            for (int[] r : requests) {
                for (int i = 0; i < r.length; i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(Integer.toHexString(r[i]));
                }
                sb.append('\n');
            }
            Files.writeString(in, sb.toString());
            Process p = new ProcessBuilder(harness.toString()).directory(work.toFile())
                    .redirectInput(in.toFile()).redirectOutput(out.toFile())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            if (!p.waitFor(10, TimeUnit.MINUTES)) {
                p.destroyForcibly();
                fail("parity harness timed out");
            }
            if (p.exitValue() != 0) fail("parity harness exited with " + p.exitValue());
            List<String> lines = Files.readAllLines(out);
            if (lines.size() != requests.size()) {
                fail("parity harness returned " + lines.size() + " results for " + requests.size() + " requests");
            }
            Result res = new Result();
            for (int i = 0; i < lines.size(); i++) {
                float slang = Float.intBitsToFloat(Integer.parseUnsignedInt(lines.get(i).trim(), 16));
                float java = Float.intBitsToFloat(expected.get(i));
                res.add(groups.get(i), requests.get(i), slang, java, scales.get(i));
            }
            return res;
        }
    }

    /** Per-group maxima of a run. */
    private static final class Result {
        final Map<String, double[]> maxima = new TreeMap<>();   // group -> {count, max error, inexact count}
        final Map<String, String> worst = new TreeMap<>();
        double maxError;
        long inexact;

        void add(String group, int[] request, float slang, float java, float scale) {
            boolean same = Float.compare(slang, java) == 0 || slang == java;
            double error = same ? 0 : Float.isNaN(slang) || Float.isNaN(java) ? Double.POSITIVE_INFINITY
                    : Math.abs((double) slang - java) / scale;
            double[] m = maxima.computeIfAbsent(group, k -> new double[3]);
            m[0]++;
            if (!same) {
                m[2]++;
                inexact++;
            }
            if (error > m[1] || (!same && !worst.containsKey(group))) {
                worst.put(group, String.format("mode %d at (%s, %s, %s): slang %s, java %s", request[0],
                        Float.intBitsToFloat(request[17]), Float.intBitsToFloat(request[18]),
                        Float.intBitsToFloat(request[19]), slang, java));
            }
            m[1] = Math.max(m[1], error);
            maxError = Math.max(maxError, error);
        }

        Result report(String title) {
            System.out.printf("[slang-parity] %s: %d groups, max error %.3g, %d of %d inexact%n", title,
                    maxima.size(), maxError, inexact, maxima.values().stream().mapToLong(m -> (long) m[0]).sum());
            maxima.forEach((g, m) -> System.out.printf("[slang-parity]   %-58s n=%5d max=%.3g inexact=%d%n",
                    g, (long) m[0], m[1], (long) m[2]));
            return this;
        }

        void assertExact() {
            if (inexact == 0) return;
            StringBuilder sb = new StringBuilder(inexact + " results differ from Java:");
            maxima.forEach((g, m) -> {
                if (m[2] > 0) sb.append("\n  ").append(g).append(": ").append((long) m[2]).append(" (")
                        .append(worst.get(g)).append(')');
            });
            fail(sb.toString());
        }

        /** Fails if a group whose name starts with {@code prefix} has an error above {@code tol}. */
        void assertWithin(double tol, String prefix) {
            StringBuilder sb = new StringBuilder();
            maxima.forEach((g, m) -> {
                if (g.startsWith(prefix) && m[1] > tol) {
                    sb.append("\n  ").append(g).append(": ").append(m[1]).append(" (").append(worst.get(g)).append(')');
                }
            });
            if (!sb.isEmpty()) fail("error above " + tol + ":" + sb);
        }
    }

    // ==================== Tools ====================

    /** slangc in DynamisGPU ShaderBuild's order: $SLANGC, $VULKAN_SDK/bin, newest ~/VulkanSDK, PATH; must run. */
    static Optional<Path> findSlangc() {
        List<Path> candidates = new ArrayList<>();
        Optional.ofNullable(System.getenv("SLANGC")).map(Path::of).ifPresent(candidates::add);
        Optional.ofNullable(System.getenv("VULKAN_SDK")).map(v -> Path.of(v, "bin", "slangc")).ifPresent(candidates::add);
        Path sdk = Path.of(System.getProperty("user.home"), "VulkanSDK");
        if (Files.isDirectory(sdk)) {
            try (Stream<Path> s = Files.list(sdk)) {
                s.map(p -> p.resolve("macOS/bin/slangc")).sorted(Comparator.comparing(Path::toString).reversed())
                        .forEach(candidates::add);
            } catch (IOException ignored) {
                // no SDK listing: fall through to PATH
            }
        }
        which("slangc").ifPresent(candidates::add);
        for (Path p : candidates) {
            if (Files.isExecutable(p) && runs(List.of(p.toString(), "-v"))) return Optional.of(p);
        }
        return Optional.empty();
    }

    private static Optional<Path> which(String name) {
        String path = System.getenv("PATH");
        if (path == null) return Optional.empty();
        for (String dir : path.split(java.io.File.pathSeparator)) {
            Path p = Path.of(dir, name);
            if (Files.isExecutable(p)) return Optional.of(p);
        }
        return Optional.empty();
    }

    private static Optional<Path> exists(Path p) {
        return Files.isExecutable(p) ? Optional.of(p) : Optional.empty();
    }

    private static boolean runs(List<String> cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void run(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).directory(work.toFile()).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!p.waitFor(10, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            fail("timed out: " + String.join(" ", cmd));
        }
        if (p.exitValue() != 0) fail("failed (" + p.exitValue() + "): " + String.join(" ", cmd) + "\n" + output);
    }

    private static String firstLine(String cmd) throws Exception {
        Process p = new ProcessBuilder(cmd.split(" ")).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        p.waitFor();
        int nl = out.indexOf('\n');
        return nl < 0 ? out : out.substring(0, nl);
    }
}
