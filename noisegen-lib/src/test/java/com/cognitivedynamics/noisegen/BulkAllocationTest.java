package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.simd.SimdSupport;
import com.cognitivedynamics.noisegen.spatial.TurbulenceNoise;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Sequential bulk fills must not allocate once warmed up. Allocation is measured with the
 * HotSpot per-thread allocation counter, reached by reflection because this module does not
 * read {@code jdk.management}; the test is skipped on a JVM without it.
 *
 * <p>Interpreted and C1-compiled Vector API code boxes vectors, so each fill is repeated until
 * C2 has compiled it; the test fails if no fill reaches zero allocated bytes in that time.
 */
class BulkAllocationTest {

    private static Object threadBean;
    private static Method allocatedBytes;

    @BeforeAll
    static void findAllocationCounter() {
        try {
            Class<?> factory = Class.forName("java.lang.management.ManagementFactory");
            threadBean = factory.getMethod("getThreadMXBean").invoke(null);
            Class<?> hotspot = Class.forName("com.sun.management.ThreadMXBean");
            allocatedBytes = hotspot.getMethod("getCurrentThreadAllocatedBytes");
            allocatedBytes.invoke(threadBean);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            threadBean = null;
        }
    }

    @AfterEach
    void restoreKernels() {
        SimdSupport.setEnabled(true);
    }

    private static long allocated() {
        try {
            return (long) allocatedBytes.invoke(threadBean);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Runs {@code fill} until one run allocates nothing, for at most {@code seconds}. */
    private static void assertReachesZeroAllocation(Runnable fill, String label) {
        assumeTrue(threadBean != null, "No HotSpot thread allocation counter");
        allocated(); // let the reflective call itself warm up
        allocated();
        long deadline = System.nanoTime() + 20_000_000_000L;
        long last = -1;
        while (System.nanoTime() < deadline) {
            long before = allocated();
            fill.run();
            long after = allocated();
            // The counter call itself may box its result; measure it to subtract.
            long overhead = allocated() - after;
            last = after - before - overhead;
            if (last <= 0) return;
        }
        fail(label + " still allocates " + last + " bytes per fill");
    }

    @Test
    void theCounterDetectsAnAllocatingCall() {
        assumeTrue(threadBean != null, "No HotSpot thread allocation counter");
        TurbulenceNoise turbulence = new TurbulenceNoise(new FastNoiseLite(3));
        float[][] keep = new float[1][];
        for (int i = 0; i < 20_000; i++) keep[0] = turbulence.curl2D(1.5f, 2.5f);
        long before = allocated();
        for (int i = 0; i < 100; i++) keep[0] = turbulence.curl2D(1.5f + i, 2.5f);
        long after = allocated();
        long overhead = allocated() - after;
        // 100 float[2] results escape into keep, so at least 100 * 16 bytes must be counted.
        assertTrue(after - before - overhead >= 1600, "measured " + (after - before - overhead));
        assertNotNull(keep[0]);
    }

    @ParameterizedTest
    @EnumSource(NoiseType.class)
    void gridFillsDoNotAllocate(NoiseType type) {
        for (boolean simd : new boolean[] {true, false}) {
            SimdSupport.setEnabled(simd);
            for (FractalType fractal : new FractalType[] {FractalType.None, FractalType.FBm, FractalType.HybridMulti}) {
                FastNoiseLite noise = new FastNoiseLite(3);
                noise.SetNoiseType(type);
                noise.SetFractalType(fractal);
                float[] dest = new float[300 * 4];
                String label = type + "/" + fractal + " simd=" + simd;
                assertReachesZeroAllocation(() -> noise.fillGrid2D(dest, 0, 300, 4, 1.5, -2.5, 0.75, 0.5), label + " 2D");
                assertReachesZeroAllocation(() -> noise.fillGrid3D(dest, 0, 100, 4, 3, 1.5, -2.5, 4, 0.75, 0.5, 1),
                        label + " 3D");
                assertReachesZeroAllocation(() -> noise.fillLine3D(dest, 0, 1200, 1.5, -2.5, 4, 0.75, 0.5, 1),
                        label + " line");
            }
        }
    }

    @Test
    void fourDimensionalAndCurlFillsDoNotAllocate() {
        FastNoiseLite noise = new FastNoiseLite(3);
        float[] dest = new float[3 * 16 * 16 * 2];
        assertReachesZeroAllocation(() -> noise.fillGrid4D(dest, 0, 16, 16, 2, 0, 0, 0, 5, 1, 1, 1), "4D");
        TurbulenceNoise turbulence = new TurbulenceNoise(noise);
        assertReachesZeroAllocation(() -> turbulence.fillCurl3D(dest, 0, 16, 16, 2, 0, 0, 0, 1, 1, 1), "curl 3D");
        assertReachesZeroAllocation(() -> turbulence.fillCurlFBm2D(dest, 0, 16, 16, 0, 0, 1, 1, 3), "curl FBm 2D");
        assertReachesZeroAllocation(() -> turbulence.curl3D(1.0, 2.0, 3.0, dest, 0), "curl point");
    }
}
