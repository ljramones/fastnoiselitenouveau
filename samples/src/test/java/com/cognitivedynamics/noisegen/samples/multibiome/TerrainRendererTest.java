package com.cognitivedynamics.noisegen.samples.multibiome;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TerrainRendererTest {
    @Test
    void computesCompleteTerrainBuffersOnAWorkerWithoutTheFxToolkit() throws Exception {
        var renderer = new TerrainRenderer(new MultiBiomeTerrain(42));
        var worker = Executors.newSingleThreadExecutor();
        try {
            for (var mode : MultiBiomeApp.RenderMode.values()) {
                var task = worker.submit(() -> renderer.render(mode, 12, 8, 31.25, -92.5, 7));
                int[] pixels = task.get(5, TimeUnit.SECONDS);
                assertEquals(96, pixels.length, mode.name());
                assertTrue(Arrays.stream(pixels).allMatch(pixel -> (pixel >>> 24) == 255));
            }
            var cancelled = worker.submit(() -> {
                Thread.currentThread().interrupt();
                return renderer.render(MultiBiomeApp.RenderMode.BIOME, 12, 8, 0, 0, 1);
            });
            assertNull(cancelled.get(5, TimeUnit.SECONDS));
        } finally {
            worker.shutdownNow();
        }
    }
}
