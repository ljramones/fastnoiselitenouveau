package com.cognitivedynamics.noisegen.generators;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WaveletSpectrumTest {
    @Test
    void reconstructedTilesSuppressLowFrequencyPower() {
        int size = 32;
        for (int seed : new int[]{5, 261, 1337}) {
            var noise = new WaveletNoiseGen(seed, size);
            double low = 0, high = 0;
            // Compare equal numbers of Fourier modes of the public, reconstructed field.
            for (int kx = 0; kx <= 2; kx++) {
                for (int ky = 0; ky <= 2; ky++) {
                    low += power(noise, size, kx, ky);
                    high += power(noise, size, kx + 10, ky + 3);
                }
            }
            assertTrue(high > 0 && low < high * .01, "low=" + low + " high=" + high);
        }
    }

    private double power(WaveletNoiseGen noise, int size, int kx, int ky) {
        double real = 0, imaginary = 0;
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                double angle = 2 * Math.PI * (kx * x + ky * y) / size;
                double value = noise.sample2D(x, y);
                real += value * Math.cos(angle);
                imaginary += value * Math.sin(angle);
            }
        }
        return real * real + imaginary * imaginary;
    }

    @Test
    void reconstructedVolumeSuppressesBroadSpatialVariation() {
        int size = 16;
        var wave = new WaveletNoiseGen(42, size);
        // Integrate the volume into an X profile. Its Fourier modes have ky = kz = 0.
        double[] profile = new double[size];
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) profile[x] += wave.sample3D(x, y, z);
            }
        }
        double[] power = new double[size / 2];
        for (int k = 0; k < power.length; k++) {
            double real = 0, imaginary = 0;
            for (int x = 0; x < size; x++) {
                double angle = 2 * Math.PI * x * k / size;
                real += profile[x] * Math.cos(angle);
                imaginary += profile[x] * Math.sin(angle);
            }
            power[k] = real * real + imaginary * imaginary;
        }
        assertTrue(power[0] + power[1] < .01 * (power[5] + power[6]));
    }

    @Test
    void explicitSeedsChooseIndependentTilesInBothDimensions() {
        var wave = new WaveletNoiseGen(5, 32);
        var other = new WaveletNoiseGen(261, 32);
        assertNotEquals(wave.sample2D(1, 2), wave.single2D(261, 1, 2));
        assertEquals(other.sample2D(1, 2), wave.single2D(261, 1, 2));
        assertNotEquals(wave.sample3D(1, 2, 3), wave.single3D(261, 1, 2, 3));
        assertEquals(other.sample3D(1, 2, 3), wave.single3D(261, 1, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new WaveletNoiseGen(5, 1));
        var plane = new WaveletNoiseGen(5, 512);
        assertTrue(Float.isFinite(plane.sample2D(1, 2)));
        assertThrows(IllegalArgumentException.class, () -> plane.sample3D(1, 2, 3));
    }
}
