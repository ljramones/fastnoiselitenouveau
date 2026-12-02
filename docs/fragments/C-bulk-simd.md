# Fields, bulk sampling and optional SIMD [EXT]

Workstream C adds:
- field interfaces;
- zero-allocation grid and line fills, with an optional parallel variant;
- zero-allocation curl vectors;
- optional SIMD kernels.

Every value a bulk method writes is **bit-identical** to the matching single-point call.

## Field interfaces (`com.cognitivedynamics.noisegen.field`)

```java
@FunctionalInterface interface NoiseField2D { float sample(double x, double y); }
@FunctionalInterface interface NoiseField3D { float sample(double x, double y, double z); }
@FunctionalInterface interface NoiseField4D { float sample(double x, double y, double z, double w); }
```

`FastNoiseLite` implements all three, sampling with its current seed:
`noise.sample(x, y) == noise.getNoiseWithSeed(noise.GetSeed(), x, y)`.

`NoiseFields` adapts other sources with a fixed seed:

```java
NoiseGraph graph = NoiseGraph.create(1337);
NoiseNode terrain = graph.fbm(graph.simplex().frequency(0.01), 5);
NoiseField2D field = NoiseFields.of2D(terrain, 1337);    // (float) terrain.evaluate2D(1337, x, y)
NoiseField3D caves = NoiseFields.of3D(terrain, 7);
NoiseField4D anim  = NoiseFields.of4D(new Simplex4DSourceNode(0.02), 7); // needs supports4D()
NoiseField2D fixed = NoiseFields.seeded2D(noise, 42);     // noise.getNoiseWithSeed(42, x, y)
```

## Bulk fills

### Layout and coordinates

All fills write into a caller-supplied `float[]` from `offset`, in row-major order with X fastest:

| Fill | Sample | Index | Coordinates |
|---|---|---|---|
| 2D grid | `(i, j)` | `offset + j * width + i` | `(startX + i * stepX, startY + j * stepY)` |
| 3D grid | `(i, j, k)` | `offset + (k * height + j) * width + i` | `(startX + i * stepX, startY + j * stepY, startZ + k * stepZ)` |
| 4D slice | `(i, j, k)` | as 3D | as 3D, plus the fixed `w` |
| line | `i` | `offset + i` | `start + i * step` on every axis |

Each coordinate is computed from its index in double precision, so long rows do not accumulate drift.

### On the facade (SIMD-accelerated where supported)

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

### Generic fills over any field (`FieldSampler`)

These call `sample` once per value:

```java
FieldSampler.fillGrid2D(field, dest, 0, w, h, x0, y0, sx, sy);
FieldSampler.fillGrid3D(caves, dest, 0, w, h, d, x0, y0, z0, sx, sy, sz, ForkJoinPool.commonPool());
FieldSampler.fillGrid4D(anim, dest, 0, w, h, d, x0, y0, z0, t, sx, sy, sz);
FieldSampler.fillLine3D(caves, dest, 0, n, x0, y0, z0, sx, sy, sz);
```

### Validation

| Problem | Exception |
|---|---|
| Null array, field or executor | `NullPointerException` |
| Negative size or offset | `IllegalArgumentException` |
| Sample count that overflows `int` | `IllegalArgumentException` |
| `dest` too short | `IllegalArgumentException` |
| Non-finite start, step or `w` | `IllegalArgumentException` |

All of these are thrown before anything is written. A sample whose scaled coordinate leaves the 64-bit lattice range throws the same `IllegalArgumentException` as the single-point call; values before that sample may already be written.

### Parallel fills

- The grid is split into tiles of whole rows (about 8192 samples each). The tiles depend only on the grid size.
- The calling thread also fills tiles.
- A rejected helper task is done by the caller, so a saturated or direct executor cannot deadlock the fill.
- When several rows fail, the exception thrown is the one the sequential fill would have thrown first.
- Do not change the generator's settings during a fill.

## Curl vectors (`TurbulenceNoise`)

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

- The new variants take double coordinates.
- The existing allocating `curl2D(float, float)` and related methods now delegate to them. Their outputs are bit-identical to before, which `CurlFillTest` checks against a copy of the old code.
- Sample `(i, j, k)` of a 3D curl grid starts at index `offset + 3 * ((k * height + j) * width + i)`.

## Optional SIMD

The module declares `requires static jdk.incubator.vector`. Enable the SIMD kernels at run time with:

```
java --add-modules jdk.incubator.vector ...
```

Use `FastNoiseLite.isSimdActive()` to check whether they are in use.

- **Without the module**, no Vector API class is loaded (`SimdSupport` checks `ModuleLayer.boot()` before touching the kernel class), and every fill uses the scalar path.
- **Turning it off:** set `-Dnoisegen.simd=false`.
- **Startup warning:** the JVM prints `WARNING: Using incubator modules: jdk.incubator.vector` on stderr at startup. This is expected and harmless.

**Kernels:** 2D and 3D `Value`, `Perlin` and `OpenSimplex2`, with every fractal type (None, FBm, Ridged, PingPong, Billow, HybridMulti, and the domain-warp types, which sample one octave), and every 3D rotation. Other noise types (`OpenSimplex2S`, `ValueCubic`, `Cellular`) and all 4D fills use the scalar path.

**Exactness:** the kernels repeat the scalar arithmetic operation for operation:
- **Coordinates:** double-precision coordinates and skew or rotation, then 64-bit lattice cells (floor, or round-half-away for OpenSimplex2 3D).
- **Arithmetic:** float offsets, and wrapping `int` hashing of the low 32 bits.
- **No FMA**, and masks with `+0.0f` where the scalar code branches.

Randomized tests compare them bit for bit against `getNoiseWithSeed` across:
- random seeds, positive, negative and zero frequencies, and random fractal settings;
- negative coordinates, coordinates near ±1e9, across the 2^31 cell boundary, and up to about 8e13 in magnitude;
- half-integers and signed zeros;
- every row length from 0 to 130.

Surefire runs the whole test suite twice, with and without `--add-modules jdk.incubator.vector`.

### Benchmark (Apple M4 Max, NEON 4 x float lanes, JDK 25)

The figures come from `BulkSimdBenchmark` in test scope, using 512² 2D and 64³ 3D grids, FBm with 4 octaves, in ns per sample. The median of 15 runs after warm-up:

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

```
mvn -pl noisegen-lib test-compile
java --add-modules jdk.incubator.vector \
     -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
     com.cognitivedynamics.noisegen.benchmark.BulkSimdBenchmark
```

On wider vectors (AVX2 and AVX-512) the same kernels use 8 or 16 lanes.

### Allocation

- Sequential fills, the curl variants and the curl grids allocate nothing in steady state. `BulkAllocationTest` checks this with the HotSpot per-thread allocation counter.
- The SIMD kernels use one per-thread scratch block of about 30 KB, created on a thread's first fill.
- A parallel fill allocates a few small objects per call (its latch and tasks), not per sample.
