package com.cognitivedynamics.noisegen.samples.multibiome;

import javafx.scene.canvas.Canvas;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;

/**
 * Utility class for rendering terrain heightmaps to JavaFX canvases.
 *
 * <p>Provides methods to render heightmaps with biome-based coloring,
 * elevation shading, and optional layer visualization.
 */
public class TerrainRenderer {

    private final MultiBiomeTerrain terrain;

    public TerrainRenderer(MultiBiomeTerrain terrain) {
        this.terrain = terrain;
    }

    public void renderBiome(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.BIOME, startX, startY, scale);
    }

    public void renderContinental(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.CONTINENTAL, startX, startY, scale);
    }

    public void renderMountains(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.MOUNTAINS, startX, startY, scale);
    }

    public void renderHills(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.HILLS, startX, startY, scale);
    }

    public void renderDetail(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.DETAIL, startX, startY, scale);
    }

    public void renderGrayscale(Canvas canvas, double startX, double startY, double scale) {
        draw(canvas, MultiBiomeApp.RenderMode.GRAYSCALE, startX, startY, scale);
    }

    private void draw(Canvas canvas, MultiBiomeApp.RenderMode mode, double x, double y, double scale) {
        int width = (int) canvas.getWidth(), height = (int) canvas.getHeight();
        int[] pixels = render(mode, width, height, x, y, scale);
        if (pixels != null) display(canvas, width, height, pixels);
    }

    static void display(Canvas canvas, int width, int height, int[] pixels) {
        WritableImage image = new WritableImage(width, height);
        image.getPixelWriter().setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        canvas.getGraphicsContext2D().drawImage(image, 0, 0);
    }

    /** Computes pixels on the render thread. Only a completed buffer is presented. */
    int[] render(MultiBiomeApp.RenderMode mode, int width, int height,
                         double startX, double startY, double scale) {
        int[] pixels = new int[width * height];
        int index = 0;
        for (int py = 0; py < height; py++) {
            if (Thread.currentThread().isInterrupted()) return null;
            double y = startY + py * scale;
            for (int px = 0; px < width; px++) {
                double x = startX + px * scale;
                Color color = switch (mode) {
                    case BIOME -> {
                        double elevation = terrain.getHeight(x, y);
                        yield BiomeType.fromElevation(elevation).getShadedColor(elevation);
                    }
                    case GRAYSCALE -> Color.gray(normalize(terrain.getHeight(x, y)));
                    case CONTINENTAL -> LayerType.CONTINENTAL.colorize(normalize(terrain.getContinentalValue(x, y)));
                    case MOUNTAINS -> LayerType.MOUNTAINS.colorize(normalize(terrain.getMountainValue(x, y)));
                    case HILLS -> LayerType.HILLS.colorize(normalize(terrain.getHillsValue(x, y)));
                    case DETAIL -> LayerType.DETAIL.colorize(normalize(terrain.getDetailValue(x, y)));
                };
                int red = (int) Math.round(color.getRed() * 255);
                int green = (int) Math.round(color.getGreen() * 255);
                int blue = (int) Math.round(color.getBlue() * 255);
                pixels[index++] = 0xff000000 | (red << 16) | (green << 8) | blue;
            }
        }
        return pixels;
    }

    private static double normalize(double value) {
        return Math.max(0, Math.min(1, (value + 1) * 0.5));
    }

    /**
     * Layer types for visualization with distinct color schemes.
     */
    public enum LayerType {
        CONTINENTAL {
            @Override
            Color colorize(double normalized) {
                // Blue to green gradient (water to land)
                return Color.color(
                    normalized * 0.2,
                    normalized * 0.8,
                    1.0 - normalized * 0.5
                );
            }
        },
        MOUNTAINS {
            @Override
            Color colorize(double normalized) {
                // Gray to white (rock to snow)
                return Color.gray(0.3 + normalized * 0.7);
            }
        },
        HILLS {
            @Override
            Color colorize(double normalized) {
                // Brown gradient
                return Color.color(
                    0.3 + normalized * 0.4,
                    0.2 + normalized * 0.3,
                    0.1 + normalized * 0.1
                );
            }
        },
        DETAIL {
            @Override
            Color colorize(double normalized) {
                // Purple gradient for detail visibility
                return Color.color(
                    0.3 + normalized * 0.5,
                    0.1 + normalized * 0.2,
                    0.4 + normalized * 0.5
                );
            }
        };

        abstract Color colorize(double normalized);
    }
}
