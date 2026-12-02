package com.cognitivedynamics.noisegen.samples.nebula;

import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NebulaRendererFrameTest {
    @Test
    void rendersEveryModeOffTheFxThread() throws Exception {
        var renderer = new NebulaRenderer(new NebulaGenerator(42));
        try (var worker = Executors.newSingleThreadExecutor()) {
            for (var mode : NebulaRenderer.ColorMode.values()) {
                var frame = worker.submit(() -> renderer.renderPixels(12, 8, 1, 2, .5, 3, mode)).get(5, TimeUnit.SECONDS);
                assertEquals(96, frame.pixels().length);
                assertTrue(Arrays.stream(frame.pixels()).allMatch(pixel -> (pixel >>> 24) == 255));
            }
        }
    }
}
