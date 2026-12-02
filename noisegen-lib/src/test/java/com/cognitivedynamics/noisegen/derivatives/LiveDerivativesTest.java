package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A live instance caches its settings; every facade change must still reach it. */
class LiveDerivativesTest {

    private static final List<Consumer<FastNoiseLite>> CHANGES = List.of(
            n -> n.SetSeed(91),
            n -> n.SetFrequency(.023f),
            n -> n.SetNoiseType(FastNoiseLite.NoiseType.Perlin),
            n -> n.SetFractalType(FastNoiseLite.FractalType.Ridged),
            n -> n.SetFractalOctaves(4),
            n -> n.SetFractalLacunarity(2.4f),
            n -> n.SetFractalGain(.37f),
            n -> n.SetFractalWeightedStrength(.5f),
            n -> n.SetFractalType(FastNoiseLite.FractalType.PingPong),
            n -> n.SetFractalPingPongStrength(3f),
            n -> n.SetRotationType3D(FastNoiseLite.RotationType3D.ImproveXZPlanes),
            n -> n.SetNoiseType(FastNoiseLite.NoiseType.Cellular),
            n -> n.SetCellularDistanceFunction(FastNoiseLite.CellularDistanceFunction.Manhattan),
            n -> n.SetCellularReturnType(FastNoiseLite.CellularReturnType.Distance2Sub),
            n -> n.SetCellularJitter(.6f));

    @Test
    void liveInstanceFollowsEveryFacadeChange() {
        var noise = new FastNoiseLite(5);
        var live = new NoiseDerivatives(noise);
        float[] got = new float[4];
        float[] want = new float[4];
        for (var change : CHANGES) {
            live.getNoiseWithGradient3D(1.3, 2.7, -4.1, got, 0); // warm the cache with the old settings
            change.accept(noise);
            for (int i = 0; i < 20; i++) {
                double x = i * 3.7 - 30, y = i * 1.9 + 4, z = -i * 2.3;
                live.getNoiseWithGradient3D(x, y, z, got, 0);
                NoiseDerivatives.snapshot(noise).getNoiseWithGradient3D(x, y, z, want, 0);
                assertArrayEquals(want, got, 0f, "after " + noise.GetNoiseType() + "/" + noise.GetFractalType());
                assertEquals(noise.getNoiseWithSeed(noise.GetSeed(), x, y, z), got[0]);
            }
        }
    }

    @Test
    void liveInstanceDoesNotAllocateWhileSettingsAreUnchanged() throws ReflectiveOperationException {
        // Reflection, because the library module the tests are patched into does not read java.management.
        Object threads;
        Method allocated;
        try {
            threads = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            Class<?> extended = Class.forName("com.sun.management.ThreadMXBean");
            assumeTrue(extended.isInstance(threads), "per-thread allocation counter not available");
            allocated = extended.getMethod("getCurrentThreadAllocatedBytes");
        } catch (ClassNotFoundException e) {
            assumeTrue(false, "per-thread allocation counter not available");
            return;
        }
        var noise = new FastNoiseLite(7);
        noise.SetFractalType(FastNoiseLite.FractalType.FBm);
        var live = new NoiseDerivatives(noise);
        float[] dest = new float[3];
        float sink = 0;
        for (int i = 0; i < 200_000; i++) {
            live.getGradient3D(i * .37, i * .11, i * .05, dest, 0);
            sink += dest[0];
        }
        long before = (Long) allocated.invoke(threads);
        for (int i = 0; i < 100_000; i++) {
            live.getGradient3D(i * .37, i * .11, i * .05, dest, 0);
            sink += dest[0];
        }
        long perCall = ((Long) allocated.invoke(threads) - before) / 100_000;
        assertEquals(0, perCall, "bytes per call (sink " + sink + ")");
    }
}
