package com.cognitivedynamics.noisegen.simd;

import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.NoiseGradients;
import com.cognitivedynamics.noisegen.NoiseTypes;
import com.cognitivedynamics.noisegen.NoiseUtils;
import com.cognitivedynamics.noisegen.generators.SimplexNoiseGen;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.VectorMask;
import jdk.incubator.vector.VectorSpecies;

import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeX;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeY;
import static com.cognitivedynamics.noisegen.NoiseUtils.PrimeZ;
import static jdk.incubator.vector.VectorOperators.ASHR;
import static jdk.incubator.vector.VectorOperators.F2I;
import static jdk.incubator.vector.VectorOperators.GE;
import static jdk.incubator.vector.VectorOperators.GT;
import static jdk.incubator.vector.VectorOperators.I2F;
import static jdk.incubator.vector.VectorOperators.LE;
import static jdk.incubator.vector.VectorOperators.LSHL;
import static jdk.incubator.vector.VectorOperators.LSHR;
import static jdk.incubator.vector.VectorOperators.LT;
import static jdk.incubator.vector.VectorOperators.XOR;

/**
 * Vector API kernels for bulk sampling. Loaded only through {@link SimdSupport} when the
 * {@code jdk.incubator.vector} module is readable.
 *
 * <h2>Exactness</h2>
 * The kernels repeat the scalar path of {@code FastNoiseLite.getNoiseWithSeed} lane by lane:
 * <ul>
 *   <li>The double-precision steps (coordinates {@code start + i * step}, {@code x * frequency},
 *       the 2D skew or 3D rotation, octave scaling, 64-bit lattice cells) run as plain Java on
 *       the same expressions as the scalar code: {@code SimplexNoiseGen.skew2D} and
 *       {@code rotation3D} themselves, and the bodies of {@link NoiseUtils#floorCell} and
 *       {@link NoiseUtils#roundLattice} after their range check.</li>
 *   <li>The float and int steps run in Vector API lanes with the scalar association of every
 *       expression, wrapping {@code int} hashing on the low 32 bits of each cell, and no fused
 *       multiply-add.</li>
 *   <li>Branches become masks. A skipped term is either never added (masked add) or replaced
 *       by {@code +0.0f}, which is what the scalar code assigns.</li>
 * </ul>
 * Every coordinate the scalar code range-checks is checked; a chunk that would throw returns
 * to the scalar path, which reports the error.
 *
 * <h2>Structure</h2>
 * Work proceeds in chunks of {@link #CHUNK} samples through small stage methods that read
 * and write per-thread scratch arrays. No vector value crosses a method boundary that C2 might
 * not inline, so vectors stay in registers (a boxed vector costs far more than the arrays).
 *
 * <p>Gradients: the 2D table has no closed form, so its entries are gathered per lane by a
 * scalar loop (the Vector API's indexed loads are not intrinsified on NEON). The 3D table holds
 * only 0 and ±1; the static initializer packs it from {@link NoiseGradients} into the 2-bit
 * fields of {@link #FIELDS}, which a {@code selectFrom} lookup decodes, and disables the
 * kernels if any entry is not exactly +0, 1 or -1.
 *
 * <p>Supported: {@code Value}, {@code Perlin} and {@code OpenSimplex2} in 2D and 3D, with every
 * fractal type. Other noise types return 0 samples written and use the scalar path.
 */
final class SimdKernels {

    static final VectorSpecies<Float> FS = FloatVector.SPECIES_PREFERRED;
    static final VectorSpecies<Integer> IS = IntVector.SPECIES_PREFERRED;
    static final int LF = FS.length();

    /** Samples per chunk: a multiple of every lane count. */
    static final int CHUNK = 128;

    // ---- Constants shared with the scalar generators -------------------------------------

    private static final int HASH_MULTIPLIER = 0x27d4eb2d;
    private static final float INT_TO_UNIT = 1 / 2147483648.0f;

    // OpenSimplex2 2D: the same constant expressions as SimplexNoiseGen.singleSimplex2D.
    private static final float SQRT3 = 1.7320508075688772935274463415059f;
    private static final float G2 = (3 - SQRT3) / 6;
    private static final float SIMPLEX_C1 = (float) (2 * (1 - 2 * G2) * (1 / G2 - 2));
    private static final float SIMPLEX_C2 = (float) (-2 * (1 - 2 * G2) * (1 - 2 * G2));
    private static final float SIMPLEX_X2 = 2 * G2 - 1;
    private static final float G2_MINUS_1 = G2 - 1;

    private static final float PERLIN_2D_SCALE = 1.4247691104677813f;
    private static final float PERLIN_3D_SCALE = 0.964921414852142333984375f;
    private static final float SIMPLEX_2D_SCALE = 99.83685446303647f;
    private static final float SIMPLEX_3D_SCALE = 32.69428253173828125f;

    /** Copy of the 2D gradient table. */
    private static final float[] GRAD_2D = new float[256];

    /**
     * The 3D gradient table as 2-bit fields: component c of entry e (0-63) sits at bits
     * {@code 2 * (e & 15)} of word {@code e >> 4} of {@code FIELDS[c]}, as 01 for 1, 11 for -1
     * and 00 for +0. Lane k holds word {@code k & 3}, so {@code selectFrom} with the word index
     * fetches it, and shifting the field to the top and back with sign extension yields the
     * component as an int.
     */
    private static final int[][] FIELDS = new int[3][Math.max(4, LF)];

    private static final boolean READY;

    static {
        // selectFrom picks one of 4 words, so the kernels need at least 4 lanes.
        boolean ok = LF >= 4 && CHUNK % LF == 0 && IS.length() == LF;
        for (int i = 0; i < GRAD_2D.length; i++) GRAD_2D[i] = NoiseGradients.gradient2D(i);
        for (int entry = 0; entry < 64 && ok; entry++) {
            for (int c = 0; c < 3; c++) {
                int bits = Float.floatToRawIntBits(NoiseGradients.gradient3D(entry * 4 + c));
                int field;
                if (bits == Float.floatToRawIntBits(1f)) field = 1;
                else if (bits == Float.floatToRawIntBits(-1f)) field = 3;
                else if (bits == 0) field = 0;
                else {
                    ok = false; // not exactly +0, 1 or -1: the decoding would be wrong
                    break;
                }
                for (int lane = entry >> 4; lane < FIELDS[c].length; lane += 4) {
                    FIELDS[c][lane] |= field << (2 * (entry & 15));
                }
            }
        }
        READY = ok;
    }

    private SimdKernels() {
    }

    /** Whether the species and tables are usable. */
    static boolean ready() {
        return READY;
    }

    static String describe() {
        return LF + "x float lanes (" + FS.vectorBitSize() + "-bit preferred shape)";
    }

    // ---- Configuration ------------------------------------------------------------------

    private static final int VALUE = 0, PERLIN = 1, SIMPLEX = 2;

    private static final int SINGLE = 0, FBM = 1, RIDGED = 2, PING_PONG = 3, BILLOW = 4, HYBRID = 5;

    private static int kernelFor(NoiseTypes.NoiseType type) {
        return switch (type) {
            case Value -> VALUE;
            case Perlin -> PERLIN;
            case OpenSimplex2 -> SIMPLEX;
            default -> -1;
        };
    }

    private static int fractalFor(NoiseTypes.FractalType type) {
        return switch (type) {
            case FBm -> FBM;
            case Ridged -> RIDGED;
            case PingPong -> PING_PONG;
            case Billow -> BILLOW;
            case HybridMulti -> HYBRID;
            default -> SINGLE; // None and the domain-warp types sample one octave
        };
    }

    /** Per-thread working memory and the settings of the fill in progress. */
    static final class Scratch {
        final double[] dx = new double[CHUNK], dy = new double[CHUNK], dz = new double[CHUNK];
        final int[] cx = new int[CHUNK], cy = new int[CHUNK], cz = new int[CHUNK];
        final float[] fx = new float[CHUNK], fy = new float[CHUNK], fz = new float[CHUNK];
        final float[] val = new float[CHUNK], sum = new float[CHUNK], amp = new float[CHUNK];
        final float[] out = new float[CHUNK];
        final float[][] corner = new float[4][CHUNK];
        final int[][] gi = new int[4][CHUNK];
        final float[][] gx = new float[4][CHUNK], gy = new float[4][CHUNK];
        // OpenSimplex2 3D pass state: primary corner, signs, distances, and the second corner.
        final int[] hi = new int[CHUNK], hj = new int[CHUNK], hk = new int[CHUNK];
        final int[] sx = new int[CHUNK], sy = new int[CHUNK], sz = new int[CHUNK];
        final float[] px = new float[CHUNK], py = new float[CHUNK], pz = new float[CHUNK];
        final float[] ax = new float[CHUNK], ay = new float[CHUNK], az = new float[CHUNK];
        final float[] wa = new float[CHUNK], wb = new float[CHUNK];
        final int[] qi = new int[CHUNK], qj = new int[CHUNK], qk = new int[CHUNK];
        final float[] qx = new float[CHUNK], qy = new float[CHUNK], qz = new float[CHUNK];

        int kernel;
        boolean uniformX, uniformY, uniformZ;
        int fractal;
        int octaves;
        double frequency;
        float lacunarity;
        float gain;
        float weightedStrength;
        float pingPongStrength;
        float bounding;
        NoiseTypes.TransformType3D transform;

        void load(NoiseConfig config, int kernel) {
            this.kernel = kernel;
            fractal = fractalFor(config.getFractalType());
            octaves = fractal == SINGLE ? 1 : config.getOctaves();
            frequency = config.getFrequency();
            lacunarity = config.getLacunarity();
            gain = config.getGain();
            weightedStrength = config.getWeightedStrength();
            pingPongStrength = config.getPingPongStrength();
            bounding = config.getFractalBounding(config.getOctaves());
            transform = config.getTransformType3D();
        }
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    // ---- Entry points -------------------------------------------------------------------

    static int fill2D(NoiseConfig config, int seed, float[] dest, int pos, int count,
                      double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries) {
        int kernel = READY ? kernelFor(config.getNoiseType()) : -1;
        if (kernel < 0) return 0;
        Scratch s = SCRATCH.get();
        s.load(config, kernel);
        for (int base = 0; base < count; base += CHUNK) {
            int n = Math.min(CHUNK, count - base);
            if (!coordinates2D(s, base, n, x0, dx, xVaries, y0, dy, yVaries)) return base;
            if (!octaves2D(s, seed, n)) return base;
            System.arraycopy(s.out, 0, dest, pos + base, n);
        }
        return count;
    }

    static int fill3D(NoiseConfig config, int seed, float[] dest, int pos, int count,
                      double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries,
                      double z0, double dz, boolean zVaries) {
        int kernel = READY ? kernelFor(config.getNoiseType()) : -1;
        if (kernel < 0) return 0;
        Scratch s = SCRATCH.get();
        s.load(config, kernel);
        for (int base = 0; base < count; base += CHUNK) {
            int n = Math.min(CHUNK, count - base);
            if (!coordinates3D(s, base, n, x0, dx, xVaries, y0, dy, yVaries, z0, dz, zVaries)) return base;
            if (!octaves3D(s, seed, n)) return base;
            System.arraycopy(s.out, 0, dest, pos + base, n);
        }
        return count;
    }

    // ---- Double-precision stages (plain Java, the scalar expressions) ----------------------
    //
    // These loops have no early exit, so C2 can vectorize them: the range check folds every
    // lattice coordinate into a min/max reduction (a NaN propagates through Math.min/max and
    // fails the check) and is tested after the loop.

    /** Lanes padded up to a whole vector; padding lanes repeat the last sample. */
    private static int padded(int n) {
        return (n + LF - 1) / LF * LF;
    }

    /** NoiseUtils.checkCellRange for every value between {@code min} and {@code max}, without the exception. */
    private static boolean inRange(double min, double max) {
        return min >= -0x1p63 && max < 0x1p63;
    }

    /**
     * One axis without skew or rotation: {@code (varies ? start + i * step : start) * frequency}.
     * A constant axis stores lane 0 only; the cell stages then treat it as uniform.
     */
    private static boolean axis(double[] out, int base, int n, double start, double step, boolean varies,
                                double frequency) {
        if (!varies) {
            double x = start * frequency;
            out[0] = x;
            return inRange(x, x);
        }
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int l = 0; l < n; l++) {
            double x = (start + (base + l) * step) * frequency;
            min = Math.min(min, x);
            max = Math.max(max, x);
            out[l] = x;
        }
        for (int l = n, end = padded(n); l < end; l++) out[l] = out[n - 1];
        return inRange(min, max);
    }

    private static boolean coordinates2D(Scratch s, int base, int n, double x0, double dx, boolean xVaries,
                                         double y0, double dy, boolean yVaries) {
        double frequency = s.frequency;
        boolean skew = s.kernel == SIMPLEX;
        // An axis that is constant along the chunk and not mixed by the skew has one cell for all lanes.
        s.uniformX = !xVaries && !skew;
        s.uniformY = !yVaries && !skew;
        if (!skew) {
            return axis(s.dx, base, n, x0, dx, xVaries, frequency)
                    & axis(s.dy, base, n, y0, dy, yVaries, frequency);
        }
        double[] cx = s.dx, cy = s.dy;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int l = 0; l < n; l++) {
            int i = base + l;
            // FastNoiseLite.sample2D: x *= frequency, range check, then the simplex skew.
            double x = (xVaries ? x0 + i * dx : x0) * frequency;
            double y = (yVaries ? y0 + i * dy : y0) * frequency;
            min = Math.min(min, Math.min(x, y));
            max = Math.max(max, Math.max(x, y));
            if (skew) {
                double t = SimplexNoiseGen.skew2D(x, y);
                x += t;
                y += t;
            }
            cx[l] = x;
            cy[l] = y;
        }
        for (int l = n, end = padded(n); l < end; l++) {
            cx[l] = cx[n - 1];
            cy[l] = cy[n - 1];
        }
        return inRange(min, max);
    }

    private static boolean coordinates3D(Scratch s, int base, int n, double x0, double dx, boolean xVaries,
                                         double y0, double dy, boolean yVaries,
                                         double z0, double dz, boolean zVaries) {
        double frequency = s.frequency;
        NoiseTypes.TransformType3D transform = s.transform;
        boolean unmixed = transform == NoiseTypes.TransformType3D.None;
        s.uniformX = !xVaries && unmixed;
        s.uniformY = !yVaries && unmixed;
        s.uniformZ = !zVaries && unmixed;
        if (unmixed) {
            return axis(s.dx, base, n, x0, dx, xVaries, frequency)
                    & axis(s.dy, base, n, y0, dy, yVaries, frequency)
                    & axis(s.dz, base, n, z0, dz, zVaries, frequency);
        }
        double[] cx = s.dx, cy = s.dy, cz = s.dz;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int l = 0; l < n; l++) {
            int i = base + l;
            double x = (xVaries ? x0 + i * dx : x0) * frequency;
            double y = (yVaries ? y0 + i * dy : y0) * frequency;
            double z = (zVaries ? z0 + i * dz : z0) * frequency;
            min = Math.min(min, Math.min(x, Math.min(y, z)));
            max = Math.max(max, Math.max(x, Math.max(y, z)));
            // FastNoiseLite.sample3D, verbatim.
            switch (transform) {
                case ImproveXYPlanes: {
                    double xy = x + y;
                    double s2 = xy * -0.211324865405187;
                    z *= 0.577350269189626;
                    x += s2 - z;
                    y = y + s2 - z;
                    z += xy * 0.577350269189626;
                }
                break;
                case ImproveXZPlanes: {
                    double xz = x + z;
                    double s2 = xz * -0.211324865405187;
                    y *= 0.577350269189626;
                    x += s2 - y;
                    z += s2 - y;
                    y += xz * 0.577350269189626;
                }
                break;
                case DefaultOpenSimplex2: {
                    double r = SimplexNoiseGen.rotation3D(x, y, z);
                    x = r - x;
                    y = r - y;
                    z = r - z;
                }
                break;
                default:
                    break;
            }
            cx[l] = x;
            cy[l] = y;
            cz[l] = z;
        }
        for (int l = n, end = padded(n); l < end; l++) {
            cx[l] = cx[n - 1];
            cy[l] = cy[n - 1];
            cz[l] = cz[n - 1];
        }
        return inRange(min, max);
    }

    /**
     * {@code NoiseUtils.floorCell(x * scale)} for each lane: the low 32 bits of the cell and
     * {@code (float) (x - cell)}. A uniform axis computes lane 0 and copies it.
     */
    private static boolean floorCells(double[] coordinate, double scale, int end, boolean uniform,
                                      int[] cells, float[] offsets) {
        if (uniform) end = 1;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int l = 0; l < end; l++) {
            double x = coordinate[l] * scale;
            min = Math.min(min, x);
            max = Math.max(max, x);
            long cell = (long) Math.floor(x); // NoiseUtils.floorCell after its range check
            cells[l] = (int) cell;
            offsets[l] = (float) (x - cell);
        }
        if (uniform) spread(cells, offsets);
        return inRange(min, max);
    }

    /**
     * {@code NoiseUtils.roundLattice(x * scale)} for each lane: nearest cell, halves rounded
     * away from zero, then the low 32 bits and {@code (float) (x - cell)}.
     */
    private static boolean roundCells(double[] coordinate, double scale, int end, boolean uniform,
                                      int[] cells, float[] offsets) {
        if (uniform) end = 1;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int l = 0; l < end; l++) {
            double x = coordinate[l] * scale;
            min = Math.min(min, x);
            max = Math.max(max, x);
            long whole = (long) x;
            double fraction = x - whole;
            long cell = fraction >= 0.5 ? whole + 1 : fraction <= -0.5 ? whole - 1 : whole;
            cells[l] = (int) cell;
            offsets[l] = (float) (x - cell);
        }
        if (uniform) spread(cells, offsets);
        return inRange(min, max);
    }

    private static void spread(int[] cells, float[] offsets) {
        java.util.Arrays.fill(cells, 1, CHUNK, cells[0]);
        java.util.Arrays.fill(offsets, 1, CHUNK, offsets[0]);
    }

    // ---- Octave loops -------------------------------------------------------------------

    private static boolean octaves2D(Scratch s, int seed, int n) {
        int end = padded(n);
        startFractal(s, end);
        double scale = 1;
        for (int octave = 0; octave < s.octaves; octave++) {
            // FractalProcessor.octave: generator.single2D(seed, x * scale, y * scale).
            if (!floorCells(s.dx, scale, end, s.uniformX, s.cx, s.fx)) return false;
            if (!floorCells(s.dy, scale, end, s.uniformY, s.cy, s.fy)) return false;
            switch (s.kernel) {
                case VALUE -> value2D(s, seed, end);
                case PERLIN -> perlin2D(s, seed, end);
                default -> simplex2D(s, seed, end);
            }
            fractalStep(s, end, octave, true);
            seed++;
            scale *= s.lacunarity;
        }
        finishFractal(s, end);
        return true;
    }

    private static boolean octaves3D(Scratch s, int seed, int n) {
        int end = padded(n);
        startFractal(s, end);
        double scale = 1;
        for (int octave = 0; octave < s.octaves; octave++) {
            if (s.kernel == SIMPLEX) {
                if (!roundCells(s.dx, scale, end, s.uniformX, s.cx, s.fx)) return false;
                if (!roundCells(s.dy, scale, end, s.uniformY, s.cy, s.fy)) return false;
                if (!roundCells(s.dz, scale, end, s.uniformZ, s.cz, s.fz)) return false;
            } else {
                if (!floorCells(s.dx, scale, end, s.uniformX, s.cx, s.fx)) return false;
                if (!floorCells(s.dy, scale, end, s.uniformY, s.cy, s.fy)) return false;
                if (!floorCells(s.dz, scale, end, s.uniformZ, s.cz, s.fz)) return false;
            }
            switch (s.kernel) {
                case VALUE -> value3D(s, seed, end);
                case PERLIN -> perlin3D(s, seed, end);
                default -> simplex3D(s, seed, end);
            }
            fractalStep(s, end, octave, false);
            seed++;
            scale *= s.lacunarity;
        }
        finishFractal(s, end);
        return true;
    }

    // ---- Vector stages ----------------------------------------------------------------------
    //
    // Every stage below keeps its vector code in its own body and calls only Vector API
    // methods, which are @ForceInline. C2 inlines those even past its node-count cutoff, so a
    // vector never escapes into a boxed object, whether or not a stage is itself inlined.

    // ---- Fractal accumulation (FractalProcessor.accumulate, lane by lane) ------------------

    private static void startFractal(Scratch s, int end) {
        if (s.fractal == SINGLE || s.fractal == HYBRID) return;
        java.util.Arrays.fill(s.sum, 0, end, 0f);
        java.util.Arrays.fill(s.amp, 0, end, s.bounding);
    }

    private static void fractalStep(Scratch s, int end, int octave, boolean twoD) {
        switch (s.fractal) {
            case SINGLE -> System.arraycopy(s.val, 0, s.out, 0, end);
            case FBM -> fbmStep(s, end, twoD);
            case RIDGED -> ridgedStep(s, end);
            case PING_PONG -> pingPongStep(s, end);
            case BILLOW -> billowStep(s, end);
            default -> {
                if (octave == 0) hybridFirst(s, end);
                else hybridStep(s, end, octave);
            }
        }
    }

    // Each non-hybrid step ends with the scalar update:
    //   sum += value * amplitude; amplitude *= Lerp(1, weight, ws); amplitude *= gain;
    // where Lerp(1, weight, ws) = 1 + ws * (weight - 1).

    /** FBm: {@code weight = (2D ? min(value + 1, 2) : value + 1) * 0.5f}. */
    private static void fbmStep(Scratch s, int end, boolean twoD) {
        float ws = s.weightedStrength, gain = s.gain;
        for (int l = 0; l < end; l += LF) {
            FloatVector value = FloatVector.fromArray(FS, s.val, l);
            FloatVector shifted = value.add(1f);
            FloatVector weight = (twoD ? shifted.min(2f) : shifted).mul(0.5f);
            FloatVector amplitude = FloatVector.fromArray(FS, s.amp, l);
            FloatVector.fromArray(FS, s.sum, l).add(value.mul(amplitude)).intoArray(s.sum, l);
            amplitude.mul(weight.sub(1f).mul(ws).add(1f)).mul(gain).intoArray(s.amp, l);
        }
    }

    /** Ridged: {@code weight = 1 - |v|; value = 1 - 2 * |v|}. */
    private static void ridgedStep(Scratch s, int end) {
        float ws = s.weightedStrength, gain = s.gain;
        FloatVector one = FloatVector.broadcast(FS, 1f);
        for (int l = 0; l < end; l += LF) {
            FloatVector magnitude = FloatVector.fromArray(FS, s.val, l).abs();
            FloatVector weight = one.sub(magnitude);
            FloatVector value = one.sub(magnitude.mul(2f));
            FloatVector amplitude = FloatVector.fromArray(FS, s.amp, l);
            FloatVector.fromArray(FS, s.sum, l).add(value.mul(amplitude)).intoArray(s.sum, l);
            amplitude.mul(weight.sub(1f).mul(ws).add(1f)).mul(gain).intoArray(s.amp, l);
        }
    }

    /** PingPong: {@code weight = PingPong((v + 1) * strength); value = (weight - 0.5f) * 2}. */
    private static void pingPongStep(Scratch s, int end) {
        float ws = s.weightedStrength, gain = s.gain, strength = s.pingPongStrength;
        FloatVector two = FloatVector.broadcast(FS, 2f);
        for (int l = 0; l < end; l += LF) {
            FloatVector t = FloatVector.fromArray(FS, s.val, l).add(1f).mul(strength);
            // NoiseUtils.PingPong: t -= (int) (t * 0.5f) * 2; return t < 1 ? t : 2 - t;
            IntVector whole = (IntVector) t.mul(0.5f).convert(F2I, 0);
            t = t.sub((FloatVector) whole.mul(2).convert(I2F, 0));
            // Blend where !(t < 1), so a NaN takes the 2 - t branch as in the scalar ternary.
            FloatVector weight = t.blend(two.sub(t), t.compare(LT, 1f).not());
            FloatVector value = weight.sub(0.5f).mul(2f);
            FloatVector amplitude = FloatVector.fromArray(FS, s.amp, l);
            FloatVector.fromArray(FS, s.sum, l).add(value.mul(amplitude)).intoArray(s.sum, l);
            amplitude.mul(weight.sub(1f).mul(ws).add(1f)).mul(gain).intoArray(s.amp, l);
        }
    }

    /** Billow: {@code weight = |v|; value = weight * 2 - 1}. */
    private static void billowStep(Scratch s, int end) {
        float ws = s.weightedStrength, gain = s.gain;
        for (int l = 0; l < end; l += LF) {
            FloatVector weight = FloatVector.fromArray(FS, s.val, l).abs();
            FloatVector value = weight.mul(2f).sub(1f);
            FloatVector amplitude = FloatVector.fromArray(FS, s.amp, l);
            FloatVector.fromArray(FS, s.sum, l).add(value.mul(amplitude)).intoArray(s.sum, l);
            amplitude.mul(weight.sub(1f).mul(ws).add(1f)).mul(gain).intoArray(s.amp, l);
        }
    }

    /** HybridMulti octave 0: {@code sum = value + 1; weight = sum}. The weight lives in {@code amp}. */
    private static void hybridFirst(Scratch s, int end) {
        for (int l = 0; l < end; l += LF) {
            FloatVector sum = FloatVector.fromArray(FS, s.val, l).add(1f);
            sum.intoArray(s.sum, l);
            sum.intoArray(s.amp, l);
        }
    }

    /**
     * HybridMulti octave i: {@code weight = min(weight, 1); signal = (v + 1) * amplitude;
     * sum += weight * signal; weight *= signal}, where the scalar amplitude starts at gain and
     * is multiplied by gain after each octave.
     */
    private static void hybridStep(Scratch s, int end, int octave) {
        float amplitude = s.gain;
        for (int i = 1; i < octave; i++) amplitude *= s.gain;
        for (int l = 0; l < end; l += LF) {
            FloatVector weight = FloatVector.fromArray(FS, s.amp, l).min(1f);
            FloatVector signal = FloatVector.fromArray(FS, s.val, l).add(1f).mul(amplitude);
            FloatVector.fromArray(FS, s.sum, l).add(weight.mul(signal)).intoArray(s.sum, l);
            weight.mul(signal).intoArray(s.amp, l);
        }
    }

    private static void finishFractal(Scratch s, int end) {
        if (s.fractal == HYBRID) {
            // sum * bounding - 1
            for (int l = 0; l < end; l += LF) {
                FloatVector.fromArray(FS, s.sum, l).mul(s.bounding).sub(1f).intoArray(s.out, l);
            }
        } else if (s.fractal != SINGLE) {
            System.arraycopy(s.sum, 0, s.out, 0, end);
        }
    }

    // ---- Value ----------------------------------------------------------------------------

    /** ValueNoiseGen.singleValue2D: four ValCoord corners, Hermite weights, bilinear blend. */
    private static void value2D(Scratch s, int seed, int end) {
        FloatVector three = FloatVector.broadcast(FS, 3f);
        for (int l = 0; l < end; l += LF) {
            IntVector x0 = IntVector.fromArray(IS, s.cx, l).mul(PrimeX);
            IntVector y0 = IntVector.fromArray(IS, s.cy, l).mul(PrimeY);
            IntVector x1 = x0.add(PrimeX);
            IntVector y1 = y0.add(PrimeY);
            IntVector sx0 = x0.lanewise(XOR, seed);
            IntVector sx1 = x1.lanewise(XOR, seed);
            // ValCoord: hash = (seed ^ x ^ y) * M; hash *= hash; hash ^= hash << 19; hash * 2^-31
            IntVector h00 = sx0.lanewise(XOR, y0).mul(HASH_MULTIPLIER);
            IntVector h10 = sx1.lanewise(XOR, y0).mul(HASH_MULTIPLIER);
            IntVector h01 = sx0.lanewise(XOR, y1).mul(HASH_MULTIPLIER);
            IntVector h11 = sx1.lanewise(XOR, y1).mul(HASH_MULTIPLIER);
            h00 = h00.mul(h00);
            h10 = h10.mul(h10);
            h01 = h01.mul(h01);
            h11 = h11.mul(h11);
            FloatVector v00 = ((FloatVector) h00.lanewise(XOR, h00.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v10 = ((FloatVector) h10.lanewise(XOR, h10.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v01 = ((FloatVector) h01.lanewise(XOR, h01.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v11 = ((FloatVector) h11.lanewise(XOR, h11.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            // InterpHermite: t * t * (3 - 2 * t); Lerp(a, b, t) = a + t * (b - a)
            FloatVector tx = FloatVector.fromArray(FS, s.fx, l);
            FloatVector ty = FloatVector.fromArray(FS, s.fy, l);
            FloatVector xs = tx.mul(tx).mul(three.sub(tx.mul(2f)));
            FloatVector ys = ty.mul(ty).mul(three.sub(ty.mul(2f)));
            FloatVector xf0 = v00.add(xs.mul(v10.sub(v00)));
            FloatVector xf1 = v01.add(xs.mul(v11.sub(v01)));
            xf0.add(ys.mul(xf1.sub(xf0))).intoArray(s.val, l);
        }
    }

    /** ValueNoiseGen.singleValue3D: each z plane blends four corners in x then y; then z. */
    private static void value3D(Scratch s, int seed, int end) {
        float[][] c = s.corner;
        valuePlane3D(s, seed, end, 0, c[0]);
        valuePlane3D(s, seed, end, PrimeZ, c[1]);
        FloatVector three = FloatVector.broadcast(FS, 3f);
        for (int l = 0; l < end; l += LF) {
            FloatVector tz = FloatVector.fromArray(FS, s.fz, l);
            FloatVector zs = tz.mul(tz).mul(three.sub(tz.mul(2f)));
            FloatVector yf0 = FloatVector.fromArray(FS, c[0], l);
            yf0.add(zs.mul(FloatVector.fromArray(FS, c[1], l).sub(yf0))).intoArray(s.val, l);
        }
    }

    /** {@code yf = Lerp(Lerp(V(x0,y0,z), V(x1,y0,z), xs), Lerp(V(x0,y1,z), V(x1,y1,z), xs), ys)} for one z plane. */
    private static void valuePlane3D(Scratch s, int seed, int end, int oz, float[] out) {
        FloatVector three = FloatVector.broadcast(FS, 3f);
        for (int l = 0; l < end; l += LF) {
            IntVector x0 = IntVector.fromArray(IS, s.cx, l).mul(PrimeX);
            IntVector y0 = IntVector.fromArray(IS, s.cy, l).mul(PrimeY);
            IntVector z = IntVector.fromArray(IS, s.cz, l).mul(PrimeZ).add(oz);
            IntVector x1 = x0.add(PrimeX);
            IntVector y1 = y0.add(PrimeY);
            IntVector sx0 = x0.lanewise(XOR, seed);
            IntVector sx1 = x1.lanewise(XOR, seed);
            IntVector h00 = sx0.lanewise(XOR, y0).lanewise(XOR, z).mul(HASH_MULTIPLIER);
            IntVector h10 = sx1.lanewise(XOR, y0).lanewise(XOR, z).mul(HASH_MULTIPLIER);
            IntVector h01 = sx0.lanewise(XOR, y1).lanewise(XOR, z).mul(HASH_MULTIPLIER);
            IntVector h11 = sx1.lanewise(XOR, y1).lanewise(XOR, z).mul(HASH_MULTIPLIER);
            h00 = h00.mul(h00);
            h10 = h10.mul(h10);
            h01 = h01.mul(h01);
            h11 = h11.mul(h11);
            FloatVector v00 = ((FloatVector) h00.lanewise(XOR, h00.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v10 = ((FloatVector) h10.lanewise(XOR, h10.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v01 = ((FloatVector) h01.lanewise(XOR, h01.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector v11 = ((FloatVector) h11.lanewise(XOR, h11.lanewise(LSHL, 19)).convert(I2F, 0)).mul(INT_TO_UNIT);
            FloatVector tx = FloatVector.fromArray(FS, s.fx, l);
            FloatVector ty = FloatVector.fromArray(FS, s.fy, l);
            FloatVector xs = tx.mul(tx).mul(three.sub(tx.mul(2f)));
            FloatVector ys = ty.mul(ty).mul(three.sub(ty.mul(2f)));
            FloatVector xf0 = v00.add(xs.mul(v10.sub(v00)));
            FloatVector xf1 = v01.add(xs.mul(v11.sub(v01)));
            xf0.add(ys.mul(xf1.sub(xf0))).intoArray(out, l);
        }
    }

    // ---- 2D gradients ---------------------------------------------------------------------
    //
    // NoiseUtils.GradCoord (2D): hash = (seed ^ x ^ y) * M; hash ^= hash >> 15; hash &= 127 << 1;
    // then xd * table[hash] + yd * table[hash | 1]. The index stages store hash per corner, and
    // gather2D loads the table entries with scalar code.

    /** Scalar gather of the 2D gradient components for {@code count} corners. */
    private static void gather2D(Scratch s, int end, int count) {
        float[] table = GRAD_2D;
        for (int corner = 0; corner < count; corner++) {
            int[] index = s.gi[corner];
            float[] gx = s.gx[corner], gy = s.gy[corner];
            for (int l = 0; l < end; l++) {
                int i = index[l];
                gx[l] = table[i];
                gy[l] = table[i | 1];
            }
        }
    }

    // ---- Perlin ---------------------------------------------------------------------------

    /** PerlinNoiseGen.single2D. */
    private static void perlin2D(Scratch s, int seed, int end) {
        int[][] gi = s.gi;
        for (int l = 0; l < end; l += LF) {
            IntVector x0 = IntVector.fromArray(IS, s.cx, l).mul(PrimeX);
            IntVector y0 = IntVector.fromArray(IS, s.cy, l).mul(PrimeY);
            IntVector sx0 = x0.lanewise(XOR, seed);
            IntVector sx1 = x0.add(PrimeX).lanewise(XOR, seed);
            IntVector y1 = y0.add(PrimeY);
            IntVector h00 = sx0.lanewise(XOR, y0).mul(HASH_MULTIPLIER);
            IntVector h10 = sx1.lanewise(XOR, y0).mul(HASH_MULTIPLIER);
            IntVector h01 = sx0.lanewise(XOR, y1).mul(HASH_MULTIPLIER);
            IntVector h11 = sx1.lanewise(XOR, y1).mul(HASH_MULTIPLIER);
            h00.lanewise(XOR, h00.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[0], l);
            h10.lanewise(XOR, h10.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[1], l);
            h01.lanewise(XOR, h01.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[2], l);
            h11.lanewise(XOR, h11.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[3], l);
        }
        gather2D(s, end, 4);
        float[][] gx = s.gx, gy = s.gy;
        for (int l = 0; l < end; l += LF) {
            FloatVector xd0 = FloatVector.fromArray(FS, s.fx, l);
            FloatVector yd0 = FloatVector.fromArray(FS, s.fy, l);
            FloatVector xd1 = xd0.sub(1f);
            FloatVector yd1 = yd0.sub(1f);
            // InterpQuintic: t * t * t * (t * (t * 6 - 15) + 10)
            FloatVector xs = xd0.mul(xd0).mul(xd0).mul(xd0.mul(xd0.mul(6f).sub(15f)).add(10f));
            FloatVector ys = yd0.mul(yd0).mul(yd0).mul(yd0.mul(yd0.mul(6f).sub(15f)).add(10f));
            FloatVector g00 = xd0.mul(FloatVector.fromArray(FS, gx[0], l)).add(yd0.mul(FloatVector.fromArray(FS, gy[0], l)));
            FloatVector g10 = xd1.mul(FloatVector.fromArray(FS, gx[1], l)).add(yd0.mul(FloatVector.fromArray(FS, gy[1], l)));
            FloatVector g01 = xd0.mul(FloatVector.fromArray(FS, gx[2], l)).add(yd1.mul(FloatVector.fromArray(FS, gy[2], l)));
            FloatVector g11 = xd1.mul(FloatVector.fromArray(FS, gx[3], l)).add(yd1.mul(FloatVector.fromArray(FS, gy[3], l)));
            FloatVector xf0 = g00.add(xs.mul(g10.sub(g00)));
            FloatVector xf1 = g01.add(xs.mul(g11.sub(g01)));
            xf0.add(ys.mul(xf1.sub(xf0))).mul(PERLIN_2D_SCALE).intoArray(s.val, l);
        }
    }

    /** PerlinNoiseGen.single3D: four x-edges (y, z corners), then y and z blends. */
    private static void perlin3D(Scratch s, int seed, int end) {
        float[][] c = s.corner;
        perlinEdge3D(s, seed, end, 0, 0, c[0]);
        perlinEdge3D(s, seed, end, 1, 0, c[1]);
        perlinEdge3D(s, seed, end, 0, 1, c[2]);
        perlinEdge3D(s, seed, end, 1, 1, c[3]);
        for (int l = 0; l < end; l += LF) {
            FloatVector ty = FloatVector.fromArray(FS, s.fy, l);
            FloatVector tz = FloatVector.fromArray(FS, s.fz, l);
            FloatVector ys = ty.mul(ty).mul(ty).mul(ty.mul(ty.mul(6f).sub(15f)).add(10f));
            FloatVector zs = tz.mul(tz).mul(tz).mul(tz.mul(tz.mul(6f).sub(15f)).add(10f));
            FloatVector xf00 = FloatVector.fromArray(FS, c[0], l);
            FloatVector xf01 = FloatVector.fromArray(FS, c[2], l);
            FloatVector yf0 = xf00.add(ys.mul(FloatVector.fromArray(FS, c[1], l).sub(xf00)));
            FloatVector yf1 = xf01.add(ys.mul(FloatVector.fromArray(FS, c[3], l).sub(xf01)));
            yf0.add(zs.mul(yf1.sub(yf0))).mul(PERLIN_3D_SCALE).intoArray(s.val, l);
        }
    }

    /**
     * {@code Lerp(GradCoord(x0, y, z), GradCoord(x1, y, z), xs)} along one x edge. The 3D table
     * entry {@code e = (hash >> 2) & 63} is decoded from {@link #FIELDS}; I2F turns the field
     * 1, -1 or 0 into exactly the stored 1f, -1f or +0f.
     */
    private static void perlinEdge3D(Scratch s, int seed, int end, int oy, int oz, float[] out) {
        int primedY = oy * PrimeY, primedZ = oz * PrimeZ;
        IntVector tx = IntVector.fromArray(IS, FIELDS[0], 0);
        IntVector ty = IntVector.fromArray(IS, FIELDS[1], 0);
        IntVector tz = IntVector.fromArray(IS, FIELDS[2], 0);
        IntVector thirty = IntVector.broadcast(IS, 30);
        for (int l = 0; l < end; l += LF) {
            IntVector x0 = IntVector.fromArray(IS, s.cx, l).mul(PrimeX);
            IntVector yz = IntVector.fromArray(IS, s.cy, l).mul(PrimeY).add(primedY)
                    .lanewise(XOR, IntVector.fromArray(IS, s.cz, l).mul(PrimeZ).add(primedZ));
            FloatVector xd0 = FloatVector.fromArray(FS, s.fx, l);
            FloatVector yd = FloatVector.fromArray(FS, s.fy, l).sub((float) oy);
            FloatVector zd = FloatVector.fromArray(FS, s.fz, l).sub((float) oz);
            FloatVector xd1 = xd0.sub(1f);

            IntVector hash = x0.lanewise(XOR, seed).lanewise(XOR, yz).mul(HASH_MULTIPLIER);
            hash = hash.lanewise(XOR, hash.lanewise(ASHR, 15));
            IntVector e = hash.lanewise(LSHR, 2).and(63);
            IntVector word = e.lanewise(LSHR, 4);
            IntVector shift = thirty.sub(e.and(15).lanewise(LSHL, 1));
            FloatVector gx = (FloatVector) word.selectFrom(tx).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector gy = (FloatVector) word.selectFrom(ty).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector gz = (FloatVector) word.selectFrom(tz).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector g0 = xd0.mul(gx).add(yd.mul(gy)).add(zd.mul(gz));

            hash = x0.add(PrimeX).lanewise(XOR, seed).lanewise(XOR, yz).mul(HASH_MULTIPLIER);
            hash = hash.lanewise(XOR, hash.lanewise(ASHR, 15));
            e = hash.lanewise(LSHR, 2).and(63);
            word = e.lanewise(LSHR, 4);
            shift = thirty.sub(e.and(15).lanewise(LSHL, 1));
            gx = (FloatVector) word.selectFrom(tx).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            gy = (FloatVector) word.selectFrom(ty).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            gz = (FloatVector) word.selectFrom(tz).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector g1 = xd1.mul(gx).add(yd.mul(gy)).add(zd.mul(gz));

            FloatVector xs = xd0.mul(xd0).mul(xd0).mul(xd0.mul(xd0.mul(6f).sub(15f)).add(10f));
            g0.add(xs.mul(g1.sub(g0))).intoArray(out, l);
        }
    }

    // ---- OpenSimplex2 2D ------------------------------------------------------------------

    /** SimplexNoiseGen.singleSimplex2D. */
    private static void simplex2D(Scratch s, int seed, int end) {
        int[][] gi = s.gi;
        for (int l = 0; l < end; l += LF) {
            FloatVector xi = FloatVector.fromArray(FS, s.fx, l);
            FloatVector yi = FloatVector.fromArray(FS, s.fy, l);
            FloatVector t = xi.add(yi).mul(G2);
            // The middle corner is (i, j + PrimeY) when y0 > x0, else (i + PrimeX, j).
            VectorMask<Integer> upper = yi.sub(t).compare(GT, xi.sub(t)).cast(IS);
            IntVector i = IntVector.fromArray(IS, s.cx, l).mul(PrimeX);
            IntVector j = IntVector.fromArray(IS, s.cy, l).mul(PrimeY);
            IntVector i1 = i.add(PrimeX);
            IntVector j1 = j.add(PrimeY);
            IntVector h0 = i.lanewise(XOR, seed).lanewise(XOR, j).mul(HASH_MULTIPLIER);
            IntVector h1 = i1.blend(i, upper).lanewise(XOR, seed).lanewise(XOR, j.blend(j1, upper)).mul(HASH_MULTIPLIER);
            IntVector h2 = i1.lanewise(XOR, seed).lanewise(XOR, j1).mul(HASH_MULTIPLIER);
            h0.lanewise(XOR, h0.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[0], l);
            h1.lanewise(XOR, h1.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[1], l);
            h2.lanewise(XOR, h2.lanewise(ASHR, 15)).and(127 << 1).intoArray(gi[2], l);
        }
        gather2D(s, end, 3);
        float[][] gx = s.gx, gy = s.gy;
        FloatVector half = FloatVector.broadcast(FS, 0.5f);
        FloatVector zero = FloatVector.zero(FS);
        for (int l = 0; l < end; l += LF) {
            FloatVector xi = FloatVector.fromArray(FS, s.fx, l);
            FloatVector yi = FloatVector.fromArray(FS, s.fy, l);
            FloatVector t = xi.add(yi).mul(G2);
            FloatVector x0 = xi.sub(t);
            FloatVector y0 = yi.sub(t);

            // n0 = a <= 0 ? 0 : (a * a) * (a * a) * GradCoord(seed, i, j, x0, y0)
            FloatVector a = half.sub(x0.mul(x0)).sub(y0.mul(y0));
            FloatVector a2 = a.mul(a);
            FloatVector n0 = a2.mul(a2)
                    .mul(x0.mul(FloatVector.fromArray(FS, gx[0], l)).add(y0.mul(FloatVector.fromArray(FS, gy[0], l))))
                    .blend(zero, a.compare(LE, 0f));

            // n2 = c <= 0 ? 0 : (c * c) * (c * c) * GradCoord(seed, i + PrimeX, j + PrimeY, x2, y2)
            FloatVector c = t.mul(SIMPLEX_C1).add(a.add(SIMPLEX_C2));
            FloatVector x2 = x0.add(SIMPLEX_X2);
            FloatVector y2 = y0.add(SIMPLEX_X2);
            FloatVector c2 = c.mul(c);
            FloatVector n2 = c2.mul(c2)
                    .mul(x2.mul(FloatVector.fromArray(FS, gx[2], l)).add(y2.mul(FloatVector.fromArray(FS, gy[2], l))))
                    .blend(zero, c.compare(LE, 0f));

            // n1 = b <= 0 ? 0 : (b * b) * (b * b) * GradCoord(seed, middle corner, x1, y1)
            VectorMask<Float> upper = y0.compare(GT, x0);
            FloatVector x1 = x0.add(G2_MINUS_1).blend(x0.add(G2), upper);
            FloatVector y1 = y0.add(G2).blend(y0.add(G2_MINUS_1), upper);
            FloatVector b = half.sub(x1.mul(x1)).sub(y1.mul(y1));
            FloatVector b2 = b.mul(b);
            FloatVector n1 = b2.mul(b2)
                    .mul(x1.mul(FloatVector.fromArray(FS, gx[1], l)).add(y1.mul(FloatVector.fromArray(FS, gy[1], l))))
                    .blend(zero, b.compare(LE, 0f));

            n0.add(n1).add(n2).mul(SIMPLEX_2D_SCALE).intoArray(s.val, l);
        }
    }

    // ---- OpenSimplex2 3D ------------------------------------------------------------------
    //
    // SimplexNoiseGen.singleOpenSimplex2_3D evaluates two offset lattices ("passes"). Each pass
    // adds a primary corner when a > 0 and one secondary corner, along the axis with the
    // largest magnitude, when b > 1. The pass state lives in scratch arrays: hi/hj/hk (primed
    // cell), px/py/pz (offsets), sx/sy/sz (signs), ax/ay/az (sign-adjusted magnitudes), wa (a).

    private static void simplex3D(Scratch s, int seed, int end) {
        java.util.Arrays.fill(s.val, 0, end, 0f);
        simplexAxisSetup3D(s.cx, s.fx, PrimeX, s.hi, s.px, s.sx, s.ax, end);
        simplexAxisSetup3D(s.cy, s.fy, PrimeY, s.hj, s.py, s.sy, s.ay, end);
        simplexAxisSetup3D(s.cz, s.fz, PrimeZ, s.hk, s.pz, s.sz, s.az, end);
        simplexWeight3D(s, end);
        for (int pass = 0; ; pass++) {
            simplexContribution3D(s, seed, end, s.hi, s.hj, s.hk, s.px, s.py, s.pz, s.wa, 0f);
            simplexSecondWeight3D(s, end);
            simplexSecondCorner3D(s, end);
            simplexContribution3D(s, seed, end, s.qi, s.qj, s.qk, s.qx, s.qy, s.qz, s.wb, 1f);
            if (pass == 1) break;
            simplexAxisAdvance3D(s.ax, s.px, s.hi, s.sx, PrimeX, end);
            simplexAxisAdvance3D(s.ay, s.py, s.hj, s.sy, PrimeY, end);
            simplexAxisAdvance3D(s.az, s.pz, s.hk, s.sz, PrimeZ, end);
            simplexAdvanceWeight3D(s, end);
            seed = ~seed;
        }
        for (int l = 0; l < end; l += LF) {
            FloatVector.fromArray(FS, s.val, l).mul(SIMPLEX_3D_SCALE).intoArray(s.val, l);
        }
    }

    /** {@code i *= Prime; x0 = offset; xNSign = (int) (-1.0f - x0) | 1; ax0 = xNSign * -x0}. */
    private static void simplexAxisSetup3D(int[] cells, float[] offsets, int prime, int[] h, float[] p,
                                           int[] sign, float[] magnitude, int end) {
        FloatVector minusOne = FloatVector.broadcast(FS, -1f);
        for (int l = 0; l < end; l += LF) {
            IntVector.fromArray(IS, cells, l).mul(prime).intoArray(h, l);
            FloatVector x0 = FloatVector.fromArray(FS, offsets, l);
            x0.intoArray(p, l);
            IntVector nSign = ((IntVector) minusOne.sub(x0).convert(F2I, 0)).or(1);
            nSign.intoArray(sign, l);
            ((FloatVector) nSign.convert(I2F, 0)).mul(x0.neg()).intoArray(magnitude, l);
        }
    }

    /** {@code a = (0.6f - x0 * x0) - (y0 * y0 + z0 * z0)}. */
    private static void simplexWeight3D(Scratch s, int end) {
        FloatVector start = FloatVector.broadcast(FS, 0.6f);
        for (int l = 0; l < end; l += LF) {
            FloatVector x0 = FloatVector.fromArray(FS, s.px, l);
            FloatVector y0 = FloatVector.fromArray(FS, s.py, l);
            FloatVector z0 = FloatVector.fromArray(FS, s.pz, l);
            start.sub(x0.mul(x0)).sub(y0.mul(y0).add(z0.mul(z0))).intoArray(s.wa, l);
        }
    }

    /**
     * {@code if (w > threshold) value += (w - threshold)^4 * GradCoord(seed, h, q)}: the primary
     * corner uses threshold 0 ({@code a - 0f == a}), the secondary 1 ({@code b -= 1}). The 3D
     * gradient is decoded as in {@link #perlinEdge3D}.
     */
    private static void simplexContribution3D(Scratch s, int seed, int end, int[] hx, int[] hy, int[] hz,
                                              float[] qx, float[] qy, float[] qz, float[] weight, float threshold) {
        IntVector tx = IntVector.fromArray(IS, FIELDS[0], 0);
        IntVector ty = IntVector.fromArray(IS, FIELDS[1], 0);
        IntVector tz = IntVector.fromArray(IS, FIELDS[2], 0);
        IntVector thirty = IntVector.broadcast(IS, 30);
        for (int l = 0; l < end; l += LF) {
            IntVector hash = IntVector.fromArray(IS, hx, l).lanewise(XOR, seed)
                    .lanewise(XOR, IntVector.fromArray(IS, hy, l))
                    .lanewise(XOR, IntVector.fromArray(IS, hz, l)).mul(HASH_MULTIPLIER);
            hash = hash.lanewise(XOR, hash.lanewise(ASHR, 15));
            IntVector e = hash.lanewise(LSHR, 2).and(63);
            IntVector word = e.lanewise(LSHR, 4);
            IntVector shift = thirty.sub(e.and(15).lanewise(LSHL, 1));
            FloatVector gx = (FloatVector) word.selectFrom(tx).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector gy = (FloatVector) word.selectFrom(ty).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector gz = (FloatVector) word.selectFrom(tz).lanewise(LSHL, shift).lanewise(ASHR, 30).convert(I2F, 0);
            FloatVector gradient = FloatVector.fromArray(FS, qx, l).mul(gx)
                    .add(FloatVector.fromArray(FS, qy, l).mul(gy))
                    .add(FloatVector.fromArray(FS, qz, l).mul(gz));
            FloatVector w = FloatVector.fromArray(FS, weight, l);
            FloatVector d = w.sub(threshold);
            FloatVector d2 = d.mul(d);
            FloatVector term = d2.mul(d2).mul(gradient);
            FloatVector.fromArray(FS, s.val, l).add(term, w.compare(GT, threshold)).intoArray(s.val, l);
        }
    }

    /** {@code b = a + m + m} for the axis with the largest magnitude m (x, then y, then z on ties). */
    private static void simplexSecondWeight3D(Scratch s, int end) {
        for (int l = 0; l < end; l += LF) {
            FloatVector a = FloatVector.fromArray(FS, s.wa, l);
            FloatVector ax0 = FloatVector.fromArray(FS, s.ax, l);
            FloatVector ay0 = FloatVector.fromArray(FS, s.ay, l);
            FloatVector az0 = FloatVector.fromArray(FS, s.az, l);
            // if (ax0 >= ay0 && ax0 >= az0) ... else if (ay0 > ax0 && ay0 >= az0) ... else ...
            VectorMask<Float> useX = ax0.compare(GE, ay0).and(ax0.compare(GE, az0));
            VectorMask<Float> useY = useX.not().and(ay0.compare(GT, ax0)).and(ay0.compare(GE, az0));
            a.add(az0).add(az0)
                    .blend(a.add(ay0).add(ay0), useY)
                    .blend(a.add(ax0).add(ax0), useX)
                    .intoArray(s.wb, l);
        }
    }

    /** The secondary corner steps one cell against the sign along the chosen axis. */
    private static void simplexSecondCorner3D(Scratch s, int end) {
        for (int l = 0; l < end; l += LF) {
            FloatVector ax0 = FloatVector.fromArray(FS, s.ax, l);
            FloatVector ay0 = FloatVector.fromArray(FS, s.ay, l);
            FloatVector az0 = FloatVector.fromArray(FS, s.az, l);
            VectorMask<Float> useX = ax0.compare(GE, ay0).and(ax0.compare(GE, az0));
            VectorMask<Float> useY = useX.not().and(ay0.compare(GT, ax0)).and(ay0.compare(GE, az0));
            VectorMask<Float> useZ = useX.or(useY).not();
            IntVector xSign = IntVector.fromArray(IS, s.sx, l);
            IntVector ySign = IntVector.fromArray(IS, s.sy, l);
            IntVector zSign = IntVector.fromArray(IS, s.sz, l);
            IntVector i = IntVector.fromArray(IS, s.hi, l);
            IntVector j = IntVector.fromArray(IS, s.hj, l);
            IntVector k = IntVector.fromArray(IS, s.hk, l);
            // i - xNSign * PrimeX, x0 + xNSign, and likewise for y and z
            i.blend(i.sub(xSign.mul(PrimeX)), useX.cast(IS)).intoArray(s.qi, l);
            j.blend(j.sub(ySign.mul(PrimeY)), useY.cast(IS)).intoArray(s.qj, l);
            k.blend(k.sub(zSign.mul(PrimeZ)), useZ.cast(IS)).intoArray(s.qk, l);
            FloatVector x0 = FloatVector.fromArray(FS, s.px, l);
            FloatVector y0 = FloatVector.fromArray(FS, s.py, l);
            FloatVector z0 = FloatVector.fromArray(FS, s.pz, l);
            x0.blend(x0.add((FloatVector) xSign.convert(I2F, 0)), useX).intoArray(s.qx, l);
            y0.blend(y0.add((FloatVector) ySign.convert(I2F, 0)), useY).intoArray(s.qy, l);
            z0.blend(z0.add((FloatVector) zSign.convert(I2F, 0)), useZ).intoArray(s.qz, l);
        }
    }

    /** {@code ax0 = 0.5f - ax0; x0 = xNSign * ax0; i += (xNSign >> 1) & Prime; xNSign = -xNSign}. */
    private static void simplexAxisAdvance3D(float[] magnitude, float[] p, int[] h, int[] sign, int prime, int end) {
        FloatVector half = FloatVector.broadcast(FS, 0.5f);
        for (int l = 0; l < end; l += LF) {
            FloatVector ax0 = half.sub(FloatVector.fromArray(FS, magnitude, l));
            ax0.intoArray(magnitude, l);
            IntVector nSign = IntVector.fromArray(IS, sign, l);
            ((FloatVector) nSign.convert(I2F, 0)).mul(ax0).intoArray(p, l);
            IntVector.fromArray(IS, h, l).add(nSign.lanewise(ASHR, 1).and(prime)).intoArray(h, l);
            nSign.neg().intoArray(sign, l);
        }
    }

    /** {@code a += (0.75f - ax0) - (ay0 + az0)} with the advanced magnitudes. */
    private static void simplexAdvanceWeight3D(Scratch s, int end) {
        FloatVector start = FloatVector.broadcast(FS, 0.75f);
        for (int l = 0; l < end; l += LF) {
            FloatVector ax0 = FloatVector.fromArray(FS, s.ax, l);
            FloatVector ay0 = FloatVector.fromArray(FS, s.ay, l);
            FloatVector az0 = FloatVector.fromArray(FS, s.az, l);
            FloatVector.fromArray(FS, s.wa, l).add(start.sub(ax0).sub(ay0.add(az0))).intoArray(s.wa, l);
        }
    }
}
