package com.cognitivedynamics.noisegen.samples;

import javafx.scene.canvas.Canvas;
import javafx.scene.image.PixelFormat;
import javafx.scene.paint.Color;

/** An ARGB frame computed off-thread and copied onto a canvas on the FX thread. */
public record FramePixels(int width, int height, int[] pixels) {
    public FramePixels(int width, int height) {
        this(width, height, new int[Math.multiplyExact(width, height)]);
    }

    public void set(int x, int y, Color color) {
        int alpha = (int) Math.round(color.getOpacity() * 255);
        int red = (int) Math.round(color.getRed() * 255);
        int green = (int) Math.round(color.getGreen() * 255);
        int blue = (int) Math.round(color.getBlue() * 255);
        pixels[y * width + x] = alpha << 24 | red << 16 | green << 8 | blue;
    }

    public void display(Canvas canvas) {
        canvas.getGraphicsContext2D().getPixelWriter().setPixels(0, 0, width, height,
            PixelFormat.getIntArgbInstance(), pixels, 0, width);
    }
}
