package com.cognitivedynamics.noisegen.samples.caves;

import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CaveRendererFrameTest {
    @Test
    void rendersEveryModeOffTheFxThread() throws Exception {
        var renderer = new CaveRenderer(new CaveGenerator(42));
        try (var worker = Executors.newSingleThreadExecutor()) {
            for (var mode : CaveRenderer.RenderMode.values()) {
                var slice = worker.submit(() -> renderer.renderSlicePixels(12, 8, 1, 2, .5, -32, mode)).get(5, TimeUnit.SECONDS);
                assertEquals(96, slice.pixels().length);
                assertTrue(Arrays.stream(slice.pixels()).allMatch(pixel -> (pixel >>> 24) == 255));
                var section = worker.submit(() -> renderer.renderCrossSectionPixels(12, 8, 1, -32, .5, 2, mode)).get(5, TimeUnit.SECONDS);
                assertEquals(96, section.pixels().length);
                assertTrue(Arrays.stream(section.pixels()).allMatch(pixel -> (pixel >>> 24) == 255));
            }
        }
    }
}
