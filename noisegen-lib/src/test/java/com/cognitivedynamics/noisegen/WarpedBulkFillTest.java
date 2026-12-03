package com.cognitivedynamics.noisegen;

import com.cognitivedynamics.noisegen.FastNoiseLite.DomainWarpType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import com.cognitivedynamics.noisegen.internal.TileRunner;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WarpedBulkFillTest {
    private static final double X = 0x1p32 + 0.125, Y = -0x1p31 + 0.375, Z = 15.25;
    private static final double DX = -0.25, DY = 0.5, DZ = -1.25;
    private static final float SENTINEL = 17f;

    private static float[] destination(int samples) {
        float[] out = new float[samples + 7];
        Arrays.fill(out, SENTINEL);
        return out;
    }

    @Test void everyWarpConfigurationMatchesPointSamplingAtLargeCoordinates() {
        var field = new FastNoiseLite(31);
        field.SetNoiseType(NoiseType.Perlin);
        field.SetFractalType(FractalType.FBm);
        var warp = new FastNoiseLite(-891);
        warp.SetFrequency(0.036f);
        warp.SetDomainWarpAmp(31f);
        for (var type : DomainWarpType.values()) {
            warp.SetDomainWarpType(type);
            for (var mode : new FractalType[]{FractalType.None, FractalType.DomainWarpProgressive, FractalType.DomainWarpIndependent}) {
                warp.SetFractalType(mode);
                float[] expected2 = destination(15), actual2 = expected2.clone();
                for (int y = 0; y < 3; y++) for (int x = 0; x < 5; x++) {
                    var p = new Vector2d(X + x * DX, Y + y * DY);
                    warp.DomainWarp(p);
                    expected2[3 + y * 5 + x] = field.getNoiseWithSeed(field.GetSeed(), p.x, p.y);
                }
                field.fillWarpedGrid2D(warp, actual2, 3, 5, 3, X, Y, DX, DY);
                assertArrayEquals(expected2, actual2);
                for (var rotation : RotationType3D.values()) {
                    warp.SetRotationType3D(rotation);
                    float[] expected3 = destination(30), actual3 = expected3.clone();
                    for (int z = 0; z < 2; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 5; x++) {
                        var p = new Vector3d(X + x * DX, Y + y * DY, Z + z * DZ);
                        warp.DomainWarp(p);
                        expected3[2 + (z * 3 + y) * 5 + x] = field.getNoiseWithSeed(-42, p.x, p.y, p.z);
                    }
                    field.fillWarpedGrid3D(warp, -42, actual3, 2, 5, 3, 2, X, Y, Z, DX, DY, DZ);
                    assertArrayEquals(expected3, actual3, type + "/" + mode + "/" + rotation);
                }
            }
        }
        assertEquals(31, field.GetSeed());
        assertEquals(-891, warp.GetSeed());
    }

    @Test void parallelFillsMatchAcrossTileAndPlaneBoundaries() {
        var noise = new FastNoiseLite(97);
        int width = 257, height = 35, depth = 3;
        float[] expected = destination(width * height * depth);
        float[] parallel = expected.clone();
        try (var pool = new ForkJoinPool(3)) {
            noise.fillWarpedGrid2D(noise, 202, expected, 2, width, height, X, Y, DX, 0);
            noise.fillWarpedGrid2D(noise, 202, parallel, 2, width, height, X, Y, DX, 0, pool);
            assertArrayEquals(expected, parallel);
            Arrays.fill(parallel, SENTINEL);
            noise.fillWarpedGrid3D(noise, expected, 2, width, height, depth, X, Y, Z, DX, DY, DZ);
            noise.fillWarpedGrid3D(noise, 97, parallel, 2, width, height, depth, X, Y, Z, DX, DY, DZ, pool);
            assertArrayEquals(expected, parallel);
        }
    }

    @Test void finalTileEndsAtTheLastAddressableRow() {
        int rows = Integer.MAX_VALUE - 8;
        var end = new AtomicInteger();
        TileRunner.run(rows, 1, Runnable::run, (from, to) -> {
            assertEquals(end.get(), from);
            assertTrue(to > from);
            end.set(to);
        });
        assertEquals(rows, end.get());
    }

    @Test void validatesBeforeWritingOrScheduling() {
        var noise = new FastNoiseLite();
        float[] out = {SENTINEL};
        assertThrows(IllegalArgumentException.class, () -> noise.fillWarpedGrid3D(noise, out, 0, 1 << 22, 1 << 22, 1 << 20, 0, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> noise.fillWarpedGrid2D(noise, out, 1, 1, 1, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> noise.fillWarpedGrid3D(noise, out, 0, 1, -1, 1, 0, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> noise.fillWarpedGrid2D(noise, out, 0, 0, 0, 0, 0, 1, Double.NaN));
        assertThrows(NullPointerException.class, () -> noise.fillWarpedGrid2D(null, out, 0, 0, 0, 0, 0, 1, 1));
        assertThrows(NullPointerException.class, () -> noise.fillWarpedGrid3D(noise, 1, out, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, null));
        noise.fillWarpedGrid3D(noise, 1, out, 1, 0, Integer.MAX_VALUE, Integer.MAX_VALUE,
                0, 0, 0, 1, 1, 1, task -> fail("scheduled an empty grid"));
        assertEquals(SENTINEL, out[0]);
    }
}
