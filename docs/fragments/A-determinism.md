## Determinism, Output Versioning and 64-bit Seeds [EXT]

The same settings, seed, coordinates and `NoiseVersion.ALGORITHM_VERSION` give **bit-identical**
output on every JDK 25+ platform: any OS, CPU or JIT tier. The library uses `StrictMath` for all
transcendental functions, and more than 21,000 exact golden outputs are checked on every build.
See [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) for the full policy.

### Persist the output version

`NoiseVersion.ALGORITHM_VERSION` increases whenever any seeded output of any public API changes.
It never changes in a patch release. Store it next to your world seed:

```java
save.putLong("worldSeed", worldSeed);
save.putInt("noiseVersion", NoiseVersion.ALGORITHM_VERSION);

// on load
if (save.getInt("noiseVersion") != NoiseVersion.ALGORITHM_VERSION) {
    // regenerated terrain would differ from the saved world: keep stored chunks,
    // migrate, or pin the matching library release
}
```

### 64-bit world seeds

Samplers take an `int` seed. Use `NoiseSeeds` rather than a cast, which silently drops the upper
32 bits. It mixes all 64 bits with SplitMix64, never allocates, and its values are covered by the
same stability policy:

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
| `NoiseSeeds.derive(long seed, long key)` | independent seed for one key (layer id, chunk index, hashed name) |
| `NoiseSeeds.derive(long seed, long key1, long key2)` | independent seed for two keys (region x and z) |

### Golden fixtures (for contributors)

If a change alters any pinned output, `GoldenOutputTest` fails. When the change is intended,
increase `NoiseVersion.ALGORITHM_VERSION`, then regenerate:

```bash
mvn -B -pl noisegen-lib test-compile
java -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
    com.cognitivedynamics.noisegen.golden.GoldenOutputGenerator
```

The generator refuses to overwrite outputs recorded for an unchanged version.
