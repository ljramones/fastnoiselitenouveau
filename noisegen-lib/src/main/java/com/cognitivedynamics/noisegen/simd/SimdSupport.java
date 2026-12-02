package com.cognitivedynamics.noisegen.simd;

import com.cognitivedynamics.noisegen.NoiseConfig;

import java.util.Optional;

/**
 * Entry point to the optional SIMD bulk kernels. Internal: this package is not exported.
 *
 * <p>This class never refers to {@code jdk.incubator.vector}. It loads {@link SimdKernels},
 * which does, only after it has found that module in the boot layer and confirmed that this
 * library's module reads it. Without the module (no {@code --add-modules
 * jdk.incubator.vector}), no Vector API class is ever loaded, and every bulk fill uses the
 * scalar path.
 *
 * <p>The kernels reproduce the scalar arithmetic operation for operation, so their output is
 * bit-identical to {@code FastNoiseLite.getNoiseWithSeed}. A configuration without an exact
 * kernel reports zero samples written, and the caller falls back to the scalar path.
 *
 * <p>Set the system property {@code noisegen.simd=false} to turn the kernels off.
 */
public final class SimdSupport {

    private static final String VECTOR_MODULE = "jdk.incubator.vector";

    private static final boolean MODULE_READABLE = vectorModuleReadable();

    private static volatile boolean enabled = MODULE_READABLE
            && !"false".equalsIgnoreCase(System.getProperty("noisegen.simd"));

    private SimdSupport() {
    }

    private static boolean vectorModuleReadable() {
        try {
            Optional<Module> vector = ModuleLayer.boot().findModule(VECTOR_MODULE);
            return vector.isPresent() && SimdSupport.class.getModule().canRead(vector.get());
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** Initialized on first use, and only when the Vector API module is readable. */
    private static final class Holder {
        static final boolean READY = initialize();

        private static boolean initialize() {
            try {
                return SimdKernels.ready();
            } catch (LinkageError | RuntimeException e) {
                return false;
            }
        }
    }

    /**
     * Whether the {@code jdk.incubator.vector} module is in the boot layer and readable.
     *
     * @return true if the module can be used
     */
    public static boolean isModulePresent() {
        return MODULE_READABLE;
    }

    /**
     * Whether bulk fills currently use the SIMD kernels.
     *
     * @return true if the module is present, the kernels initialized, and they are enabled
     */
    public static boolean isActive() {
        return enabled && Holder.READY;
    }

    /**
     * Turns the kernels on or off, for tests and benchmarks. Turning them on has no effect
     * when the Vector API module is absent.
     *
     * @param on true to use the kernels when available
     */
    public static void setEnabled(boolean on) {
        enabled = on && MODULE_READABLE;
    }

    /**
     * Describes the vector shapes in use, for diagnostics.
     *
     * @return a short description, or a reason the kernels are inactive
     */
    public static String describe() {
        if (!MODULE_READABLE) return "scalar (module " + VECTOR_MODULE + " not present)";
        if (!Holder.READY) return "scalar (vector kernels failed to initialize)";
        return (enabled ? "SIMD " : "SIMD disabled; ") + SimdKernels.describe();
    }

    /**
     * Fills {@code count} samples of the generator's 2D field. Sample {@code i} is at
     * {@code (xVaries ? x0 + i * dx : x0, yVaries ? y0 + i * dy : y0)}.
     *
     * @return the number of leading samples written: {@code count} when all are written,
     *         0 when the configuration has no exact kernel, or fewer when a sample needs the
     *         scalar path (which then reports the coordinate-range error)
     */
    public static int fill2D(NoiseConfig config, int seed, float[] dest, int pos, int count,
                             double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries) {
        if (!isActive()) return 0;
        return SimdKernels.fill2D(config, seed, dest, pos, count, x0, dx, xVaries, y0, dy, yVaries);
    }

    /**
     * Fills {@code count} samples of the generator's 3D field; see {@link #fill2D}.
     *
     * @return the number of leading samples written
     */
    public static int fill3D(NoiseConfig config, int seed, float[] dest, int pos, int count,
                             double x0, double dx, boolean xVaries, double y0, double dy, boolean yVaries,
                             double z0, double dz, boolean zVaries) {
        if (!isActive()) return 0;
        return SimdKernels.fill3D(config, seed, dest, pos, count,
                x0, dx, xVaries, y0, dy, yVaries, z0, dz, zVaries);
    }
}
