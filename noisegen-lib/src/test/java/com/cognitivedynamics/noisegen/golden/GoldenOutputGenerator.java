package com.cognitivedynamics.noisegen.golden;

import com.cognitivedynamics.noisegen.NoiseVersion;
import com.cognitivedynamics.noisegen.golden.GoldenCases.Category;
import com.cognitivedynamics.noisegen.golden.GoldenCases.Value;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Regenerates the golden fixtures under {@code noisegen-lib/src/test/resources/golden/}.
 *
 * <p>Run it from the repository root after compiling the tests:
 * <pre>
 * mvn -B -pl noisegen-lib test-compile
 * java -cp noisegen-lib/target/classes:noisegen-lib/target/test-classes \
 *     com.cognitivedynamics.noisegen.golden.GoldenOutputGenerator [outputDir] [--force]
 * </pre>
 * ({@code ;} instead of {@code :} as the class path separator on Windows.) The output directory
 * defaults to {@code noisegen-lib/src/test/resources/golden} (or {@code src/test/resources/golden}
 * when run from the module directory).
 *
 * <p>The generator refuses to change outputs recorded for the current
 * {@link NoiseVersion#ALGORITHM_VERSION}: if any pinned value differs from the digest stored for
 * that version in {@code versions.csv}, bump the version first. {@code --force} overrides the
 * check and is only for the unreleased development of a version that has not shipped yet.
 */
public final class GoldenOutputGenerator {

    private GoldenOutputGenerator() {
    }

    /**
     * Entry point.
     *
     * @param args optional output directory and optional {@code --force}
     * @throws IOException if the fixtures cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        boolean force = false;
        Path dir = null;
        for (String arg : args) {
            if (arg.equals("--force")) {
                force = true;
            } else {
                dir = Path.of(arg);
            }
        }
        if (dir == null) {
            Path fromRoot = Path.of("noisegen-lib", "src", "test", "resources", "golden");
            dir = Files.isDirectory(Path.of("noisegen-lib")) ? fromRoot : Path.of("src", "test", "resources", "golden");
        }
        int version = NoiseVersion.ALGORITHM_VERSION;

        Map<Category, Map<String, Value>> all = new EnumMap<>(Category.class);
        int rows = 0;
        for (Category category : Category.values()) {
            Map<String, Value> values = category.compute();
            all.put(category, values);
            rows += values.size();
        }
        String digest = GoldenFixtures.digest(all);

        Path versionsPath = dir.resolve(GoldenFixtures.VERSIONS_FILE);
        TreeMap<Integer, String> versions = new TreeMap<>();
        if (Files.exists(versionsPath)) {
            try (BufferedReader reader = Files.newBufferedReader(versionsPath, StandardCharsets.UTF_8)) {
                versions.putAll(GoldenFixtures.parseVersions(versionsPath.toString(), reader));
            }
        }
        int newest = versions.isEmpty() ? 0 : versions.lastKey();
        if (newest > version) {
            fail("versions.csv already records version " + newest + " but ALGORITHM_VERSION is " + version);
        }
        String recorded = versions.get(version);
        if (recorded != null && !recorded.equals(digest) && !force) {
            fail("Pinned outputs differ from those recorded for ALGORITHM_VERSION " + version + ".\n"
                    + "If the change is intended, increase NoiseVersion.ALGORITHM_VERSION and rerun.\n"
                    + "(Use --force only while the current version is still unreleased.)");
        }

        Files.createDirectories(dir);
        for (Category category : Category.values()) {
            Files.writeString(dir.resolve(category.fileName),
                    GoldenFixtures.render(category, all.get(category), version), StandardCharsets.UTF_8);
        }
        versions.put(version, digest);
        Files.writeString(versionsPath, GoldenFixtures.renderVersions(versions), StandardCharsets.UTF_8);
        System.out.println("Wrote " + rows + " golden rows in " + all.size() + " files to "
                + dir.toAbsolutePath() + " (ALGORITHM_VERSION " + version + ", sha256 " + digest + ")");
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }
}
