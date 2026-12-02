package com.cognitivedynamics.noisegen.spatial;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;

import static com.cognitivedynamics.noisegen.NoiseUtils.centralDifference;
import static org.junit.jupiter.api.Assertions.*;

/** Zero-allocation curl variants and bulk curl fields in {@link TurbulenceNoise}. */
class CurlFillTest {

    /**
     * The curl code as it was before the zero-allocation variants, generalized only to double
     * coordinates (float arguments widen exactly as the original lambdas did).
     */
    private static final class Reference {
        private final FastNoiseLite noise;
        private final float frequency, lacunarity, persistence;

        Reference(TurbulenceNoise turbulence) {
            noise = turbulence.getNoise();
            frequency = turbulence.getFrequency();
            lacunarity = turbulence.getLacunarity();
            persistence = turbulence.getPersistence();
        }

        private static double differenceStep(float sampleFrequency) {
            return sampleFrequency == 0 ? 1.0 : 0.01 / Math.abs(sampleFrequency);
        }

        float[] curl2D(double x, double y, float sampleFrequency) {
            int seed = noise.GetSeed();
            double h = differenceStep(sampleFrequency);
            float dndx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seed, sampleFrequency, sx, y));
            float dndy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seed, sampleFrequency, x, sy));
            return new float[] {dndy, -dndx};
        }

        float[] curl3D(double x, double y, double z, float sampleFrequency) {
            int seedX = noise.GetSeed();
            int seedY = seedX + 1000;
            int seedZ = seedX + 2000;
            double h = differenceStep(sampleFrequency);
            float dPxDy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seedX, sampleFrequency, x, sy, z));
            float dPxDz = centralDifference(z, h, sz -> noise.getNoiseAtFrequency(seedX, sampleFrequency, x, y, sz));
            float dPyDx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seedY, sampleFrequency, sx, y, z));
            float dPyDz = centralDifference(z, h, sz -> noise.getNoiseAtFrequency(seedY, sampleFrequency, x, y, sz));
            float dPzDx = centralDifference(x, h, sx -> noise.getNoiseAtFrequency(seedZ, sampleFrequency, sx, y, z));
            float dPzDy = centralDifference(y, h, sy -> noise.getNoiseAtFrequency(seedZ, sampleFrequency, x, sy, z));
            return new float[] {dPzDy - dPyDz, dPxDz - dPzDx, dPyDx - dPxDy};
        }

        float[] curlFBm2D(double x, double y, int octaves) {
            float curlX = 0f, curlY = 0f, amp = 1f, freq = frequency, totalAmp = 0f;
            for (int i = 0; i < octaves; i++) {
                float[] c = curl2D(x, y, freq);
                curlX += c[0] * amp;
                curlY += c[1] * amp;
                totalAmp += amp;
                freq *= lacunarity;
                amp *= persistence;
            }
            return new float[] {curlX / totalAmp, curlY / totalAmp};
        }

        float[] curlFBm3D(double x, double y, double z, int octaves) {
            float curlX = 0f, curlY = 0f, curlZ = 0f, amp = 1f, freq = frequency, totalAmp = 0f;
            for (int i = 0; i < octaves; i++) {
                float[] c = curl3D(x, y, z, freq);
                curlX += c[0] * amp;
                curlY += c[1] * amp;
                curlZ += c[2] * amp;
                totalAmp += amp;
                freq *= lacunarity;
                amp *= persistence;
            }
            return new float[] {curlX / totalAmp, curlY / totalAmp, curlZ / totalAmp};
        }
    }

    private static TurbulenceNoise turbulence(FastNoiseLite.NoiseType type) {
        FastNoiseLite noise = new FastNoiseLite(4321);
        noise.SetNoiseType(type);
        return new TurbulenceNoise(noise, 0.013f).setLacunarity(2.3f).setPersistence(0.45f);
    }

    private static int[] bits(float[] values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < values.length; i++) bits[i] = Float.floatToRawIntBits(values[i]);
        return bits;
    }

    @ParameterizedTest
    @EnumSource(FastNoiseLite.NoiseType.class)
    void allocatingCurlsKeepTheirPreviousOutputs(FastNoiseLite.NoiseType type) {
        TurbulenceNoise turbulence = turbulence(type);
        Reference reference = new Reference(turbulence);
        for (int i = 0; i < 40; i++) {
            float x = i * 7.31f - 120.5f, y = i * -3.17f + 44.25f, z = i * 1.93f + 1e5f;
            assertArrayEquals(bits(reference.curl2D(x, y, 0.013f)), bits(turbulence.curl2D(x, y)));
            assertArrayEquals(bits(reference.curl3D(x, y, z, 0.013f)), bits(turbulence.curl3D(x, y, z)));
            assertArrayEquals(bits(reference.curlFBm2D(x, y, 4)), bits(turbulence.curlFBm2D(x, y, 4)));
            assertArrayEquals(bits(reference.curlFBm3D(x, y, z, 3)), bits(turbulence.curlFBm3D(x, y, z, 3)));
        }
    }

    @Test
    void zeroAllocationCurlsWriteAtTheOffsetOnly() {
        TurbulenceNoise turbulence = turbulence(FastNoiseLite.NoiseType.OpenSimplex2S);
        float[] out = new float[8];
        Arrays.fill(out, 9f);
        turbulence.curl2D(3.5f, -1.25f, out, 1);
        turbulence.curl3D(3.5f, -1.25f, 8f, out, 4);
        float[] two = turbulence.curl2D(3.5f, -1.25f);
        float[] three = turbulence.curl3D(3.5f, -1.25f, 8f);
        assertArrayEquals(bits(new float[] {9f, two[0], two[1], 9f, three[0], three[1], three[2], 9f}), bits(out));
        turbulence.curlFBm2D(3.5f, -1.25f, 5, out, 6);
        assertArrayEquals(bits(turbulence.curlFBm2D(3.5f, -1.25f, 5)), bits(Arrays.copyOfRange(out, 6, 8)));
        turbulence.curlFBm3D(3.5f, -1.25f, 8f, 2, out, 0);
        assertArrayEquals(bits(turbulence.curlFBm3D(3.5f, -1.25f, 8f, 2)), bits(Arrays.copyOfRange(out, 0, 3)));
    }

    @Test
    void doubleCoordinatesKeepSubFloatPrecision() {
        TurbulenceNoise turbulence = turbulence(FastNoiseLite.NoiseType.OpenSimplex2S);
        turbulence.setFrequency(1f);
        Reference reference = new Reference(turbulence);
        double x = 1e7 + 0.3, y = -2e7 + 0.7, z = 3e7 + 0.1; // not representable as floats
        float[] out = new float[3];
        turbulence.curl2D(x, y, out, 0);
        assertArrayEquals(bits(reference.curl2D(x, y, 1f)), bits(Arrays.copyOf(out, 2)));
        assertFalse(Arrays.equals(Arrays.copyOf(out, 2), turbulence.curl2D((float) x, (float) y)),
                "the double variant must not round coordinates to float");
        turbulence.curl3D(x, y, z, out, 0);
        assertArrayEquals(bits(reference.curl3D(x, y, z, 1f)), bits(out));
    }

    @Test
    void curlGridsAreInterleavedAndMatchThePointCalls() {
        TurbulenceNoise turbulence = turbulence(FastNoiseLite.NoiseType.Perlin);
        int width = 7, height = 5, depth = 3, offset = 2;
        float[] grid2 = new float[offset + 2 * width * height];
        float[] fbm2 = new float[grid2.length];
        turbulence.fillCurl2D(grid2, offset, width, height, -30, 12, 2.5, -1.5);
        turbulence.fillCurlFBm2D(fbm2, offset, width, height, -30, 12, 2.5, -1.5, 3);
        float[] point = new float[3];
        for (int j = 0; j < height; j++) {
            for (int i = 0; i < width; i++) {
                int at = offset + 2 * (j * width + i);
                turbulence.curl2D(-30 + i * 2.5, 12 + j * -1.5, point, 0);
                assertArrayEquals(bits(Arrays.copyOf(point, 2)), bits(Arrays.copyOfRange(grid2, at, at + 2)));
                turbulence.curlFBm2D(-30 + i * 2.5, 12 + j * -1.5, 3, point, 0);
                assertArrayEquals(bits(Arrays.copyOf(point, 2)), bits(Arrays.copyOfRange(fbm2, at, at + 2)));
            }
        }

        float[] grid3 = new float[offset + 3 * width * height * depth];
        float[] fbm3 = new float[grid3.length];
        turbulence.fillCurl3D(grid3, offset, width, height, depth, 1, 2, 3, 0.5, 0.75, -1);
        turbulence.fillCurlFBm3D(fbm3, offset, width, height, depth, 1, 2, 3, 0.5, 0.75, -1, 2);
        for (int k = 0; k < depth; k++) {
            for (int j = 0; j < height; j++) {
                for (int i = 0; i < width; i++) {
                    int at = offset + 3 * ((k * height + j) * width + i);
                    turbulence.curl3D(1 + i * 0.5, 2 + j * 0.75, 3 + k * -1.0, point, 0);
                    assertArrayEquals(bits(point), bits(Arrays.copyOfRange(grid3, at, at + 3)));
                    turbulence.curlFBm3D(1 + i * 0.5, 2 + j * 0.75, 3 + k * -1.0, 2, point, 0);
                    assertArrayEquals(bits(point), bits(Arrays.copyOfRange(fbm3, at, at + 3)));
                }
            }
        }
        assertEquals(0f, grid3[0]);
        assertEquals(0f, grid3[1]);
    }

    @Test
    void invalidArgumentsAreRejected() {
        TurbulenceNoise turbulence = turbulence(FastNoiseLite.NoiseType.Value);
        float[] out = new float[4];
        assertThrows(NullPointerException.class, () -> turbulence.curl2D(0.0, 0.0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> turbulence.curl2D(0.0, 0.0, out, 3));
        assertThrows(IllegalArgumentException.class, () -> turbulence.curl3D(0.0, 0.0, 0.0, out, 2));
        assertThrows(IllegalArgumentException.class, () -> turbulence.curl3D(0.0, 0.0, 0.0, out, -1));
        assertThrows(IllegalArgumentException.class, () -> turbulence.curlFBm2D(0.0, 0.0, 0, out, 0));
        assertThrows(IllegalArgumentException.class, () -> turbulence.curlFBm3D(0f, 0f, 0f, 0));
        assertThrows(IllegalArgumentException.class, () -> turbulence.fillCurl2D(out, 0, 2, 2, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> turbulence.fillCurl3D(out, 0, 1, 1, 2, 0, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> turbulence.fillCurl3D(out, 0, 50_000, 50_000, 1, 0, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> turbulence.fillCurlFBm2D(out, 0, 1, 1, 0, 0, 1, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> turbulence.fillCurl2D(out, 0, 1, 1, Double.NaN, 0, 1, 1));
        turbulence.fillCurl2D(out, 2, 1, 1, 0, 0, 1, 1); // exactly fits
    }
}
