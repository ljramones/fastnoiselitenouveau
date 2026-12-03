# FastNoiseLite Nouveau - Complete API Reference

Comprehensive API reference for all components of FastNoiseLite Nouveau. This document provides everything needed to use the library effectively.

---

## Table of Contents

1. [Quick Start](#quick-start)
2. [FastNoiseLite (Main Facade)](#fastnoiselite-main-facade)
3. [Noise Types](#noise-types)
4. [Fractal Types](#fractal-types)
5. [Domain Warping](#domain-warping)
6. [1D Noise](#1d-noise)
7. [4D Noise](#4d-noise)
8. [Bulk Fills and Fields](#bulk-fills-and-fields)
9. [SIMD Acceleration](#simd-acceleration)
10. [Transforms](#transforms)
11. [Spatial Utilities](#spatial-utilities)
12. [Noise Derivatives](#noise-derivatives)
13. [Node Graph System](#node-graph-system)
14. [NoiseSettings](#noisesettings)
15. [JSON Serialization](#json-serialization)
16. [GPU Shaders](#gpu-shaders)
17. [Seeds and Versioning](#seeds-and-versioning)
18. [Common Patterns](#common-patterns)
19. [Frequency Guidelines](#frequency-guidelines)
20. [Performance Notes](#performance-notes)
21. [Thread Safety](#thread-safety)

---

## Quick Start

```java
import com.cognitivedynamics.noisegen.FastNoiseLite;

// Create and configure
FastNoiseLite noise = new FastNoiseLite(1337);  // seed
noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
noise.SetFractalType(FastNoiseLite.FractalType.FBm);
noise.SetFractalOctaves(5);
noise.SetFrequency(0.01f);

// Generate noise
float value1D = noise.GetNoise(x);              // 1D [EXT]
float value2D = noise.GetNoise(x, y);           // 2D
float value3D = noise.GetNoise(x, y, z);        // 3D
float value4D = noise.GetNoise(x, y, z, w);     // 4D [EXT]
```

---

## FastNoiseLite (Main Facade)

The primary entry point for noise generation.

### Constructor

```java
FastNoiseLite noise = new FastNoiseLite();       // Default seed (1337)
FastNoiseLite seeded = new FastNoiseLite(1337);  // With seed
```

### Core Methods

```java
// Noise generation
float GetNoise(float x)                             // 1D noise [EXT]
float GetNoise(float x, float y)                    // 2D noise
float GetNoise(float x, float y, float z)           // 3D noise
float GetNoise(float x, float y, float z, float w)  // 4D noise, every noise type [EXT]

// Domain warping (modifies coordinates in place)
void DomainWarp(Vector2 coord)   // 2D warp
void DomainWarp(Vector3 coord)   // 3D warp
void DomainWarp(Vector4 coord)   // [EXT] 4D warp
void DomainWarp(Vector2d coord)  // [EXT] 2D warp in double precision (large coordinates)
void DomainWarp(Vector3d coord)  // [EXT] 3D warp in double precision (large coordinates)
void DomainWarp(Vector4d coord)  // [EXT] 4D warp in double precision (large coordinates)
```

### Seeded, Double-Precision Sampling [EXT]

These overloads take `double` world coordinates, which keep their precision until the lattice lookup. Each exists for 1, 2, 3 and 4 coordinates.

```java
float getNoiseWithSeed(int seed, double x, double y)                    // Explicit seed, current settings
float getNoiseWithOctaves(int octaves, double x, double y)              // Octave count for this call only
float getNoiseAtFrequency(int seed, double frequency, double x, double y) // Explicit seed and frequency
float sample(double x, double y)                                         // getNoiseWithSeed(GetSeed(), x, y)
```

`sample(x, y)`, `sample(x, y, z)` and `sample(x, y, z, w)` implement the [field interfaces](#bulk-fills-and-fields). Every sampling method throws `IllegalArgumentException` when a coordinate multiplied by the frequency is NaN, infinite, or at least 2⁶³ in magnitude.

### Configuration Methods

```java
void SetSeed(int seed)
int GetSeed()
void SetFrequency(float frequency)      // Default: 0.01
void SetNoiseType(NoiseType type)
void SetRotationType3D(RotationType3D type)
```

Every setter has a matching getter [EXT]: `GetFrequency()`, `GetNoiseType()`, `GetRotationType3D()`, `GetFractalType()`, `GetFractalOctaves()`, `GetFractalLacunarity()`, `GetFractalGain()`, `GetFractalWeightedStrength()`, `GetFractalPingPongStrength()`, `GetCellularDistanceFunction()`, `GetCellularReturnType()`, `GetCellularJitter()`, `GetDomainWarpType()` and `GetDomainWarpAmp()`. To capture or copy every setting at once, use [`NoiseSettings`](#noisesettings).

### Fractal Configuration

```java
void SetFractalType(FractalType type)
void SetFractalOctaves(int octaves)             // Default: 3
void SetFractalLacunarity(float lacunarity)     // Default: 2.0
void SetFractalGain(float gain)                 // Default: 0.5
void SetFractalWeightedStrength(float strength) // Default: 0.0
void SetFractalPingPongStrength(float strength) // Default: 2.0
```

### Cellular Configuration

```java
void SetCellularDistanceFunction(CellularDistanceFunction func)
void SetCellularReturnType(CellularReturnType type)
void SetCellularJitter(float jitter)  // Default: 1.0
```

### Domain Warp Configuration

```java
void SetDomainWarpType(DomainWarpType type)
void SetDomainWarpAmp(float amplitude)  // Default: 1.0
```

### Bulk Fills [EXT]

`fillGrid2D`, `fillGrid3D`, `fillGrid4D`, `fillLine2D`, `fillLine3D` and `fillLine4D` write many samples into a caller-supplied `float[]`. See [Bulk Fills and Fields](#bulk-fills-and-fields).

---

## Noise Types

```java
FastNoiseLite.NoiseType.OpenSimplex2   // Recommended general-purpose
FastNoiseLite.NoiseType.OpenSimplex2S  // Smoother variant
FastNoiseLite.NoiseType.Perlin         // Classic Perlin
FastNoiseLite.NoiseType.Cellular       // Voronoi/Worley
FastNoiseLite.NoiseType.Value          // Simple value noise
FastNoiseLite.NoiseType.ValueCubic     // Value with cubic interpolation
```

### Noise Type Characteristics

| Type | Speed | Smoothness | Best For |
|------|-------|------------|----------|
| OpenSimplex2 | Fast | Good | General purpose, terrain |
| OpenSimplex2S | Medium | Very Good | Smooth gradients |
| Perlin | Fast | Good | Classic look |
| Cellular | Slow | N/A | Cells, cracks, stone |
| Value | Very Fast | Fair | Simple patterns |
| ValueCubic | Slow | Good | Smooth value noise |

### Cellular Distance Functions

```java
CellularDistanceFunction.Euclidean    // Standard (sqrt of squared)
CellularDistanceFunction.EuclideanSq  // Squared distance (faster)
CellularDistanceFunction.Manhattan    // City-block distance
CellularDistanceFunction.Hybrid       // Euclidean + Manhattan blend
```

### Cellular Return Types

```java
CellularReturnType.CellValue     // Random value per cell [-1, 1]
CellularReturnType.Distance      // Distance to nearest [0, ~1]
CellularReturnType.Distance2     // Distance to 2nd nearest
CellularReturnType.Distance2Add  // Distance + Distance2
CellularReturnType.Distance2Sub  // Distance2 - Distance (edges)
CellularReturnType.Distance2Mul  // Distance * Distance2
CellularReturnType.Distance2Div  // Distance / Distance2
```

---

## Fractal Types

Fractals combine multiple octaves of noise for natural-looking patterns.

```java
FastNoiseLite.FractalType.None        // No fractal (single octave)
FastNoiseLite.FractalType.FBm         // Fractional Brownian motion
FastNoiseLite.FractalType.Ridged      // Ridged multifractal
FastNoiseLite.FractalType.PingPong    // Ping-pong (banded)
FastNoiseLite.FractalType.Billow      // Billow (soft) [EXT]
FastNoiseLite.FractalType.HybridMulti // Hybrid multifractal [EXT]

// Domain warp fractals
FastNoiseLite.FractalType.DomainWarpProgressive
FastNoiseLite.FractalType.DomainWarpIndependent
```

### Fractal Parameters

| Parameter | Default | Description |
|-----------|---------|-------------|
| Octaves | 3 | Number of noise layers (1-8 typical) |
| Lacunarity | 2.0 | Frequency multiplier per octave |
| Gain | 0.5 | Amplitude multiplier per octave |
| WeightedStrength | 0.0 | Octave weighting (0 = equal) |
| PingPongStrength | 2.0 | PingPong band sharpness |

### Fractal Characteristics

| Type | Typical output with default settings | Best For |
|------|--------|----------|
| FBm | [-1, 1] | Terrain, clouds, general |
| Ridged | [-1, 1] | Mountains, ridges, veins |
| PingPong | [-1, 1] | Terraced, banded patterns |
| Billow | [-1, 1] | Puffy clouds, soft hills |
| HybridMulti | varies | Eroded terrain |

All fractal types work in 1D, 2D, 3D and 4D for every noise type.

---

## Domain Warping

Distort coordinates before noise sampling for organic patterns.

```java
// Configure warp
noise.SetDomainWarpType(DomainWarpType.OpenSimplex2);
noise.SetDomainWarpAmp(30.0f);  // Distortion amount

// Optional: Fractal warp
noise.SetFractalType(FractalType.DomainWarpProgressive);
noise.SetFractalOctaves(4);

// Apply warp
Vector2 coord = new Vector2(x, y);
noise.DomainWarp(coord);
float value = noise.GetNoise(coord.x, coord.y);
```

### Warp Types

```java
DomainWarpType.OpenSimplex2        // Smooth warp
DomainWarpType.OpenSimplex2Reduced // Faster, less smooth
DomainWarpType.BasicGrid           // Simple grid-based
```

### Double-Precision Warp [EXT]

A float `Vector2`/`Vector3` can only hold displacements large enough to change a component at its current magnitude, so warped points are quantized from roughly 1e7. For large coordinates, warp a `Vector2d`, `Vector3d` or `Vector4d` and sample the result with `getNoiseWithSeed`:

```java
Vector2d far = new Vector2d(1.0e9 + 0.25, 3.0e9);
noise.DomainWarp(far);
float v = noise.getNoiseWithSeed(noise.GetSeed(), far.x, far.y);
```

`Vector2d`, `Vector3d` and `Vector4d` have public `double` fields (`x`, `y`, `z`, `w`), like their float counterparts `Vector2`, `Vector3` and `Vector4`.

### 4D Domain Warp [EXT]

`DomainWarp(Vector4)` and `DomainWarp(Vector4d)` support all three modes (single, `DomainWarpProgressive`, `DomainWarpIndependent`) and all three `DomainWarpType`s. Frequency, amplitude, octaves, gain and lacunarity behave as in 2D and 3D. The rotation type does not apply in 4D.

```java
noise.SetDomainWarpType(FastNoiseLite.DomainWarpType.OpenSimplex2);
noise.SetDomainWarpAmp(30);
Vector4 p = new Vector4(x, y, z, time);
noise.DomainWarp(p);
float v = noise.GetNoise(p.x, p.y, p.z, p.w);

Vector4d far = new Vector4d(1e11, y, z, time);    // keeps the displacement at large coordinates
noise.DomainWarp(far);
float v2 = noise.getNoiseWithSeed(noise.GetSeed(), far.x, far.y, far.z, far.w);
```

| Warp type | 4D design | Scale |
|---|---|---|
| BasicGrid | Quadrilinear Hermite blend of hashed unit 4D vectors | 1 (a convex combination of unit vectors) |
| OpenSimplex2 | The 4D simplex lattice of `Simplex4DNoiseGen`. Each vertex contributes `(0.5-r^2)^4 * (gradient . offset) * unit output vector` | 62.777706 = 1/0.0159292 (worst case, hill climbed) |
| OpenSimplex2Reduced | Same lattice; each vertex contributes `(0.5-r^2)^4 * unit output vector` | 16 = 1/0.0625 (reached at a vertex) |

The Euclidean length of every 4D displacement is at most the warp amplitude, with the 2D/3D semantics of `amp * fractalBounding` per octave. The 4D random-vector table is built from symmetry orbits, so its mean is zero and its second moments are isotropic: the four axes are warped equally. Measured spreads were equal to three digits, where a table of independent random vectors differed by 15%.

---

## 1D Noise

**[Extension]** 1D noise is the configured 2D field along the x-axis.

```java
float a = noise.GetNoise(x);                       // == noise.GetNoise(x, 0)
float b = noise.getNoiseWithSeed(seed, x);         // == getNoiseWithSeed(seed, x, 0)
float c = noise.getNoiseWithOctaves(octaves, x);   // == getNoiseWithOctaves(octaves, x, 0)
float d = noise.getNoiseAtFrequency(seed, f, x);   // == getNoiseAtFrequency(seed, f, x, 0)
```

It supports every noise type, fractal type and setting, and applies the same range checks. The x-axis is not degenerate:

- **Lattice types.** The axis runs along a lattice row. Value and ValueCubic become true 1D value noise, with ValueCubic's y blend reducing exactly to the row. Perlin becomes 1D gradient noise whose slopes are the gradients' x components, none of them zero. Cellular measures distances to the feature points of three rows of cells.
- **Simplex types.** After the skew the axis has an irrational slope relative to the triangular lattice. It meets only one vertex and never repeats.
- **Fractals.** Octaves scale y as well as x. Because y is 0, every octave samples the same kind of line, whereas a line at any other y would cross the lattice in a different place in each octave.

The 1D output stays within the 2D field's range. Perlin (at most 0.706) and ValueCubic (at most 0.667) use less of it, because their scales cover the 2D worst case. Cellular Hybrid inherits upstream's 2D range, which exceeds 1.

For a whole profile, use `fillLine2D` (see [Bulk Fills](#bulk-fills-and-fields)).

---

## 4D Noise

**[Extension]** `GetNoise(x, y, z, w)` and the double overloads (`getNoiseWithSeed`, `getNoiseWithOctaves` and `getNoiseAtFrequency` with four coordinates) sample the configured noise type in 4D, with every fractal type (FBm, Ridged, PingPong, Billow, HybridMulti). Use 4D noise for time-based animations.

```java
// Animated 3D volume
float value = noise.GetNoise(x, y, z, time * 0.5f);

// Looping animation (circular path in 4D)
float angle = progress * 2.0f * (float)Math.PI;
float loopRadius = 10.0f;
float w = (float)Math.sin(angle) * loopRadius;
float extra = (float)Math.cos(angle) * loopRadius;
float looping = noise.GetNoise(x, y, z + extra, w);

// Any noise type: 4D cellular FBm
FastNoiseLite cells = new FastNoiseLite(1337);
cells.SetNoiseType(FastNoiseLite.NoiseType.Cellular);
cells.SetFractalType(FastNoiseLite.FractalType.FBm);
float animatedCells = cells.GetNoise(x, y, z, time);
```

To animate the same field on a GPU, the DynamisGPU development bridge accepts the fourth coordinate per frame and can keep the resulting volume on the device. [Animated 4D slices](SHADERS.md#animated-4d-slices)

### 4D Implementations

| Noise type | 4D implementation | Range guarantee |
|---|---|---|
| OpenSimplex2, OpenSimplex2S | Both use `Simplex4DNoiseGen` | [-1, 1] |
| Perlin | Quadrilinear quintic blend of 16 corner gradients (`NoiseGradients.gradient4D`), scale 0.6507949 | [-1, 1] for any seed |
| Value | Quadrilinear Hermite blend of 16 lattice values | [-1, 1] |
| ValueCubic | Tensor-product cubic blend of 4⁴ values, scale 1/1.5⁴ | [-1, 1] |
| Cellular | 3x3x3x3 search, every distance function and return type, jitter 0.25 x modifier | [-1, 1] |

Before `ALGORITHM_VERSION` 2, every type fell back to 4D simplex noise. Normalisation follows upstream's method: the Perlin scale is the reciprocal of the largest blend any gradient assignment can produce. Hill climbing that bound reproduces upstream's 2D (1.4247691) and 3D (0.9649214) constants exactly, and gives 1/1.5365823 in 4D. Most samples are well inside the guaranteed range: in 1e6 samples plus hill climbing, Perlin reached ±0.77 and ValueCubic ±0.41.

Cellular 4D details:

- With `|jitterModifier| <= 1` the 81-cell search provably finds the true nearest and second-nearest feature points for every distance function. Larger jitter misses points (Manhattan from 0.30), as measured against a 625-cell brute-force search.
- The 4D distance returns are scaled by `2 / F2max`, a rigorous bound on the second-nearest distance: `1+j` (Euclidean), `(1+j)^2` (EuclideanSq), `2+2j` (Manhattan) or `3+4j+j^2` (Hybrid), where j is the jitter. Every return type therefore stays within [-1, 1]. The 2D and 3D cellular outputs keep upstream's unscaled distances; for Hybrid they exceed 1, up to about 3 in 2D.
- Jitter vectors come from `NoiseUtils.randomVector4D`. The table index is taken from a mixed hash, so the jitter does not repeat every 1024 cells as it does in upstream's 2D and 3D.

### Low-Level 4D API

- `PerlinNoiseGen`, `ValueNoiseGen` and `CellularNoiseGen` implement `single4D` (float and double) and return `true` from `supports4D()`. Graph source nodes inherit this through `SourceNode.supports4D()`, so `perlin()`, `value()`, `valueCubic()` and `cellular()` nodes evaluate in 4D. (`simplex()` nodes do not; use `simplex4D()`.)
- `NoiseUtils.Hash(seed, x, y, z, w)`, `NoiseUtils.ValCoord(seed, x, y, z, w)` and `NoiseUtils.GradCoord(seed, x, y, z, w, xd, yd, zd, wd)` are upstream-style 4D lattice helpers.
- `NoiseUtils.mixHash(int)` is the MurmurHash3 finalizer. `NoiseUtils.randomVector4D(int)` reads a table of 256 unit 4D vectors, indexed like `randomVector3D`.
- `CellularNoiseGen` exposes its settings (`getDistanceFunction()`, `getReturnType()`, `getJitterModifier()`) and copies itself with one changed (`withDistanceFunction`, `withReturnType`, `withJitterModifier`).

---

## Bulk Fills and Fields

**[Extension]** Fill whole grids and lines into a caller-supplied `float[]` without allocating. Every value a bulk method writes is **bit-identical** to the matching single-point call.

### Imports

```java
import com.cognitivedynamics.noisegen.field.*;   // NoiseField2D/3D/4D, NoiseFields, FieldSampler
```

### Field Interfaces

```java
@FunctionalInterface interface NoiseField2D { float sample(double x, double y); }
@FunctionalInterface interface NoiseField3D { float sample(double x, double y, double z); }
@FunctionalInterface interface NoiseField4D { float sample(double x, double y, double z, double w); }
```

`FastNoiseLite` implements all three, sampling with its current seed: `noise.sample(x, y) == noise.getNoiseWithSeed(noise.GetSeed(), x, y)`. `NoiseFields` adapts other sources with a fixed seed:

```java
NoiseGraph graph = NoiseGraph.create(1337);
NoiseNode terrain = graph.fbm(graph.simplex().frequency(0.01), 5);
NoiseField2D field = NoiseFields.of2D(terrain, 1337);    // (float) terrain.evaluate2D(1337, x, y)
NoiseField3D caves = NoiseFields.of3D(terrain, 7);
NoiseField4D anim  = NoiseFields.of4D(new Simplex4DSourceNode(0.02), 7); // needs supports4D()
NoiseField2D fixed = NoiseFields.seeded2D(noise, 42);     // noise.getNoiseWithSeed(42, x, y)
```

`NoiseFields.seeded3D` and `seeded4D` complete the set.

### Layout and Coordinates

All fills write from `offset`, in row-major order with X fastest:

| Fill | Sample | Index | Coordinates |
|---|---|---|---|
| 2D grid | `(i, j)` | `offset + j * width + i` | `(startX + i * stepX, startY + j * stepY)` |
| 3D grid | `(i, j, k)` | `offset + (k * height + j) * width + i` | `(startX + i * stepX, startY + j * stepY, startZ + k * stepZ)` |
| 4D grid | `(i, j, k)` | as 3D | as 3D, plus the fixed `w` |
| line | `i` | `offset + i` | `start + i * step` on every axis |

Each coordinate is computed from its index in double precision, so long rows do not accumulate drift.

### Facade Fills (SIMD-Accelerated Where Supported)

Each fill has an overload without the leading seed, which uses the current seed. `fillGrid2D`, `fillGrid3D` and `fillGrid4D` also take an optional trailing `Executor` for parallel filling.

```java
FastNoiseLite noise = new FastNoiseLite(1337);
float[] tile = new float[256 * 256];
noise.fillGrid2D(tile, 0, 256, 256, originX, originY, 1.0, 1.0);           // current seed
noise.fillGrid2D(42, tile, 0, 256, 256, originX, originY, 1.0, 1.0);       // explicit seed

float[] volume = new float[64 * 64 * 64];
noise.fillGrid3D(42, volume, 0, 64, 64, 64, x0, y0, z0, 0.5, 0.5, 0.5);

float[] frame = new float[128 * 128];                                       // 2D slice at fixed z and w
noise.fillGrid4D(42, frame, 0, 128, 128, 1, x0, y0, z0, time, 1, 1, 1);

float[] profile = new float[1000];
noise.fillLine2D(42, profile, 0, 1000, x0, y0, dx, dy);                    // also fillLine3D, fillLine4D

// Parallel: fixed row tiles, bit-identical to the sequential fill.
noise.fillGrid2D(42, tile, 0, 256, 256, originX, originY, 1.0, 1.0, ForkJoinPool.commonPool());
noise.fillGrid3D(42, volume, 0, 64, 64, 64, x0, y0, z0, 0.5, 0.5, 0.5, executor);
```

The guarantee is that `tile[j * 256 + i] == noise.getNoiseWithSeed(42, originX + i * 1.0, originY + j * 1.0)`, bit for bit, for every noise type, fractal type and 3D rotation.

| Method (seed first; also without seed) | Parameters after `dest, offset` |
|---|---|
| `fillGrid2D(int seed, float[] dest, int offset, ...)` | `width, height, startX, startY, stepX, stepY[, executor]` |
| `fillGrid3D(...)` | `width, height, depth, startX, startY, startZ, stepX, stepY, stepZ[, executor]` |
| `fillGrid4D(...)` | `width, height, depth, startX, startY, startZ, w, stepX, stepY, stepZ[, executor]` |
| `fillLine2D(...)` | `count, startX, startY, stepX, stepY` |
| `fillLine3D(...)` | `count, startX, startY, startZ, stepX, stepY, stepZ` |
| `fillLine4D(...)` | `count, startX, startY, startZ, startW, stepX, stepY, stepZ, stepW` |

### Warped grids

`fillWarpedGrid2D` and `fillWarpedGrid3D` (in development after 1.3.0) warp each world point in double precision, then sample the receiving generator at the displaced point. They write into the supplied array, with X varying fastest, followed by Y and Z. Each tile reuses one mutable coordinate.

```java
FastNoiseLite warp = new FastNoiseLite(4321);
warp.SetDomainWarpAmp(30f);
FastNoiseLite noise = new FastNoiseLite(1337);
float[] tile = new float[256 * 128];
noise.fillWarpedGrid2D(warp, tile, 0, 256, 128, -128, -64, 1, 1);

float[] volume = new float[64 * 32 * 16];
noise.fillWarpedGrid3D(warp, 42, volume, 0, 64, 32, 16,
        -32, -16, -8, 1, 1, 1, ForkJoinPool.commonPool());
```

Both dimensions accept a configured seed or an explicit sampling seed. The executor overload takes an explicit seed and waits for every tile to finish. The warp always uses its own configured seed, warp algorithm, rotation and fractal settings. Keep both generators' settings fixed during a fill. Sequential and parallel results match point-by-point `DomainWarp(Vector2d/Vector3d)` followed by `getNoiseWithSeed` bit for bit.

### Generic Fills Over Any Field (`FieldSampler`)

These call `sample` once per value. For a `FastNoiseLite`, prefer its own fills, which can use SIMD kernels.

```java
FieldSampler.fillGrid2D(field, dest, 0, width, height, x0, y0, sx, sy);
FieldSampler.fillGrid3D(caves, dest, 0, width, height, depth, x0, y0, z0, sx, sy, sz, ForkJoinPool.commonPool());
FieldSampler.fillGrid4D(anim, dest, 0, width, height, depth, x0, y0, z0, t, sx, sy, sz);
FieldSampler.fillLine3D(caves, dest, 0, count, x0, y0, z0, sx, sy, sz);
```

`FieldSampler` has the same six fills as the facade (`fillGrid2D/3D/4D` with optional `Executor`, `fillLine2D/3D/4D`), with the field as the first parameter. For parallel fills the field must be safe to call from several threads.

### Validation

| Problem | Exception |
|---|---|
| Null array, field or executor | `NullPointerException` |
| Negative size or offset | `IllegalArgumentException` |
| Sample count that overflows `int` | `IllegalArgumentException` |
| `dest` too short | `IllegalArgumentException` |
| Non-finite start, step or `w` | `IllegalArgumentException` |

All of these are thrown before anything is written. A sample whose scaled coordinate leaves the 64-bit lattice range throws the same `IllegalArgumentException` as the single-point call; values before that sample may already be written.

### Parallel Fills

- The grid is split into tiles of whole rows (about 8192 samples each). The tiles depend only on the grid size, so the result is **deterministic**: bit-identical to the sequential fill on any executor and any number of threads.
- The calling thread also fills tiles, and the call returns when every tile is written.
- A rejected helper task is done by the caller, so a saturated or direct executor cannot deadlock the fill.
- When several rows fail, the exception thrown is the one the sequential fill would have thrown first.
- Do not change the generator's settings during a fill.

### Curl Vector Fills (`TurbulenceNoise`)

Zero-allocation curl vectors take double coordinates and write into a caller's array:

```java
float[] v = new float[3];
turbulence.curl2D(x, y, v, 0);                 // writes v[0], v[1]
turbulence.curl3D(x, y, z, v, 0);              // writes v[0..2]
turbulence.curlFBm2D(x, y, octaves, v, 0);
turbulence.curlFBm3D(x, y, z, octaves, v, 0);

float[] velocity = new float[3 * 32 * 32 * 32];  // interleaved x, y, z per sample
turbulence.fillCurl3D(velocity, 0, 32, 32, 32, x0, y0, z0, 1, 1, 1);
turbulence.fillCurlFBm3D(velocity, 0, 32, 32, 32, x0, y0, z0, 1, 1, 1, 4);
turbulence.fillCurl2D(flow, 0, 64, 64, x0, y0, 1, 1);    // interleaved x, y pairs
```

- `fillCurlFBm2D(dest, offset, width, height, startX, startY, stepX, stepY, octaves)` completes the set.
- Sample `(i, j, k)` of a 3D curl grid starts at index `offset + 3 * ((k * height + j) * width + i)`; a 2D grid uses `2 *` instead.
- The existing allocating methods (`curl2D(float, float)` and related) delegate to these. Their outputs are bit-identical to before, which `CurlFillTest` checks against a copy of the old code.

### Allocation

- Sequential fills, the array-writing curl methods and the curl grids allocate nothing in steady state. `BulkAllocationTest` checks this with the HotSpot per-thread allocation counter.
- The SIMD kernels use one per-thread scratch block of about 30 KB, created on a thread's first fill.
- A parallel fill allocates a few small objects per call (its latch and tasks), not per sample.

---

## SIMD Acceleration

**[Extension]** The facade's 2D and 3D fills can run on SIMD kernels built on the incubating Vector API. The module declares `requires static jdk.incubator.vector`, so the dependency is optional. Enable the kernels at run time:

```
java --add-modules jdk.incubator.vector ...
```

```java
boolean simd = FastNoiseLite.isSimdActive();   // true when fills use the SIMD kernels
```

- **Without the module**, no Vector API class is loaded (the library checks `ModuleLayer.boot()` before touching the kernel class), and every fill uses the scalar path.
- **Turning it off:** set `-Dnoisegen.simd=false`.
- **Startup warning:** the JVM prints `WARNING: Using incubator modules: jdk.incubator.vector` on stderr at startup. This is expected and harmless.

**Kernels:** 2D and 3D `Value`, `Perlin` and `OpenSimplex2`, with every fractal type (None, FBm, Ridged, PingPong, Billow, HybridMulti, and the domain-warp types, which sample one octave), and every 3D rotation. 2D and 3D line fills use the same kernels. Other noise types (`OpenSimplex2S`, `ValueCubic`, `Cellular`), all 4D fills and `FieldSampler` use the scalar path.

**Exactness:** the kernels repeat the scalar arithmetic operation for operation, so SIMD output is bit-identical to `getNoiseWithSeed`:

- **Coordinates:** double-precision coordinates and skew or rotation, then 64-bit lattice cells (floor, or round-half-away for OpenSimplex2 3D).
- **Arithmetic:** float offsets, and wrapping `int` hashing of the low 32 bits.
- **No FMA**, and masks with `+0.0f` where the scalar code branches.

Randomized tests compare them bit for bit against `getNoiseWithSeed` across random seeds, positive, negative and zero frequencies, random fractal settings, negative coordinates, coordinates near ±1e9, across the 2³¹ cell boundary and up to about 8e13 in magnitude, half-integers and signed zeros, and every row length from 0 to 130. Surefire runs the whole test suite twice, with and without `--add-modules jdk.incubator.vector`.

### Benchmark (Apple M4 Max, NEON 4 x float lanes, JDK 25)

From `BulkSimdBenchmark` in test scope, using 512² 2D and 64³ 3D grids, FBm with 4 octaves, in ns per sample. The median of 15 runs after warm-up:

| Noise | Fractal | Dim | Scalar | SIMD | Speedup | Parallel (16 cores, SIMD) |
|---|---|---|---:|---:|---:|---:|
| Value | None | 2D | 2.33 | 1.85 | 1.25x | 1.53 |
| Value | None | 3D | 3.89 | 3.50 | 1.11x | 0.75 |
| Value | FBm | 2D | 16.06 | 6.57 | 2.44x | 0.87 |
| Value | FBm | 3D | 34.89 | 12.00 | 2.91x | 1.34 |
| Perlin | None | 2D | 5.83 | 3.81 | 1.53x | 0.67 |
| Perlin | None | 3D | 12.03 | 8.28 | 1.45x | 0.99 |
| Perlin | FBm | 2D | 23.04 | 14.33 | 1.61x | 1.58 |
| Perlin | FBm | 3D | 48.05 | 31.84 | 1.51x | 3.36 |
| OpenSimplex2 | None | 2D | 8.25 | 4.07 | 2.03x | 0.63 |
| OpenSimplex2 | None | 3D | 15.56 | 10.57 | 1.47x | 1.17 |
| OpenSimplex2 | FBm | 2D | 38.45 | 14.70 | 2.61x | 1.55 |
| OpenSimplex2 | FBm | 3D | 92.97 | 41.71 | 2.23x | 4.10 |

Run the benchmark with:

```bash
mvn -pl noisegen-lib test-compile
java --add-modules jdk.incubator.vector \
     -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
     com.cognitivedynamics.noisegen.benchmark.BulkSimdBenchmark
```

On wider vectors (AVX2 and AVX-512) the same kernels use 8 or 16 lanes.

---

## Transforms

**[Extension]** Post-processing transforms for noise values.

### Import

```java
import com.cognitivedynamics.noisegen.transforms.*;
```

### NoiseTransform Interface

```java
public interface NoiseTransform {
    float apply(float value);
}
```

### Available Transforms

#### RangeTransform
Remap values from one range to another.

```java
// Remap [-1, 1] to [0, 255]
NoiseTransform t = new RangeTransform(-1f, 1f, 0f, 255f);
float result = t.apply(noiseValue);
```

#### PowerTransform
Apply power curve for contrast adjustment.

```java
// Sharper contrast (exponent > 1)
NoiseTransform sharper = new PowerTransform(2.0f);

// Softer contrast (exponent < 1)
NoiseTransform softer = new PowerTransform(0.5f);
```

#### RidgeTransform
Create ridge patterns from noise.

```java
// Absolute value
NoiseTransform t = new RidgeTransform();

// Square root of the absolute value
NoiseTransform rounded = new RidgeTransform(false, 0.5f);
```

#### ClampTransform
Clamp values to a range.

```java
NoiseTransform t = new ClampTransform(-0.5f, 0.5f);
```

#### InvertTransform
Negate values.

```java
NoiseTransform t = new InvertTransform();  // -value
```

#### TerraceTransform
Create stepped terraces.

```java
// 8 terrace levels
NoiseTransform t = TerraceTransform.contours(8);
```

#### TurbulenceTransform
Take the absolute value, then apply the configured scale and offset.

```java
NoiseTransform t = new TurbulenceTransform();  // |value| * scale + offset
```

#### QuantizeTransform
Quantize to discrete levels.

```java
// Posterize to 8 levels
NoiseTransform t = new QuantizeTransform(8);

// Quantize to custom levels
NoiseTransform custom = new QuantizeTransform(new float[]{-0.5f, 0f, 0.3f, 0.7f, 1.0f});
```

#### ChainedTransform
Chain multiple transforms.

```java
NoiseTransform pipeline = new ChainedTransform(
    new RidgeTransform(),
    new PowerTransform(2.0f),
    new RangeTransform(0f, 1f, 0f, 255f)
);

float result = pipeline.apply(noiseValue);
```

#### Transform Parameters [EXT]

Transforms expose their parameters, which the [JSON codec](#json-serialization) uses: `RangeTransform.getInputMin()`, `getInputMax()`, `getOutputMin()`, `getOutputMax()`; `PowerTransform.isKeepSignedRange()`; `RidgeTransform.isInvert()`, `getExponent()`; `TurbulenceTransform.getScale()`, `getOffset()`; `QuantizeTransform.getDitherAmount()`; `ChainedTransform.getTransforms()`.

---

## Spatial Utilities

**[Extension]** Utilities for large-scale or specialized coordinate systems.

### Import

```java
import com.cognitivedynamics.noisegen.spatial.*;
```

For GPU terrain, the DynamisGPU development bridge samples a shared world grid using a double origin and step and a signed 64-bit first index on each axis. [Large-world GPU terrain](SHADERS.md#large-world-terrain-grids)

### ChunkedNoise
Chunk indices are signed 64-bit integers. Use the long-coordinate accessors for large worlds. The legacy int-coordinate accessors throw `ArithmeticException` when an index exceeds their range.

```java
FastNoiseLite base = new FastNoiseLite(1337);
ChunkedNoise chunked = new ChunkedNoise(base, 1000.0);  // chunk size

// Works at huge coordinates without precision loss
float value = chunked.getNoise(1_000_000_000.0, 2_500_000_000.0);

// Use the chunk indices and placement seed for per-chunk objects. Terrain uses one global field.
long[] chunk = chunked.getChunkCoordsLong(x, y, z);
int seed = chunked.getChunkSeed(chunk[0], chunk[1], chunk[2]);
float value3D = chunked.getNoise(x, y, z);
```

### DoublePrecisionNoise
Full double precision for astronomical scales.

```java
FastNoiseLite base = new FastNoiseLite(1337);
DoublePrecisionNoise precise = new DoublePrecisionNoise(base);

// Precise to the decimal at trillion-scale coordinates
float value = precise.getNoise(1_000_000_000_000.5, 2_500_000_000_000.3);

// Sample the same point at a depth of 12.75.
float value3D = precise.getNoise(1_000_000_000_000.5, 2_500_000_000_000.3, 12.75);
```

### TiledNoise
Create seamlessly tileable noise textures.

```java
FastNoiseLite base = new FastNoiseLite(1337);
TiledNoise tiled = new TiledNoise(base, 256, 256);  // tile dimensions

// Seamless at boundaries
float value = tiled.getNoise(x, y);  // x=0 == x=256

// Generate seamless image (grayscale)
byte[] grayscale = tiled.getSeamlessImage(256, 256);

// Generate seamless RGB image
byte[] rgb = tiled.getSeamlessImageRGB(256, 256, TiledNoise.TERRAIN_GRADIENT);
```

Available gradients:
- `TiledNoise.GRAYSCALE`
- `TiledNoise.TERRAIN_GRADIENT`
- `TiledNoise.HEAT_GRADIENT`

### LODNoise
Distance-based level of detail blends samples from adjacent octave counts. Each call uses its own detail level. When the configured range is too short, the far endpoint extends by one unit or to the next representable float above the near endpoint, whichever is larger. Use `getFarDistance()` to read the effective endpoint.

```java
FastNoiseLite base = new FastNoiseLite(1337);
base.SetFractalType(FastNoiseLite.FractalType.FBm);
base.SetFractalOctaves(8);

LODNoise lod = new LODNoise(base, 8, 1, 0f, 1000f);

// Near = full detail, far = fewer octaves
float near = lod.getNoise(x, y, 0.0f);     // 8 octaves
float mid = lod.getNoise(x, y, 500.0f);    // Halfway between 4 and 5 octaves
float far = lod.getNoise(x, y, 1000.0f);   // 1 octave
```

### TurbulenceNoise
Curl noise and turbulence for fluid-like motion.

```java
FastNoiseLite base = new FastNoiseLite(1337);
TurbulenceNoise turbulence = new TurbulenceNoise(base, 0.01f);  // frequency

// Classic Perlin turbulence (absolute value sum)
float turb = turbulence.perlinTurbulence(x, y, 4);  // 4 octaves

// 2D curl noise (returns velocity vector)
float[] curl2D = turbulence.curl2D(x, y);
// curl2D[0] = vx, curl2D[1] = vy

// 3D curl noise (returns 3D velocity)
float[] curl3D = turbulence.curl3D(x, y, z);
// curl3D[0] = vx, curl3D[1] = vy, curl3D[2] = vz

// 4D turbulence with time
float animated = turbulence.perlinTurbulence(x, y, z, time, 4);

// Multi-octave curl (FBm-style)
float[] curlFBm = turbulence.curlFBm3D(x, y, z, 4);  // 4 octaves

// Warped turbulence
float warped = turbulence.warpedTurbulence(x, y, 4, 30f);  // octaves, warp amp

// [EXT] Allocation-free: write into an existing array, or fill a whole grid
float[] velocity = new float[3];
turbulence.curl3D(x, y, z, velocity, 0);
float[] flowField = new float[3 * 16 * 16 * 16];
turbulence.fillCurl3D(flowField, 0, 16, 16, 16, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
```

See [Curl Vector Fills](#curl-vector-fills-turbulencenoise) for every allocation-free variant.

### HierarchicalNoise
Quadtree/octree-based adaptive sampling.

```java
FastNoiseLite base = new FastNoiseLite(1337);
HierarchicalNoise hier = new HierarchicalNoise(base, 8);  // levels

// Sample specific level (0 = coarsest, 7 = finest)
float coarse = hier.sampleLevel(x, y, 0);    // Continents
float medium = hier.sampleLevel(x, y, 4);    // Regions
float fine = hier.sampleLevel(x, y, 7);      // Details

// Adaptive based on view scale
float adaptive = hier.sampleAdaptive(x, y, viewScale);

// Cumulative (sum of levels)
float cumulative = hier.sampleCumulative(x, y, 4);  // levels 0-4
```

### SparseConvolutionNoise
Memory use is constant. The kernel radius must be positive and finite, with a ceiling below `Integer.MAX_VALUE`. A radius rounded up to `r` visits `(2r + 1)²` cells per 2D sample and `(2r + 1)³` per 3D sample.

```java
SparseConvolutionNoise sparse = new SparseConvolutionNoise(1337);

float value = sparse.getNoise(x, y);
float value3D = sparse.getNoise(x, y, z);

// Configure impulse density and kernel radius.
SparseConvolutionNoise dense = new SparseConvolutionNoise(1337, 1.0f, 3.0f);
```

---

## Noise Derivatives

**[Extension]** Value and gradient together, for lighting, normal maps, flow fields and erosion.

### Import

```java
import com.cognitivedynamics.noisegen.derivatives.NoiseDerivatives;
```

### What Is Analytic

`NoiseDerivatives` computes the value and gradient analytically, in 2D and 3D, for every noise type the facade samples:

- OpenSimplex2, OpenSimplex2S, Perlin, Value, ValueCubic and Cellular (every distance function and return type);
- alone or with the FBm, Ridged, PingPong, Billow or HybridMulti fractal, including weighted strength, any lacunarity, gain and octave count;
- through the frequency, the 2D OpenSimplex skew and every 3D rotation (`None`, `ImproveXYPlanes`, `ImproveXZPlanes`), so gradients are with respect to world coordinates.

The analytic path is chosen automatically. **The value returned with a gradient equals `getNoiseWithSeed(seed, x, y[, z])` bit for bit**, including at negative coordinates, at coordinates up to 1e9, and for any seed, frequency and fractal setting: the kernels repeat the generators' float operations in the same order. There are no 4D derivatives.

### Basic Usage

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);

NoiseDerivatives deriv = new NoiseDerivatives(noise);           // live: follows the facade's settings
NoiseDerivatives frozen = NoiseDerivatives.snapshot(noise);     // [EXT] settings read once
```

### Get Noise with Gradient

```java
// 2D: value and gradient together
NoiseDerivatives.NoiseWithGradient2D result = deriv.getNoiseWithGradient2D(x, y);
float value = result.value;
float dNdx = result.dx;
float dNdy = result.dy;
float slope = result.gradientMagnitude();
float aspect = result.gradientDirection();   // StrictMath.atan2(dy, dx)

// 3D
NoiseDerivatives.NoiseWithGradient3D result3D = deriv.getNoiseWithGradient3D(x, y, z);

// Gradient only
float[] grad2 = deriv.getGradient2D(x, y);      // {dx, dy}
float[] grad3 = deriv.getGradient3D(x, y, z);   // {dx, dy, dz}
```

### Allocation-Free API [EXT]

The array-writing methods take `double` world coordinates and write into a caller's array from `offset`:

```java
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

A `null` destination, a negative offset, or too few elements after the offset throws `IllegalArgumentException`, as does a coordinate that `GetNoise` would reject. `computeNormal2D` normalizes `(-heightScale * dx, -heightScale * dy, 1)`. `computeNormal3D` normalizes the gradient, and returns `(0, 1, 0)` where its length is below 1e-4.

### Live Instances and Snapshots

- **Live** (`new NoiseDerivatives(noise)`): every call uses the facade's current settings. The instance keeps its last copy of them and re-reads them only after a setting changes, so the array-writing methods are allocation-free while the settings stay the same. The first call after a change allocates one small settings copy.
- **Snapshot** (`NoiseDerivatives.snapshot(noise)`): reads the settings once and ignores later changes to the facade. Take a new snapshot after changing settings. Use a snapshot when the facade may be reconfigured while the calculator is in use.

The numerical path always samples the wrapped noise as configured at call time.

### Compute Surface Normal

```java
// For terrain lighting (assumes z = noise(x,y) * heightScale)
float[] normal = deriv.computeNormal2D(x, y, heightScale);
// normal[0] = nx, normal[1] = ny, normal[2] = nz (normalized)

// Convert to RGB color (for normal maps)
int[] rgb = NoiseDerivatives.normalToRGB(normal);
// rgb[0] = R, rgb[1] = G, rgb[2] = B

// Tangent, bitangent and normal for bump mapping
float[][] tbn = deriv.computeTBN(x, y, heightScale);
```

### Generate Normal Map

```java
byte[] normalMap = deriv.generateNormalMapRGB(
    0f, 0f,        // World coordinates of the first pixel
    256, 256,      // Width and height in pixels
    1f,            // World units between adjacent samples
    8f             // Height multiplier for the surface normals
);
```

`generateNormalMap(startX, startY, width, height, step, heightScale)` returns the normals as `float[width][height][3]` instead.

### Configuration

```java
// Analytic gradients for every noise type and fractal (default)
deriv.setUseAnalytical(true);

// Central differences of getNoiseWithSeed instead
deriv.setUseAnalytical(false);

// Step for central differences (default 0.001)
deriv.setEpsilon(0.001f);

boolean analytic = deriv.isUsingAnalytical();   // enabled and supported
```

The existing methods (`getNoiseWithGradient2D(float, float)`, `getGradient3D(float, float, float)`, `computeNormal2D`, `computeTBN`, `generateNormalMap`, ...) are unchanged in signature. They delegate to the new paths, so 3D and fractal configurations are analytic too. `getFBmWithGradient2D` and `getFBmWithGradient3D` sum octaves of the configured field themselves; they are not the facade's `FractalType.FBm`, which you get by configuring the fractal on the facade.

### Gradients and normals from sampled grids

`com.cognitivedynamics.noisegen.derivatives.GridDerivatives` works on an existing scalar tile or volume. It accepts output from ordinary fills, warped fills, or a custom density field. Use `NoiseDerivatives` for analytic derivatives at continuous coordinates. These bulk operations measure the slopes present at the grid's sampling resolution.

| Operation | Output at each point |
|---|---|
| `gradients2D` | Two floats, dx and dy |
| `heightNormals2D` | Unit XYZ normal to the height surface z = scale × value, with positive Z on a flat tile |
| `gradients3D` | Three floats, dx, dy and dz |
| `surfaceNormals3D` | Unit gradient pointing toward increasing density, with (0, 1, 0) where its length is below 0.0001 |

```java
float[] heights = new float[256 * 128];
noise.fillWarpedGrid2D(warp, heights, 0, 256, 128, -64, 0, 0.5, 2);
float[] normals = new float[3 * heights.length];
GridDerivatives.heightNormals2D(heights, 0, 256, 128, 0.5f, 2f, 16f,
        normals, 0, ForkJoinPool.commonPool());
```

Input and output offsets count floats. Output is tightly packed with X varying fastest, followed by Y and Z. Each method also has a sequential overload that omits the executor. Input and output ranges may use different parts of one array.

Pass the signed world-space sample spacing on each axis. The interior uses the two neighboring samples, and each boundary uses the point and its one neighbor. A singleton axis has zero slope and accepts zero spacing. A longer axis requires nonzero spacing. For adjacent terrain tiles, compute with a one-sample border from neighboring tiles and consume the interior to get the same edge normals as a continuous grid.

### Non-Differentiable Points

Where the field has a crease, the analytic gradient is one-sided:

- **Ridged / Billow** (`|n|` of each octave): at `n = 0` the slope for `n > 0`.
- **PingPong**: at a fold, the slope just past the fold, which is the branch `PingPong(t)` takes.
- **2D FBm weight clamp** `min(n + 1, 2)` and **HybridMulti** `min(w, 1)`: the unclamped slope at the tie.
- **Cellular**: piecewise within a cell. Distances use `-2v` (EuclideanSq), `-v/|v|` (Euclidean, zero at a feature point), `-sign(v)` (Manhattan) and `-sign(v) - 2v` (Hybrid), with `sign(0) = +1`; the return types combine the nearest and second-nearest distances with the sum, product and quotient rules. **CellValue** is piecewise constant, so its gradient is zero (undefined on cell borders).
- **3D OpenSimplex2 and OpenSimplex2S** have small value steps, where a branch condition adds or drops a lattice point whose contribution has not faded to zero. A scan of 400 steps found them up to about 6e-3 (OpenSimplex2) and 2e-3 (OpenSimplex2S) in size. The analytic gradient is that of the branch taken. Finite differences across a step spike; the analytic gradient does not.

### Accuracy

Measured against Richardson-extrapolated central differences of `getNoiseWithSeed` (an independent reference), at 1,500 to 2,000 random points per configuration, about 10% of them near 1e6 lattice cells. Relative error is `|analytic - reference| / max(|reference|, 5% of the median gradient length)`.

| Configurations | Points excluded | Max rel. error | 99th percentile |
|---|---|---|---|
| Smooth single octave: OS2/OS2S 2D, Perlin, Value, ValueCubic (2D, 3D, all rotations, f = 0.0173 and -1.37) | none | 2.4e-3 | 4.1e-4 |
| 3D OS2/OS2S, all rotations, excluding detected value steps | 0.9-1.4% | 4.3e-3 | 4.5e-4 |
| FBm on Perlin/Value/ValueCubic (2D, 3D) and OS2/OS2S (2D), two parameter sets | none | 7.8e-3 | 1.2e-3 |
| Every fractal x every lattice noise, 2D and 3D, two parameter sets, excluding detected creases | 0-17% | 1.5e-2 | 2.5e-3 |
| Cellular, every distance function x distance return type, 2D and 3D | 0.6-6.4% | 4.3e-3 | 2.6e-3 |

Points are excluded only when the reference's own samples show a step or crease inside the finite-difference stencil; the decision never looks at the analytic result. PingPong and Ridged/Billow on Perlin exclude the most, because their folds and `|n|` creases are dense in the eight-times-finer top octave. The remaining error is the reference's: the field is a float, and differences of its rounding (up to about 1e-6) limit any finite-difference check.

### Speed

Warmed-up, best of 7 rounds of 200,000 points, snapshot array-writing variants (`DerivativeBenchmark` in the test sources), nanoseconds per point:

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

### SimplexDerivatives (Deprecated)

`SimplexDerivatives` is deprecated since 1.3.0 in favour of `NoiseDerivatives`. It keeps its earlier outputs: its 2D value can differ from `GetNoise` in the last few bits, and its 3D gradient is numerical. For the equivalent of `evaluate2D(seed, x, y)`, configure a `FastNoiseLite` with that seed and frequency 1, and call `NoiseDerivatives.snapshot(noise).getNoiseWithGradient2D(x, y, out, 0)`.

Other changes: `NoiseWithGradient2D.gradientDirection()` uses `StrictMath.atan2`, and `new NoiseDerivatives(null)` throws `IllegalArgumentException`.

---

## Node Graph System

**[Extension]** FastNoise2-inspired composable noise DAG with fluent API.

See [NODE_GRAPH_API.md](NODE_GRAPH_API.md) for complete reference, or summary below.

### Quick Reference

```java
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.util.BulkEvaluator;

NoiseGraph g = NoiseGraph.create(1337);

// Source nodes
g.simplex()              // OpenSimplex2
g.simplexSmooth()        // OpenSimplex2S
g.perlin()               // Perlin
g.value()                // Value
g.valueCubic()           // Value cubic
g.cellular()             // Cellular (default)
g.cellular(distFunc, returnType, jitter)
g.simplex4D()            // 4D Simplex
g.constant(value)        // Constant

// All sources support .frequency(double)
g.simplex().frequency(0.01)

// Fractal nodes
g.fbm(source, octaves)
g.fbm(source, octaves, lacunarity, gain)
g.ridged(source, octaves)
g.billow(source, octaves)
g.hybridMulti(source, octaves)

// Fluent combiners (on any node)
node.add(other)          // a + b
node.add(constant)       // a + c
node.subtract(other)     // a - b
node.multiply(other)     // a * b
node.multiply(constant)  // a * c
node.min(other)          // min(a, b)
node.max(other)          // max(a, b)

// Fluent modifiers
node.scale(factor)       // Scale coordinates
node.offset(dx, dy, dz)  // Offset coordinates
node.clamp(min, max)     // Clamp output
node.abs()               // |output|
node.invert()            // -output
node.transform(t)        // Apply NoiseTransform
node.warp(warpNode, amp) // Domain warp

// Blend
g.blend(a, b, control)   // lerp(a, b, control)

// Evaluation
double v = node.evaluate2D(seed, x, y);
double v = node.evaluate3D(seed, x, y, z);
double v = node.evaluate4D(seed, x, y, z, w);

// Bulk evaluation
BulkEvaluator bulk = new BulkEvaluator(seed);
double[][] map = bulk.fill2D(node, width, height, startX, startY, step);
double[][][] vol = bulk.fill3D(node, w, h, d, startX, startY, startZ, step);
```

### New in 1.3 [EXT]

Every facade feature now has a graph equivalent, and graphs can be saved as [JSON](#json-serialization). The graph's enums come from `NoiseTypes` (`NoiseTypes.RotationType3D`, `NoiseTypes.DomainWarpType`), not from `FastNoiseLite`.

```java
NoiseGraph g = NoiseGraph.create(1337);

// Sources
NoiseNode rotated = g.simplex(RotationType3D.ImproveXYPlanes).frequency(0.01); // simplex with a 3D rotation
NoiseNode fnl = g.fastNoiseLite(NoiseSettings.from(noise));    // a whole facade configuration
NoiseNode bandLimited = g.wavelet(42).frequency(0.5);           // wavelet noise, tile seed 42
NoiseNode sparse = g.sparseConvolution(0.3f, 2.0f);             // density, kernel radius

// Fractals
NoiseNode weighted = g.fbm(rotated, 5, 2.0, 0.5, 0.4);          // FBm with weighted strength
NoiseNode marble = g.pingPong(rotated, 4, 2.0, 0.5, 2.5, 0.3);  // strength 2.5, weighted 0.3
NoiseNode bands = rotated.pingPong(4);                          // facade defaults

// FastNoiseLite's gradient domain warp in front of any node
NoiseNode warped = marble.gradientWarp(DomainWarpType.OpenSimplex2, 30f, 0.005f)
        .withFractal(GradientWarpNode.Mode.Progressive, 3, 2f, 0.5f);
```

`perlin()`, `value()`, `valueCubic()` and `cellular()` sources now also evaluate in 4D. See [NODE_GRAPH_API.md](NODE_GRAPH_API.md#facade-parity-nodes) for parity guarantees, seeds and allocation.

To fill a `float[]` from a graph without allocating, wrap it as a field: `FieldSampler.fillGrid2D(NoiseFields.of2D(node, seed), ...)` (see [Bulk Fills and Fields](#bulk-fills-and-fields)).

---

## NoiseSettings

**[Extension]** `NoiseSettings` is an immutable record of all 15 facade settings: seed, frequency, noise type, 3D rotation, fractal type, octaves, lacunarity, gain, weighted strength, ping-pong strength, cellular distance function, return type and jitter, domain warp type and amplitude. It uses the `FastNoiseLite` enums.

```java
NoiseSettings terrain = NoiseSettings.defaults()
        .withSeed(42)
        .withFrequency(0.005f)
        .withFractalType(FastNoiseLite.FractalType.FBm)
        .withFractalOctaves(5);

FastNoiseLite noise = terrain.toNoise();           // new configured facade
terrain.applyTo(otherNoise);                       // reconfigure an existing facade
NoiseSettings back = NoiseSettings.from(noise);     // back.equals(terrain)
```

| Member | Purpose |
|---|---|
| `defaults()` | The settings of `new FastNoiseLite()` (seed 1337, frequency 0.01, OpenSimplex2, ...) |
| `from(FastNoiseLite)` | Capture a facade's current settings |
| `toNoise()` | A new facade with these settings |
| `applyTo(FastNoiseLite)` | Apply every setting to an existing facade |
| `withSeed(int)`, `withFrequency(float)`, `withNoiseType(...)`, ... `withDomainWarpAmp(float)` | A copy with one setting changed (one `with` method per component) |
| `seed()`, `frequency()`, `noiseType()`, ... | Record accessors |

Validation matches the facade: frequency, lacunarity and gain must be finite, octaves must be at least 1, and enum components must be non-null; otherwise the constructor throws `IllegalArgumentException`. The other floats accept any value, as the facade's setters do. Equality compares floats as `Float.equals` does, so `NaN` equals `NaN` and `0.0f` differs from `-0.0f`.

---

## JSON Serialization

**[Extension]** `com.cognitivedynamics.noisegen.io.NoiseJson` saves and loads `NoiseSettings` and node graphs as JSON, with no external dependencies.

```java
String json = NoiseJson.toJson(node);                  // a graph
NoiseNode restored = NoiseJson.parseNode(json);         // evaluates bit-identically

String settingsJson = NoiseJson.toJson(settings);       // a NoiseSettings
NoiseSettings loaded = NoiseJson.parseSettings(settingsJson);
```

A settings document holds every facade setting:

```json
{
  "format": 1,
  "settings": {
    "seed": 1337,
    "frequency": 0.01,
    "noiseType": "OpenSimplex2",
    "rotationType3D": "None",
    "fractalType": "None",
    "fractalOctaves": 3,
    "fractalLacunarity": 2.0,
    "fractalGain": 0.5,
    "fractalWeightedStrength": 0.0,
    "fractalPingPongStrength": 2.0,
    "cellularDistanceFunction": "EuclideanSq",
    "cellularReturnType": "Distance",
    "cellularJitter": 1.0,
    "domainWarpType": "OpenSimplex2",
    "domainWarpAmp": 1.0
  }
}
```

| Member | Purpose |
|---|---|
| `toJson(NoiseSettings)`, `toJson(NoiseNode)` | Canonical JSON text |
| `parseSettings(String)`, `parseNode(String)` | Read a document; throws `JsonFormatException` |
| `nodeTypes()`, `transformTypes()` | The registered `"type"` names (29 node types, 9 transforms) |
| `FORMAT_VERSION` | `1`, the only format written and read |

- **Exactness.** Numbers are written in shortest round-trip form, and float fields are parsed directly as `float`, so a parsed graph evaluates bit-identically to the original. Non-finite values are written as the strings `"NaN"`, `"Infinity"` and `"-Infinity"`; NaN payloads are not kept. Output is canonical: parse followed by serialize reproduces the text.
- **Strictness.** Every field is required, and unknown fields are rejected. Errors are `JsonFormatException`, a subclass of `IllegalArgumentException`, carrying `getPath()` (for example `$.node.source.transform.transforms[1]`) and/or `getOffset()`. Constructor validation failures are reported at the node's path.
- **Unsupported content.** Custom `NoiseNode` implementations, subclasses of built-in nodes or transforms, and lambda transforms throw `UnsupportedOperationException`.

See [NODE_GRAPH_API.md](NODE_GRAPH_API.md#saving-and-loading-graphs-json) for graph documents. `NoiseJson` is stateless and thread-safe.

---

## GPU Shaders

**[Extension]** The library ships a Slang port of the facade's 2D and 3D paths as a resource, `com.cognitivedynamics.noisegen.shaders.NoiseShaders`. It provides source only; compiling and dispatching it is the job of a GPU toolchain (in the Dynamis engine, DynamisGPU).

```java
String module = NoiseShaders.slangSource();            // fastnoiselite.slang
String kernel = NoiseShaders.exampleKernelSource();    // noise_fill_2d.slang
int[] words = NoiseShaders.settingsWords(noise);       // 16 FnlSettings words for this facade
```

On the same lattice-space coordinates, the shader's generators and fractals match Java bit for bit; in world space it differs by float rounding (within about 2e-5 at default settings for coordinates up to 1e3). See [SHADERS.md](SHADERS.md) for coverage, the `FnlSettings` layout, the example kernel, the precision contract and the parity test.

---

## Seeds and Versioning

**[Extension]** The same settings, seed, coordinates and `NoiseVersion.ALGORITHM_VERSION` give **bit-identical** output on every JDK 25+ platform: any OS, CPU or JIT tier. The library uses `StrictMath` for all transcendental functions, and more than 30,000 exact golden outputs are checked on every build. See [COMPATIBILITY.md](COMPATIBILITY.md) for the full policy.

### Persist the Output Version

`NoiseVersion.ALGORITHM_VERSION` (currently **2**) increases whenever any seeded output of any public API changes. It never changes in a patch release. Store it next to your world seed:

```java
save.putLong("worldSeed", worldSeed);
save.putInt("noiseVersion", NoiseVersion.ALGORITHM_VERSION);

// on load
if (save.getInt("noiseVersion") != NoiseVersion.ALGORITHM_VERSION) {
    // regenerated terrain would differ from the saved world: keep stored chunks,
    // migrate, or pin the matching library release
}
```

`ALGORITHM_VERSION` is initialized at class-load time rather than being a compile-time constant, so compiled code always reads the version of the jar on the runtime classpath. Version 2 changed 4D Perlin, Value, ValueCubic and Cellular output and the analytic 2D OpenSimplex2 derivative values; see the [version history](COMPATIBILITY.md#version-history).

### 64-bit World Seeds

Samplers take an `int` seed. Use `NoiseSeeds` rather than a cast, which silently drops the upper 32 bits. It mixes all 64 bits with SplitMix64, never allocates, and its values are covered by the same stability policy:

```java
long worldSeed = 0x5DEECE66DL;

FastNoiseLite terrain = new FastNoiseLite(NoiseSeeds.fromLong(worldSeed));

// Independent sub-seeds per layer or per region (argument order matters):
FastNoiseLite caves  = new FastNoiseLite(NoiseSeeds.derive(worldSeed, 1));
FastNoiseLite ores   = new FastNoiseLite(NoiseSeeds.derive(worldSeed, 2));
int regionSeed       = NoiseSeeds.derive(worldSeed, regionX, regionZ);
```

| Method | Purpose |
| --- | --- |
| `NoiseSeeds.fromLong(long seed)` | 64-bit seed to a well-mixed 32-bit seed (first SplitMix64 output, xor-folded) |
| `NoiseSeeds.derive(long seed, long key)` | Independent seed for one key (layer id, chunk index, hashed name) |
| `NoiseSeeds.derive(long seed, long key1, long key2)` | Independent seed for two keys (region x and z) |

Contributors: the golden fixtures and how to regenerate them after an intended output change are described in [COMPATIBILITY.md](COMPATIBILITY.md#how-golden-fixtures-enforce-this).

---

## Common Patterns

### Basic Terrain

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(NoiseType.OpenSimplex2);
noise.SetFractalType(FractalType.FBm);
noise.SetFractalOctaves(5);
noise.SetFrequency(0.005f);

float height = noise.GetNoise(x, y);  // [-1, 1]
```

### Mountain Terrain

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(NoiseType.OpenSimplex2);
noise.SetFractalType(FractalType.Ridged);
noise.SetFractalOctaves(5);
noise.SetFrequency(0.01f);

float height = noise.GetNoise(x, y);  // Signed height with sharp ridges
```

### Domain Warped Terrain

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(NoiseType.OpenSimplex2);
noise.SetFractalType(FractalType.FBm);
noise.SetFractalOctaves(5);
noise.SetFrequency(0.005f);

noise.SetDomainWarpType(DomainWarpType.OpenSimplex2);
noise.SetDomainWarpAmp(50f);

Vector2 coord = new Vector2(x, y);
noise.DomainWarp(coord);
float height = noise.GetNoise(coord.x, coord.y);
```

### Caves (3D Cellular)

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(NoiseType.Cellular);
noise.SetCellularDistanceFunction(CellularDistanceFunction.EuclideanSq);
noise.SetCellularReturnType(CellularReturnType.Distance2Sub);
noise.SetFrequency(0.05f);

float density = noise.GetNoise(x, y, z);
boolean isCave = density < 0.3f;
```

### Animated Volumetric

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(NoiseType.OpenSimplex2);
noise.SetFractalType(FractalType.FBm);
noise.SetFractalOctaves(4);
noise.SetFrequency(0.02f);

// Animate with 4D
float time = frameCount * 0.05f;
float density = noise.GetNoise(x, y, z, time);
```

### Heightmap Tile (Bulk Fill)

```java
FastNoiseLite noise = new FastNoiseLite(NoiseSeeds.fromLong(worldSeed));
noise.SetFractalType(FractalType.FBm);
noise.SetFractalOctaves(5);
noise.SetFrequency(0.005f);

// One 512 x 512 tile per call, allocation-free, SIMD where available
float[] heights = new float[512 * 512];
noise.fillGrid2D(heights, 0, 512, 512, tileX * 512.0, tileY * 512.0, 1.0, 1.0);
```

### Multi-Layer Terrain (Node Graph)

```java
NoiseGraph g = NoiseGraph.create(1337);

NoiseNode terrain = g.fbm(g.simplex().frequency(0.002), 3)
    .warp(g.simplex().frequency(0.001), 50)
    .add(g.ridged(g.simplex().frequency(0.008), 4).multiply(0.5))
    .add(g.fbm(g.simplex().frequency(0.02), 3).multiply(0.3))
    .clamp(-1, 1);

double height = terrain.evaluate2D(g.getSeed(), x, y);
```

### Nebula with Curl Noise

```java
FastNoiseLite base = new FastNoiseLite(1337);
base.SetNoiseType(NoiseType.OpenSimplex2);
TurbulenceNoise turb = new TurbulenceNoise(base, 0.003f);

// Get flow velocity
float[] velocity = turb.curlFBm3D(x, y, z, 4);

// Advect particles
particle.x += velocity[0] * dt;
particle.y += velocity[1] * dt;
particle.z += velocity[2] * dt;
```

---

## Frequency Guidelines

| Scale | Frequency | Example |
|-------|-----------|---------|
| 0.001-0.003 | Continental | Landmasses, ocean basins |
| 0.003-0.01 | Regional | Mountain ranges, biomes |
| 0.01-0.05 | Local | Hills, forests |
| 0.05-0.2 | Detail | Rocks, surface texture |
| 0.2-1.0 | Fine | Small details, noise texture |

---

## Performance Notes

- Each additional fractal octave evaluates the base field again.
- For grids and lines from a `FastNoiseLite`, use the facade's `fillGrid*`/`fillLine*` methods: they do not allocate, and with `--add-modules jdk.incubator.vector` they run SIMD kernels for Value, Perlin and OpenSimplex2 (1.1x to 2.9x faster single-threaded; see [SIMD Acceleration](#simd-acceleration)). Pass an `Executor` to fill in parallel.
- For node graphs, use `BulkEvaluator`, or `FieldSampler` with `NoiseFields.of2D(node, seed)` to fill a `float[]` without allocating.
- Analytic derivatives are available for every noise type and fractal, and are 2.9x to 9.1x faster than central differences. Use the array-writing variants in loops; they do not allocate while the facade's settings are unchanged.
- See the [JDK 25 benchmarks](../README.md#benchmarks) for measured rates by generator, derivative method, and graph operation.

---

## Thread Safety

- `FastNoiseLite` instances are **NOT** thread-safe for configuration changes
- `FastNoiseLite.GetNoise()`, the other sampling methods and the bulk fills ARE thread-safe if configuration doesn't change
- Parallel fills are deterministic: their output is bit-identical to the sequential fill, whatever the executor or thread count. Do not reconfigure the facade during a fill.
- `NoiseDerivatives` sampling methods do not modify the instance, so threads can share one, unless someone calls `setEpsilon`/`setUseAnalytical` or reconfigures a live instance's `FastNoiseLite` at the same time. A snapshot's analytic path ignores later facade changes.
- All `NoiseNode` instances are immutable and fully thread-safe, including the nodes with internal caches (`GradientWarpNode`, `SparseConvolutionSourceNode`, `SettingsSourceNode`)
- `BulkEvaluator` is thread-safe
- `NoiseSettings` is an immutable record; `NoiseJson`, `NoiseSeeds`, `NoiseFields`, `FieldSampler` and `NoiseShaders` are stateless
- Spatial utilities are generally thread-safe for reads
