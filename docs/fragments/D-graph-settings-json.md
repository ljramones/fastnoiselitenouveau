# Graph parity, `NoiseSettings` and JSON (workstream D)

All APIs here are extensions to upstream FastNoiseLite and are marked `[EXT]` in the javadoc.

## Graph parity with `FastNoiseLite`

Each facade feature now has a graph equivalent.

| Facade setting | Graph form | Agreement with the facade |
|---|---|---|
| `NoiseType` OpenSimplex2/2S + `RotationType3D` | `g.simplex(RotationType3D.ImproveXYPlanes)`, `simplexNode.rotation(r)` | bit-identical |
| `FractalType.FBm` + weighted strength | `g.fbm(src, octaves, lacunarity, gain, weightedStrength)`, `fbm.withWeightedStrength(w)` | within 1e-6 (measured ≤ 1.6e-7) |
| `FractalType.PingPong` | `g.pingPong(src, octaves, lacunarity, gain, strength, weighted)`, `src.pingPong(octaves)` | within 1e-6 (measured ≤ 5.8e-7 at strength 2.5) |
| `DomainWarp(...)`, single/progressive/independent | `g.gradientWarp(...)`, `src.gradientWarp(type, amp, freq).withFractal(...)` | bit-identical with `DomainWarp(Vector2d/Vector3d)` |
| Any complete configuration | `g.fastNoiseLite(NoiseSettings)` (`SettingsSourceNode`) | bit-identical with `getNoiseWithSeed`, 2D/3D/4D |
| `WaveletNoiseGen` | `g.wavelet(tileSeed[, tileSize])` | bit-identical with `sample2D/3D` at `seed == tileSeed` inside the first tile |
| `SparseConvolutionNoise` | `g.sparseConvolution([density, kernelRadius])` | bit-identical with `new SparseConvolutionNoise(seed, ...)` |

**Why fractals are within 1e-6 rather than bit-identical.** The graph's fractal nodes accumulate
octaves in `double`, while the facade accumulates them in `float`. The facade also scales
coordinates by `lacunarity^i` once per octave, where the graph multiplies repeatedly. The
difference is float rounding of the octave sums. Ping-pong multiplies the rounding of
`(n + 1) * strength` by the strength, so its bound is about `2.3e-7 × strength`. For bit-exact
fractals, use `SettingsSourceNode`.

`FBmNode`'s weighted strength defaults to 0, and `SimplexSourceNode`'s rotation defaults to
`None`, the standard OpenSimplex2 rotation. Existing graphs produce identical output.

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

### Seeds and allocation

- `GradientWarpNode` uses the evaluation seed as the warp seed. It keeps private, never-mutated
  `FastNoiseLite` instances in a 16-slot per-seed cache and a per-thread scratch vector, so
  steady-state evaluation does not allocate. A cache miss allocates one facade. Like upstream,
  every mode scales the amplitude by the fractal bounding: with the defaults (3 octaves,
  gain 0.5), a single warp moves a point by at most `amplitude / 1.75`. 4D is not supported.
- `SparseConvolutionSourceNode` uses the evaluation seed as the generator seed, with the same
  16-slot cache.
- `WaveletSourceNode` builds one tile, from `tileSeed`. Other evaluation seeds sample a
  hash-chosen whole-cell translation of that tile. Coordinates are wrapped in double precision
  before the float lookup. A 3D tile needs `4 × tileSize³` bytes and is built on first 3D use.
- `SettingsSourceNode` ignores `settings.seed()` and uses the evaluation seed. Its warp settings
  have no effect.

## `NoiseSettings`

`NoiseSettings` is an immutable record of all 15 facade settings. Validation matches the facade:
frequency, lacunarity and gain must be finite, octaves must be at least 1, and enum components
must be non-null.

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

## JSON (`com.cognitivedynamics.noisegen.io`)

```java
String json = NoiseJson.toJson(node);          // or NoiseJson.toJson(settings)
NoiseNode restored = NoiseJson.parseNode(json); // evaluates bit-identically
NoiseSettings s = NoiseJson.parseSettings(NoiseJson.toJson(terrain));
```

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

- **Types.** Documents are versioned with `"format": 1`. Each node and transform has a
  readable `"type"`, assigned in an explicit registry (`NoiseJson.nodeTypes()`,
  `NoiseJson.transformTypes()`). The registry covers all 29 node types and 9 transforms.
  Lookup is by exact class.
- **Exactness.** Numbers are written in shortest round-trip form, and float fields are parsed
  directly as `float`. Non-finite values are written as the strings `"NaN"`, `"Infinity"` and
  `"-Infinity"`. NaN payloads are not kept. Output is canonical: parse followed by serialize
  reproduces the text.
- **Strictness.** Every field is required, and unknown fields are rejected. Errors are
  `JsonFormatException`, a subclass of `IllegalArgumentException`, and carry `getPath()` (for
  example `$.node.source.transform.transforms[1]`) and/or `getOffset()`. Constructor
  validation failures are reported at the node's path.
- **Unsupported content.** Custom `NoiseNode` implementations, subclasses of built-in
  nodes or transforms, and lambda transforms throw `UnsupportedOperationException`.
- **Shared subgraphs.** A node used in several places is written once per use and read back
  as separate, equivalent nodes.
