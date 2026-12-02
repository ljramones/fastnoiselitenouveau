package com.cognitivedynamics.noisegen.golden;

import com.cognitivedynamics.noisegen.NoiseVersion;
import com.cognitivedynamics.noisegen.golden.GoldenCases.Category;
import com.cognitivedynamics.noisegen.golden.GoldenCases.Value;
import com.cognitivedynamics.noisegen.golden.GoldenFixtures.Fixture;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Pins the exact seeded output of every public sampling API by comparing raw IEEE-754 bits with
 * the CSV fixtures in {@code src/test/resources/golden/}.
 *
 * <p>A failure here means an output changed. If that is intended, follow the procedure in
 * {@code docs/COMPATIBILITY.md}: increase {@code NoiseVersion.ALGORITHM_VERSION} and regenerate
 * the fixtures with {@link GoldenOutputGenerator}. Never loosen these comparisons to tolerances.
 */
class GoldenOutputTest {

    private static final int MAX_REPORTED = 25;

    @ParameterizedTest
    @EnumSource(Category.class)
    void outputsMatchGoldenBitsExactly(Category category) {
        Fixture fixture = GoldenFixtures.loadResource(category);
        assertEquals(NoiseVersion.ALGORITHM_VERSION, fixture.algorithmVersion(),
                category.fileName + " was generated for another ALGORITHM_VERSION; regenerate the fixtures");

        Map<String, Value> actual = category.compute();
        Map<String, Value> expected = fixture.values();

        Set<String> missing = new TreeSet<>(expected.keySet());
        missing.removeAll(actual.keySet());
        Set<String> unpinned = new TreeSet<>(actual.keySet());
        unpinned.removeAll(expected.keySet());

        List<String> mismatches = new ArrayList<>();
        int mismatchCount = 0;
        for (Map.Entry<String, Value> e : expected.entrySet()) {
            Value now = actual.get(e.getKey());
            if (now != null && !now.equals(e.getValue())) {
                if (mismatchCount++ < MAX_REPORTED) {
                    mismatches.add(e.getKey() + ": expected " + e.getValue().decimal() + " [" + e.getValue().hexBits()
                            + "] but was " + now.decimal() + " [" + now.hexBits() + "]");
                }
            }
        }
        if (mismatchCount > 0 || !missing.isEmpty() || !unpinned.isEmpty()) {
            StringBuilder msg = new StringBuilder(category.fileName).append(": ")
                    .append(mismatchCount).append(" of ").append(expected.size()).append(" outputs changed");
            mismatches.forEach(m -> msg.append("\n  ").append(m));
            if (mismatchCount > MAX_REPORTED) msg.append("\n  ...");
            if (!missing.isEmpty()) msg.append("\n  cases no longer produced: ").append(limit(missing));
            if (!unpinned.isEmpty()) msg.append("\n  cases without a fixture row: ").append(limit(unpinned));
            msg.append("\nIf intended, bump NoiseVersion.ALGORITHM_VERSION and rerun GoldenOutputGenerator.");
            fail(msg.toString());
        }
    }

    @ParameterizedTest
    @EnumSource(Category.class)
    void everyCategoryIsSubstantialAndRepeatable(Category category) {
        Map<String, Value> first = category.compute();
        assertTrue(first.size() >= 100, category + " pins only " + first.size() + " outputs");
        // A second run on fresh instances must agree bit for bit (no hidden mutable state).
        assertEquals(first, category.compute());
    }

    @Test
    void manifestRecordsTheFixturesUnderTheCurrentVersion() {
        Map<Category, Map<String, Value>> all = new EnumMap<>(Category.class);
        for (Category category : Category.values()) {
            all.put(category, GoldenFixtures.loadResource(category).values());
        }
        Map<Integer, String> versions = GoldenFixtures.loadVersionsResource();
        String recorded = versions.get(NoiseVersion.ALGORITHM_VERSION);
        assertEquals(recorded, GoldenFixtures.digest(all),
                "versions.csv must record the digest of the current fixtures under ALGORITHM_VERSION "
                        + NoiseVersion.ALGORITHM_VERSION + "; regenerate with GoldenOutputGenerator");
        assertEquals(NoiseVersion.ALGORITHM_VERSION, versions.keySet().stream().mapToInt(i -> i).max().orElseThrow(),
                "versions.csv records a newer version than NoiseVersion.ALGORITHM_VERSION");
        assertEquals(versions.size(), Set.copyOf(versions.values()).size(),
                "two versions record identical outputs; a version bump must change some output");
    }

    @Test
    void algorithmVersionIsPositive() {
        assertTrue(NoiseVersion.ALGORITHM_VERSION >= 1);
    }

    private static String limit(Set<String> ids) {
        return ids.size() <= MAX_REPORTED ? ids.toString()
                : List.copyOf(ids).subList(0, MAX_REPORTED) + " ... (" + ids.size() + " total)";
    }
}
