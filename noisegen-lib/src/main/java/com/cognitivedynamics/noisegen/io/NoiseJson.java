package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.NoiseSettings;
import com.cognitivedynamics.noisegen.graph.NoiseNode;

import java.util.Set;

/**
 * [EXT] Dependency-free JSON serialization of {@link NoiseSettings} and noise graphs.
 *
 * <p>Documents are versioned objects. A settings document holds every facade setting; a graph
 * document holds a node tree in which each node names its type and lists all of its
 * parameters and inputs:
 * <pre>{@code
 * {
 *   "format": 1,
 *   "node": {
 *     "type": "FBm",
 *     "octaves": 5,
 *     "lacunarity": 2.0,
 *     "gain": 0.5,
 *     "weightedStrength": 0.0,
 *     "source": {
 *       "type": "Simplex",
 *       "smooth": false,
 *       "rotation": "None",
 *       "frequency": 0.01
 *     }
 *   }
 * }
 * }</pre>
 *
 * <p><b>Exactness.</b> Floats and doubles are written in the shortest decimal form that reads
 * back to the same value, and float fields are read directly as floats, so a parsed graph
 * evaluates bit-identically to the original. JSON has no non-finite numbers, so {@code NaN},
 * {@code Infinity} and {@code -Infinity} are written as those strings (NaN payloads are not
 * preserved). Output is canonical: serializing, parsing and serializing again yields the
 * same text.
 *
 * <p><b>Types.</b> Node and transform types are looked up in an explicit registry by exact
 * class; see {@link #nodeTypes()} and {@link #transformTypes()}. Custom {@code NoiseNode}
 * implementations, subclasses of built-in nodes or transforms, and lambda transforms have no
 * portable form, and writing them throws {@link UnsupportedOperationException}. A node that
 * appears more than once in a graph is written once per use and read back as separate,
 * equivalent nodes.
 *
 * <p><b>Strictness.</b> Reading rejects malformed JSON, unsupported format versions, unknown
 * node or transform types, missing fields, unknown fields, values of the wrong type,
 * non-integral or out-of-range integers, finite numbers that overflow their field's type, and
 * parameter values the node constructors reject. Every failure is a
 * {@link JsonFormatException} naming the JSON path and/or character offset.
 *
 * <p>This class is stateless and thread-safe.
 */
public final class NoiseJson {

    /** The format version written by this library and the only one it reads. */
    public static final int FORMAT_VERSION = 1;

    private NoiseJson() {
    }

    /**
     * Serialize settings as a versioned JSON document.
     *
     * @param settings the settings to write
     * @return canonical JSON text
     * @throws IllegalArgumentException if {@code settings} is null
     */
    public static String toJson(NoiseSettings settings) {
        if (settings == null) throw new IllegalArgumentException("Settings cannot be null");
        return JsonWriter.write(new JsonObjectBuilder()
                .put("format", FORMAT_VERSION)
                .put("settings", GraphCodec.encodeSettings(settings))
                .build());
    }

    /**
     * Serialize a node tree as a versioned JSON document.
     *
     * @param node the root node
     * @return canonical JSON text
     * @throws IllegalArgumentException if {@code node} is null
     * @throws UnsupportedOperationException if the tree contains a node or transform with no
     *         JSON form (a custom implementation, a subclass, or a lambda transform)
     */
    public static String toJson(NoiseNode node) {
        if (node == null) throw new IllegalArgumentException("Node cannot be null");
        return JsonWriter.write(new JsonObjectBuilder()
                .put("format", FORMAT_VERSION)
                .put("node", GraphCodec.encodeNode(node))
                .build());
    }

    /**
     * Read settings written by {@link #toJson(NoiseSettings)}.
     *
     * @param json the JSON text
     * @return the settings
     * @throws JsonFormatException if the text is not a valid settings document
     * @throws IllegalArgumentException if {@code json} is null
     */
    public static NoiseSettings parseSettings(String json) {
        JsonObjectReader root = open(json, "settings");
        NoiseSettings settings = GraphCodec.decodeSettings(root.getObject("settings"));
        root.finish();
        return settings;
    }

    /**
     * Read a node tree written by {@link #toJson(NoiseNode)}.
     *
     * @param json the JSON text
     * @return the root node
     * @throws JsonFormatException if the text is not a valid graph document
     * @throws IllegalArgumentException if {@code json} is null
     */
    public static NoiseNode parseNode(String json) {
        JsonObjectReader root = open(json, "node");
        NoiseNode node = GraphCodec.decodeNode(root.getObject("node"));
        root.finish();
        return node;
    }

    /**
     * The node type names that can be written and read, in registry order.
     *
     * @return an unmodifiable set of node type names
     */
    public static Set<String> nodeTypes() {
        return GraphCodec.nodeTypes();
    }

    /**
     * The transform type names that can be written and read, in registry order.
     *
     * @return an unmodifiable set of transform type names
     */
    public static Set<String> transformTypes() {
        return GraphCodec.transformTypes();
    }

    private static JsonObjectReader open(String json, String payload) {
        JsonObjectReader root = JsonObjectReader.of(JsonParser.parse(json), "$");
        int format = root.getInt("format");
        if (format != FORMAT_VERSION) {
            throw new JsonFormatException("$.format", root.offsetOf("format"),
                    "unsupported format version " + format + "; this library reads version " + FORMAT_VERSION);
        }
        if (!root.has(payload)) {
            String other = payload.equals("node") ? "settings" : "node";
            String hint = root.has(other) ? " (this is a " + other + " document)" : "";
            throw root.error("missing required field \"" + payload + "\"" + hint, null);
        }
        return root;
    }
}
