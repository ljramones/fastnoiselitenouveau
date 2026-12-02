# Analytic derivatives (`com.cognitivedynamics.noisegen.derivatives`)

`NoiseDerivatives` now computes value and gradient analytically for every noise type the
facade samples, in 2D and 3D:

- OpenSimplex2, OpenSimplex2S, Perlin, Value, ValueCubic and Cellular (every distance function
  and return type);
- alone or with the FBm, Ridged, PingPong, Billow or HybridMulti fractal, including weighted
  strength, any lacunarity, gain and octave count;
- through the frequency, the 2D OpenSimplex skew and every 3D rotation
  (`None`/default, `ImproveXYPlanes`, `ImproveXZPlanes`), so gradients are with respect to
  world coordinates.

The analytic path is chosen automatically. `setUseAnalytical(false)` still switches to
central differences with step `getEpsilon()`.

## Values are exact

The value returned with a gradient equals `getNoiseWithSeed(seed, x, y[, z])` bit for bit,
including at negative coordinates, at coordinates up to 1e9, and for any seed, frequency and
fractal setting. The kernels repeat the generators' float operations in the same order;
the generators themselves are unchanged.

## Allocation-free API [EXT]

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2S);
noise.SetFractalType(FastNoiseLite.FractalType.FBm);

// A snapshot reads the settings once; its array-writing methods do not allocate.
NoiseDerivatives d = NoiseDerivatives.snapshot(noise);

float[] out = new float[4];
float v = d.getNoiseWithGradient2D(x, y, out, 0);      // out[0..2] = value, d/dx, d/dy
d.getNoiseWithGradient3D(x, y, z, out, 0);             // out[0..3] = value, d/dx, d/dy, d/dz
d.getGradient2D(x, y, out, 1);                         // out[1..2] = d/dx, d/dy
d.getGradient3D(x, y, z, out, 1);                      // out[1..3]
d.computeNormal2D(x, y, heightScale, out, 0);          // heightmap normal, out[0..2]
d.computeNormal3D(x, y, z, out, 0);                    // isosurface normal, out[0..2]

// Write straight into an interleaved buffer.
float[] normals = new float[width * height * 3];
for (int j = 0; j < height; j++)
    for (int i = 0; i < width; i++)
        d.computeNormal2D(i * step, j * step, 40f, normals, (j * width + i) * 3);
```

| Method | Writes |
|---|---|
| `float getNoiseWithGradient2D(double x, double y, float[] dest, int offset)` | value, dx, dy (returns value) |
| `void getGradient2D(double x, double y, float[] dest, int offset)` | dx, dy |
| `void computeNormal2D(double x, double y, float heightScale, float[] dest, int offset)` | nx, ny, nz |
| `float getNoiseWithGradient3D(double x, double y, double z, float[] dest, int offset)` | value, dx, dy, dz (returns value) |
| `void getGradient3D(double x, double y, double z, float[] dest, int offset)` | dx, dy, dz |
| `void computeNormal3D(double x, double y, double z, float[] dest, int offset)` | nx, ny, nz |
| `static NoiseDerivatives snapshot(FastNoiseLite noise)` | calculator with frozen settings |
| `boolean isSnapshot()` | |

A `null` destination, a negative offset, or too few elements after the offset throws
`IllegalArgumentException`, as does a coordinate that `GetNoise` would reject.

**Live versus snapshot.** An instance made with `new NoiseDerivatives(noise)` stays live: every
call reads the noise's current settings. That read allocates about 190 bytes, because the
facade's enum getters copy their `values()` arrays. Use `snapshot(noise)` in hot loops, and take
a new snapshot after changing settings. The numerical path always samples the wrapped noise as
configured at call time.

The existing methods (`getNoiseWithGradient2D(float, float)`, `getGradient3D(float, float, float)`,
`computeNormal2D`, `computeTBN`, `generateNormalMap`, ...) are unchanged in signature. They
delegate to the new paths, so 3D and fractal configurations become analytic too.

## Non-differentiable points

Where the field has a crease, the analytic gradient is one-sided:

- **Ridged / Billow** (`|n|` of each octave): at `n = 0` the slope for `n > 0`.
- **PingPong**: at a fold, the slope just past the fold, which is the branch `PingPong(t)` takes.
- **2D FBm weight clamp** `min(n + 1, 2)` and **HybridMulti** `min(w, 1)`: the unclamped
  slope at the tie.
- **Cellular**: piecewise within a cell. Distances use `-2v` (EuclideanSq), `-v/|v|`
  (Euclidean, zero at a feature point), `-sign(v)` (Manhattan) and `-sign(v) - 2v` (Hybrid),
  with `sign(0) = +1`; the return types combine the nearest and second-nearest distances with
  the sum, product and quotient rules. **CellValue** is piecewise constant, so its gradient is
  zero (undefined on cell borders).
- **3D OpenSimplex2 and OpenSimplex2S** have small value steps, where a branch condition adds
  or drops a lattice point whose contribution has not faded to zero. A scan of 400 steps found
  them up to about 6e-3 (OpenSimplex2) and 2e-3 (OpenSimplex2S) in size.
  The analytic gradient is that of the branch taken. Finite differences across a step spike;
  the analytic gradient does not.

## Accuracy

Measured against Richardson-extrapolated central differences of `getNoiseWithSeed`
(an independent reference), at 1,500 to 2,000 random points per configuration, about 10% of
them near 1e6 lattice cells. Relative error is `|analytic - reference| / max(|reference|, 5% of
the median gradient length)`.

| Configurations | Points excluded | Max rel. error | 99th percentile |
|---|---|---|---|
| Smooth single octave: OS2/OS2S 2D, Perlin, Value, ValueCubic (2D, 3D, all rotations, f = 0.0173 and -1.37) | none | 2.4e-3 | 4.1e-4 |
| 3D OS2/OS2S, all rotations, excluding detected value steps | 0.9-1.4% | 4.3e-3 | 4.5e-4 |
| FBm on Perlin/Value/ValueCubic (2D, 3D) and OS2/OS2S (2D), two parameter sets | none | 7.8e-3 | 1.2e-3 |
| Every fractal x every lattice noise, 2D and 3D, two parameter sets, excluding detected creases | 0-17% | 1.5e-2 | 2.5e-3 |
| Cellular, every distance function x distance return type, 2D and 3D | 0.6-6.4% | 4.3e-3 | 2.6e-3 |

Points are excluded only when the reference's own samples show a step or crease inside the
finite-difference stencil; the decision never looks at the analytic result. PingPong and
Ridged/Billow on Perlin exclude the most, because their folds and `|n|` creases are dense in
the eight-times-finer top octave. The remaining error is the reference's: the field is a float,
and differences of its rounding (up to about 1e-6) limit any finite-difference check.

## Speed

Warmed-up, best of 7 rounds of 200,000 points, `snapshot` array-writing variants
(`DerivativeBenchmark` in the test sources), nanoseconds per point:

| Configuration | Dim | Value only | Analytic | Numerical | Speedup |
|---|---|---|---|---|---|
| OpenSimplex2 | 2 | 8.2 | 13.1 | 38.5 | 2.9x |
| OpenSimplex2 | 3 | 16.1 | 23.4 | 97.4 | 4.2x |
| OpenSimplex2S | 3 | 23.1 | 30.1 | 152.8 | 5.1x |
| Perlin | 3 | 11.3 | 21.0 | 77.5 | 3.7x |
| ValueCubic | 3 | 68.7 | 54.8 | 497.9 | 9.1x |
| Cellular | 3 | 50.5 | 59.2 | 297.4 | 5.0x |
| OpenSimplex2 FBm, 4 octaves | 3 | 109.9 | 132.9 | 560.9 | 4.2x |
| Perlin Ridged, 4 octaves | 3 | 46.7 | 93.1 | 334.4 | 3.6x |

## `SimplexDerivatives` is deprecated

`SimplexDerivatives` is deprecated in favour of `NoiseDerivatives`. It keeps its earlier
outputs (its 2D value can differ from `GetNoise` in the last few bits, and its 3D gradient is
numerical). For `evaluate2D(seed, x, y)`, configure a `FastNoiseLite` with that seed and
frequency 1, and call `NoiseDerivatives.snapshot(noise).getNoiseWithGradient2D(x, y, out, 0)`.

## Other changes

- `NoiseWithGradient2D.gradientDirection()` uses `StrictMath.atan2`.
- `new NoiseDerivatives(null)` throws `IllegalArgumentException`.
