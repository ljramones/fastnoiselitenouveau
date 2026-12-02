package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularReturnType;
import com.cognitivedynamics.noisegen.NoiseTypes.DomainWarpType;
import com.cognitivedynamics.noisegen.NoiseTypes.RotationType3D;
import com.cognitivedynamics.noisegen.graph.NoiseGraph;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.FBmNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.DomainOffsetNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.SeedOffsetNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.TransformNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.CellularSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.ConstantNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SimplexSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SparseConvolutionSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.WaveletSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.warp.GradientWarpNode;
import com.cognitivedynamics.noisegen.io.JsonValue.JArray;
import com.cognitivedynamics.noisegen.io.JsonValue.JObject;
import com.cognitivedynamics.noisegen.io.JsonValue.JString;
import com.cognitivedynamics.noisegen.transforms.ChainedTransform;
import com.cognitivedynamics.noisegen.transforms.ClampTransform;
import com.cognitivedynamics.noisegen.transforms.InvertTransform;
import com.cognitivedynamics.noisegen.transforms.NoiseTransform;
import com.cognitivedynamics.noisegen.transforms.PowerTransform;
import com.cognitivedynamics.noisegen.transforms.QuantizeTransform;
import com.cognitivedynamics.noisegen.transforms.RangeTransform;
import com.cognitivedynamics.noisegen.transforms.RidgeTransform;
import com.cognitivedynamics.noisegen.transforms.TerraceTransform;
import com.cognitivedynamics.noisegen.transforms.TurbulenceTransform;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("NoiseJson")
class NoiseJsonTest {

    private static final NoiseGraph G = NoiseGraph.create(1337);

    private static final NoiseSettings SETTINGS = new NoiseSettings(
            -77, 0.0371f, FastNoiseLite.NoiseType.Cellular, FastNoiseLite.RotationType3D.ImproveXZPlanes,
            FastNoiseLite.FractalType.PingPong, 5, 1.83f, 0.47f, 0.35f, 2.75f,
            FastNoiseLite.CellularDistanceFunction.Hybrid, FastNoiseLite.CellularReturnType.Distance2Div, 0.81f,
            FastNoiseLite.DomainWarpType.BasicGrid, 42.5f);

    /** One graph per node type and per transform type, with non-default parameters. */
    static Map<String, NoiseNode> catalogue() {
        SimplexSourceNode simplex = new SimplexSourceNode(false, 0.0137, RotationType3D.ImproveXYPlanes);
        NoiseNode smooth = new SimplexSourceNode(true, 0.021, RotationType3D.ImproveXZPlanes);
        NoiseNode perlin = G.perlin().frequency(0.019);
        NoiseNode value = G.valueCubic().frequency(0.033);
        NoiseNode cellular = new CellularSourceNode(CellularDistanceFunction.Manhattan,
                CellularReturnType.Distance2Div, 0.77, 0.05);
        Map<String, NoiseNode> c = new LinkedHashMap<>();
        c.put("Constant", new ConstantNode(0.123456789012345));
        c.put("Simplex", simplex);
        c.put("SimplexSmooth", smooth);
        c.put("Perlin", perlin);
        c.put("Value", G.value().frequency(0.041));
        c.put("ValueCubic", value);
        c.put("Cellular", cellular);
        c.put("Simplex4D", G.simplex4D().frequency(0.03));
        c.put("Wavelet", new WaveletSourceNode(12, 16, 0.2));
        c.put("SparseConvolution", new SparseConvolutionSourceNode(0.35f, 1.9f, 0.07));
        c.put("FastNoiseLite", G.fastNoiseLite(SETTINGS));
        c.put("FBm", G.fbm(simplex, 5, 1.9, 0.55, 0.4));
        c.put("Ridged", G.ridged(perlin, 4, 2.1, 0.5).withSeedOffset(0));
        c.put("RidgedWeighted", new com.cognitivedynamics.noisegen.graph.nodes.fractal.RidgedNode(perlin, 4, 2.1, 0.5, 0.3));
        c.put("Billow", new com.cognitivedynamics.noisegen.graph.nodes.fractal.BillowNode(value, 3, 2.0, 0.6, 0.2));
        c.put("HybridMulti", G.hybridMulti(smooth, 4, 2.0, 0.5));
        c.put("PingPong", G.pingPong(cellular, 3, 2.2, 0.45, 2.7, 0.25));
        c.put("Add", G.add(simplex, perlin));
        c.put("Subtract", G.subtract(perlin, value));
        c.put("Multiply", simplex.multiply(0.75));
        c.put("Min", G.min(simplex, cellular));
        c.put("Max", G.max(value, perlin));
        c.put("Blend", G.blend(simplex, value, perlin.abs()));
        c.put("DomainScale", G.scale(simplex, 0.37));
        c.put("DomainOffset", new DomainOffsetNode(G.simplex4D(), 1.5, -2.25, 3.125, 4.0));
        c.put("Clamp", G.clamp(G.fbm(perlin, 3), -0.4, 0.6));
        c.put("Absolute", G.abs(simplex));
        c.put("Invert", G.invert(value));
        c.put("SeedOffset", new SeedOffsetNode(simplex, 17));
        c.put("DomainWarp", G.warp(simplex, perlin, 12.5));
        c.put("GradientWarp", G.gradientWarp(smooth, DomainWarpType.OpenSimplex2Reduced, 25f, 0.01f,
                GradientWarpNode.Mode.Independent, 3, 2.2f, 0.4f, RotationType3D.ImproveXYPlanes));
        c.put("GradientWarpSingle", simplex.gradientWarp(DomainWarpType.BasicGrid, 7.5f, 0.02f));
        c.put("T:Range", simplex.transform(new RangeTransform(-1f, 1f, 0f, 255f)));
        c.put("T:Power", simplex.transform(new PowerTransform(2.2f, false)));
        c.put("T:Ridge", simplex.transform(new RidgeTransform(true, 1.7f)));
        c.put("T:Turbulence", simplex.transform(new TurbulenceTransform(1.3f, -0.2f)));
        c.put("T:Clamp", simplex.transform(new ClampTransform(-0.5f, 0.5f)));
        c.put("T:Invert", simplex.transform(new InvertTransform()));
        c.put("T:Terrace", simplex.transform(new TerraceTransform(6, 0.3f, true)));
        c.put("T:QuantizeDithered", simplex.transform(QuantizeTransform.dithered(5)));
        c.put("T:QuantizeSteps", G.simplex4D().transform(new QuantizeTransform(new float[] {-1f, -0.2f, 0.5f, 1f}, true, 0.3f)));
        c.put("T:Chained", simplex.transform(new ChainedTransform(new RangeTransform(),
                new ChainedTransform(new PowerTransform(1.5f), new InvertTransform()), TerraceTransform.smooth(4))));
        c.put("Composite", G.clamp(G.fbm(simplex, 4)
                .add(G.ridged(cellular, 3).multiply(0.3))
                .warp(G.perlin().frequency(0.004), 30)
                .transform(new ChainedTransform(new RangeTransform(), new PowerTransform(1.2f))), -1, 1));
        return c;
    }

    static Stream<Map.Entry<String, NoiseNode>> catalogueEntries() {
        return catalogue().entrySet().stream();
    }

    private static void assertSameEvaluation(NoiseNode expected, NoiseNode actual, String label) {
        Random random = new Random(label.hashCode());
        assertEquals(expected.supports4D(), actual.supports4D(), label);
        for (int i = 0; i < 300; i++) {
            int seed = random.nextInt(8) - 2;
            double x = (random.nextDouble() - 0.5) * 2000;
            double y = (random.nextDouble() - 0.5) * 2000;
            double z = (random.nextDouble() - 0.5) * 2000;
            double w = (random.nextDouble() - 0.5) * 2000;
            assertBits(expected.evaluate2D(seed, x, y), actual.evaluate2D(seed, x, y), label + " 2D");
            assertBits(expected.evaluate3D(seed, x, y, z), actual.evaluate3D(seed, x, y, z), label + " 3D");
            if (expected.supports4D()) {
                assertBits(expected.evaluate4D(seed, x, y, z, w), actual.evaluate4D(seed, x, y, z, w), label + " 4D");
            }
        }
    }

    private static void assertBits(double expected, double actual, String label) {
        assertEquals(Double.doubleToLongBits(expected), Double.doubleToLongBits(actual),
                () -> label + ": expected " + expected + " but was " + actual);
    }

    @Nested
    @DisplayName("graph round trip")
    class GraphRoundTrip {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.cognitivedynamics.noisegen.io.NoiseJsonTest#catalogueEntries")
        void serializeParseEvaluate(Map.Entry<String, NoiseNode> entry) {
            NoiseNode original = entry.getValue();
            String json = NoiseJson.toJson(original);
            NoiseNode parsed = NoiseJson.parseNode(json);
            assertNotSame(original, parsed);
            assertEquals(original.getClass(), parsed.getClass());
            assertEquals(json, NoiseJson.toJson(parsed), "parse -> serialize must reproduce the JSON");
            assertSameEvaluation(original, parsed, entry.getKey());
        }

        @Test
        @DisplayName("the catalogue covers every registered node and transform type")
        void catalogueCoversRegistry() {
            Set<String> nodes = new LinkedHashSet<>();
            Set<String> transforms = new LinkedHashSet<>();
            for (NoiseNode node : catalogue().values()) {
                JObject root = (JObject) JsonParser.parse(NoiseJson.toJson(node));
                collect(root.members().get("node"), true, nodes, transforms);
            }
            assertEquals(NoiseJson.nodeTypes(), nodes);
            assertEquals(NoiseJson.transformTypes(), transforms);
            assertEquals(29, nodes.size());
            assertEquals(9, transforms.size());
        }

        private void collect(JsonValue value, boolean isNode, Set<String> nodes, Set<String> transforms) {
            JObject object = (JObject) value;
            String type = ((JString) object.members().get("type")).value();
            (isNode ? nodes : transforms).add(type);
            for (Map.Entry<String, JsonValue> member : object.members().entrySet()) {
                switch (member.getKey()) {
                    case "source", "inputA", "inputB", "control", "warpSource" ->
                            collect(member.getValue(), true, nodes, transforms);
                    case "transform" -> collect(member.getValue(), false, nodes, transforms);
                    case "transforms" -> {
                        for (JsonValue element : ((JArray) member.getValue()).elements()) {
                            collect(element, false, nodes, transforms);
                        }
                    }
                    default -> { }
                }
            }
        }

        @Test
        @DisplayName("format is pinned by a golden document")
        void goldenDocument() {
            NoiseNode node = G.fbm(G.simplex().frequency(0.01), 5)
                    .transform(new ChainedTransform(new RangeTransform(), new ClampTransform(0f, Float.POSITIVE_INFINITY)));
            String expected = """
                    {
                      "format": 1,
                      "node": {
                        "type": "Transform",
                        "transform": {
                          "type": "Chained",
                          "transforms": [
                            {
                              "type": "Range",
                              "inputMin": -1.0,
                              "inputMax": 1.0,
                              "outputMin": 0.0,
                              "outputMax": 1.0
                            },
                            {
                              "type": "Clamp",
                              "min": 0.0,
                              "max": "Infinity"
                            }
                          ]
                        },
                        "source": {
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
                    }""";
            assertEquals(expected, NoiseJson.toJson(node));
            assertSameEvaluation(node, NoiseJson.parseNode(expected), "golden");
        }

        @Test
        @DisplayName("hand-written JSON with whitespace variations and escapes is accepted")
        void lenientWhitespace() {
            String json = "\r\n\t{\"format\":1,\"node\":{\"type\":\"Const\\u0061nt\",\"value\":-1.5E+2}}  ";
            NoiseNode node = NoiseJson.parseNode(json);
            assertEquals(-150.0, ((ConstantNode) node).getValue());
        }

        @Test
        @DisplayName("shared subgraphs are written per use and read back as equivalent copies")
        void sharedSubgraph() {
            NoiseNode shared = G.fbm(G.simplex().frequency(0.02), 3);
            NoiseNode graph = shared.add(shared.multiply(0.5));
            NoiseNode parsed = NoiseJson.parseNode(NoiseJson.toJson(graph));
            assertSameEvaluation(graph, parsed, "shared");
        }
    }

    @Nested
    @DisplayName("number exactness")
    class Numbers {

        private static double[] specialDoubles() {
            return new double[] {0.0, -0.0, 0.1, 1.0 / 3, -2.5e-8, Double.MIN_VALUE, -Double.MIN_VALUE,
                    Double.MIN_NORMAL, Double.MAX_VALUE, -Double.MAX_VALUE, 1e23, 9007199254740993.0, 4.35,
                    Math.nextUp(1.0), Math.nextDown(1.0), Double.NaN, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY};
        }

        private static float[] specialFloats() {
            return new float[] {0f, -0f, 0.1f, 1f / 3, Float.MIN_VALUE, -Float.MIN_VALUE, Float.MIN_NORMAL,
                    Float.MAX_VALUE, -Float.MAX_VALUE, 1.0E-40f, 16777217f, 3.4e38f, Math.nextUp(1f),
                    Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        }

        private static void assertDoubleRoundTrip(double v) {
            ConstantNode parsed = (ConstantNode) NoiseJson.parseNode(NoiseJson.toJson(new ConstantNode(v)));
            assertEquals(Double.doubleToLongBits(v), Double.doubleToLongBits(parsed.getValue()), () -> "double " + v);
            if (!Double.isNaN(v)) {
                assertEquals(Double.doubleToRawLongBits(v), Double.doubleToRawLongBits(parsed.getValue()));
            }
        }

        private static void assertFloatRoundTrip(float a, float b) {
            NoiseNode node = new ConstantNode(0).transform(new TurbulenceTransform(a, b));
            TurbulenceTransform parsed = (TurbulenceTransform) ((TransformNode) NoiseJson.parseNode(
                    NoiseJson.toJson(node))).getTransform();
            assertEquals(Float.floatToIntBits(a), Float.floatToIntBits(parsed.getScale()), () -> "float " + a);
            assertEquals(Float.floatToIntBits(b), Float.floatToIntBits(parsed.getOffset()), () -> "float " + b);
        }

        @Test
        void doublesRoundTripExactly() {
            for (double v : specialDoubles()) assertDoubleRoundTrip(v);
            Random random = new Random(20);
            for (int i = 0; i < 20000; i++) {
                double v = Double.longBitsToDouble(random.nextLong());
                if (!Double.isNaN(v)) assertDoubleRoundTrip(v);
            }
        }

        @Test
        void floatsRoundTripExactly() {
            float[] special = specialFloats();
            for (int i = 0; i < special.length; i++) assertFloatRoundTrip(special[i], special[special.length - 1 - i]);
            Random random = new Random(21);
            for (int i = 0; i < 20000; i++) {
                float a = Float.intBitsToFloat(random.nextInt());
                float b = Float.intBitsToFloat(random.nextInt());
                if (!Float.isNaN(a) && !Float.isNaN(b)) assertFloatRoundTrip(a, b);
            }
        }

        @Test
        @DisplayName("non-finite values use string tokens")
        void nonFiniteTokens() {
            String json = NoiseJson.toJson(new ConstantNode(Double.NEGATIVE_INFINITY));
            assertTrue(json.contains("\"value\": \"-Infinity\""), json);
            assertTrue(NoiseJson.toJson(new ConstantNode(Double.NaN)).contains("\"value\": \"NaN\""));
        }

        @Test
        @DisplayName("settings round-trip including non-finite floats")
        void settingsRoundTrip() {
            NoiseSettings[] all = {NoiseSettings.defaults(), SETTINGS,
                    SETTINGS.withFractalWeightedStrength(Float.NaN).withCellularJitter(Float.NEGATIVE_INFINITY)
                            .withDomainWarpAmp(-0.0f).withFrequency(Float.MIN_VALUE)};
            for (NoiseSettings settings : all) {
                String json = NoiseJson.toJson(settings);
                NoiseSettings parsed = NoiseJson.parseSettings(json);
                assertEquals(settings, parsed);
                assertEquals(json, NoiseJson.toJson(parsed));
            }
            FastNoiseLite original = SETTINGS.toNoise();
            FastNoiseLite restored = NoiseJson.parseSettings(NoiseJson.toJson(SETTINGS)).toNoise();
            for (int i = 0; i < 100; i++) {
                assertEquals(Float.floatToIntBits(original.GetNoise(i * 3.7f, i * -1.3f, i * 0.9f)),
                        Float.floatToIntBits(restored.GetNoise(i * 3.7f, i * -1.3f, i * 0.9f)));
            }
        }
    }

    @Nested
    @DisplayName("malformed input")
    class Malformed {

        private static final String SIMPLEX = "{\"type\": \"Simplex\", \"smooth\": false, \"rotation\": \"None\", "
                + "\"frequency\": 0.01}";

        private static String doc(String node) {
            return "{\"format\": 1, \"node\": " + node + "}";
        }

        private static String fbm(String fields) {
            return doc("{\"type\": \"FBm\", " + fields + ", \"source\": " + SIMPLEX + "}");
        }

        private static JsonFormatException rejectNode(String json, String... fragments) {
            JsonFormatException e = assertThrows(JsonFormatException.class, () -> NoiseJson.parseNode(json));
            for (String fragment : fragments) {
                assertTrue(e.getMessage().contains(fragment), () -> "message \"" + e.getMessage()
                        + "\" should contain \"" + fragment + "\"");
            }
            return e;
        }

        @Test
        @DisplayName("syntax errors report the character offset")
        void syntaxErrors() {
            assertEquals(0, rejectNode("", "empty input").getOffset());
            assertEquals(3, rejectNode("   ", "empty input").getOffset());
            rejectNode("{", "end of input; expected a string key");
            String trailingComma = doc("{\"type\": \"Constant\", \"value\": 1.0,}");
            JsonFormatException e = rejectNode(trailingComma, "malformed JSON", "expected a string key");
            assertEquals('}', trailingComma.charAt(e.getOffset()));
            assertNull(e.getPath());
            String trailing = doc("{\"type\": \"Constant\", \"value\": 1.0}") + " x";
            assertEquals(trailing.length() - 1, rejectNode(trailing, "after the end").getOffset());
            rejectNode("{\"format\": 01}", "leading zero");
            rejectNode("{\"format\": -}", "expected a digit");
            rejectNode("{\"format\": 1.}", "after '.'");
            rejectNode("{\"format\": 1e}", "exponent");
            rejectNode("{\"format\": +1}", "expected a value");
            rejectNode("{\"format\": 1 \"node\": 2}", "expected ',' or '}'");
            rejectNode("{\"format\" 1}", "expected ':'");
            rejectNode("[1, 2", "expected ',' or ']'");
            rejectNode("{\"a\tb\": 1}", "unescaped control character U+0009");
            rejectNode("{\"a\\qb\": 1}", "invalid escape");
            rejectNode("{\"a\\u00zz\": 1}", "invalid hex digit");
            rejectNode("{\"a\\u00", "truncated");
            rejectNode("{\"abc", "unterminated string");
            rejectNode("{\"format\": tru}", "invalid literal");
            rejectNode("{\"format\": nul}", "invalid literal");
            rejectNode("{\"format\": 1, \"format\": 1}", "duplicate key \"format\"");
            rejectNode("[".repeat(600) + "]".repeat(600), "nesting deeper than 512");
            assertThrows(IllegalArgumentException.class, () -> NoiseJson.parseNode(null));
        }

        @Test
        @DisplayName("document envelope errors")
        void envelope() {
            rejectNode("[1]", "at $", "expected an object but found an array");
            rejectNode("{\"node\": " + SIMPLEX + "}", "at $", "missing required field \"format\"");
            JsonFormatException e = rejectNode("{\"format\": 2, \"node\": " + SIMPLEX + "}",
                    "at $.format", "unsupported format version 2");
            assertEquals("$.format", e.getPath());
            rejectNode("{\"format\": \"1\", \"node\": " + SIMPLEX + "}", "$.format", "expected an integer");
            rejectNode("{\"format\": 1}", "missing required field \"node\"");
            rejectNode(NoiseJson.toJson(NoiseSettings.defaults()), "missing required field \"node\"",
                    "this is a settings document");
            rejectNode("{\"format\": 1, \"node\": " + SIMPLEX + ", \"extra\": true}", "at $.extra", "unknown field \"extra\"");
            JsonFormatException s = assertThrows(JsonFormatException.class,
                    () -> NoiseJson.parseSettings(doc(SIMPLEX)));
            assertTrue(s.getMessage().contains("this is a node document"), s.getMessage());
        }

        @Test
        @DisplayName("content errors report the JSON path")
        void contentErrors() {
            JsonFormatException e = rejectNode(doc("{\"type\": \"Simplecks\"}"),
                    "at $.node.type", "unknown node type \"Simplecks\"", "known types: [Constant, Simplex");
            assertEquals("$.node.type", e.getPath());
            rejectNode(doc("{\"source\": " + SIMPLEX + "}"), "at $.node", "missing required field \"type\"");
            rejectNode(doc("{\"type\": 5}"), "at $.node.type", "expected a string but found a number");
            rejectNode(fbm("\"octaves\": 3, \"lacunarity\": 2.0, \"gain\": 0.5"),
                    "at $.node", "missing required field \"weightedStrength\"");
            rejectNode(doc("{\"type\": \"FBm\", \"octaves\": 3, \"lacunarity\": 2.0, \"gain\": 0.5, "
                    + "\"weightedStrength\": 0.0, \"source\": {\"type\": \"Simplex\", \"smooth\": false, "
                    + "\"frequency\": 0.01}}"), "at $.node.source", "missing required field \"rotation\"");
            rejectNode(fbm("\"octaves\": 3, \"octave\": 4, \"lacunarity\": 2.0, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node.octave", "unknown field \"octave\"", "expected only [");
            rejectNode(fbm("\"octaves\": \"5\", \"lacunarity\": 2.0, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node.octaves", "expected an integer but found string \"5\"");
            rejectNode(fbm("\"octaves\": 2.5, \"lacunarity\": 2.0, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node.octaves", "expected an integer but found 2.5");
            rejectNode(fbm("\"octaves\": 3, \"lacunarity\": true, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node.lacunarity", "expected a number, \"NaN\", \"Infinity\" or \"-Infinity\" but found a boolean");
            rejectNode(fbm("\"octaves\": 3, \"lacunarity\": \"nan\", \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node.lacunarity", "found string \"nan\"");
            rejectNode(fbm("\"octaves\": 3, \"lacunarity\": 1e400, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "out of double range");
            rejectNode(fbm("\"octaves\": 0, \"lacunarity\": 2.0, \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node", "invalid FBm node: Octaves must be at least 1");
            rejectNode(fbm("\"octaves\": 3, \"lacunarity\": \"Infinity\", \"gain\": 0.5, \"weightedStrength\": 0"),
                    "at $.node", "invalid FBm node: Lacunarity and gain must be finite");
            rejectNode(doc("{\"type\": \"SeedOffset\", \"offset\": 3000000000, \"source\": " + SIMPLEX + "}"),
                    "at $.node.offset", "out of the 32-bit range");
            rejectNode(doc("{\"type\": \"SeedOffset\", \"offset\": 1, \"source\": null}"),
                    "at $.node.source", "expected an object but found null");
            rejectNode(doc("{\"type\": \"Simplex\", \"smooth\": 0, \"rotation\": \"None\", \"frequency\": 1}"),
                    "at $.node.smooth", "expected a boolean but found a number");
            rejectNode(doc("{\"type\": \"Simplex\", \"smooth\": false, \"rotation\": \"Diagonal\", \"frequency\": 1}"),
                    "at $.node.rotation", "unknown value \"Diagonal\"; expected one of [None, ImproveXYPlanes, ImproveXZPlanes]");
            rejectNode(doc("{\"type\": \"Clamp\", \"min\": 1.0, \"max\": 0.0, \"source\": " + SIMPLEX + "}"),
                    "at $.node", "invalid Clamp node: min (1.0) must be <= max (0.0)");
            rejectNode(doc("{\"type\": \"Wavelet\", \"tileSeed\": 1, \"tileSize\": 100, \"frequency\": 1}"),
                    "at $.node", "invalid Wavelet node", "power of two");
        }

        @Test
        @DisplayName("errors deep in the tree report the full path")
        void nestedPaths() {
            NoiseNode valid = G.simplex().transform(new ChainedTransform(new RangeTransform(), new PowerTransform(2f)));
            String json = NoiseJson.toJson(G.clamp(valid, -1, 1));
            rejectNode(json.replace("\"exponent\": 2.0", "\"exponent\": -2.0"),
                    "at $.node.source.transform.transforms[1]", "invalid Power transform", "positive");
            rejectNode(json.replace("\"keepSignedRange\": true", "\"keepSignedRange\": true, \"bogus\": 1"),
                    "at $.node.source.transform.transforms[1].bogus", "unknown field \"bogus\"");
            rejectNode(json.replace("\"type\": \"Range\"", "\"type\": \"Rnage\""),
                    "at $.node.source.transform.transforms[0].type", "unknown transform type \"Rnage\"",
                    "known types: [Range, Power, Ridge, Turbulence, Clamp, Invert, Terrace, Quantize, Chained]");
            rejectNode(json.replace("\"transforms\": [", "\"transforms\": [1, "),
                    "at $.node.source.transform.transforms[0]", "expected an object but found a number");
            String quantize = NoiseJson.toJson(G.simplex().transform(QuantizeTransform.posterize(3)));
            rejectNode(quantize.replace("[-1.0, 0.0, 1.0]", "[-1.0, \"x\", 1.0]"),
                    "at $.node.transform.steps[1]", "found string \"x\"");
            rejectNode(quantize.replace("[-1.0, 0.0, 1.0]", "[-1.0, 1e39, 2.0]"),
                    "at $.node.transform.steps[1]", "out of float range");
            rejectNode(quantize.replace("[-1.0, 0.0, 1.0]", "[1.0, 0.0]"),
                    "at $.node.transform", "invalid Quantize transform", "strictly increasing");
            String warp = NoiseJson.toJson(G.simplex().gradientWarp(DomainWarpType.BasicGrid, 1f, 1f));
            rejectNode(warp.replace("\"mode\": \"Single\"", "\"mode\": \"Double\""), "at $.node.mode",
                    "expected one of [Single, Progressive, Independent]");
            String settings = NoiseJson.toJson(G.fastNoiseLite(NoiseSettings.defaults()));
            rejectNode(settings.replace("\"fractalOctaves\": 3", "\"fractalOctaves\": -1"),
                    "at $.node.settings", "invalid settings: Invalid octaves: -1");
        }

        @Test
        @DisplayName("settings documents are validated too")
        void settingsErrors() {
            String json = NoiseJson.toJson(NoiseSettings.defaults());
            JsonFormatException e = assertThrows(JsonFormatException.class,
                    () -> NoiseJson.parseSettings(json.replace("\"noiseType\": \"OpenSimplex2\"", "\"noiseType\": \"Simplex\"")));
            assertTrue(e.getMessage().contains("at $.settings.noiseType"), e.getMessage());
            assertTrue(e.getMessage().contains("OpenSimplex2S, Cellular, Perlin, ValueCubic, Value"), e.getMessage());
            assertTrue(e.getOffset() > 0 && json.startsWith("\"noiseType\"", e.getOffset() - 13), e.getMessage());
            e = assertThrows(JsonFormatException.class,
                    () -> NoiseJson.parseSettings(json.replace("\"frequency\": 0.01", "\"frequency\": \"NaN\"")));
            assertTrue(e.getMessage().contains("at $.settings") && e.getMessage().contains("Invalid frequency: NaN"),
                    e.getMessage());
            e = assertThrows(JsonFormatException.class,
                    () -> NoiseJson.parseSettings(json.replace("\"seed\": 1337,", "")));
            assertTrue(e.getMessage().contains("missing required field \"seed\""), e.getMessage());
        }
    }

    @Nested
    @DisplayName("unsupported content")
    class Unsupported {

        private final NoiseNode custom = new NoiseNode() {
            @Override
            public double evaluate2D(int seed, double x, double y) {
                return 0;
            }

            @Override
            public double evaluate3D(int seed, double x, double y, double z) {
                return 0;
            }

            @Override
            public String getNodeType() {
                return "Mine";
            }
        };

        private static void expectUnsupported(NoiseNode node, String... fragments) {
            UnsupportedOperationException e = assertThrows(UnsupportedOperationException.class,
                    () -> NoiseJson.toJson(node));
            for (String fragment : fragments) {
                assertTrue(e.getMessage().contains(fragment), () -> e.getMessage() + " should contain " + fragment);
            }
        }

        @Test
        void customNodes() {
            expectUnsupported(custom, "Cannot serialize node", "\"Mine\"", "custom NoiseNode implementations");
            expectUnsupported(G.fbm(G.simplex().add(custom), 3), "Cannot serialize node");
        }

        @Test
        void lambdaAndSubclassTransforms() {
            expectUnsupported(G.simplex().transform(v -> v * 2), "Cannot serialize transform", "lambdas");
            expectUnsupported(G.simplex().transform(new ChainedTransform(new RangeTransform(), v -> -v)),
                    "Cannot serialize transform", "lambdas");
            NoiseTransform subclass = new RangeTransform(-1, 1, 0, 2) {
                @Override
                public float apply(float value) {
                    return 0;
                }
            };
            expectUnsupported(G.simplex().transform(subclass), "Cannot serialize transform",
                    "subclasses of built-in transforms");
        }

        @Test
        void nullArguments() {
            assertThrows(IllegalArgumentException.class, () -> NoiseJson.toJson((NoiseNode) null));
            assertThrows(IllegalArgumentException.class, () -> NoiseJson.toJson((NoiseSettings) null));
        }

        @Test
        @DisplayName("a parsed FBm keeps the weighted strength, which changes the output")
        void weightedStrengthIsSerialized() {
            FBmNode weighted = G.fbm(G.simplex().frequency(0.02), 4, 2.0, 0.5, 0.8);
            FBmNode parsed = (FBmNode) NoiseJson.parseNode(NoiseJson.toJson(weighted));
            assertEquals(0.8, parsed.getWeightedStrength());
            assertNotEquals(weighted.withWeightedStrength(0).evaluate2D(1, 10.5, 3.25), parsed.evaluate2D(1, 10.5, 3.25));
        }
    }

    @Test
    @DisplayName("registry names are stable")
    void registryNames() {
        assertEquals(List.of("Constant", "Simplex", "Perlin", "Value", "Cellular", "Simplex4D", "Wavelet",
                "SparseConvolution", "FastNoiseLite", "FBm", "Ridged", "Billow", "HybridMulti", "PingPong", "Add",
                "Subtract", "Multiply", "Min", "Max", "Blend", "DomainScale", "DomainOffset", "Clamp", "Absolute",
                "Invert", "SeedOffset", "Transform", "DomainWarp", "GradientWarp"), List.copyOf(NoiseJson.nodeTypes()));
        assertThrows(UnsupportedOperationException.class, () -> NoiseJson.nodeTypes().add("X"));
    }
}
