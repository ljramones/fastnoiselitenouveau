package com.cognitivedynamics.noisegen.field;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.Simplex4DSourceNode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.*;

class FieldSamplerTest {

    /** A field whose value depends on every bit of both coordinates, so any coordinate error shows. */
    private static final NoiseField2D HASH_2D = (x, y) ->
            Float.intBitsToFloat(0x3f800000 | (Long.hashCode(Double.doubleToRawLongBits(x) * 31
                    + Double.doubleToRawLongBits(y)) & 0x7fffff));
    private static final NoiseField3D HASH_3D = (x, y, z) -> HASH_2D.sample(x, y) * 3 - HASH_2D.sample(z, x);
    private static final NoiseField4D HASH_4D = (x, y, z, w) -> HASH_3D.sample(x, y, z) - HASH_2D.sample(w, y);

    private static int[] bits(float[] values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < values.length; i++) bits[i] = Float.floatToRawIntBits(values[i]);
        return bits;
    }

    @Test
    void grid2DUsesRowMajorLayoutAndIndexComputedCoordinates() {
        int width = 37, height = 9, offset = 4;
        double startX = 1e6, startY = -0.1, stepX = 0.1, stepY = 1.0 / 3;
        float[] dest = new float[offset + width * height + 2];
        FieldSampler.fillGrid2D(HASH_2D, dest, offset, width, height, startX, startY, stepX, stepY);
        float[] expected = new float[dest.length];
        for (int j = 0; j < height; j++) {
            for (int i = 0; i < width; i++) {
                expected[offset + j * width + i] = HASH_2D.sample(startX + i * stepX, startY + j * stepY);
            }
        }
        assertArrayEquals(bits(expected), bits(dest));
    }

    @Test
    void grid3DAndSlicesOf4DUseRowMajorLayout() {
        int width = 5, height = 4, depth = 3;
        float[] grid3 = new float[width * height * depth];
        float[] grid4 = new float[width * height * depth];
        FieldSampler.fillGrid3D(HASH_3D, grid3, 0, width, height, depth, 1, 2, 3, 0.1, 0.2, 0.3);
        FieldSampler.fillGrid4D(HASH_4D, grid4, 0, width, height, depth, 1, 2, 3, 7.5, 0.1, 0.2, 0.3);
        for (int k = 0; k < depth; k++) {
            for (int j = 0; j < height; j++) {
                for (int i = 0; i < width; i++) {
                    int index = (k * height + j) * width + i;
                    assertEquals(HASH_3D.sample(1 + i * 0.1, 2 + j * 0.2, 3 + k * 0.3), grid3[index]);
                    assertEquals(HASH_4D.sample(1 + i * 0.1, 2 + j * 0.2, 3 + k * 0.3, 7.5), grid4[index]);
                }
            }
        }
    }

    @Test
    void linesStepEveryAxisFromTheIndex() {
        float[] line2 = new float[50];
        float[] line3 = new float[50];
        float[] line4 = new float[50];
        FieldSampler.fillLine2D(HASH_2D, line2, 1, 49, 3, 4, 0.7, -0.3);
        FieldSampler.fillLine3D(HASH_3D, line3, 1, 49, 3, 4, 5, 0.7, -0.3, 0.11);
        FieldSampler.fillLine4D(HASH_4D, line4, 1, 49, 3, 4, 5, 6, 0.7, -0.3, 0.11, 2);
        for (int i = 0; i < 49; i++) {
            assertEquals(HASH_2D.sample(3 + i * 0.7, 4 + i * -0.3), line2[1 + i]);
            assertEquals(HASH_3D.sample(3 + i * 0.7, 4 + i * -0.3, 5 + i * 0.11), line3[1 + i]);
            assertEquals(HASH_4D.sample(3 + i * 0.7, 4 + i * -0.3, 5 + i * 0.11, 6 + i * 2.0), line4[1 + i]);
        }
        assertEquals(0f, line2[0]);
    }

    @Test
    void parallelFillsMatchSequentialFills() {
        int width = 300, height = 97, depth = 3;
        float[] sequential = new float[width * height * depth];
        float[] parallel = new float[sequential.length];
        FieldSampler.fillGrid2D(HASH_2D, sequential, 0, width, height, -5, 5, 0.01, 0.02);
        FieldSampler.fillGrid2D(HASH_2D, parallel, 0, width, height, -5, 5, 0.01, 0.02, ForkJoinPool.commonPool());
        assertArrayEquals(bits(sequential), bits(parallel));
        FieldSampler.fillGrid3D(HASH_3D, sequential, 0, width, height, depth, -5, 5, 1, 0.01, 0.02, 0.5);
        FieldSampler.fillGrid3D(HASH_3D, parallel, 0, width, height, depth, -5, 5, 1, 0.01, 0.02, 0.5,
                task -> {
                    throw new RejectedExecutionException();
                });
        assertArrayEquals(bits(sequential), bits(parallel));
        FieldSampler.fillGrid4D(HASH_4D, sequential, 0, width, height, depth, -5, 5, 1, 2, 0.01, 0.02, 0.5);
        FieldSampler.fillGrid4D(HASH_4D, parallel, 0, width, height, depth, -5, 5, 1, 2, 0.01, 0.02, 0.5,
                Runnable::run);
        assertArrayEquals(bits(sequential), bits(parallel));
    }

    @Test
    void aFailingFieldPropagatesItsException() {
        NoiseField2D failing = (x, y) -> {
            if (y > 50) throw new IllegalStateException("row " + y);
            return 0;
        };
        float[] dest = new float[200 * 100];
        IllegalStateException sequential = assertThrows(IllegalStateException.class,
                () -> FieldSampler.fillGrid2D(failing, dest, 0, 200, 100, 0, 0, 1, 1));
        IllegalStateException parallel = assertThrows(IllegalStateException.class,
                () -> FieldSampler.fillGrid2D(failing, dest, 0, 200, 100, 0, 0, 1, 1, ForkJoinPool.commonPool()));
        assertEquals(sequential.getMessage(), parallel.getMessage());
    }

    @Test
    void theGeneratorFieldMatchesTheFacadeFills() {
        FastNoiseLite noise = new FastNoiseLite(4);
        noise.SetFractalType(FastNoiseLite.FractalType.FBm);
        float[] generic = new float[64 * 16];
        float[] facade = new float[64 * 16];
        FieldSampler.fillGrid2D(noise, generic, 0, 64, 16, -20, 30, 0.75, 1.25);
        noise.fillGrid2D(facade, 0, 64, 16, -20, 30, 0.75, 1.25);
        assertArrayEquals(bits(facade), bits(generic));
        FieldSampler.fillGrid3D(noise, generic, 0, 16, 8, 8, -20, 30, 5, 0.75, 1.25, 2);
        noise.fillGrid3D(facade, 0, 16, 8, 8, -20, 30, 5, 0.75, 1.25, 2);
        assertArrayEquals(bits(facade), bits(generic));
        FieldSampler.fillGrid4D(noise, generic, 0, 16, 8, 8, -20, 30, 5, 9, 0.75, 1.25, 2);
        noise.fillGrid4D(facade, 0, 16, 8, 8, -20, 30, 5, 9, 0.75, 1.25, 2);
        assertArrayEquals(bits(facade), bits(generic));
    }

    @Test
    void graphNodeAdaptersFixTheSeedAndNarrowToFloat() {
        NoiseGraph graph = NoiseGraph.create(77);
        NoiseNode node = graph.fbm(graph.simplex().frequency(0.02), 4).add(0.125);
        NoiseField2D two = NoiseFields.of2D(node, 77);
        NoiseField3D three = NoiseFields.of3D(node, 77);
        for (int i = 0; i < 20; i++) {
            double x = i * 13.7 - 50, y = i * -2.9 + 1e6, z = i * 0.37;
            assertEquals((float) node.evaluate2D(77, x, y), two.sample(x, y));
            assertEquals((float) node.evaluate3D(77, x, y, z), three.sample(x, y, z));
        }
        float[] filled = new float[32 * 8];
        FieldSampler.fillGrid2D(two, filled, 0, 32, 8, 0, 0, 1.5, 1.5);
        assertEquals((float) node.evaluate2D(77, 31 * 1.5, 7 * 1.5), filled[filled.length - 1]);
    }

    @Test
    void fourDimensionalAdapterNeedsAFourDimensionalNode() {
        Simplex4DSourceNode node4 = new Simplex4DSourceNode(0.05);
        NoiseField4D four = NoiseFields.of4D(node4, 9);
        assertEquals((float) node4.evaluate4D(9, 1, 2, 3, 4), four.sample(1, 2, 3, 4));
        NoiseNode flat = new NoiseNode() {
            @Override
            public double evaluate2D(int seed, double x, double y) {
                return 0;
            }

            @Override
            public double evaluate3D(int seed, double x, double y, double z) {
                return 0;
            }

            @Override
            public String getNodeType() {
                return "Flat";
            }
        };
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> NoiseFields.of4D(flat, 1));
        assertTrue(e.getMessage().contains("4D"), e.getMessage());
        assertThrows(NullPointerException.class, () -> NoiseFields.of2D(null, 1));
    }

    @Test
    void seededGeneratorViewsIgnoreTheCurrentSeed() {
        FastNoiseLite noise = new FastNoiseLite(1);
        NoiseField2D two = NoiseFields.seeded2D(noise, 500);
        NoiseField3D three = NoiseFields.seeded3D(noise, 500);
        NoiseField4D four = NoiseFields.seeded4D(noise, 500);
        noise.SetSeed(2);
        assertEquals(noise.getNoiseWithSeed(500, 3.5, 4.5), two.sample(3.5, 4.5));
        assertEquals(noise.getNoiseWithSeed(500, 3.5, 4.5, 5.5), three.sample(3.5, 4.5, 5.5));
        assertEquals(noise.getNoiseWithSeed(500, 3.5, 4.5, 5.5, 6.5), four.sample(3.5, 4.5, 5.5, 6.5));
        assertNotEquals(noise.sample(3.5, 4.5), two.sample(3.5, 4.5));
    }

    @Test
    void invalidArgumentsAreRejectedBeforeAnyWrite() {
        float[] dest = new float[10];
        Arrays.fill(dest, 7f);
        assertThrows(NullPointerException.class, () -> FieldSampler.fillGrid2D(null, dest, 0, 2, 2, 0, 0, 1, 1));
        assertThrows(NullPointerException.class, () -> FieldSampler.fillGrid2D(HASH_2D, null, 0, 2, 2, 0, 0, 1, 1));
        assertThrows(NullPointerException.class,
                () -> FieldSampler.fillGrid2D(HASH_2D, dest, 0, 2, 2, 0, 0, 1, 1, null));
        assertThrows(IllegalArgumentException.class, () -> FieldSampler.fillGrid2D(HASH_2D, dest, 0, 4, 3, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> FieldSampler.fillGrid2D(HASH_2D, dest, -1, 2, 2, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> FieldSampler.fillGrid3D(HASH_3D, dest, 0, 1 << 11, 1 << 11, 1 << 11, 0, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> FieldSampler.fillLine2D(HASH_2D, dest, 0, 3, Double.NaN, 0, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> FieldSampler.fillLine4D(HASH_4D, dest, 0, 3, 0, 0, 0, Double.POSITIVE_INFINITY, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> FieldSampler.fillGrid4D(HASH_4D, dest, 0, 1, 1, 1, 0, 0, 0, Double.NaN, 1, 1, 1));
        float[] untouched = new float[10];
        Arrays.fill(untouched, 7f);
        assertArrayEquals(bits(untouched), bits(dest));
    }
}
