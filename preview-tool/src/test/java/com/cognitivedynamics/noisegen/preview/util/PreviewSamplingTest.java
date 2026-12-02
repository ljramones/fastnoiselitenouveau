package com.cognitivedynamics.noisegen.preview.util;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.preview.model.NoisePreviewModel;
import com.cognitivedynamics.noisegen.preview.model.NoisePreviewModel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PreviewSamplingTest {
    @Test
    void exportedCodeReproducesEverySpatialModeDimensionAndWarpSetting(@TempDir Path directory) throws Exception {
        var model = new NoisePreviewModel();
        model.zSliceProperty().set(13.75);
        model.wTimeProperty().set(4.125);
        model.frequencyProperty().set(.023);
        model.octavesProperty().set(5);
        model.gainProperty().set(.45);
        model.getTransforms().add(new TransformEntry(TransformEntry.TransformType.INVERT));
        model.getTransforms().add(new TransformEntry(TransformEntry.TransformType.INVERT));

        StringBuilder source = new StringBuilder("""
                import com.cognitivedynamics.noisegen.*;
                import com.cognitivedynamics.noisegen.spatial.*;
                import com.cognitivedynamics.noisegen.transforms.*;
                public class ExportedSamples {
                """);
        List<Float> expected = new ArrayList<>();
        for (SpatialMode spatial : SpatialMode.values()) {
            model.spatialModeProperty().set(spatial);
            for (VisualizationMode dimension : VisualizationMode.values()) {
                model.visualizationModeProperty().set(dimension);
                for (boolean warp : List.of(false, true)) {
                    model.domainWarpEnabledProperty().set(warp);
                    source.append("public static float sample").append(expected.size())
                            .append("(double x, double y) {\n")
                            .append(model.generateCodeSnippet()).append("return value;\n}\n");
                    expected.add(model.createSampler().sample(48.25, -16.5));
                }
            }
        }

        Path file = directory.resolve("ExportedSamples.java");
        Files.writeString(file, source.append("}\n"));
        Path library = Path.of(FastNoiseLite.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", library.toString(), "-d", directory.toString(), file.toString()));
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, getClass().getClassLoader())) {
            Class<?> exported = loader.loadClass("ExportedSamples");
            for (int i = 0; i < expected.size(); i++) {
                var method = exported.getMethod("sample" + i, double.class, double.class);
                assertEquals(expected.get(i), method.invoke(null, 48.25, -16.5), method.getName());
            }
        }
    }

    @Test
    void supersededFramesAreDiscardedAndTiledStatisticsDescribeTheCompletedFrame() throws Exception {
        BlockingQueue<Runnable> ready = new LinkedBlockingQueue<>();
        var renderer = new NoiseRenderer(ready::add);
        var model = new NoisePreviewModel();
        model.canvasWidthProperty().set(5);
        model.canvasHeightProperty().set(3);
        List<NoiseRenderer.RenderStats> stats = new ArrayList<>();
        renderer.setOnStatsUpdate(stats::add);
        try {
            renderer.renderImmediate(model);
            Runnable oldFrame = ready.poll(5, TimeUnit.SECONDS);
            assertNotNull(oldFrame);
            model.spatialModeProperty().set(SpatialMode.TILED);
            renderer.requestRender(model);
            oldFrame.run();
            assertTrue(stats.isEmpty());

            // Animation pulses must let the scheduled frame finish.
            for (int i = 0; i < 40; i++) renderer.renderImmediate(model);
            Runnable tiledFrame = ready.poll(5, TimeUnit.SECONDS);
            assertNotNull(tiledFrame);
            tiledFrame.run();

            var field = model.createSampler();
            var values = new java.util.DoubleSummaryStatistics();
            for (int y = 0; y < 3; y++) {
                for (int x = 0; x < 5; x++) values.accept(field.sample(x - 2.5, y - 1.5));
            }
            assertEquals(1, stats.size());
            assertEquals(values.getMin(), stats.get(0).min());
            assertEquals(values.getMax(), stats.get(0).max());
            assertEquals(values.getAverage(), stats.get(0).avg(), 1e-12);
        } finally {
            renderer.shutdown();
        }
    }
}
