# 4D for every noise type, 4D domain warp, 1D noise [EXT]

## 4D noise for every noise type

`GetNoise(x, y, z, w)` and the double overloads (`getNoiseWithSeed`, `getNoiseWithOctaves`,
`getNoiseAtFrequency` with four coordinates) now sample the configured noise type. Previously
every type silently fell back to 4D simplex noise. All fractal types (FBm, Ridged, PingPong,
Billow, HybridMulti) work in 4D for every noise type.

```java
FastNoiseLite noise = new FastNoiseLite(1337);
noise.SetNoiseType(FastNoiseLite.NoiseType.Cellular);
noise.SetFractalType(FastNoiseLite.FractalType.FBm);
float v = noise.GetNoise(x, y, z, time);          // 4D cellular FBm
```

| Noise type | 4D implementation | Range guarantee |
|---|---|---|
| OpenSimplex2, OpenSimplex2S | Both use `Simplex4DNoiseGen` (output unchanged, bit for bit) | [-1, 1] |
| Perlin | Quadrilinear quintic blend of 16 corner gradients (`NoiseGradients.gradient4D`), scale 0.6507949 | [-1, 1] for any seed |
| Value | Quadrilinear Hermite blend of 16 lattice values | [-1, 1] |
| ValueCubic | Tensor-product cubic blend of 4^4 values, scale 1/1.5^4 | [-1, 1] |
| Cellular | 3x3x3x3 search, every distance function and return type, jitter 0.25 x modifier | [-1, 1] |

Normalisation follows upstream's method. The Perlin scale is the reciprocal of the largest blend
any gradient assignment can produce. Hill climbing that bound reproduces upstream's 2D
(1.4247691) and 3D (0.9649214) constants exactly, and gives 1/1.5365823 in 4D. Most samples are
well inside the guaranteed range: in 1e6 samples plus hill climbing, Perlin reached ±0.77 and
ValueCubic ±0.41.

Cellular 4D details:
- With `|jitterModifier| <= 1` the 81-cell search provably finds the true nearest and
  second-nearest feature points for every distance function. Larger jitter (Manhattan from
  0.30) misses points, as measured against a 625-cell brute-force search.
- The 4D distance returns are scaled by `2 / F2max`, a rigorous bound on the second-nearest
  distance: `1+j` (Euclidean), `(1+j)^2` (EuclideanSq), `2+2j` (Manhattan) or `3+4j+j^2`
  (Hybrid), where j is the jitter. Every return type therefore stays within [-1, 1].
  The 2D and 3D cellular outputs keep upstream's unscaled distances. For Hybrid they exceed 1,
  up to about 3 in 2D.
- Jitter vectors come from `NoiseUtils.randomVector4D`. A table index is taken from the mixed
  hash, so the jitter does not repeat every 1024 cells as it does in upstream's 2D/3D.

## 4D domain warp

New `Vector4` (float) and `Vector4d` (double) classes, and `DomainWarp(Vector4)` /
`DomainWarp(Vector4d)` on the facade. All three modes (single, `DomainWarpProgressive`,
`DomainWarpIndependent`) and all three `DomainWarpType`s are supported. Frequency, amplitude,
octaves, gain and lacunarity behave as in 2D/3D. The rotation type does not apply in 4D.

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
| OpenSimplex2 | 4D simplex lattice of `Simplex4DNoiseGen`. Each vertex contributes `(0.5-r^2)^4 * (gradient . offset) * unit output vector` | 62.777706 = 1/0.0159292 (worst case, hill climbed) |
| OpenSimplex2Reduced | Same lattice, each vertex contributes `(0.5-r^2)^4 * unit output vector` | 16 = 1/0.0625 (reached at a vertex) |

The Euclidean length of every 4D displacement is at most the warp amplitude (2D/3D semantics:
`amp * fractalBounding` per octave). The 4D random-vector table is built from symmetry orbits,
so its mean is zero and its second moments are isotropic, and the four axes are warped
equally. Measured spreads were equal to 3 digits; a table of independent random vectors
differed by 15%.

## 1D noise

```java
float a = noise.GetNoise(x);                       // == noise.GetNoise(x, 0)
float b = noise.getNoiseWithSeed(seed, x);         // == getNoiseWithSeed(seed, x, 0)
float c = noise.getNoiseWithOctaves(octaves, x);   // == getNoiseWithOctaves(octaves, x, 0)
float d = noise.getNoiseAtFrequency(seed, f, x);   // == getNoiseAtFrequency(seed, f, x, 0)
```

1D noise is the configured 2D field along the x-axis. It supports every noise type, every
fractal type and every setting, and applies the same range checks. The x-axis is not degenerate:
- **Lattice types.** The axis runs along a lattice row. Value and ValueCubic become true 1D
  value noise, with ValueCubic's y blend reducing exactly to the row. Perlin becomes 1D gradient
  noise whose slopes are the gradients' x components, none of them zero. Cellular measures
  distances to the feature points of three rows of cells.
- **Simplex types.** After the skew the axis has an irrational slope relative to the
  triangular lattice. It meets only one vertex and never repeats.
- **Fractals.** Octaves scale y as well as x. Because y is 0, every octave samples the same
  kind of line, whereas a line at any other y would cross the lattice in a different place in
  each octave.

The 1D output stays within the 2D field's range. Perlin (at most 0.706) and ValueCubic (at most
0.667) use less of it, because their scales cover the 2D worst case. Cellular Hybrid inherits
upstream's 2D range, which exceeds 1.

## Other new public API

- `NoiseUtils.Hash(seed, x, y, z, w)`, `NoiseUtils.ValCoord(seed, x, y, z, w)` and
  `NoiseUtils.GradCoord(seed, x, y, z, w, xd, yd, zd, wd)`: upstream-style 4D lattice helpers.
- `NoiseUtils.mixHash(int)`: the MurmurHash3 finalizer.
- `NoiseUtils.randomVector4D(int)`: 256 unit 4D vectors, indexed like `randomVector3D`.
- `PerlinNoiseGen`, `ValueNoiseGen` and `CellularNoiseGen` now implement `single4D` (float and
  double) and return `true` from `supports4D()`. Graph source nodes inherit this
  automatically through `SourceNode.supports4D()`.
- `DomainWarpProcessor.domainWarpSingle`, `domainWarpFractalProgressive` and
  `domainWarpFractalIndependent`, each with `Vector4` and `Vector4d` overloads.
