# FastNoiseLite Nouveau 1.2.1 — Strict Review

Date: 2026-12-02
Reviewed revision: `d14f3c6` (main)
Toolchain: JDK 25.0.4, Maven; `mvn verify` on `noisegen-lib` passes (726 tests, 0 failures)

## Verdict

**Not ready for a 1.x Maven Central release.**

The faithful ports of the original FastNoiseLite are good. OpenSimplex2/2S, Perlin, Value/ValueCubic, Cellular, the fractals and domain warp match Auburn's upstream `FastNoiseLite.java` v1.1.1 line by line. A reviewer built that upstream file and compared outputs directly.

Most of the extensions the library advertises, though, are broken or don't do what the docs say. The test suite can't tell, because it can't detect even a generator replaced by a sine wave.

### Method

- The review covered every line of `noisegen-lib`, the build files, the tests and the docs, plus a scan of `preview-tool` and `samples`.
- Each reported bug was demonstrated with a small runnable probe program, not inferred from reading the code.
- Items marked ✔ were independently re-run a second time during consolidation.
- No repo files were modified during the review.

---

## Blockers

### 1. ✔ The tests can't detect a broken algorithm

- In a copy of the repo, `PerlinNoiseGen.single2D/single3D` were replaced with `0.6·sin(πx)·cos(1.3y+seed)`. **All 726 tests still passed.**
- In a second mutation, the gradient hash shift was changed from `>> 15` to `>> 13` (`NoiseUtils.java:159,170`). Only 3 tests failed, and those by coordinate luck.
- No test pins output values to upstream or to this library's own past outputs. Most generator tests check only:
  - not NaN
  - within ±1.5
  - deterministic
  - different seeds differ
- Several bugs below survived for this reason.

### 2. ✔ `ChunkedNoise` has visible seams at every chunk edge

**Where:** `spatial/ChunkedNoise.java:89-100`, and the 3D/4D versions at 111-146.

Each chunk is sampled with its own mixed seed and chunk-local coordinates, so the field is discontinuous at every boundary.

| Location | Step | Chunked jump | Unchunked jump |
|---|---|---|---|
| Chunk edge, x = 999.999 → 1000.0 | 0.001 | 0.342 | 0.000015 |
| Origin, x = −0.001 → 0.0 | 0.001 | 0.193 | 0.000009 |
| Largest of 1000 seams | 0.001 | 1.41 | 1.2e-4 (same step mid-chunk) |

- The README promises "seamless galaxy-scale exploration".
- The base generators already keep double precision, so chunking adds nothing but seams.
- Folding 64-bit chunk indices to 32 bits (`ChunkedNoise.java:280-291`) also causes collisions. Chunk 2³² and chunk −1640531527 get the same seed and identical content.

### 3. ✔ `WaveletNoiseGen` is not band-limited; it boosts low frequencies

**Where:** `generators/WaveletNoiseGen.java:51-53`, `369`, `384` (upsample) and `264-266`, `306-308` (the subtraction).

- The upsample taps `{0.5, 1, 0.5}` have a gain of 2 per axis.
- The same taps are applied to even and odd output samples.
- As a result, `tile − up(down(tile))` ≈ `R − 4·lowpass(R)` in 2D (and `R − 8·lowpass` in 3D). That flips and amplifies the low band instead of removing it.

Radially binned DFT of the 2D tile (N = 64, 8 seeds), relative to flat white noise:

| Band (fraction of Nyquist) | Relative power |
|---|---|
| DC | 3.16 |
| 0.00–0.25 | 2.94 |
| 0.25–0.50 | 0.51 |
| 0.50–0.75 | 0.92 |
| 0.75–1.00 | 1.03 |

Real wavelet noise (Cook & DeRose) would be near 0 in the low bands.

### 4. ✔ 3D `TiledNoise` isn't real 3D noise

**Where:** `spatial/TiledNoise.java:121-143`.

- It returns `(f(x,y) + g(y,z)) / 2`, so X and Z never interact.
- The X–Z cross term `[F(x1,y,z1)−F(x2,y,z1)] − [F(x1,y,z2)−F(x2,y,z2)]` reaches at most 5.96e-8, against 1.17 for genuine 3D noise.
- Every XZ slice is therefore a sum of two 1D profiles, which looks streaky or plaid.
- Averaging two samples also halves the contrast.

### 5. ✔ Public mutable gradient tables

**Where:** `NoiseGradients.java:36, 71, 106, 125, 165`.

- `Gradients2D`, `RandVecs2D`, `Gradients3D`, `RandVecs3D` and `Gradients4D` are `public static final float[]`. Upstream keeps them private.
- `Arrays.fill(NoiseGradients.Gradients2D, 0)` makes every subsequent noise instance in the JVM return 0.
- Any dependency can silently corrupt noise globally.

### 6. ✔ Graph fractals use the signed gain for bounding

**Where:** `graph/nodes/fractal/FractalNode.java:64-72`.

- `NoiseConfig` (like upstream) bounds with `|gain|`; `FractalNode` uses the signed `gain`.
- With gain = −0.5 and 2 octaves, graph output is 3× FastNoiseLite's (2.887 vs 0.962).
- With gain = −1 and an even octave count, the bounding is 1/0, so every sample is Infinity or NaN.
- This affects FBm, Ridged, Billow and HybridMulti nodes in 2D, 3D and 4D.

### 7. ✔ No stable JPMS module name

- There is no `module-info.java` and no `Automatic-Module-Name` manifest entry. The module name is derived from the jar filename.
- DynamisVFX already depends on that name: `dynamisvfx-core/src/main/java/module-info.java:4` has `requires fastnoiselitenouveau;`.
- Renaming, shading or classifying the jar breaks that.
- The name isn't reverse-DNS.
- All 14 packages, internals included, are exported.

### 8. ✔ A release deploy would include the demo modules

**Where:** `pom.xml:16-20` together with `pom.xml:131-140`.

- `central-publishing-maven-plugin` publishes every module in the build.
- `preview-tool` and `samples` attach no sources or javadoc jars, and neither skips deploy.
- `mvn -Prelease deploy` should therefore be rejected by Central validation (not run here). If it got through, two JavaFX demo apps would be published.
- Both demos pin an early-access JavaFX (`25-ea+5`).

### 9. "100% backward compatible" is false

- ✔ **Enum ordinals shifted.** `FastNoiseLite.FractalType` inserts `Billow` and `HybridMulti` before the domain-warp values:
  - `DomainWarpProgressive` moved from ordinal 4 to 6.
  - `DomainWarpIndependent` moved from 5 to 7.
  - Persisted ordinals now decode to the wrong type.
  - The "backward compatibility" test (`FastNoiseLiteTest.java:469-484`) only checks ordinals 0–3.
- **`Vector2` and `Vector3` are top-level.** Upstream's nested `FastNoiseLite.Vector2` no longer compiles.
- **Numeric drift.** Coordinates are now scaled in double (`x·lacunarity^i`) instead of upstream's iterative float `x *= lac`:
  - FBm, Ridged and PingPong differ from upstream by up to 5.3e-4.
  - Cellular CellValue PingPong 3D differs by 0.016, because a cell boundary flips.
  - Plain `GetNoise` matches within 1e-4 but isn't bit-identical.
- **Semver.** The README admits 1.2.1 changes seeded outputs relative to 1.2.0, which semver doesn't allow in a patch release. DynamisVFX is pinned to 1.2.0.

---

## Medium

| # | Area | Location | Finding |
|---|---|---|---|
| M1 | LOD popping | `spatial/LODNoise.java:94-96, 188-200` | The octave count changes in hard integer steps with no blending, and FBm renormalises at each step, so the lower octaves rescale too. Moving distance by 0.01 across a threshold changes the value by 0.006 (8→7 octaves), 0.115 (4→3) and 0.599 (2→1). `calculateOctavesByScale(0.99)` already drops an octave. |
| M2 | Order-dependent dithering | `transforms/QuantizeTransform.java:31, 91-92, 162-166` | With dithering on, `apply()` advances a shared LCG field. Calling `apply(0.28)` repeatedly gives 0.143, 0.429, 0.429, …. Rendering 200k values on 4 threads instead of 1 changes 43,590 of them. |
| M3 | Graph immutability broken | `graph/nodes/modifier/TransformNode.java:24-29` | The node stores the caller's mutable `ChainedTransform`. Adding to the chain afterwards changes the same node's output from 0.913 to −0.913. Doing it during evaluation throws `ConcurrentModificationException`. |
| M4 | Warp axis correlation | `graph/nodes/warp/DomainWarpNode.java:76, 85-86, 99-101` | The X and Y displacements are separated by a fixed +100 offset in input units. Correlation between them is 0.945 at frequency 0.0005 and 0.783 at 0.001 (the frequency used in `NODE_GRAPH_API.md:348`), so warps skew diagonally. |
| M5 | Warp at large coordinates | `warp/DomainWarpProcessor.java:325-354, 415-423` | The precision fixes never reached domain warp. Past about 2³¹, BasicGrid displacement becomes about 1e27, and OpenSimplex2 / OpenSimplex2Reduced displacement becomes exactly 0. `GetNoise` at the same coordinates is fine. |
| M6 | 4D simplex discontinuities | `generators/Simplex4DNoiseGen.java:177-209`, `derivatives/SimplexDerivatives.java:217-277` | The kernel radius of 0.6 reaches past the simplex, so values step by about 0.003–0.005 at simplex boundaries. The fix is a radius of 0.5 or less with rescaling. The class javadoc promises "smoothly animated". The OpenSimplex2 3D path has the same flaw, inherited from upstream. |
| M7 | Wavelet seeds and memory | `generators/WaveletNoiseGen.java:75, 82-83, 228-231, 287` | Seeds only shift the same tile: 256 distinct seeds at the default size, and `seed 5 == seed 261`. Every instance builds the `size³` 3D tile: tile size 256 takes about 65 MB and 900 ms, and 2048 runs out of memory with a 2 GB heap. Tile size 0 or `MIN_VALUE` throws AIOOBE, and 1 divides by zero. |
| M8 | Public `SimplexDerivatives` | `derivatives/SimplexDerivatives.java:43, 153-158, 297` | It computes a different noise from the library's. `evaluate2D` scales by 70 instead of 99.8368, so output is 0.7× the library's. `evaluate3D` is classic simplex, not OpenSimplex2, and its `int` floor returns exactly 0 beyond about 1e9. The internal path used by `NoiseDerivatives` is correct. |
| M9 | TBN not orthonormal | `derivatives/NoiseDerivatives.java:262-296` | Tangent and bitangent are normalised separately but never made perpendicular. With `heightScale` 20, T·B = 0.963. |
| M10 | Sparse convolution range | `spatial/SparseConvolutionNoise.java:188, 210, 259-275` | The output scale is fixed regardless of density and radius, so values reach ±2.1 to ±2.9. The per-cell count is capped at 10, so densities above about 5 saturate. A negative density silently gives a zero field. |
| M11 | Double frequency scaling | `spatial/HierarchicalNoise.java`, `spatial/TurbulenceNoise.java` | Coordinates are multiplied by the class's own frequency and then again by the base frequency. `getFrequency(0)` reports 0.01, but the effective value is 1e-4. |
| M12 | 2D tiling drift | `spatial/TiledNoise.java:161-162` | The angle is computed in float without first reducing x by the tile period. With W = 256, the mismatch at the tile seam is 0.011 at 10⁴ tiles and 0.118 at 10⁵, larger than one pixel step (0.096). A tile size of 0 gives NaN. |
| M13 | Docs don't compile | various | See the table below. |
| M14 | Test hygiene | `src/test` | `FastNoiseLiteTest.java:541` `high > low*0.5f \|\| low > high*0.5f` is always true for positive values. "Bounded −1..1" tests assert ±1.5 (`FastNoiseLiteTest.java:57,67` and the generator tests). `Float.MIN_VALUE` is used as negative infinity in `FastNoiseLiteTest.java:548`, `PerlinNoiseGenTest.java:298`, `Simplex4DNoiseGenTest.java:280` and `FluentApiTest.java:162`. `ThreadSafetyTest.java:86-99, 186-202` lets worker exceptions go unnoticed. No test covers concurrent `FastNoiseLite` use, which the docs claim is thread-safe. |

### Doc snippets that don't compile

| Doc location | Snippet | Actual API |
|---|---|---|
| `COMPLETE_API_REFERENCE.md:284` | `new RidgeTransform(0.5f)` | `()`, `(boolean)`, `(boolean, float)` |
| `COMPLETE_API_REFERENCE.md:309` | `new TerraceTransform(new float[]{…})` | `(int…)` |
| `COMPLETE_API_REFERENCE.md:400` | `TiledNoise.GRAYSCALE_GRADIENT` | `GRAYSCALE`, `GRAYSCALE_INVERTED` |
| `NODE_GRAPH_API.md:217, 226` | `new PowerTransform(2.0)` | `(float)`; javac reports a lossy-conversion error |
| Any upstream code | `new FastNoiseLite.Vector2(..)` | top-level `Vector2` |

### Other documentation drift

- `COMPLETE_API_REFERENCE.md:316` documents `TurbulenceTransform` as `value·|value|`. The code computes `|value|·scale + offset` (`TurbulenceTransform.java:49`).
- `README.md:983` and `CLAUDE.md:112` cite `src/main/Java/.../GUIDE.md`, which no longer exists.
- The root Dynamis `CLAUDE.md:9` says this library targets Java 17. All modules compile with release 25, and `README.md:193` labels the benchmarks as Java 17.
- The project `CLAUDE.md` is gitignored (`.gitignore:2`).
- The `FractalProcessor` class javadoc lists only FBm, Ridged and PingPong.

---

## Low

- **Fractal octaves aren't validated** (`NoiseConfig.java:166`, `FractalProcessor.java:119-132`):
  - With `octaves ≤ 0`, HybridMulti still returns raw noise (0.92), while FBm, Ridged, PingPong and Billow return 0.
  - `SparseConvolutionNoise.getFBm` and `TurbulenceNoise.perlinTurbulence` / `curlFBm*` divide 0/0 and return NaN.
- **Other parameters aren't validated:**
  - `SetFrequency(NaN)`, and NaN or infinite lacunarity/gain in `FractalNode`.
  - `ClampNode` with `min = NaN`.
  - `RangeTransform` with `inputMin == inputMax` gives NaN.
  - `PowerTransform` with input below −1 gives NaN; the "preserve sign" comment isn't implemented.
  - `QuantizeTransform`: a NaN input becomes 1.0, unsorted steps are accepted, and `exponential(8, −1)` produces Infinity.
  - `TerraceTransform`: inverted mode ignores smoothness and jumps a full level at step boundaries, `smooth()` still jumps 0.25, and a NaN input becomes −0.714.
  - `HierarchicalNoise`: a negative `nodeLevel` throws AIOOBE, `maxDetailLevel = MAX_VALUE` overflows, and `persistence = −1` gives −Infinity.
- **Extreme coordinates:** at |coord·freq| ≥ 2⁶³, `roundLattice` / `(long) Math.floor` (`NoiseUtils.java:86`) saturate. The result is NaN, ±Infinity or about 5.9e33, despite the "[−1, 1]" javadoc. `NoiseUtils.floorCell` throws in the same situation, so the two are inconsistent.
- **Wavelet range:** Catmull-Rom overshoot takes output to 1.064, outside the documented [−1, 1].
- **`BulkEvaluator` overflow** (`graph/util/BulkEvaluator.java:105, 165`): `width·height` isn't checked. `fill2DFlat(65536, 65537)` fails late with AIOOBE, and `fill3DFlat(2048, 2048, 1024)` allocates `double[0]`.
- **Allocation on every call:** each fractal `GetNoise` allocates a `FractalProcessor` plus a capturing lambda (`FastNoiseLite.java:330, 393, 435`). That conflicts with the engine's zero-allocation hot-path rule.
- **Needless fallback:** `usesPlainSimplex2D()` returns false for the domain-warp fractal types, so `NoiseDerivatives` falls back to finite differences unnecessarily.
- **Public API is too broad:** 84 public types become 1.x API. That includes every generator, the mutable `CellularNoiseGen` setters, `FractalProcessor`, `DomainWarpProcessor`, the mutable `NoiseConfig`, and the `NoiseUtils` hash helpers.
- **Naming and value types:** naming is mixed (`GetNoise` vs `getNoiseWithSeed`), and `Vector2`/`Vector3` lack `equals`/`hashCode`.
- **Graph seeds are shared:** every child of a combiner, blend or warp node gets the same seed, so `X.warp(simplex(0.01), 20)` is correlated with an identically configured X. No seed-offset node exists.
- **Build:**
  - `<doclint>none</doclint>` hides broken javadoc.
  - No `project.build.outputTimestamp` is set, so builds aren't reproducible on Maven 3.9.
  - Plugin versions are stale: compiler 3.12.1, surefire 3.2.5, jar 3.3.0, javadoc 3.6.3, central-publishing 0.4.0, gpg 3.1.0, JUnit 5.10.2.
  - There is no enforcer plugin.
  - `--enable-preview` is set in the demos although no preview features are used.
- **CI** has no release-profile dry run (`-Prelease -Dgpg.skip`), no javadoc lint and no JPMS consumer check.
- **Demo apps:**
  - `MountainViewApp.java:295-330`, `CaveViewApp.java:377-386` and `NebulaViewApp.java:316` generate noise on the JavaFX thread.
  - In `MultiBiomeApp.java:346`, a render exception is swallowed by the future and the spinner never stops.

---

## Verified as solid

- **Matches upstream line by line:**
  - OpenSimplex2/2S 2D and 3D.
  - Perlin, with scales 1.4247691 and 0.9649214.
  - Value and ValueCubic.
  - Cellular: jitter constants, every distance function and return type including Distance2Div, and the `RandVecs` indexing.
- **Fractal and warp maths:** FBm, Ridged, PingPong, weighted strength, `|gain|` bounding and per-octave `seed++`. Domain warp in all three modes with its amplitude constants.
- **Utilities:** the hash functions, `FastFloor`/`FastRound` and the gradient tables are identical to upstream.
- **Range:** every built-in type stays within [−1, 1] over 10⁶ samples. The one exception is Cellular with the Hybrid distance, which upstream also allows.
- **Precision:** the recent fixes hold for plain `GetNoise` up to about 1e17. `DoublePrecisionNoise` stays smooth at offsets up to 1e15.
- **Derivatives:**
  - The 2D analytic path in `NoiseDerivatives` matches `GetNoise` within 3e-6.
  - `getFBmWithGradient2D` follows the chain rule correctly.
  - Curl noise matches a finite-difference reference and is divergence-free to float precision.
- **Graph:**
  - Graph nodes match `FastNoiseLite` (≤ 1e-4) for all 6 noise types and all fractal types when gain is positive, in 2D, 3D and 4D.
  - `supports4D` is propagated consistently.
  - `BulkEvaluator` indexing is row-major with no float drift.
- **Packaging basics:** test dependencies are correctly scoped, the benchmark is excluded from surefire, and the release profile gates GPG.

---

## Recommended order of work

1. **Pin behaviour first.** Add golden-value tests against upstream v1.1.1 and against the current output before touching any algorithm.
2. **Make the gradient tables private** (blocker 5).
3. **Fix or remove the broken extensions:**
   - `ChunkedNoise`: sample the global field.
   - Wavelet filters: use Cook's `pCoeffs` with correct phase handling.
   - True 3D `TiledNoise`.
   - `|gain|` in `FractalNode`.
4. **Packaging:** add `Automatic-Module-Name` (or a real `module-info` exporting only the API packages). Set `maven.deploy.skip` / exclude the demo modules from Central publishing.
5. **Honest versioning:** replace "100% backward compatible" with an accurate statement. Restore or document the enum ordinals. Ship behaviour changes as a minor version, not a patch.
6. **Work through the Medium items.** Validation and the remaining doc fixes can be batched.
