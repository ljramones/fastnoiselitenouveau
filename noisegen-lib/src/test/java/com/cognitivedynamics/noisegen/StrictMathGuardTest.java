package com.cognitivedynamics.noisegen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Guards cross-platform determinism at the source level.
 *
 * <p>{@code java.lang.Math}'s transcendental functions ({@code sin}, {@code log}, {@code pow}, ...)
 * may use platform intrinsics and differ by an ulp between CPUs and JIT tiers; only
 * {@code StrictMath} is specified to be bit-reproducible everywhere. Any such call that reaches a
 * seeded output would break the guarantee in {@code docs/COMPATIBILITY.md}. Basic arithmetic,
 * {@code sqrt}, {@code abs}, {@code floor}, {@code min/max}, {@code clamp}, {@code fma} and
 * {@code copySign} are exactly specified and allowed.
 */
class StrictMathGuardTest {

    /** Non-reproducible {@code Math} members: platform-dependent transcendentals and {@code random}. */
    static final Pattern FORBIDDEN = Pattern.compile(
            "(?<![\\w$])Math\\s*\\.\\s*(sin|cos|tan|asin|acos|atan|atan2|sinh|cosh|tanh|exp|expm1|log|log10|log1p"
            + "|pow|cbrt|hypot|random)\\b");

    /** Static imports would hide the {@code Math.} qualifier from the pattern above. */
    static final Pattern STATIC_IMPORT = Pattern.compile("import\\s+static\\s+java\\s*\\.\\s*lang\\s*\\.\\s*Math\\s*\\.");

    @Test
    void mainSourcesUseStrictMathForTranscendentals() throws IOException {
        Path root = locateMainSources();
        List<String> violations = new ArrayList<>();
        int files = 0;
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path file : paths.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                files++;
                violations.addAll(scan(root.relativize(file).toString(),
                        Files.readString(file, StandardCharsets.UTF_8)));
            }
        }
        assertTrue(files > 50, "expected to scan the library sources, found only " + files + " files under " + root);
        if (!violations.isEmpty()) {
            fail("Non-reproducible java.lang.Math calls in library sources. Math's transcendental functions may "
                    + "differ by an ulp across CPUs and JIT tiers, which breaks bit-identical seeded output "
                    + "(docs/COMPATIBILITY.md). Use StrictMath instead (sqrt, abs, floor, min, max, clamp, fma "
                    + "and copySign are exact and may stay on Math):\n  " + String.join("\n  ", violations));
        }
    }

    @Test
    void scannerFlagsMathTranscendentalsButNotStrictMathCommentsOrStrings() {
        String source = """
                class A {
                    double a = Math.sin(x);
                    double b = StrictMath.cos(x) + Math.sqrt(y) + Math.abs(z) + Math.floor(w);
                    double c = java.lang.Math.pow(x, 2);
                    // Math.log(x) in a line comment is fine
                    /* Math.exp(x) in a block comment
                       Math.atan2(y, x) still in it */
                    String s = "Math.tan(x) in a string \\" Math.cosh(x)";
                    char q = '"';
                    double d = Math. hypot(x, y) + Math.random();
                    String t = \"""
                        Math.cbrt(x) in a text block
                        \""";
                    double e = MyMath.log(x) + Math.logistic(x);
                }
                """;
        List<String> found = scan("A.java", source);
        assertEquals(List.of("A.java:2: Math.sin", "A.java:4: Math.pow", "A.java:10: Math. hypot",
                "A.java:10: Math.random"), found);
        assertEquals(List.of("B.java:1: import static java.lang.Math."),
                scan("B.java", "import static java.lang.Math.*;\nclass B {}\n"));
    }

    /** Returns {@code file:line: call} for every forbidden use outside comments and literals. */
    static List<String> scan(String file, String source) {
        String code = stripCommentsAndLiterals(source);
        List<String> out = new ArrayList<>();
        for (Pattern pattern : new Pattern[]{STATIC_IMPORT, FORBIDDEN}) {
            Matcher m = pattern.matcher(code);
            while (m.find()) {
                out.add(file + ":" + lineOf(code, m.start()) + ": " + m.group());
            }
        }
        out.sort((a, b) -> Integer.compare(lineNumber(a), lineNumber(b)));
        return out;
    }

    private static int lineNumber(String violation) {
        String afterFile = violation.substring(violation.indexOf(':') + 1);
        return Integer.parseInt(afterFile.substring(0, afterFile.indexOf(':')));
    }

    private static int lineOf(String text, int index) {
        int line = 1;
        for (int i = 0; i < index; i++) {
            if (text.charAt(i) == '\n') line++;
        }
        return line;
    }

    /**
     * Replaces comments and string, text-block and char literals by spaces, keeping newlines so
     * that line numbers are preserved.
     */
    static String stripCommentsAndLiterals(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') {
                    out.append(' ');
                    i++;
                }
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                blank(s, i, end, out);
                i = end;
            } else if (s.startsWith("\"\"\"", i)) {
                int end = i + 3;
                while (end < n && !s.startsWith("\"\"\"", end)) {
                    end += s.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(n, end + 3);
                blank(s, i, end, out);
                i = end;
            } else if (c == '"' || c == '\'') {
                int end = i + 1;
                while (end < n && s.charAt(end) != c && s.charAt(end) != '\n') {
                    end += s.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(n, end + 1);
                blank(s, i, end, out);
                i = end;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static void blank(String s, int from, int to, StringBuilder out) {
        for (int k = from; k < to; k++) {
            out.append(s.charAt(k) == '\n' ? '\n' : ' ');
        }
    }

    private static Path locateMainSources() {
        for (Path candidate : new Path[]{Path.of("src", "main", "java"), Path.of("noisegen-lib", "src", "main", "java")}) {
            if (Files.isDirectory(candidate.resolve("com/cognitivedynamics/noisegen"))) {
                return candidate;
            }
        }
        fail("Cannot find noisegen-lib/src/main/java from working directory " + Path.of("").toAbsolutePath());
        return null;
    }
}
