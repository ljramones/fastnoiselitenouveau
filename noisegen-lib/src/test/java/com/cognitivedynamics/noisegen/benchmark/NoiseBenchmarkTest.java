package com.cognitivedynamics.noisegen.benchmark;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NoiseBenchmarkTest {
    @Test
    void reportedPointCountsMatchTheSamplesEvaluated() {
        CountingNoise noise = new CountingNoise();
        NoiseBenchmark.run2DIteration(noise);
        NoiseBenchmark.run3DIteration(noise);
        NoiseBenchmark.run4DIteration(noise);
        assertEquals(NoiseBenchmark.POINTS_2D, noise.calls2D);
        assertEquals(NoiseBenchmark.POINTS_3D, noise.calls3D);
        assertEquals(NoiseBenchmark.POINTS_4D, noise.calls4D);
    }

    private static final class CountingNoise extends FastNoiseLite {
        private long calls2D;
        private long calls3D;
        private long calls4D;

        @Override
        public float GetNoise(float x, float y) {
            calls2D++;
            return 0;
        }

        @Override
        public float GetNoise(float x, float y, float z) {
            calls3D++;
            return 0;
        }

        @Override
        public float GetNoise(float x, float y, float z, float w) {
            calls4D++;
            return 0;
        }
    }
}
