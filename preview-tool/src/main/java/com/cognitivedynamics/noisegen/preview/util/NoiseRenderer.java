package com.cognitivedynamics.noisegen.preview.util;

import com.cognitivedynamics.noisegen.preview.model.NoisePreviewModel;
import com.cognitivedynamics.noisegen.preview.model.NoisePreviewModel.*;

import javafx.application.Platform;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;

import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Background noise renderer with debouncing and threading.
 */
public class NoiseRenderer {

    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "NoiseRenderer");
        thread.setDaemon(true);
        return thread;
    });
    private final Consumer<Runnable> present;
    private Future<?> currentRender;
    private long generation;

    public NoiseRenderer() {
        this(Platform::runLater);
    }

    NoiseRenderer(Consumer<Runnable> present) {
        this.present = present;
        executor.setRemoveOnCancelPolicy(true);
    }

    private record Frame(int width, int height, double offsetX, double offsetY, double zoom,
                         ColorGradient gradient, Sampler sampler) {
        Frame(NoisePreviewModel model) {
            this(model.getCanvasWidth(), model.getCanvasHeight(), model.getViewOffsetX(),
                    model.getViewOffsetY(), model.getZoom(), model.getColorGradient(), model.createSampler());
        }
    }

    private Consumer<WritableImage> onRenderComplete;
    private Consumer<RenderStats> onStatsUpdate;

    public record RenderStats(double min, double max, double avg, double timeMs, double pointsPerSecond) {}

    /**
     * Set callback for when rendering completes.
     */
    public void setOnRenderComplete(Consumer<WritableImage> callback) {
        this.onRenderComplete = callback;
    }

    /**
     * Set callback for stats updates.
     */
    public void setOnStatsUpdate(Consumer<RenderStats> callback) {
        this.onStatsUpdate = callback;
    }

    /** Called on the FX thread. A settings change supersedes any older frame. */
    public void requestRender(NoisePreviewModel model) {
        if (currentRender != null) currentRender.cancel(true);
        schedule(model, 50);
    }

    /** Drop animation pulses while a complete frame is being rendered or awaiting presentation. */
    public void renderImmediate(NoisePreviewModel model) {
        if (currentRender == null) schedule(model, 0);
    }

    private void schedule(NoisePreviewModel model, int delayMillis) {
        if (executor.isShutdown()) return;
        long id = ++generation;
        Frame frame = new Frame(model);
        currentRender = executor.schedule(() -> {
            try {
                render(frame, id);
            } catch (RuntimeException failure) {
                present.accept(() -> {
                    if (id == generation) {
                        currentRender = null;
                        throw failure;
                    }
                });
            }
        }, delayMillis, TimeUnit.MILLISECONDS);
    }

    private void render(Frame frame, long id) {
        long start = System.nanoTime();
        byte[] rgb = new byte[frame.width() * frame.height() * 3];
        int index = 0;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY, sum = 0;
        for (int py = 0; py < frame.height(); py++) {
            if (Thread.currentThread().isInterrupted()) return;
            double worldY = (py - frame.height() / 2.0) / frame.zoom() + frame.offsetY();
            for (int px = 0; px < frame.width(); px++) {
                double worldX = (px - frame.width() / 2.0) / frame.zoom() + frame.offsetX();
                float value = frame.sampler().sample(worldX, worldY);
                min = Math.min(min, value);
                max = Math.max(max, value);
                sum += value;
                Color color = valueToColor(value, frame.gradient());
                rgb[index++] = (byte) Math.round(color.getRed() * 255);
                rgb[index++] = (byte) Math.round(color.getGreen() * 255);
                rgb[index++] = (byte) Math.round(color.getBlue() * 255);
            }
        }
        double timeMs = (System.nanoTime() - start) / 1_000_000.0;
        double pixels = (double) frame.width() * frame.height();
        RenderStats stats = new RenderStats(min, max, sum / pixels, timeMs, pixels * 1000 / timeMs);
        present.accept(() -> {
            if (id != generation) return;
            currentRender = null;
            if (onRenderComplete != null) {
                WritableImage image = new WritableImage(frame.width(), frame.height());
                image.getPixelWriter().setPixels(0, 0, frame.width(), frame.height(),
                        PixelFormat.getByteRgbInstance(), rgb, 0, frame.width() * 3);
                onRenderComplete.accept(image);
            }
            if (onStatsUpdate != null) onStatsUpdate.accept(stats);
        });
    }

    /**
     * Convert noise value [-1, 1] to color based on gradient.
     */
    public static Color valueToColor(float value, ColorGradient gradient) {
        // Normalize to [0, 1]
        double normalized = (value + 1.0) / 2.0;
        normalized = Math.max(0.0, Math.min(1.0, normalized));

        return switch (gradient) {
            case GRAYSCALE -> Color.gray(normalized);

            case TERRAIN -> {
                // Deep water -> shallow water -> sand -> grass -> rock -> snow
                if (normalized < 0.3) {
                    yield Color.color(0.0, 0.0, 0.3 + normalized);
                } else if (normalized < 0.4) {
                    double t = (normalized - 0.3) / 0.1;
                    yield Color.color(0.76 * t, 0.70 * t, 0.50 * t);
                } else if (normalized < 0.6) {
                    double t = (normalized - 0.4) / 0.2;
                    yield Color.color(0.13 + 0.2 * t, 0.55 - 0.1 * t, 0.13 - 0.1 * t);
                } else if (normalized < 0.8) {
                    double t = (normalized - 0.6) / 0.2;
                    yield Color.color(0.4 + 0.2 * t, 0.4 + 0.15 * t, 0.3 + 0.2 * t);
                } else {
                    double t = (normalized - 0.8) / 0.2;
                    yield Color.color(0.8 + 0.2 * t, 0.85 + 0.15 * t, 0.9 + 0.1 * t);
                }
            }

            case HEAT -> {
                // Black -> red -> orange -> yellow -> white
                if (normalized < 0.25) {
                    yield Color.color(normalized * 4, 0, 0);
                } else if (normalized < 0.5) {
                    yield Color.color(1.0, (normalized - 0.25) * 4, 0);
                } else if (normalized < 0.75) {
                    yield Color.color(1.0, 1.0, (normalized - 0.5) * 4);
                } else {
                    yield Color.color(1.0, 1.0, 1.0);
                }
            }

            case OCEAN -> {
                // Deep blue -> light blue -> cyan -> white (for foam)
                if (normalized < 0.6) {
                    double t = normalized / 0.6;
                    yield Color.color(0.0, 0.1 + 0.3 * t, 0.3 + 0.4 * t);
                } else if (normalized < 0.85) {
                    double t = (normalized - 0.6) / 0.25;
                    yield Color.color(0.2 * t, 0.4 + 0.4 * t, 0.7 + 0.2 * t);
                } else {
                    double t = (normalized - 0.85) / 0.15;
                    yield Color.color(0.2 + 0.8 * t, 0.8 + 0.2 * t, 0.9 + 0.1 * t);
                }
            }

            case CUSTOM -> {
                // HSB rainbow
                yield Color.hsb(normalized * 300, 0.8, 0.9);
            }
        };
    }

    /**
     * Shutdown the renderer.
     */
    public void shutdown() {
        generation++;
        if (currentRender != null) currentRender.cancel(true);
        executor.shutdownNow();
    }
}
