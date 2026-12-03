# GPU Shaders: the Slang Port

FastNoiseLite Nouveau ships a [Slang](https://shader-slang.org/) port of the `FastNoiseLite` facade as **source**, packaged as a resource in the library jar. The library does not compile or run shaders itself.

In the Dynamis engine, GPU work belongs to the separate DynamisGPU component: its `ShaderBuild` compiles the module to SPIR-V and Metal, and its `KernelLibrary` loads and dispatches the result. This library has no dependency on DynamisGPU, and any other Slang toolchain can compile the module too.

The shader is not covered by the library's [bit-identical output guarantee](COMPATIBILITY.md), which applies to the JVM only. What it does guarantee is described in the [precision contract](#precision-contract).

## Running on the GPU: DynamisGPU's `dynamis-gpu-noise`

To run this shader on a GPU rather than compile it yourself, use the `GpuNoise` bridge in DynamisGPU. It depends on this library, not the other way round: fastnoiselitenouveau stays free of GPU dependencies.

| | |
|---|---|
| Repository | [ljramones/DynamicGPU](https://github.com/ljramones/DynamicGPU), in the engine at `Layer2-Geometry-Animation/DynamisGPU` |
| Maven module | `org.dynamisengine:dynamis-gpu-noise` (directory `dynamis-gpu-noise/`), JPMS module `org.dynamisengine.gpu.noise` |
| Class | `org.dynamisengine.gpu.noise.GpuNoise` |
| Shader copy | `dynamis-gpu-noise/src/main/slang/fastnoiselite.slang`: this library's `NoiseShaders.slangSource()` byte for byte, checked by `NoiseSlangSourceTest` |
| Released kernels (DynamisGPU 1.15.0) | `noise_grid_2d`, `noise_grid_3d`, `noise_warp_grid_2d` in `dynamis-gpu-noise/src/main/resources/org/dynamisengine/gpu/noise/kernels/` |
| Usage and precision contract | `docs/primitives.md`, section "GPU noise (`dynamis-gpu-noise`)" |
| Measurements | `docs/benchmarks-noise.md` |
| Version pairing | DynamisGPU's root `pom.xml` property `fastnoiselitenouveau.version` (1.3.0) |

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetFractalType(FastNoiseLite.FractalType.FBm);
try (GpuDevice device = new MetalProvider().adapters().getFirst().open();
     GpuNoise gpu = GpuNoise.create(device, noise)) {          // snapshots the facade's settings
    float[] heights = gpu.fill2D(new GpuNoise.Grid2D(1024, 1024, 0f, 0f, 1f, 1f));
}
```

The bridge's `feat/warped-grids` branch adds `noise_warp_grid_3d` alongside the three released kernels. Use `GpuNoise.createWarped(device, warp, noise)` followed by `fill3D(grid)` for a Java array or `encode3D(encoder, grid, buffer, offset)` for a device buffer. Both forms warp and sample in one dispatch. The paired CPU operations are documented under [warped grids](COMPLETE_API_REFERENCE.md#warped-grids).

The subsequent bridge branch adds `GpuGridDerivatives` to compute gradients and normals from an existing FP32 grid. Its compute shader lives in DynamisGPU and can consume the output of any plain or warped fill on the same encoder. The Java counterpart uses the same sampled-grid convention. [CPU grid API](COMPLETE_API_REFERENCE.md#gradients-and-normals-from-sampled-grids) · [GPU buffer API](https://github.com/ljramones/DynamicGPU/blob/feat/grid-derivatives/docs/primitives.md#gradients-and-normals-from-device-buffers)

The bridge's `GpuNoiseGraph` compiles supported 2D and 3D `NoiseNode` graphs into a reusable GPU program. Each point evaluates its noise sources and arithmetic in one kernel, and the scalar output can feed `GpuGridDerivatives`. [Supported nodes and example](NODE_GRAPH_API.md#running-a-graph-on-the-gpu)

- **Released coverage** includes every 2D and 3D facade noise type, fractal type and 3D rotation, plus the single, progressive and independent warp modes. Fixed-w 4D volumes are available on the bridge development branch. [Animated 4D slices](#animated-4d-slices)
- **Accuracy (M4 Max, native Metal and MoltenVK):** bit for bit with a float replay of the facade (`GpuNoiseReference`). Against the facade itself, results differ only by float coordinate rounding: mostly within 5.2e-5 for coordinates up to 1e3. Single points can differ by more where the facade's own 3D OpenSimplex2 field is discontinuous, as in upstream FastNoiseLite.
- **Devices:** the exact bound is verified on Apple GPUs only. Other Vulkan drivers may reassociate multiplies.
- **Speed (M4 Max, largest grids):** the GPU kernel is 6 to 61 times faster than this library's best CPU fill (SIMD on all 16 cores). Including the read-back into a `float[]`, it is 1.4 to 31 times faster. Each submission has a fixed cost of about 0.1 ms, so below about 1024² points for simple 2D noise (128² for cellular or fractal noise) the CPU fill is faster.
- **Updating:** after a library update, copy the new `NoiseShaders.slangSource()` into DynamisGPU, rebuild the kernels and bump `fastnoiselitenouveau.version` (see the DynamisGPU doc's rebuilding section).

### Analytic GPU gradients

The DynamisGPU development bridge evaluates a plain field’s value and world-space gradient together in one dispatch. It supports the same six sources, five noise fractals, 3D rotations and cellular modes as Java `NoiseDerivatives`. A terrain vertex can use the slope at its exact position even when adjacent tiles have different sample spacing.

```java
var grid = new GpuNoise.Grid2D(257, 257, -32, -32, 0.25f, 0.25f);
try (var gpu = GpuNoise.create(device, noise)) {
    float[] samples = gpu.fillWithGradient2D(grid);
    int i = 3 * (y * grid.width() + x);
    float height = samples[i], dx = samples[i + 1], dy = samples[i + 2];
}
```

Use `fillWithGradient3D` for packed `(value, dx, dy, dz)` records. The `encodeWithGradient2D` and `encodeWithGradient3D` variants write to a device buffer, with the offset measured in floats. A prepared large-world window offers `fillWithGradient(seed)` and `encodeWithGradient(encoder, seed, buffer, offset)` using its existing coordinate table. For gradients of a warped or edited heightmap, use the sampled-grid derivative API. [Bridge API and precision](https://github.com/ljramones/DynamicGPU/blob/8ba1dcdedc666d3ff6ebfbac5a8e204af19a8077/docs/primitives.md#analytic-value-and-gradients) · [Benchmark results](https://github.com/ljramones/DynamicGPU/blob/8ba1dcdedc666d3ff6ebfbac5a8e204af19a8077/docs/benchmarks-noise.md#analytic-value-and-gradients)

### Large-world terrain grids

DynamisGPU's `feat/gpu-large-world` branch adds `GpuWorldNoise` for plain and fractal 2D tiles and 3D volumes. Give each axis a double world origin, a double step and the signed 64-bit index of the window's first sample. Use the same origin and step for every tile so a shared edge has identical coordinates in both windows.

```java
import org.dynamisengine.gpu.noise.GpuWorldNoise;
import org.dynamisengine.gpu.noise.GpuWorldNoise.Axis;

var noise = new FastNoiseLite(1337);
noise.SetNoiseType(FastNoiseLite.NoiseType.Perlin);
var x = new Axis(1.0e12, 0.25, 256);        // sample indices 256 through 512
var y = new Axis(-1.0e12, -0.375, 0);
try (var tile = GpuWorldNoise.prepare2D(device, noise, 257, 257, x, y)) {
    float[] heights = tile.fill();
    tile.fill(42, heights, 0);               // reuse the geometry with a different seed
}
```

`prepare3D` adds depth and a z axis. `encode(encoder, seed, buffer, offset)` keeps results on the GPU. Java computes the same double-coordinate lattice cells it uses for point sampling, and the GPU evaluates the noise and octave weights. All six sources, five noise fractals, 3D rotations and cellular modes are supported. Coordinate-table size depends on shape and settings. Preparation cost matters for tiles sampled only once. [Bridge API, memory use and numerical checks](https://github.com/ljramones/DynamicGPU/blob/20c15df0593af6f88054e1cd9aa56c584528d294/docs/primitives.md#large-world-terrain-grids) · [One-shot and reused-window benchmarks](https://github.com/ljramones/DynamicGPU/blob/20c15df0593af6f88054e1cd9aa56c584528d294/docs/benchmarks-noise.md#large-world-terrain-grids)

### Animated 4D slices

On DynamisGPU's `feat/gpu-4d-slices` branch, a plain `GpuNoise` instance evaluates an xyz volume at a fixed fourth coordinate. Change `w` to animate the same spatial region. The Java CPU equivalent is `FastNoiseLite.fillGrid4D`. Both write x fastest, then y, then z.

```java
var noise = new FastNoiseLite(1337);
noise.SetFractalType(FastNoiseLite.FractalType.FBm);
var grid = GpuNoise.Grid3D.cube(128, -64, -64, -64);
try (var gpu = GpuNoise.create(device, noise)) {
    float[] frame = gpu.fill4D(grid, 0.0f);
    gpu.fill4D(grid, 0.25f, frame, 0);    // overwrite the array with the next frame
}
```

Use `gpu.encode4D(encoder, grid, w, buffer, offset)` to keep the frame on the device. The offset counts floats. Both OpenSimplex settings use 4D simplex, matching Java. Perlin, Value, ValueCubic and Cellular each use their own 4D field. All five sampling fractals scale the fourth coordinate along with xyz. GPU sampling uses FP32 coordinates and can diverge from Java's double-coordinate sampler as position or octave scale grows. GPU warp composition and compiled noise graphs operate in 2D and 3D.

The 4D shader lives alongside the bridge kernels in DynamisGPU's `dynamis-gpu-noise/src/main/slang/`. It uses this library's released 1.3.0 settings layout. [Bridge API and precision measurements](https://github.com/ljramones/DynamicGPU/blob/8e98eb425bb6ef91892389056cff2cc2466ddc6c/docs/primitives.md#animated-4d-slices) · [CPU, Metal and MoltenVK benchmarks](https://github.com/ljramones/DynamicGPU/blob/8e98eb425bb6ef91892389056cff2cc2466ddc6c/docs/benchmarks-noise.md#animated-4d-slices)

## What It Covers

`fastnoiselite.slang` ports the facade's 2D and 3D paths:

- **Noise types:** OpenSimplex2, OpenSimplex2S, Perlin, Value, ValueCubic and Cellular. Cellular includes all four distance functions, all seven return types and jitter.
- **Coordinate pipeline:** frequency scaling, the 2D OpenSimplex skew, and the 3D rotation types (None, ImproveXYPlanes, ImproveXZPlanes, plus the default OpenSimplex2 rotation that `NoiseConfig` derives).
- **Fractals:** FBm, Ridged, PingPong, Billow and HybridMulti, with weighted strength, ping-pong strength, the facade's fractal bounding and its octave seed increments.
- **Domain warp:** single, progressive and independent, for OpenSimplex2, OpenSimplex2Reduced and BasicGrid, in 2D and 3D.

It does not port 1D or 4D noise, the double-precision `Vector2d`/`Vector3d`/`Vector4d` warp, the transforms, the spatial utilities, the derivatives or the node graph.

The module uses only 32-bit `int`, `uint` and `float`, with no FP64 and no INT64, so it builds for Metal as well as SPIR-V. Lattice cells are 32-bit ints.

## Java API

The `com.cognitivedynamics.noisegen.shaders` package has one class, `NoiseShaders`:

| Member | Purpose |
|---|---|
| `NoiseShaders.slangSource()` | The module source. It is read from inside the library's JPMS module, so it works from a named module. |
| `NoiseShaders.exampleKernelSource()` | The example kernel `noise_fill_2d.slang` (see [below](#example-kernel-and-dynamisgpu)). |
| `NoiseShaders.settingsWords(FastNoiseLite)` | The 16 `FnlSettings` words for a configured facade. Write them little-endian. |
| `MODULE_FILE_NAME`, `EXAMPLE_KERNEL_FILE_NAME`, `SETTINGS_WORDS` | `"fastnoiselite.slang"`, `"noise_fill_2d.slang"`, `16`. |

Write both files into one directory on the compiler's include path:

```java
Files.writeString(dir.resolve(NoiseShaders.MODULE_FILE_NAME), NoiseShaders.slangSource());
Files.writeString(dir.resolve(NoiseShaders.EXAMPLE_KERNEL_FILE_NAME), NoiseShaders.exampleKernelSource());
int[] words = NoiseShaders.settingsWords(noise);   // the same settings the Java facade uses
```

The reads throw `UncheckedIOException` if the resource cannot be read.

## Using the Module from Slang

The file has no `module` declaration, so both forms work:

```slang
#include "fastnoiselite.slang"   // DynamisGPU house style
// or
import fastnoiselite;
```

Entry points mirror the facade:

| Slang | Java |
|---|---|
| `FnlSettings fnlDefaultSettings()` | `new FastNoiseLite()` |
| `float fnlGetNoise2D(FnlSettings s, float x, float y)` | `GetNoise(x, y)` |
| `float fnlGetNoise3D(FnlSettings s, float x, float y, float z)` | `GetNoise(x, y, z)` |
| `float fnlGetNoiseWithSeed2D(FnlSettings s, int seed, float x, float y)` | `getNoiseWithSeed(seed, x, y)` |
| `float fnlGetNoiseWithSeed3D(FnlSettings s, int seed, float x, float y, float z)` | `getNoiseWithSeed(seed, x, y, z)` |
| `float2 fnlDomainWarp2D(FnlSettings s, float2 p)` | `DomainWarp(Vector2)`, returning the warped position |
| `float3 fnlDomainWarp3D(FnlSettings s, float3 p)` | `DomainWarp(Vector3)`, returning the warped position |

As in the facade, `fractalType` selects the warp mode. `FNL_FRACTAL_DOMAIN_WARP_PROGRESSIVE` and `FNL_FRACTAL_DOMAIN_WARP_INDEPENDENT` select the fractal warps; any other value gives a single warp. For noise, the domain-warp fractal types mean no fractal. To warp and then sample with different fractal settings, use two settings structs, as you would use two facades in Java:

```slang
float2 p = fnlDomainWarp2D(warpSettings, float2(x, y));
float v = fnlGetNoise2D(noiseSettings, p.x, p.y);
```

The helper functions (`fnlSingle*`, `fnlFractal2D`, ...) work in lattice space. They are visible, but they are not part of the stable API.

### `FnlSettings`

The struct has 16 32-bit fields, 64 bytes. The std140, std430 and scalar layouts are identical, and the field order matches `settingsWords`:

| Word | Field | Type | Facade setter (default) |
|---|---|---|---|
| 0 | `seed` | int | `SetSeed` (1337) |
| 1 | `frequency` | float | `SetFrequency` (0.01) |
| 2 | `noiseType` | int | `SetNoiseType` (`FNL_NOISE_OPENSIMPLEX2` = 0) |
| 3 | `rotationType3D` | int | `SetRotationType3D` (`FNL_ROTATION_NONE` = 0) |
| 4 | `fractalType` | int | `SetFractalType` (`FNL_FRACTAL_NONE` = 0) |
| 5 | `octaves` | int | `SetFractalOctaves` (3) |
| 6 | `lacunarity` | float | `SetFractalLacunarity` (2) |
| 7 | `gain` | float | `SetFractalGain` (0.5) |
| 8 | `weightedStrength` | float | `SetFractalWeightedStrength` (0) |
| 9 | `pingPongStrength` | float | `SetFractalPingPongStrength` (2) |
| 10 | `cellularDistanceFunction` | int | `SetCellularDistanceFunction` (`FNL_CELLULAR_DISTANCE_EUCLIDEAN_SQ` = 1) |
| 11 | `cellularReturnType` | int | `SetCellularReturnType` (`FNL_CELLULAR_RETURN_DISTANCE` = 1) |
| 12 | `cellularJitter` | float | `SetCellularJitter` (1) |
| 13 | `domainWarpType` | int | `SetDomainWarpType` (`FNL_DOMAIN_WARP_OPENSIMPLEX2` = 0) |
| 14 | `domainWarpAmp` | float | `SetDomainWarpAmp` (1) |
| 15 | `reserved` | int | padding, ignored |

The enum fields hold the ordinals of the `FastNoiseLite` enums. The `FNL_NOISE_*`, `FNL_ROTATION_*`, `FNL_FRACTAL_*`, `FNL_CELLULAR_DISTANCE_*`, `FNL_CELLULAR_RETURN_*` and `FNL_DOMAIN_WARP_*` constants (`static const int` in the module) name them. The fractal bounding is computed from `gain` and `octaves`, as `NoiseConfig` computes it.

## Example Kernel and DynamisGPU

`noise_fill_2d.slang` fills a row-major grid: `o[i] = fnlGetNoise2D(s, originX + (i % width) * step, originY + (i / width) * step)` for `i < count`. It follows the DynamisGPU kernel ABI:

- **Output:** slot 0 is the FP32 storage buffer `o` (`[[vk::binding(0, 0)]]`).
- **Parameters:** the push-constant block comes last. On Metal it is `setBytes` at index 1. It has 22 little-endian 32-bit fields: the 16 `FnlSettings` words, then `width`, `count`, `originX`, `originY`, `step` and `pad`. `ShaderBuild` accepts only scalar fields here, which is why the settings are flattened rather than nested.
- **Dispatch:** local size is 64,1,1, and the kernel guards the final partial group. Dispatch `ceil(count / 64)` groups.

The `ShaderBuild` kernels-file line is:

```
noise_fill_2d noise_fill_2d.slang noise_fill_2d
```

The two files were built with `dynamis-gpu-shaders` 1.14.1:

```
java -cp dynamis-gpu-shaders-1.14.1.jar org.dynamisengine.gpu.shaders.ShaderBuild --src DIR --out OUT --kernels kernels.list
```

The result was a 48,796-byte SPIR-V module that passes `spirv-val` and 44,509 characters of Metal. The binding check passed, and the manifest recorded `local=64,1,1`, `buffers=o:0` and 22 parameter fields, from `seed:0:int32` to `pad:84:uint32`. To dispatch the kernel, load it with `KernelLibrary` and fill the parameter block from `NoiseShaders.settingsWords` followed by the grid fields.

On-GPU parity is not tested in this library, because it needs a device. DynamisGPU's `dynamis-gpu-noise` tests it on native Metal and MoltenVK, covering every noise, fractal, cellular and warp mode (see [Running on the GPU](#running-on-the-gpu-dynamisgpus-dynamis-gpu-noise)).

## Precision Contract

The Java facade keeps world coordinates in double until each lattice offset is cast to float. The shader is float throughout.

- **Lattice space is exact.** Given the same lattice-space float coordinates, every generator matches Java bit for bit, and so does every fractal at lacunarity 2. This holds when the build applies no floating-point contraction and when `sqrt` and division round correctly. `ShaderBuild` meets the first condition (`-O0`, SPIR-V `NoContraction`, Metal `contract(off)`). Apple GPUs also flush subnormals, which only matters for results near 2⁻¹²⁶.
- **World space differs by float rounding.** The world-to-lattice steps (frequency multiply, 2D skew, 3D rotation, non-power-of-two octave scaling) round to float. The output differs from Java by about that rounding, roughly ulp(|x·f|)/2 per step, times the field's slope, and the difference grows linearly with `|x·f|`.

Measured maximum |slang − java|, from the C++ build of the module on arm64 with slangc 2026.1. Each configuration was sampled at 24 random points per rotation (one rotation for 2D) and per band. P0 is the defaults (f = 0.01, 3 octaves, lacunarity 2). "All" adds f = 0.023 with 5 octaves and lacunarity 2.13, and f = 0.0137 with 4 octaves and lacunarity 1.87.

| Field, over all fractal types | \|x\| ≤ 1e3, P0 | \|x\| ≤ 1e3, all | \|x\| ≤ 1e4, all | \|x\| ≤ 1e5, all |
|---|---|---|---|---|
| OpenSimplex2 | 1.8e-5 | 5.2e-5 | 4.2e-4 | 2.6e-3 |
| OpenSimplex2S | 7.0e-6 | 2.3e-5 | 1.7e-4 | 2.1e-3 |
| Perlin | 4.2e-6 | 7.6e-6 | 6.4e-5 | 1.1e-3 |
| Value | 4.2e-6 | 5.9e-6 | 1.3e-4 | 9.8e-4 |
| ValueCubic | 1.9e-6 | 3.5e-6 | 3.3e-5 | 3.5e-4 |
| Cellular (all distance and return types) | 4.1e-6 | 7.2e-6 | 7.1e-5 | 5.8e-4 |
| Domain warp, \|Δ position\| / amplitude | 4.1e-6 | 2.6e-5 | 2.5e-4 | 2.9e-3 |

At default settings, every configuration is within 1e-5 at |x| ≤ 1e3 except the OpenSimplex2 3D PingPong (1.8e-5) and Ridged (1.01e-5) fractals. These are the steepest fields, on a path that always applies the 3D rotation. The P0 warp figure is close to the output-rounding floor, ulp(1000)/2 / amplitude.

Keep `|x · frequency · lacunarity^(octaves−1)|` well below 2²⁴ for a useful fractional part. Above 2³¹ the int lattice cell overflows. The development bridge can retain double-coordinate lattice detail at large origins. [Large-world terrain grids](#large-world-terrain-grids)

### Building the Module Outside DynamisGPU

- **Optimization:** compile at `-O0`, as `ShaderBuild` does. Slang's optimizer can fold expressions such as `(x + c) - c`.
- **Contraction:** disable floating-point contraction. For SPIR-V, mark float add, subtract and fma `NoContraction`. For Metal, use `#pragma METAL fp contract(off)`.
- **C++ target** (`slangc -target cpp`): compile with `-std=c++20 -fwrapv -ffp-contract=off`. The hashes rely on 32-bit wraparound and on left shifts of negative ints, which C++ defines only with these flags.

## Running the Parity Test

`SlangParityTest` (in `noisegen-lib`) runs as part of `mvn -pl noisegen-lib verify` and needs `slangc` and `clang++`. It looks for `slangc` in the same order as `ShaderBuild`: `$SLANGC`, then `$VULKAN_SDK/bin/slangc`, then the newest `~/VulkanSDK/<version>/macOS/bin/slangc`, then `PATH`. A candidate must run `slangc -v`, so a broken install such as a `slangc` with a missing dylib is passed over. When the tools are missing, each test is aborted with the reason and reported as skipped, so CI without slangc still passes.

The test proceeds as follows:

1. It writes the module and the test harness (`src/test/resources/.../shaders/`) to a JUnit temp directory.
2. It compiles them with `slangc -target cpp -O0` and `clang++ -O0 -std=c++20 -fwrapv -ffp-contract=off`.
3. It streams requests as hex bit patterns to the harness and compares the results with Java at three levels:
   - **Bit for bit:** the gradient tables, `fnlDefaultSettings` against `settingsWords(new FastNoiseLite())`, every generator and cellular variant, and every fractal in lattice space.
   - **Within tolerance:** facade noise and domain warp at |x| ≤ 1e3 and 1e4, with bounds about twice the maxima above. The 1e5 band is reported but not asserted.
   - **Compilation:** an every-function kernel (via `import`) and `noise_fill_2d` (via `#include`) compile to SPIR-V that passes `spirv-val`, and compile to Metal source without `double`.

The per-group maxima are printed to stdout and kept in `target/surefire-reports`. To run the test alone:

```bash
mvn -pl noisegen-lib test -Dtest=SlangParityTest -Dsurefire.failIfNoSpecifiedTests=false
```
