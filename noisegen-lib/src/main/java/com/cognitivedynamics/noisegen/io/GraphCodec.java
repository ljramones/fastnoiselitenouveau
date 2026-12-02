package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularDistanceFunction;
import com.cognitivedynamics.noisegen.NoiseTypes.CellularReturnType;
import com.cognitivedynamics.noisegen.NoiseTypes.DomainWarpType;
import com.cognitivedynamics.noisegen.NoiseTypes.RotationType3D;
import com.cognitivedynamics.noisegen.graph.NoiseNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.AddNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.BlendNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.CombinerNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.MaxNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.MinNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.MultiplyNode;
import com.cognitivedynamics.noisegen.graph.nodes.combiner.SubtractNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.BillowNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.FBmNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.FractalNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.HybridMultiNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.PingPongNode;
import com.cognitivedynamics.noisegen.graph.nodes.fractal.RidgedNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.AbsoluteNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.ClampNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.DomainOffsetNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.DomainScaleNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.InvertNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.SeedOffsetNode;
import com.cognitivedynamics.noisegen.graph.nodes.modifier.TransformNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.CellularSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.ConstantNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.PerlinSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SettingsSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.Simplex4DSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SimplexSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.SparseConvolutionSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.ValueSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.source.WaveletSourceNode;
import com.cognitivedynamics.noisegen.graph.nodes.warp.DomainWarpNode;
import com.cognitivedynamics.noisegen.graph.nodes.warp.GradientWarpNode;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Explicit registry of the JSON encodings of every built-in node and transform, plus the
 * {@link NoiseSettings} encoding. Lookup is by exact class, so subclasses and user
 * implementations are rejected rather than serialized as their parent type; no reflection is
 * used.
 */
final class GraphCodec {

    private record Codec<T>(String type, Class<T> javaClass,
                            BiConsumer<T, JsonObjectBuilder> encoder, Function<JsonObjectReader, T> decoder) {
    }

    private static final Map<String, Codec<? extends NoiseNode>> NODES_BY_TYPE = new LinkedHashMap<>();
    private static final Map<Class<?>, Codec<? extends NoiseNode>> NODES_BY_CLASS = new HashMap<>();
    private static final Map<String, Codec<? extends NoiseTransform>> TRANSFORMS_BY_TYPE = new LinkedHashMap<>();
    private static final Map<Class<?>, Codec<? extends NoiseTransform>> TRANSFORMS_BY_CLASS = new HashMap<>();

    static {
        registerSources();
        registerFractals();
        registerCombiners();
        registerModifiers();
        registerWarps();
        registerTransforms();
    }

    private GraphCodec() {
    }

    static Set<String> nodeTypes() {
        return Collections.unmodifiableSet(NODES_BY_TYPE.keySet());
    }

    static Set<String> transformTypes() {
        return Collections.unmodifiableSet(TRANSFORMS_BY_TYPE.keySet());
    }

    private static <T extends NoiseNode> void node(String type, Class<T> cls,
                                                   BiConsumer<T, JsonObjectBuilder> encoder,
                                                   Function<JsonObjectReader, T> decoder) {
        Codec<T> codec = new Codec<>(type, cls, encoder, decoder);
        NODES_BY_TYPE.put(type, codec);
        NODES_BY_CLASS.put(cls, codec);
    }

    private static <T extends NoiseTransform> void transform(String type, Class<T> cls,
                                                             BiConsumer<T, JsonObjectBuilder> encoder,
                                                             Function<JsonObjectReader, T> decoder) {
        Codec<T> codec = new Codec<>(type, cls, encoder, decoder);
        TRANSFORMS_BY_TYPE.put(type, codec);
        TRANSFORMS_BY_CLASS.put(cls, codec);
    }

    // ==================== Encoding ====================

    @SuppressWarnings("unchecked")
    static JsonValue encodeNode(NoiseNode node) {
        if (node == null) throw new IllegalArgumentException("Node cannot be null");
        Codec<NoiseNode> codec = (Codec<NoiseNode>) NODES_BY_CLASS.get(node.getClass());
        if (codec == null) {
            throw new UnsupportedOperationException("Cannot serialize node " + node.getClass().getName()
                    + " (node type \"" + node.getNodeType() + "\"): only the library's built-in node types "
                    + NODES_BY_TYPE.keySet() + " have a JSON form; custom NoiseNode implementations and "
                    + "subclasses of built-in nodes cannot be serialized");
        }
        JsonObjectBuilder out = new JsonObjectBuilder().put("type", codec.type());
        codec.encoder().accept(node, out);
        return out.build();
    }

    @SuppressWarnings("unchecked")
    static JsonValue encodeTransform(NoiseTransform transform) {
        Codec<NoiseTransform> codec = transform == null ? null
                : (Codec<NoiseTransform>) TRANSFORMS_BY_CLASS.get(transform.getClass());
        if (codec == null) {
            String name = transform == null ? "null" : transform.getClass().getName();
            throw new UnsupportedOperationException("Cannot serialize transform " + name
                    + ": only the library's built-in transforms " + TRANSFORMS_BY_TYPE.keySet()
                    + " have a JSON form; lambdas, user-defined NoiseTransform classes and subclasses "
                    + "of built-in transforms cannot be serialized");
        }
        JsonObjectBuilder out = new JsonObjectBuilder().put("type", codec.type());
        codec.encoder().accept(transform, out);
        return out.build();
    }

    static JsonValue encodeSettings(NoiseSettings s) {
        return new JsonObjectBuilder()
                .put("seed", s.seed())
                .put("frequency", s.frequency())
                .put("noiseType", s.noiseType())
                .put("rotationType3D", s.rotationType3D())
                .put("fractalType", s.fractalType())
                .put("fractalOctaves", s.fractalOctaves())
                .put("fractalLacunarity", s.fractalLacunarity())
                .put("fractalGain", s.fractalGain())
                .put("fractalWeightedStrength", s.fractalWeightedStrength())
                .put("fractalPingPongStrength", s.fractalPingPongStrength())
                .put("cellularDistanceFunction", s.cellularDistanceFunction())
                .put("cellularReturnType", s.cellularReturnType())
                .put("cellularJitter", s.cellularJitter())
                .put("domainWarpType", s.domainWarpType())
                .put("domainWarpAmp", s.domainWarpAmp())
                .build();
    }

    // ==================== Decoding ====================

    static NoiseNode decodeNode(JsonObjectReader in) {
        return decode(in, "node", NODES_BY_TYPE);
    }

    static NoiseTransform decodeTransform(JsonObjectReader in) {
        return decode(in, "transform", TRANSFORMS_BY_TYPE);
    }

    private static <T> T decode(JsonObjectReader in, String what, Map<String, ? extends Codec<? extends T>> registry) {
        String type = in.getString("type");
        Codec<? extends T> codec = registry.get(type);
        if (codec == null) {
            throw new JsonFormatException(in.path() + ".type", in.offsetOf("type"),
                    "unknown " + what + " type \"" + type + "\"; known types: " + registry.keySet());
        }
        T result = construct(in, () -> codec.decoder().apply(in), "invalid " + type + " " + what);
        in.finish();
        return result;
    }

    static NoiseSettings decodeSettings(JsonObjectReader in) {
        NoiseSettings settings = construct(in, () -> new NoiseSettings(
                in.getInt("seed"),
                in.getFloat("frequency"),
                in.getEnum("noiseType", FastNoiseLite.NoiseType.values()),
                in.getEnum("rotationType3D", FastNoiseLite.RotationType3D.values()),
                in.getEnum("fractalType", FastNoiseLite.FractalType.values()),
                in.getInt("fractalOctaves"),
                in.getFloat("fractalLacunarity"),
                in.getFloat("fractalGain"),
                in.getFloat("fractalWeightedStrength"),
                in.getFloat("fractalPingPongStrength"),
                in.getEnum("cellularDistanceFunction", FastNoiseLite.CellularDistanceFunction.values()),
                in.getEnum("cellularReturnType", FastNoiseLite.CellularReturnType.values()),
                in.getFloat("cellularJitter"),
                in.getEnum("domainWarpType", FastNoiseLite.DomainWarpType.values()),
                in.getFloat("domainWarpAmp")), "invalid settings");
        in.finish();
        return settings;
    }

    /** Run a decoder, reporting constructor validation failures at the object's path. */
    private static <T> T construct(JsonObjectReader in, java.util.function.Supplier<T> decoder, String what) {
        try {
            return decoder.get();
        } catch (JsonFormatException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw in.error(what + ": " + e.getMessage(), e);
        }
    }

    private static NoiseNode child(JsonObjectReader in, String key) {
        return decodeNode(in.getObject(key));
    }

    // ==================== Registry ====================

    private static void registerSources() {
        node("Constant", ConstantNode.class,
                (n, o) -> o.put("value", n.getValue()),
                in -> new ConstantNode(in.getDouble("value")));
        node("Simplex", SimplexSourceNode.class,
                (n, o) -> o.put("smooth", n.isSmooth()).put("rotation", n.getRotation())
                        .put("frequency", n.getFrequency()),
                in -> new SimplexSourceNode(in.getBool("smooth"), in.getDouble("frequency"),
                        in.getEnum("rotation", RotationType3D.values())));
        node("Perlin", PerlinSourceNode.class,
                (n, o) -> o.put("frequency", n.getFrequency()),
                in -> new PerlinSourceNode(in.getDouble("frequency")));
        node("Value", ValueSourceNode.class,
                (n, o) -> o.put("cubic", n.isCubic()).put("frequency", n.getFrequency()),
                in -> new ValueSourceNode(in.getBool("cubic"), in.getDouble("frequency")));
        node("Cellular", CellularSourceNode.class,
                (n, o) -> o.put("distanceFunction", n.getDistanceFunction()).put("returnType", n.getReturnType())
                        .put("jitter", n.getJitterModifier()).put("frequency", n.getFrequency()),
                in -> new CellularSourceNode(in.getEnum("distanceFunction", CellularDistanceFunction.values()),
                        in.getEnum("returnType", CellularReturnType.values()),
                        in.getDouble("jitter"), in.getDouble("frequency")));
        node("Simplex4D", Simplex4DSourceNode.class,
                (n, o) -> o.put("frequency", n.getFrequency()),
                in -> new Simplex4DSourceNode(in.getDouble("frequency")));
        node("Wavelet", WaveletSourceNode.class,
                (n, o) -> o.put("tileSeed", n.getTileSeed()).put("tileSize", n.getTileSize())
                        .put("frequency", n.getFrequency()),
                in -> new WaveletSourceNode(in.getInt("tileSeed"), in.getInt("tileSize"), in.getDouble("frequency")));
        node("SparseConvolution", SparseConvolutionSourceNode.class,
                (n, o) -> o.put("density", n.getDensity()).put("kernelRadius", n.getKernelRadius())
                        .put("frequency", n.getFrequency()),
                in -> new SparseConvolutionSourceNode(in.getFloat("density"), in.getFloat("kernelRadius"),
                        in.getDouble("frequency")));
        node("FastNoiseLite", SettingsSourceNode.class,
                (n, o) -> o.put("settings", encodeSettings(n.getSettings())),
                in -> new SettingsSourceNode(decodeSettings(in.getObject("settings"))));
    }

    private static void fractal(FractalNode n, JsonObjectBuilder o) {
        o.put("octaves", n.getOctaves()).put("lacunarity", n.getLacunarity()).put("gain", n.getGain());
    }

    private interface FractalFactory<T> {
        T create(NoiseNode source, int octaves, double lacunarity, double gain, double weightedStrength);
    }

    private static <T extends FractalNode> Function<JsonObjectReader, T> weighted(FractalFactory<T> factory) {
        return in -> factory.create(child(in, "source"), in.getInt("octaves"), in.getDouble("lacunarity"),
                in.getDouble("gain"), in.getDouble("weightedStrength"));
    }

    private static void registerFractals() {
        node("FBm", FBmNode.class,
                (n, o) -> {
                    fractal(n, o);
                    o.put("weightedStrength", n.getWeightedStrength()).put("source", encodeNode(n.getSource()));
                },
                weighted(FBmNode::new));
        node("Ridged", RidgedNode.class,
                (n, o) -> {
                    fractal(n, o);
                    o.put("weightedStrength", n.getWeightedStrength()).put("source", encodeNode(n.getSource()));
                },
                weighted(RidgedNode::new));
        node("Billow", BillowNode.class,
                (n, o) -> {
                    fractal(n, o);
                    o.put("weightedStrength", n.getWeightedStrength()).put("source", encodeNode(n.getSource()));
                },
                weighted(BillowNode::new));
        node("HybridMulti", HybridMultiNode.class,
                (n, o) -> {
                    fractal(n, o);
                    o.put("source", encodeNode(n.getSource()));
                },
                in -> new HybridMultiNode(child(in, "source"), in.getInt("octaves"), in.getDouble("lacunarity"),
                        in.getDouble("gain")));
        node("PingPong", PingPongNode.class,
                (n, o) -> {
                    fractal(n, o);
                    o.put("pingPongStrength", n.getPingPongStrength())
                            .put("weightedStrength", n.getWeightedStrength())
                            .put("source", encodeNode(n.getSource()));
                },
                in -> new PingPongNode(child(in, "source"), in.getInt("octaves"), in.getDouble("lacunarity"),
                        in.getDouble("gain"), in.getDouble("pingPongStrength"), in.getDouble("weightedStrength")));
    }

    private static <T extends CombinerNode> void combiner(String type, Class<T> cls,
                                                          BiFunction<NoiseNode, NoiseNode, T> factory) {
        node(type, cls,
                (n, o) -> o.put("inputA", encodeNode(n.getInputA())).put("inputB", encodeNode(n.getInputB())),
                in -> factory.apply(child(in, "inputA"), child(in, "inputB")));
    }

    private static void registerCombiners() {
        combiner("Add", AddNode.class, AddNode::new);
        combiner("Subtract", SubtractNode.class, SubtractNode::new);
        combiner("Multiply", MultiplyNode.class, MultiplyNode::new);
        combiner("Min", MinNode.class, MinNode::new);
        combiner("Max", MaxNode.class, MaxNode::new);
        node("Blend", BlendNode.class,
                (n, o) -> o.put("inputA", encodeNode(n.getInputA())).put("inputB", encodeNode(n.getInputB()))
                        .put("control", encodeNode(n.getControl())),
                in -> new BlendNode(child(in, "inputA"), child(in, "inputB"), child(in, "control")));
    }

    private static void registerModifiers() {
        node("DomainScale", DomainScaleNode.class,
                (n, o) -> o.put("scale", n.getScale()).put("source", encodeNode(n.getSource())),
                in -> new DomainScaleNode(child(in, "source"), in.getDouble("scale")));
        node("DomainOffset", DomainOffsetNode.class,
                (n, o) -> o.put("offsetX", n.getOffsetX()).put("offsetY", n.getOffsetY())
                        .put("offsetZ", n.getOffsetZ()).put("offsetW", n.getOffsetW())
                        .put("source", encodeNode(n.getSource())),
                in -> new DomainOffsetNode(child(in, "source"), in.getDouble("offsetX"), in.getDouble("offsetY"),
                        in.getDouble("offsetZ"), in.getDouble("offsetW")));
        node("Clamp", ClampNode.class,
                (n, o) -> o.put("min", n.getMin()).put("max", n.getMax()).put("source", encodeNode(n.getSource())),
                in -> new ClampNode(child(in, "source"), in.getDouble("min"), in.getDouble("max")));
        node("Absolute", AbsoluteNode.class,
                (n, o) -> o.put("source", encodeNode(n.getSource())),
                in -> new AbsoluteNode(child(in, "source")));
        node("Invert", InvertNode.class,
                (n, o) -> o.put("source", encodeNode(n.getSource())),
                in -> new InvertNode(child(in, "source")));
        node("SeedOffset", SeedOffsetNode.class,
                (n, o) -> o.put("offset", n.getOffset()).put("source", encodeNode(n.getSource())),
                in -> new SeedOffsetNode(child(in, "source"), in.getInt("offset")));
        node("Transform", TransformNode.class,
                (n, o) -> o.put("transform", encodeTransform(n.getTransform())).put("source", encodeNode(n.getSource())),
                in -> new TransformNode(child(in, "source"), decodeTransform(in.getObject("transform"))));
    }

    private static void registerWarps() {
        node("DomainWarp", DomainWarpNode.class,
                (n, o) -> o.put("amplitude", n.getAmplitude()).put("source", encodeNode(n.getSource()))
                        .put("warpSource", encodeNode(n.getWarpSource())),
                in -> new DomainWarpNode(child(in, "source"), child(in, "warpSource"), in.getDouble("amplitude")));
        node("GradientWarp", GradientWarpNode.class,
                (n, o) -> o.put("warpType", n.getWarpType()).put("amplitude", n.getAmplitude())
                        .put("frequency", n.getFrequency()).put("mode", n.getMode())
                        .put("octaves", n.getOctaves()).put("lacunarity", n.getLacunarity())
                        .put("gain", n.getGain()).put("rotation", n.getRotation())
                        .put("source", encodeNode(n.getSource())),
                in -> new GradientWarpNode(child(in, "source"), in.getEnum("warpType", DomainWarpType.values()),
                        in.getFloat("amplitude"), in.getFloat("frequency"),
                        in.getEnum("mode", GradientWarpNode.Mode.values()), in.getInt("octaves"),
                        in.getFloat("lacunarity"), in.getFloat("gain"),
                        in.getEnum("rotation", RotationType3D.values())));
    }

    private static void registerTransforms() {
        transform("Range", RangeTransform.class,
                (t, o) -> o.put("inputMin", t.getInputMin()).put("inputMax", t.getInputMax())
                        .put("outputMin", t.getOutputMin()).put("outputMax", t.getOutputMax()),
                in -> new RangeTransform(in.getFloat("inputMin"), in.getFloat("inputMax"),
                        in.getFloat("outputMin"), in.getFloat("outputMax")));
        transform("Power", PowerTransform.class,
                (t, o) -> o.put("exponent", t.getExponent()).put("keepSignedRange", t.isKeepSignedRange()),
                in -> new PowerTransform(in.getFloat("exponent"), in.getBool("keepSignedRange")));
        transform("Ridge", RidgeTransform.class,
                (t, o) -> o.put("invert", t.isInvert()).put("exponent", t.getExponent()),
                in -> new RidgeTransform(in.getBool("invert"), in.getFloat("exponent")));
        transform("Turbulence", TurbulenceTransform.class,
                (t, o) -> o.put("scale", t.getScale()).put("offset", t.getOffset()),
                in -> new TurbulenceTransform(in.getFloat("scale"), in.getFloat("offset")));
        transform("Clamp", ClampTransform.class,
                (t, o) -> o.put("min", t.getMin()).put("max", t.getMax()),
                in -> new ClampTransform(in.getFloat("min"), in.getFloat("max")));
        transform("Invert", InvertTransform.class,
                (t, o) -> { },
                in -> new InvertTransform());
        transform("Terrace", TerraceTransform.class,
                (t, o) -> o.put("levels", t.getLevels()).put("smoothness", t.getSmoothness())
                        .put("inverted", t.isInverted()),
                in -> new TerraceTransform(in.getInt("levels"), in.getFloat("smoothness"), in.getBool("inverted")));
        transform("Quantize", QuantizeTransform.class,
                (t, o) -> o.put("steps", t.getSteps()).put("dithering", t.isDithering())
                        .put("ditherAmount", t.getDitherAmount()),
                in -> new QuantizeTransform(in.getFloatArray("steps"), in.getBool("dithering"),
                        in.getFloat("ditherAmount")));
        transform("Chained", ChainedTransform.class,
                (t, o) -> {
                    List<JsonValue> elements = new ArrayList<>();
                    for (NoiseTransform inner : t.getTransforms()) elements.add(encodeTransform(inner));
                    o.put("transforms", new JsonValue.JArray(elements, -1));
                },
                in -> {
                    List<NoiseTransform> inner = new ArrayList<>();
                    for (JsonObjectReader element : in.getObjectArray("transforms")) {
                        inner.add(decodeTransform(element));
                    }
                    return new ChainedTransform(inner);
                });
    }
}
