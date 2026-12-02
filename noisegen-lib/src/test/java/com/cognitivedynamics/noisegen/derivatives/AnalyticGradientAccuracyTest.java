package com.cognitivedynamics.noisegen.derivatives;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.FastNoiseLite.CellularReturnType;
import com.cognitivedynamics.noisegen.FastNoiseLite.FractalType;
import com.cognitivedynamics.noisegen.FastNoiseLite.NoiseType;
import com.cognitivedynamics.noisegen.FastNoiseLite.RotationType3D;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Analytic gradients against an independent finite-difference reference
 * ({@link GradientReference}).
 *
 * <p>Errors are {@code |analytic - reference| / max(|reference|, 0.05 * median |reference|)}.
 * Smooth fields are checked at every sampled point. Fields with value steps (3D OpenSimplex2
 * and OpenSimplex2S) or creases (Ridged, Billow, PingPong, HybridMulti, cellular) leave out the
 * points whose finite-difference stencil the reference itself detects as straddling one; each
 * check bounds the fraction left out.
 */
@DisplayName("Analytic gradients agree with finite differences")
class AnalyticGradientAccuracyTest {

    /**
     * Finite-difference step in lattice units for smooth fields. Richardson extrapolation
     * leaves an {@code O(h^4)} truncation error, so a wide step costs little accuracy and keeps
     * the field's own float rounding (up to about 1e-6) from dominating the differences.
     */
    private static final double SMOOTH_STEP = 8e-3;
    /** Step for smooth four-octave fractals, whose top octave is eight times finer. */
    private static final double SMOOTH_FRACTAL_STEP = 2e-3;
    /** Narrower steps where creases are detected, so that fewer points straddle one. */
    private static final double STEP = 2e-3;
    private static final double FRACTAL_STEP = 1e-3;
    private static final double CREASE_TOLERANCE = 3e-3;

    private static final NoiseType[] LATTICE_TYPES = {
        NoiseType.OpenSimplex2, NoiseType.OpenSimplex2S, NoiseType.Perlin, NoiseType.Value, NoiseType.ValueCubic
    };

    private final List<GradientReference.Stats> report = new ArrayList<>();

    private GradientReference.Stats check(GradientReference.Stats stats, double maxError, double p99Error,
                                          double maxExcluded) {
        report.add(stats);
        System.out.println(stats);
        assertTrue(stats.max() < maxError, () -> "max error " + stats);
        assertTrue(stats.p99() < p99Error, () -> "p99 error " + stats);
        assertTrue(stats.excludedFraction() <= maxExcluded, () -> "excluded " + stats);
        return stats;
    }

    private static FastNoiseLite field(NoiseType type, float frequency) {
        FastNoiseLite noise = new FastNoiseLite(1337);
        noise.SetNoiseType(type);
        noise.SetFrequency(frequency);
        return noise;
    }

    @Test
    @DisplayName("Smooth single-octave fields, every 3D rotation: no point excluded")
    void smoothSingleOctaveFields() {
        for (float frequency : new float[] {0.0173f, -1.37f}) {
            for (NoiseType type : LATTICE_TYPES) {
                FastNoiseLite noise = field(type, frequency);
                // Value noise is only C1: its curvature jumps at cell faces, so it needs the narrow step.
                double step = type == NoiseType.Value ? STEP : SMOOTH_STEP;
                check(GradientReference.measure(type + " 2D f=" + frequency, noise, 2, 2000, 1, step, 0),
                        1e-2, 2e-3, 0);
                boolean steps = type == NoiseType.OpenSimplex2 || type == NoiseType.OpenSimplex2S;
                if (steps) continue;
                for (RotationType3D rotation : RotationType3D.values()) {
                    noise.SetRotationType3D(rotation);
                    check(GradientReference.measure(type + " 3D " + rotation + " f=" + frequency, noise, 3,
                            2000, 2, step, 0), 1e-2, 2e-3, 0);
                }
            }
        }
    }

    /**
     * 3D OpenSimplex2 and OpenSimplex2S switch lattice points on and off with branch conditions
     * while those points still contribute, so the value has small steps (up to a few 1e-3).
     * Their gradients are checked away from the steps.
     */
    @Test
    @DisplayName("3D OpenSimplex2 and OpenSimplex2S, every rotation, away from value steps")
    void simplex3DAwayFromValueSteps() {
        for (NoiseType type : new NoiseType[] {NoiseType.OpenSimplex2, NoiseType.OpenSimplex2S}) {
            for (RotationType3D rotation : RotationType3D.values()) {
                FastNoiseLite noise = field(type, 0.0173f);
                noise.SetRotationType3D(rotation);
                check(GradientReference.measure(type + " 3D " + rotation, noise, 3, 2000, 2, STEP, CREASE_TOLERANCE),
                        1e-2, 2e-3, 0.03);
            }
        }
    }

    @Test
    @DisplayName("Without exclusion, the large 3D OpenSimplex2 errors are all at detected steps")
    void simplex3DErrorsComeFromSteps() {
        FastNoiseLite noise = field(NoiseType.OpenSimplex2, 0.0173f);
        GradientReference.Stats all = GradientReference.measure("OpenSimplex2 3D, all points", noise, 3, 2000, 2, STEP, 0);
        GradientReference.Stats smooth = GradientReference.measure("OpenSimplex2 3D, steps excluded", noise, 3, 2000, 2,
                STEP, CREASE_TOLERANCE);
        System.out.println(all);
        System.out.println(smooth);
        assertTrue(all.max() > 0.05, "the reference should see the value steps");
        assertTrue(smooth.max() < 1e-2);
    }

    private static FastNoiseLite fractal(NoiseType type, FractalType fractal, boolean alternate) {
        FastNoiseLite noise = new FastNoiseLite(42);
        noise.SetNoiseType(type);
        noise.SetFractalType(fractal);
        noise.SetFractalOctaves(4);
        if (alternate) {
            noise.SetFrequency(-0.031f);
            noise.SetFractalLacunarity(1.87f);
            noise.SetFractalGain(0.6f);
            noise.SetFractalWeightedStrength(1.0f);
            noise.SetFractalPingPongStrength(1.3f);
            noise.SetRotationType3D(RotationType3D.ImproveXZPlanes);
        } else {
            noise.SetFrequency(0.0173f);
            noise.SetFractalWeightedStrength(0.6f);
        }
        return noise;
    }

    @Test
    @DisplayName("FBm on smooth bases: no point excluded")
    void smoothFractalBrownianMotion() {
        for (boolean alternate : new boolean[] {false, true}) {
            for (NoiseType type : new NoiseType[] {NoiseType.Perlin, NoiseType.Value, NoiseType.ValueCubic}) {
                FastNoiseLite noise = fractal(type, FractalType.FBm, alternate);
                String name = "FBm " + type + (alternate ? " alt" : "");
                double step = type == NoiseType.Value ? FRACTAL_STEP : SMOOTH_FRACTAL_STEP;
                check(GradientReference.measure(name + " 2D", noise, 2, 1500, 3, step, 0), 1e-2, 3e-3, 0);
                check(GradientReference.measure(name + " 3D", noise, 3, 1500, 4, step, 0), 1e-2, 3e-3, 0);
            }
            for (NoiseType type : new NoiseType[] {NoiseType.OpenSimplex2, NoiseType.OpenSimplex2S}) {
                FastNoiseLite noise = fractal(type, FractalType.FBm, alternate);
                String name = "FBm " + type + (alternate ? " alt" : "");
                check(GradientReference.measure(name + " 2D", noise, 2, 1500, 3, SMOOTH_FRACTAL_STEP, 0), 1e-2, 3e-3, 0);
            }
        }
    }

    @Test
    @DisplayName("Every fractal on every lattice noise, away from creases")
    void everyFractalAwayFromCreases() {
        for (boolean alternate : new boolean[] {false, true}) {
            for (FractalType fractalType : new FractalType[] {FractalType.FBm, FractalType.Ridged, FractalType.PingPong,
                    FractalType.Billow, FractalType.HybridMulti}) {
                for (NoiseType type : LATTICE_TYPES) {
                    FastNoiseLite noise = fractal(type, fractalType, alternate);
                    String name = fractalType + " " + type + (alternate ? " alt" : "");
                    check(GradientReference.measure(name + " 2D", noise, 2, 1500, 3, FRACTAL_STEP, CREASE_TOLERANCE),
                            2e-2, 5e-3, 0.25);
                    check(GradientReference.measure(name + " 3D", noise, 3, 1500, 4, FRACTAL_STEP, CREASE_TOLERANCE),
                            2e-2, 5e-3, 0.25);
                }
            }
        }
    }

    @Test
    @DisplayName("Cellular distance return types, every distance function, away from cell borders")
    void cellularDistancesAwayFromBorders() {
        for (CellularDistanceFunction function : CellularDistanceFunction.values()) {
            for (CellularReturnType returnType : CellularReturnType.values()) {
                if (returnType == CellularReturnType.CellValue) continue;
                FastNoiseLite noise = field(NoiseType.Cellular, 0.0173f);
                noise.SetCellularDistanceFunction(function);
                noise.SetCellularReturnType(returnType);
                String name = "Cellular " + function + " " + returnType;
                check(GradientReference.measure(name + " 2D", noise, 2, 1500, 5, STEP, CREASE_TOLERANCE), 1e-2, 3e-3, 0.1);
                check(GradientReference.measure(name + " 3D", noise, 3, 1500, 6, STEP, CREASE_TOLERANCE), 1e-2, 3e-3, 0.1);
            }
        }
        FastNoiseLite fbm = field(NoiseType.Cellular, 0.0173f);
        fbm.SetFractalType(FractalType.FBm);
        fbm.SetCellularDistanceFunction(CellularDistanceFunction.Euclidean);
        check(GradientReference.measure("Cellular Euclidean Distance FBm 2D", fbm, 2, 1500, 7, FRACTAL_STEP,
                CREASE_TOLERANCE), 2e-2, 5e-3, 0.25);
        check(GradientReference.measure("Cellular Euclidean Distance FBm 3D", fbm, 3, 1500, 8, FRACTAL_STEP,
                CREASE_TOLERANCE), 2e-2, 5e-3, 0.25);
    }

    @Test
    @DisplayName("Cellular CellValue has a zero gradient")
    void cellValueGradientIsZero() {
        FastNoiseLite noise = field(NoiseType.Cellular, 0.05f);
        noise.SetCellularReturnType(CellularReturnType.CellValue);
        NoiseDerivatives derivatives = NoiseDerivatives.snapshot(noise);
        Random random = new Random(3);
        float[] out = new float[4];
        for (int i = 0; i < 1000; i++) {
            double x = random.nextDouble() * 2000 - 1000;
            double y = random.nextDouble() * 2000 - 1000;
            double z = random.nextDouble() * 2000 - 1000;
            derivatives.getNoiseWithGradient2D(x, y, out, 0);
            assertEquals(0f, out[1]);
            assertEquals(0f, out[2]);
            derivatives.getNoiseWithGradient3D(x, y, z, out, 0);
            assertEquals(0f, out[1]);
            assertEquals(0f, out[2]);
            assertEquals(0f, out[3]);
        }
    }
}
