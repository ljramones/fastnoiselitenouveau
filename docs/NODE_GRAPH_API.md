# Node Graph System API Reference

Complete API reference for the FastNoiseLite Nouveau Node Graph System. This document provides all information needed to use the API effectively.

## Package and Imports

```java
// Core classes
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.util.BulkEvaluator;

// For cellular noise configuration
import com.cognitivedynamics.noisegen.NoiseTypes.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularReturnType;

// For transforms (optional)
import com.cognitivedynamics.noisegen.transforms.*;

// For simplex rotation and gradient warp (optional) [EXT]
import com.cognitivedynamics.noisegen.NoiseTypes.DomainWarpType;
import com.cognitivedynamics.noisegen.NoiseTypes.RotationType3D;
import com.cognitivedynamics.noisegen.graph.nodes.warp.GradientWarpNode;

// For facade settings and JSON (optional) [EXT]
import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.io.NoiseJson;
```

The graph uses the enums nested in `NoiseTypes`, not the ones nested in `FastNoiseLite`.

## Running a graph on the GPU

The `dynamis-gpu-noise` bridge in DynamisGPU accepts a `NoiseNode` built with the existing Java API. Graph execution is in development after DynamisGPU 1.15.0 and works with FastNoiseLite Nouveau 1.3.0. Compile once, then supply an evaluation seed and grid for each fill.

```java
NoiseGraph g = NoiseGraph.create();
NoiseNode terrain = g.perlin().frequency(0.03125)
        .add(g.value().frequency(0.0625).multiply(0.375))
        .clamp(-0.75, 0.75);

try (GpuNoiseGraph compiled = GpuNoiseGraph.compile(device, terrain)) {
    var grid = new GpuNoise.Grid2D(1024, 1024, -512, -512, 1, 1);
    float[] heights = compiled.fill2D(1337, grid);
}
```

`GpuNoiseGraph` and `GpuNoise` are in `org.dynamisengine.gpu.noise`. A compiled graph also supports 3D volumes and writes into caller-owned device buffers using `encode2D` and `encode3D`. For example, record a graph volume and a surface-normal pass on the same command encoder.

The bridge supports simplex (both variants and 3D rotations), Perlin, Value, ValueCubic, Cellular, facade settings sources, constants, add, subtract, multiply, min, max, blend, absolute value, invert and clamp. Coordinate modifiers, standalone fractal and warp nodes, Wavelet, sparse convolution, 4D and custom nodes remain CPU features. A facade settings source can still supply a configured fractal. Compilation reports the first unsupported node type.

The GPU rounds coordinates and intermediate results to FP32. Use Java evaluation when a consumer requires double-coordinate behavior. Shared nodes are evaluated once per point. The compiler reuses storage after a node's last use and accepts up to 32 simultaneously live values. [GPU graph API and precision](https://github.com/ljramones/DynamicGPU/blob/c6b041b/docs/primitives.md#compiled-noise-graphs) · [Graph benchmarks](https://github.com/ljramones/DynamicGPU/blob/c6b041b/docs/benchmarks-noise.md#compiled-noise-graphs)

## Core Concepts

### Design Principles
- **Immutable nodes**: All fluent methods return new node instances
- **Thread-safe**: Same node can be evaluated from multiple threads
- **Double precision**: Coordinates use `double` for astronomical scales
- **Seed at evaluation**: Seed is passed to `evaluate*()` methods, not stored in nodes

### Output Range
- Most noise functions output values in range **[-1.0, 1.0]**
- Cellular noise may have different ranges depending on return type
- Use `.clamp(min, max)` to constrain output range

---

## NoiseGraph Factory

Create graphs with `NoiseGraph.create(seed)`:

```java
NoiseGraph graph = NoiseGraph.create(1337);  // With seed
NoiseGraph defaults = NoiseGraph.create();    // Default seed 1337
int seed = graph.getSeed();                   // Get stored seed
```

---

## Source Nodes

Source nodes generate base noise values. All support `.frequency(double)` to scale coordinates.

### Available Sources

| Method | Description | Output Range |
|--------|-------------|--------------|
| `graph.simplex()` | OpenSimplex2 noise (recommended general-purpose) | [-1, 1] |
| `graph.simplexSmooth()` | OpenSimplex2S (smoother variant) | [-1, 1] |
| `graph.perlin()` | Classic Perlin noise | [-1, 1] |
| `graph.value()` | Value noise (interpolated random grid) | [-1, 1] |
| `graph.valueCubic()` | Value noise with cubic interpolation | [-1, 1] |
| `graph.cellular()` | Cellular/Voronoi noise (default settings) | varies |
| `graph.cellular(distFunc, returnType, jitter)` | Cellular with custom settings | varies |
| `graph.simplex4D()` | 4D Simplex (supports W dimension) | [-1, 1] |
| `graph.constant(value)` | Constant value | value |
| `graph.simplex(rotation)` | [EXT] OpenSimplex2 with a 3D domain rotation (`RotationType3D`) | [-1, 1] |
| `graph.wavelet(tileSeed)` | [EXT] Band-limited wavelet noise, tile size 128 | see `WaveletNoiseGen` |
| `graph.wavelet(tileSeed, tileSize)` | [EXT] Wavelet noise with a tile size (a power of two from 2 to 2048; at most 256 for 3D) | see `WaveletNoiseGen` |
| `graph.sparseConvolution()` | [EXT] Sparse convolution noise, density 0.2, kernel radius 2.5 | see `SparseConvolutionNoise` |
| `graph.sparseConvolution(density, kernelRadius)` | [EXT] Sparse convolution noise (density 0 to 64) | see `SparseConvolutionNoise` |
| `graph.fastNoiseLite(settings)` | [EXT] A complete `FastNoiseLite` configuration (`NoiseSettings`) | as the facade |

**4D support.** `simplex4D()`, `perlin()`, `value()`, `valueCubic()`, `cellular()` and `fastNoiseLite(settings)` evaluate in 4D, as do fractals, combiners and modifiers over them. `simplex()`, `simplexSmooth()`, `wavelet(...)`, `sparseConvolution(...)` and gradient warps do not; check `supports4D()`.

### Frequency

Frequency controls feature size. **Lower = larger features, higher = smaller features**.

```java
graph.simplex().frequency(0.001)  // Continental scale
graph.simplex().frequency(0.01)   // Regional scale
graph.simplex().frequency(0.1)    // Local detail
graph.simplex().frequency(1.0)    // Fine texture
```

### Cellular Noise Options

```java
// CellularDistanceFunction options:
CellularDistanceFunction.Euclidean    // Standard distance
CellularDistanceFunction.EuclideanSq  // Squared (faster, similar look)
CellularDistanceFunction.Manhattan    // City-block distance
CellularDistanceFunction.Hybrid       // Mix of Euclidean and Manhattan

// CellularReturnType options:
CellularReturnType.CellValue     // Random value per cell
CellularReturnType.Distance      // Distance to nearest point
CellularReturnType.Distance2     // Distance to second nearest
CellularReturnType.Distance2Add  // Distance + Distance2
CellularReturnType.Distance2Sub  // Distance2 - Distance (good for caves/edges)
CellularReturnType.Distance2Mul  // Distance * Distance2
CellularReturnType.Distance2Div  // Distance / Distance2

// Example: Cave-like cellular noise
graph.cellular(
    CellularDistanceFunction.EuclideanSq,
    CellularReturnType.Distance2Sub,
    0.8  // Jitter: 0.0 = regular grid, 1.0 = maximum randomness
).frequency(0.02)
```

---

## Fractal Nodes

Fractal nodes combine multiple octaves of a source noise for natural-looking patterns.

### Available Fractals

| Method | Description | Best For |
|--------|-------------|----------|
| `graph.fbm(source, octaves)` | Fractional Brownian motion | Terrain, clouds, general |
| `graph.ridged(source, octaves)` | Ridged multifractal | Mountains, ridges, veins |
| `graph.billow(source, octaves)` | Absolute value (soft) | Puffy clouds, soft hills |
| `graph.hybridMulti(source, octaves)` | Erosion-like detail | Realistic terrain |
| `graph.pingPong(source, octaves)` | [EXT] Folded, banded octaves | Marble, terraces, contour bands |

### Parameters

```java
// Simple (uses default lacunarity=2.0, gain=0.5)
graph.fbm(source, 4)

// Full control
graph.fbm(source, octaves, lacunarity, gain)
// - octaves: Number of layers (1-8 typical)
// - lacunarity: Frequency multiplier per octave (typically 2.0)
// - gain: Amplitude multiplier per octave (typically 0.5)
```

`ridged`, `billow` and `hybridMulti` take the same four arguments.

#### Weighted Strength and Ping-Pong [EXT]

```java
// FBm with the facade's weighted strength (0 = none, the default)
FBmNode weighted = graph.fbm(source, 5, 2.0, 0.5, 0.4);
FBmNode same = graph.fbm(source, 5, 2.0, 0.5).withWeightedStrength(0.4);

// Ping-pong: lacunarity, gain, ping-pong strength, weighted strength
PingPongNode marble = graph.pingPong(source, 4, 2.0, 0.5, 2.5, 0.3);
PingPongNode bands = source.pingPong(4);           // lacunarity 2, gain 0.5, strength 2, no weighting
PingPongNode sharper = bands.withPingPongStrength(3.0).withWeightedStrength(0.5);
```

Each octave of ping-pong maps the source value `n` to `pingPong((n + 1) * strength)`, a triangle wave that folds the signal between 0 and 1, so higher strengths give more bands. `PingPongNode.DEFAULT_PING_PONG_STRENGTH` is 2.

### Examples

```java
// Standard terrain
NoiseNode terrain = graph.fbm(graph.simplex().frequency(0.01), 5);

// Sharp mountain ridges
NoiseNode mountains = graph.ridged(graph.simplex().frequency(0.01), 4);

// Soft clouds
NoiseNode clouds = graph.billow(graph.simplex().frequency(0.02), 4);

// Eroded terrain (detail in rough areas, smooth in flat areas)
NoiseNode eroded = graph.hybridMulti(graph.simplex().frequency(0.01), 5);
```

---

## Combiner Nodes

Combine two or more noise sources.

### Binary Combiners (Fluent)

```java
nodeA.add(nodeB)       // a + b
nodeA.subtract(nodeB)  // a - b
nodeA.multiply(nodeB)  // a * b
nodeA.min(nodeB)       // min(a, b)
nodeA.max(nodeB)       // max(a, b)
```

### Constant Operations

```java
node.add(0.5)          // Add constant: output + 0.5
node.multiply(0.5)     // Scale: output * 0.5
```

### Blend (Interpolation)

```java
// Interpolates between a and b based on control signal
// control=0 -> a, control=1 -> b
graph.blend(nodeA, nodeB, controlNode)
```

### Factory Methods

```java
graph.add(nodeA, nodeB)
graph.subtract(nodeA, nodeB)
graph.multiply(nodeA, nodeB)
graph.min(nodeA, nodeB)
graph.max(nodeA, nodeB)
graph.blend(nodeA, nodeB, controlNode)
```

---

## Modifier Nodes

Transform coordinates or output values.

### Domain Modifiers (affect input coordinates)

```java
node.scale(2.0)              // Multiply coordinates (higher = more detail)
node.offset(dx, dy, dz)      // Offset coordinates
```

### Value Modifiers (affect output)

```java
node.clamp(min, max)         // Clamp output to range
node.abs()                   // Absolute value: |output|
node.invert()                // Negate: -output
node.transform(transformer)  // Apply NoiseTransform
```

### Available Transforms

```java
import com.cognitivedynamics.noisegen.transforms.*;

node.transform(new RangeTransform(-1, 1, 0, 100))    // Remap range
node.transform(new PowerTransform(2.0f))              // Power curve
node.transform(new RidgeTransform())                 // Ridge pattern
node.transform(new TerraceTransform(8))              // Stepped terraces
node.transform(new ClampTransform(-0.5f, 0.5f))      // Clamp
node.transform(new InvertTransform())                // Invert

// Chain multiple transforms
node.transform(new ChainedTransform(
    new RidgeTransform(),
    new PowerTransform(2.0f),
    new RangeTransform(0, 1, 0, 255)
))
```

---

## Domain Warp

Distort coordinates using another noise source for organic patterns.

```java
// Warp terrain coordinates using simplex noise
NoiseNode warpSource = graph.simplex().frequency(0.005);
NoiseNode warped = terrain.warp(warpSource, amplitude);
// amplitude: How much to distort (50.0 is moderate)

// Factory method
graph.warp(sourceNode, warpSourceNode, amplitude)
```

### Gradient Warp [EXT]

`gradientWarp` reproduces `FastNoiseLite.DomainWarp` in front of any node: the same warp types, amplitude, frequency, fractal modes and 3D rotation.

```java
NoiseNode marble = graph.pingPong(graph.simplex().frequency(0.01), 4);

// Single-octave warp: type, amplitude, frequency
GradientWarpNode warped = marble.gradientWarp(DomainWarpType.OpenSimplex2, 30f, 0.005f);

// Progressive fractal warp with 3 octaves, lacunarity 2, gain 0.5, and an XY-improved 3D rotation
GradientWarpNode fractalWarp = warped
        .withFractal(GradientWarpNode.Mode.Progressive, 3, 2f, 0.5f)
        .withRotation(RotationType3D.ImproveXYPlanes);

// Factory form with every setting
GradientWarpNode full = graph.gradientWarp(marble, DomainWarpType.BasicGrid, 30f, 0.005f,
        GradientWarpNode.Mode.Independent, 3, 2f, 0.5f, RotationType3D.None);
```

`GradientWarpNode.Mode` is `Single`, `Progressive` or `Independent`, matching the facade's single warp, `DomainWarpProgressive` and `DomainWarpIndependent`. Like the facade, every mode scales the amplitude by the fractal bounding: with the defaults (3 octaves, gain 0.5), a `Single` warp moves a point by at most `amplitude / 1.75`. The rotation only affects 3D. Gradient warps do not support 4D.

The older `warp(warpSource, amplitude)` displaces each axis by a separately seeded sample of another node; it is unrelated to the facade's warp.

---

## NoiseNode Interface

All nodes implement `NoiseNode` with these methods:

### Evaluation Methods

```java
double evaluate2D(int seed, double x, double y)
double evaluate3D(int seed, double x, double y, double z)
double evaluate4D(int seed, double x, double y, double z, double w)  // If supports4D()
boolean supports4D()  // Check if 4D is supported
String getNodeType()  // Node type name for debugging
```

### Fluent Methods (return new nodes)

```java
// Domain
NoiseNode scale(double factor)
NoiseNode offset(double dx, double dy, double dz)
NoiseNode warp(NoiseNode warpSource, double amplitude)

// Combiners
NoiseNode add(NoiseNode other)
NoiseNode add(double constant)
NoiseNode subtract(NoiseNode other)
NoiseNode multiply(NoiseNode other)
NoiseNode multiply(double constant)
NoiseNode min(NoiseNode other)
NoiseNode max(NoiseNode other)

// Value modifiers
NoiseNode clamp(double min, double max)
NoiseNode abs()
NoiseNode invert()
NoiseNode transform(NoiseTransform t)
```

New in 1.3 [EXT]:

```java
PingPongNode pingPong(int octaves)
GradientWarpNode gradientWarp(DomainWarpType warpType, float amplitude, float frequency)
```

---

## BulkEvaluator

Efficiently fill arrays with noise values.

```java
BulkEvaluator bulk = new BulkEvaluator(seed);
```

### 2D Methods

```java
// Fill 2D array with step size
double[][] map = bulk.fill2D(node, width, height, startX, startY, step);

// Fill 2D array with coordinate range
double[][] map = bulk.fill2DRange(node, width, height, minX, minY, maxX, maxY);

// Fill flat array (row-major: y * width + x)
double[] flat = bulk.fill2DFlat(node, width, height, startX, startY, step);

// Float array for graphics APIs
float[][] floatMap = bulk.fill2DFloat(node, width, height, startX, startY, step);

// Single line
double[] line = bulk.fillLine2D(node, length, startX, startY, stepX, stepY);
```

### 3D Methods

```java
// Fill 3D array [z][y][x]
double[][][] volume = bulk.fill3D(node, width, height, depth, startX, startY, startZ, step);

// Fill flat array (z * height * width + y * width + x)
double[] flat = bulk.fill3DFlat(node, width, height, depth, startX, startY, startZ, step);
```

### Allocation-Free Fills [EXT]

To fill an existing `float[]`, wrap the node as a field with a fixed seed and use `FieldSampler`, which can also fill in parallel with output identical to the sequential fill:

```java
NoiseField2D field = NoiseFields.of2D(terrain, 1337);   // (float) terrain.evaluate2D(1337, x, y)
float[] tile = new float[256 * 256];
FieldSampler.fillGrid2D(field, tile, 0, 256, 256, 0.0, 0.0, 1.0, 1.0);
FieldSampler.fillGrid2D(field, tile, 0, 256, 256, 0.0, 0.0, 1.0, 1.0, ForkJoinPool.commonPool());
```

`NoiseFields.of3D` and `of4D` (for nodes that support 4D) work the same way. Both classes are in `com.cognitivedynamics.noisegen.field`; see [Bulk Fills and Fields](COMPLETE_API_REFERENCE.md#bulk-fills-and-fields).

---

## Facade Parity Nodes

**[Extension]** Each `FastNoiseLite` feature has a graph equivalent:

| Facade setting | Graph form | Agreement with the facade |
|---|---|---|
| `NoiseType` OpenSimplex2/2S + `RotationType3D` | `g.simplex(RotationType3D.ImproveXYPlanes)`, `simplexNode.rotation(r)` | bit-identical |
| `FractalType.FBm` + weighted strength | `g.fbm(src, octaves, lacunarity, gain, weightedStrength)`, `fbm.withWeightedStrength(w)` | within 1e-6 (measured ≤ 1.6e-7) |
| `FractalType.PingPong` | `g.pingPong(src, octaves, lacunarity, gain, strength, weighted)`, `src.pingPong(octaves)` | within 1e-6 (measured ≤ 5.8e-7 at strength 2.5) |
| `DomainWarp(...)`, single/progressive/independent | `g.gradientWarp(...)`, `src.gradientWarp(type, amp, freq).withFractal(...)` | bit-identical with `DomainWarp(Vector2d/Vector3d)` |
| Any complete configuration | `g.fastNoiseLite(NoiseSettings)` (`SettingsSourceNode`) | bit-identical with `getNoiseWithSeed`, 2D/3D/4D |
| `WaveletNoiseGen` | `g.wavelet(tileSeed[, tileSize])` | bit-identical with `sample2D/3D` at `seed == tileSeed` inside the first tile |
| `SparseConvolutionNoise` | `g.sparseConvolution([density, kernelRadius])` | bit-identical with `new SparseConvolutionNoise(seed, ...)` |

**Why fractals agree within 1e-6 rather than bit for bit.** The graph's fractal nodes accumulate octaves in `double`, while the facade accumulates them in `float`. The facade also scales coordinates by `lacunarity^i` once per octave, where the graph multiplies repeatedly. The difference is float rounding of the octave sums. Ping-pong multiplies the rounding of `(n + 1) * strength` by the strength, so its bound is about `2.3e-7 × strength`. For bit-exact fractals, use `g.fastNoiseLite(settings)`.

`FBmNode`'s weighted strength defaults to 0, and `SimplexSourceNode`'s rotation defaults to `None`, the standard OpenSimplex2 rotation, so existing graphs produce identical output.

```java
NoiseGraph g = NoiseGraph.create(1337);

// Ping-pong terraces over smooth simplex, with an XY-improved 3D rotation.
NoiseNode marble = g.pingPong(g.simplex(RotationType3D.ImproveXYPlanes).frequency(0.01),
        4, 2.0, 0.5, 2.5, 0.3);

// FastNoiseLite's progressive gradient warp in front of any node.
NoiseNode warped = marble.gradientWarp(DomainWarpType.OpenSimplex2, 30f, 0.005f)
        .withFractal(GradientWarpNode.Mode.Progressive, 3, 2f, 0.5f);

// A complete facade configuration as one graph source.
NoiseNode fnl = g.fastNoiseLite(NoiseSettings.from(existingFastNoiseLite));

// Extension generators.
NoiseNode bandLimited = g.wavelet(42).frequency(0.5);
NoiseNode sparse = g.sparseConvolution(0.3f, 2.0f);
```

### Seeds and Allocation

- `GradientWarpNode` uses the evaluation seed as the warp seed, so one graph seed drives the warp and its source, as with a single `FastNoiseLite`. It keeps private, never-mutated `FastNoiseLite` instances in a 16-slot per-seed cache and uses a per-thread scratch vector, so steady-state evaluation does not allocate. A cache miss allocates one facade.
- `SparseConvolutionSourceNode` uses the evaluation seed as the generator seed, with the same 16-slot cache.
- `WaveletSourceNode` builds one tile, from `tileSeed`. Other evaluation seeds sample a hash-chosen whole-cell translation of that tile, so seeds give decorrelated but not independent fields, and fractal nodes reuse the tile at no extra cost. Coordinates are wrapped in double precision before the float lookup. The 2D tile is built in the constructor; a 3D tile needs `4 × tileSize³` bytes and is built on first 3D use.
- `SettingsSourceNode` ignores `settings.seed()` and uses the evaluation seed; to reproduce `fnl.GetNoise(x, y)`, evaluate with `fnl.GetSeed()`. Its warp settings have no effect: use a gradient warp for domain warp.

---

## Saving and Loading Graphs (JSON)

**[Extension]** `com.cognitivedynamics.noisegen.io.NoiseJson` writes a node tree as a versioned JSON document and reads it back. It needs no external libraries.

```java
NoiseGraph g = NoiseGraph.create(1337);
NoiseNode terrain = g.fbm(g.simplex().frequency(0.01), 5);

String json = NoiseJson.toJson(terrain);
NoiseNode restored = NoiseJson.parseNode(json);

// The restored graph evaluates bit-identically.
double a = terrain.evaluate2D(1337, 10.5, 20.25);
double b = restored.evaluate2D(1337, 10.5, 20.25);   // a == b

// Facade settings use the same format.
String settingsJson = NoiseJson.toJson(NoiseSettings.from(new FastNoiseLite(42)));
FastNoiseLite noise = NoiseJson.parseSettings(settingsJson).toNoise();
```

The graph above is written as:

```json
{
  "format": 1,
  "node": {
    "type": "FBm",
    "octaves": 5,
    "lacunarity": 2.0,
    "gain": 0.5,
    "weightedStrength": 0.0,
    "source": {
      "type": "Simplex",
      "smooth": false,
      "rotation": "None",
      "frequency": 0.01
    }
  }
}
```

- **Types.** Documents are versioned with `"format": 1` (`NoiseJson.FORMAT_VERSION`). Each node and transform has a readable `"type"`, assigned in an explicit registry: `NoiseJson.nodeTypes()` lists all 29 node types and `NoiseJson.transformTypes()` all 9 transforms. Lookup is by exact class.
- **Exactness.** Numbers are written in shortest round-trip form, and float fields are parsed directly as `float`, so a parsed graph evaluates bit-identically. Non-finite values are written as the strings `"NaN"`, `"Infinity"` and `"-Infinity"`; NaN payloads are not kept. Output is canonical: parse followed by serialize reproduces the text.
- **Strictness.** Every field is required, and unknown fields are rejected. Errors are `JsonFormatException`, a subclass of `IllegalArgumentException`, and carry `getPath()` (for example `$.node.source.transform.transforms[1]`) and/or `getOffset()`. Constructor validation failures are reported at the node's path.
- **Unsupported content.** Custom `NoiseNode` implementations, subclasses of built-in nodes or transforms, and lambda transforms have no portable form; writing them throws `UnsupportedOperationException`.
- **Shared subgraphs.** A node used in several places is written once per use and read back as separate, equivalent nodes.

```java
try {
    NoiseNode loaded = NoiseJson.parseNode(json);
} catch (JsonFormatException e) {
    System.err.println("Bad graph at " + e.getPath() + ": " + e.getMessage());
}
```

---

## Complete Examples

### Basic Terrain

```java
NoiseGraph g = NoiseGraph.create(1337);

NoiseNode terrain = g.fbm(g.simplex().frequency(0.01), 5)
    .clamp(-1, 1);

double height = terrain.evaluate2D(g.getSeed(), x, y);
```

### Layered Terrain with Domain Warp

```java
NoiseGraph g = NoiseGraph.create(1337);

// Base continental shapes
NoiseNode continental = g.fbm(g.simplex().frequency(0.002), 3)
    .warp(g.simplex().frequency(0.001), 50.0);

// Mountain ridges
NoiseNode mountains = g.ridged(g.simplex().frequency(0.008), 4)
    .multiply(0.5);

// Rolling hills
NoiseNode hills = g.fbm(g.simplex().frequency(0.02), 3)
    .multiply(0.3);

// Fine detail
NoiseNode detail = g.fbm(g.simplex().frequency(0.1), 2)
    .multiply(0.1);

// Combine all layers
NoiseNode terrain = continental
    .add(mountains)
    .add(hills)
    .add(detail)
    .clamp(-1, 1);
```

### Biome Blending

```java
NoiseGraph g = NoiseGraph.create(1337);

// Two different terrain types
NoiseNode plains = g.fbm(g.simplex().frequency(0.01), 3).multiply(0.3);
NoiseNode mountains = g.ridged(g.simplex().frequency(0.02), 5).multiply(1.5);

// Biome selector: remap to [0, 1]
NoiseNode biomeControl = g.simplex().frequency(0.001)
    .multiply(0.5)
    .add(0.5)
    .clamp(0, 1);

// Blend based on biome
NoiseNode terrain = g.blend(plains, mountains, biomeControl);
```

### Cave System (3D)

```java
NoiseGraph g = NoiseGraph.create(1337);

// Cellular caverns (Distance2Sub creates bubble-like shapes)
NoiseNode caverns = g.cellular(
        CellularDistanceFunction.EuclideanSq,
        CellularReturnType.Distance2Sub,
        0.8
    ).frequency(0.02)
     .invert()
     .add(0.3);

// Ridged tunnels
NoiseNode tunnels = g.ridged(g.simplex().frequency(0.03), 4)
    .invert()
    .add(0.5);

// Combine: either caverns OR tunnels create cave space
NoiseNode caves = caverns.min(tunnels);

// Sample: negative = cave, positive = rock
double density = caves.evaluate3D(seed, x, y, z);
boolean isCave = density < 0;
```

### Animated 4D Noise

```java
NoiseGraph g = NoiseGraph.create(1337);

NoiseNode animated = g.fbm(g.simplex4D().frequency(0.05), 4);

// Animate by varying W (time) coordinate
for (double time = 0; time < 10; time += 0.1) {
    double value = animated.evaluate4D(seed, x, y, z, time);
}

// [EXT] Perlin, value and cellular sources also evaluate in 4D
NoiseNode animatedCells = g.cellular().frequency(0.05);
double cells = animatedCells.evaluate4D(seed, x, y, z, 0.5);
```

### Heightmap Generation

```java
NoiseGraph g = NoiseGraph.create(1337);
BulkEvaluator bulk = new BulkEvaluator(g.getSeed());

NoiseNode terrain = g.fbm(g.simplex().frequency(0.01), 5);

// Generate 512x512 heightmap
double[][] heightmap = bulk.fill2D(terrain, 512, 512, 0, 0, 1.0);

// Or with explicit coordinate range
double[][] ranged = bulk.fill2DRange(terrain, 512, 512,
    -100, -100,  // min coordinates
    100, 100     // max coordinates
);
```

---

## Performance Tips

1. **Reuse nodes**: Create node graphs once, evaluate many times
2. **Use BulkEvaluator**: More efficient than individual point evaluation for grids
3. **Limit octaves**: Each octave roughly halves performance
4. **Use appropriate precision**: `fill2DFloat` for graphics APIs
5. **Cache results**: Noise evaluation is deterministic (same seed + coords = same result)

## Frequency Guidelines

| Scale | Frequency | Example Use |
|-------|-----------|-------------|
| 0.001-0.003 | Continental | Landmasses, ocean basins |
| 0.003-0.01 | Regional | Mountain ranges, biomes |
| 0.01-0.05 | Local | Hills, forests, terrain variation |
| 0.05-0.2 | Detail | Rocks, surface texture |
| 0.2-1.0 | Fine | Small-scale detail, noise texture |

## Thread Safety

- All `NoiseNode` instances are immutable and thread-safe
- `BulkEvaluator` instances are thread-safe
- Same graph can be evaluated from multiple threads simultaneously
- No synchronization needed for read-only operations
- Nodes with internal caches (`GradientWarpNode`, `SparseConvolutionSourceNode`, `SettingsSourceNode`) hold private, never-mutated generators, so they are safe to share too
- `NoiseJson` is stateless and thread-safe

Branches use the evaluation seed by default. Use `graph.simplex().withSeedOffset(100)` for a repeatable independently seeded branch. Warp displacement uses a different seed on each axis.
