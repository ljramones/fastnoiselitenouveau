# Output Compatibility and Stability Policy

Procedural worlds are usually saved as a seed and a few settings, not as data. That only works if
the library returns exactly the same numbers every time the world is regenerated, on every
machine, for as long as the save exists. This document states what FastNoiseLite Nouveau
guarantees about its outputs, how that is enforced, and what you should store.

## The guarantee

> Given the same **settings**, **seed**, **coordinates** and
> **`NoiseVersion.ALGORITHM_VERSION`**, every public sampling API returns **bit-identical**
> output on any platform running JDK 25 or newer.

"Bit-identical" means equal `Float.floatToRawIntBits` (or `Double.doubleToRawLongBits`), not
"equal within a tolerance". "Any platform" covers operating system, CPU architecture (x86-64,
AArch64, ...), JVM vendor, and JIT tier (interpreted, C1, C2, Graal).

The guarantee covers every value-producing public API, including:

- `FastNoiseLite` sampling in 2D, 3D and 4D (`GetNoise`, `getNoiseWithSeed`,
  `getNoiseWithOctaves`, `getNoiseAtFrequency`) for every noise type, fractal type, rotation
  type and cellular setting;
- domain warp through `Vector2`/`Vector3` and `Vector2d`/`Vector3d`;
- the spatial utilities (`ChunkedNoise`, `DoublePrecisionNoise`, `HierarchicalNoise`,
  `LODNoise`, `SparseConvolutionNoise`, `TiledNoise`, `TurbulenceNoise`), including the integer
  values they derive such as chunk seeds and octave counts;
- all transforms, `WaveletNoiseGen`, node-graph evaluation and `NoiseDerivatives`;
- the seed utilities in `NoiseSeeds`.

Any other evaluation path that runs on the JVM, such as a bulk or vectorized sampler, must return
the same bits as the scalar API it accelerates, and is covered by the same guarantee.

### How it is achieved

- Java `float` and `double` arithmetic is strict IEEE 754 on every JVM since JDK 17 (JEP 306),
  so `+ - * /`, casts, `Math.sqrt`, `Math.fma`, `Math.abs`, `Math.floor`, `Math.min`/`max`,
  `Math.clamp` and `Math.copySign` are exactly reproducible.
- `java.lang.Math`'s transcendental functions (`sin`, `cos`, `tan`, `atan2`, `exp`, `log`,
  `pow`, ...) are allowed to use platform intrinsics and can differ by one ulp between CPUs and
  even between JIT tiers on one machine. The library uses `StrictMath` for all of these, and
  `StrictMathGuardTest` fails the build if a `Math.` transcendental (or `Math.random`) appears
  anywhere in the library sources.
- Pseudo-randomness is always seeded and uses fully specified algorithms (integer hashes, or
  `java.util.Random` whose sequence is defined by its specification). No wall-clock time,
  unseeded randomness, identity hash codes or hash-order iteration reaches an output.

On the machine used to introduce `StrictMath` (AArch64, JDK 25.0.4), `Math.sin` and `Math.cos`
differed from `StrictMath` for about 13% of arguments. Those one-ulp differences in the torus
coordinates of `TiledNoise` did not change any `float` result tested, but the risk was real and
platform-dependent. `log`, `exp`, `pow` and `atan2` matched on that machine.

## What is not guaranteed

- **Equality with upstream FastNoiseLite.** The classic API matches Auburn's FastNoiseLite
  closely but not bit for bit: this library evaluates lattice coordinates in double precision and
  corrects some upstream edge cases. `UpstreamReferenceTest` checks agreement against recorded
  upstream v1.1.1 values within a tolerance of 5e-6. Treat upstream compatibility as approximate.
- **Non-JVM ports.** Shader or native ports of the algorithms follow the same math but are not
  covered: GPU transcendental functions, fused multiply-add contraction and denormal handling vary
  by vendor and driver.
- **JDKs older than 25**, which this library does not support.
- **Text and metadata** such as `toString()`, `getDescription()` and exception messages.
- **Performance characteristics**, and anything not produced by a sampling API.
- **Behaviour on invalid input.** Inputs that are currently rejected with
  `IllegalArgumentException` (non-finite coordinates, out-of-range settings, ...) may be accepted
  in a later release, and the exception messages may change.
- **Data races.** Results are only defined when an instance is not reconfigured concurrently with
  sampling.

## When output may change

Seeded output changes **only together with an increase of `NoiseVersion.ALGORITHM_VERSION`**.

- A **patch release** (x.y.Z) never changes any seeded output and never changes
  `ALGORITHM_VERSION`. Bugs whose fix would alter output wait for the next minor or major
  release.
- A **minor or major release** may change outputs, for example to fix a defect or improve
  quality. When it does, `ALGORITHM_VERSION` increases by one and the release notes list the
  APIs whose output changed.
- Adding new API, new settings or new noise types does not change the version, as long as every
  existing output is unchanged.

`ALGORITHM_VERSION` is a single number for the whole library, deliberately coarse: it tells you
*whether* anything you might have used has changed, not *what*.

## How golden fixtures enforce this

`GoldenOutputTest` pins more than 30,000 exact outputs, compared by raw bits:

| Fixture (`noisegen-lib/src/test/resources/golden/`) | Covers |
| --- | --- |
| `noise.csv`, `noise-params.csv` | every noise type under every fractal type, 2D and 3D, default and non-default fractal parameters, per-call octaves and frequency |
| `cellular.csv` | every cellular distance function and return type, two jitter values |
| `rotation.csv` | every 3D rotation type for every noise type |
| `noise4d.csv`, `noise1d.csv` | every noise type under every sampling fractal type, in 4D and in 1D |
| `warp.csv` | every domain warp type and mode, 2D, 3D and 4D, float and double vectors |
| `spatial.csv` | every spatial utility class, including chunk seeds and LOD octave counts |
| `transforms.csv` | every transform, including seeded dithering |
| `wavelet.csv`, `graph.csv`, `derivatives.csv`, `seeds.csv` | wavelet noise, a representative set of graph nodes, derivative values and gradients (analytic and numerical), `NoiseSeeds` |

Samples are taken at three seeds and at coordinates near zero, around 1e4 and around 1e9
(and up to 1e15 for `DoublePrecisionNoise`), where precision bugs show up.

The cases are defined once, in `GoldenCases`. The test and the generator both run that class, so
they cannot drift apart. `versions.csv` records a SHA-256 digest of all fixture rows for each
`ALGORITHM_VERSION`, and the test checks that the current version's digest matches the
fixtures. A change to any pinned output therefore fails the build until both of these happen:

1. `NoiseVersion.ALGORITHM_VERSION` is increased, and
2. the fixtures are regenerated:

   ```bash
   mvn -B -pl noisegen-lib test-compile
   java -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
       com.cognitivedynamics.noisegen.golden.GoldenOutputGenerator
   ```

The generator refuses to overwrite outputs recorded for the current version, so the second step
cannot be done without the first. Its `--force` flag exists only for iterating on a version that
has not been released yet. Never replace the exact comparison with a tolerance.

## Version history

| `ALGORITHM_VERSION` | Release | Output changes |
| --- | --- | --- |
| 1 | 1.3.0 development baseline | First pinned output. |
| 2 | 1.3.0 | 4D sampling of Perlin, Value, ValueCubic and Cellular now uses each type's own 4D algorithm instead of 4D simplex, including fractal 4D. `NoiseDerivatives` values on the analytic OpenSimplex2 2D path now equal `GetNoise` exactly, where they previously differed by up to about 2e-6. New output (1D noise, 4D domain warp, derivative gradients) is pinned from this version on. |

## What to persist

Store the version with the seed and settings, and check it when loading:

```java
// Saving
save.putLong("worldSeed", worldSeed);
save.putInt("noiseAlgorithmVersion", NoiseVersion.ALGORITHM_VERSION);
save.putString("noiseSettings", settingsJson);

// Loading
int stored = save.getInt("noiseAlgorithmVersion");
if (stored != NoiseVersion.ALGORITHM_VERSION) {
    // Regenerating from the seed would not reproduce what the player saw.
}
```

If the versions differ, you can:

- keep using persisted generated data (chunks, heightmaps) and generate only new areas, accepting
  a possible seam at the boundary;
- pin the library release that matches the stored version for that save;
- or migrate, regenerating everything under the new version.

Use `NoiseSeeds` to turn a 64-bit world seed into the library's 32-bit seeds
(`NoiseSeeds.fromLong`, `NoiseSeeds.derive`). Its values are covered by this policy too, so
derived seeds are as stable as the noise itself.

`ALGORITHM_VERSION` is initialized at class-load time rather than declared as a compile-time
constant, so your compiled code always reads the version of the library jar that is actually on
the runtime classpath.
