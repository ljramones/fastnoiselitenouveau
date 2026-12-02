package com.cognitivedynamics.noisegen.fractal;

// MIT License
//
// Copyright(c) 2023 Jordan Peck (jordan.me2@gmail.com)
// Copyright(c) 2023 Contributors
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files(the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions :
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.

import com.cognitivedynamics.noisegen.NoiseConfig;
import com.cognitivedynamics.noisegen.NoiseTypes.FractalType;
import com.cognitivedynamics.noisegen.generators.NoiseGenerator;

import static com.cognitivedynamics.noisegen.NoiseUtils.*;

/**
 * Fractal noise processor that combines multiple octaves of noise.
 * Supports FBm (Fractional Brownian motion), Ridged, PingPong, Billow and HybridMulti.
 */
public class FractalProcessor {

    private final NoiseConfig config;
    private final NoiseGenerator generator;

    public FractalProcessor(NoiseConfig config, NoiseGenerator generator) {
        this.config = config;
        this.generator = generator;
    }

    public float genFractalFBm2D(float x, float y) {
        return sample2D(FractalType.FBm, config.getSeed(), x, y);
    }

    public float genFractalFBm3D(float x, float y, float z) {
        return sample3D(FractalType.FBm, config.getSeed(), x, y, z);
    }

    public float genFractalRidged2D(float x, float y) {
        return sample2D(FractalType.Ridged, config.getSeed(), x, y);
    }

    public float genFractalRidged3D(float x, float y, float z) {
        return sample3D(FractalType.Ridged, config.getSeed(), x, y, z);
    }

    public float genFractalPingPong2D(float x, float y) {
        return sample2D(FractalType.PingPong, config.getSeed(), x, y);
    }

    public float genFractalPingPong3D(float x, float y, float z) {
        return sample3D(FractalType.PingPong, config.getSeed(), x, y, z);
    }

    public float genFractalBillow2D(float x, float y) {
        return sample2D(FractalType.Billow, config.getSeed(), x, y);
    }

    public float genFractalBillow3D(float x, float y, float z) {
        return sample3D(FractalType.Billow, config.getSeed(), x, y, z);
    }

    public float genFractalHybridMulti2D(float x, float y) {
        return sample2D(FractalType.HybridMulti, config.getSeed(), x, y);
    }

    public float genFractalHybridMulti3D(float x, float y, float z) {
        return sample3D(FractalType.HybridMulti, config.getSeed(), x, y, z);
    }

    public float sample2D(FractalType type, int seed, double x, double y) {
        return sample2D(type, seed, config.getOctaves(), x, y);
    }

    public float sample2D(FractalType type, int seed, int octaves, double x, double y) {
        return accumulate(type, seed, octaves, 2, x, y, 0, 0);
    }

    public float sample3D(FractalType type, int seed, double x, double y, double z) {
        return sample3D(type, seed, config.getOctaves(), x, y, z);
    }

    public float sample3D(FractalType type, int seed, int octaves, double x, double y, double z) {
        return accumulate(type, seed, octaves, 3, x, y, z, 0);
    }

    public float sample4D(FractalType type, int seed, double x, double y, double z, double w) {
        return sample4D(type, seed, config.getOctaves(), x, y, z, w);
    }

    public float sample4D(FractalType type, int seed, int octaves, double x, double y, double z, double w) {
        return accumulate(type, seed, octaves, 4, x, y, z, w);
    }

    private float octave(int dimensions, int seed, double x, double y, double z, double w, double scale) {
        return switch (dimensions) {
            case 2 -> generator.single2D(seed, x * scale, y * scale);
            case 3 -> generator.single3D(seed, x * scale, y * scale, z * scale);
            default -> generator.single4D(seed, x * scale, y * scale, z * scale, w * scale);
        };
    }

    private float accumulate(FractalType type, int seed, int octaves, int dimensions,
                             double x, double y, double z, double w) {
        if (octaves < 1) throw new IllegalArgumentException("Octaves must be positive");
        if (type == FractalType.HybridMulti) {
            float sum = octave(dimensions, seed++, x, y, z, w, 1) + 1;
            float weight = sum;
            float amplitude = config.getGain();
            double scale = config.getLacunarity();
            for (int i = 1; i < octaves; i++) {
                weight = Math.min(weight, 1f);
                float signal = (octave(dimensions, seed++, x, y, z, w, scale) + 1) * amplitude;
                sum += weight * signal;
                weight *= signal;
                amplitude *= config.getGain();
                scale *= config.getLacunarity();
            }
            return sum * config.getFractalBounding(octaves) - 1;
        }

        float sum = 0;
        float amplitude = config.getFractalBounding(octaves);
        double scale = 1;
        for (int i = 0; i < octaves; i++) {
            float value = octave(dimensions, seed++, x, y, z, w, scale);
            float weight;
            switch (type) {
                case FBm -> weight = (dimensions == 2 ? Math.min(value + 1, 2) : value + 1) * 0.5f;
                case Ridged -> {
                    weight = 1 - Math.abs(value);
                    value = 1 - 2 * Math.abs(value);
                }
                case PingPong -> {
                    weight = PingPong((value + 1) * config.getPingPongStrength());
                    value = (weight - 0.5f) * 2;
                }
                case Billow -> {
                    weight = Math.abs(value);
                    value = weight * 2 - 1;
                }
                default -> throw new IllegalArgumentException("Unsupported fractal type " + type);
            }
            sum += value * amplitude;
            amplitude *= Lerp(1, weight, config.getWeightedStrength());
            amplitude *= config.getGain();
            scale *= config.getLacunarity();
        }
        return sum;
    }
}
