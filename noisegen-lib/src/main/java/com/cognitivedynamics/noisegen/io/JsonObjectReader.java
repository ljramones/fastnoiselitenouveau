package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.io.JsonValue.JArray;
import com.cognitivedynamics.noisegen.io.JsonValue.JBool;
import com.cognitivedynamics.noisegen.io.JsonValue.JNumber;
import com.cognitivedynamics.noisegen.io.JsonValue.JObject;
import com.cognitivedynamics.noisegen.io.JsonValue.JString;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Typed, path-aware access to the members of one JSON object. Every field is required, and
 * {@link #finish()} rejects members that were never read, so typos cannot be silently ignored.
 */
final class JsonObjectReader {

    static final String NAN = "NaN";
    static final String POSITIVE_INFINITY = "Infinity";
    static final String NEGATIVE_INFINITY = "-Infinity";

    private final JObject object;
    private final String path;
    private final Set<String> read = new HashSet<>();

    private JsonObjectReader(JObject object, String path) {
        this.object = object;
        this.path = path;
    }

    static JsonObjectReader of(JsonValue value, String path) {
        if (!(value instanceof JObject object)) {
            throw new JsonFormatException(path, value.offset(), "expected an object but found " + value.kind());
        }
        return new JsonObjectReader(object, path);
    }

    String path() {
        return path;
    }

    boolean has(String key) {
        return object.members().containsKey(key);
    }

    /** Offset of a member's value, or of this object if the member is absent. */
    int offsetOf(String key) {
        JsonValue value = object.members().get(key);
        return value == null ? object.offset() : value.offset();
    }

    JsonFormatException error(String detail, Throwable cause) {
        return new JsonFormatException(path, object.offset(), detail, cause);
    }

    private String childPath(String key) {
        return path + "." + key;
    }

    private static JsonFormatException mismatch(String path, JsonValue value, String expected) {
        String found = value instanceof JString s ? "string \"" + s.value() + "\"" : value.kind();
        return new JsonFormatException(path, value.offset(), "expected " + expected + " but found " + found);
    }

    private JsonValue require(String key) {
        JsonValue value = object.members().get(key);
        if (value == null) {
            throw new JsonFormatException(path, object.offset(), "missing required field \"" + key + "\"");
        }
        read.add(key);
        return value;
    }

    int getInt(String key) {
        return parseInt(require(key), childPath(key));
    }

    float getFloat(String key) {
        return parseFloat(require(key), childPath(key));
    }

    double getDouble(String key) {
        return parseDouble(require(key), childPath(key));
    }

    boolean getBool(String key) {
        JsonValue value = require(key);
        if (value instanceof JBool b) return b.value();
        throw mismatch(childPath(key), value, "a boolean");
    }

    String getString(String key) {
        JsonValue value = require(key);
        if (value instanceof JString s) return s.value();
        throw mismatch(childPath(key), value, "a string");
    }

    <E extends Enum<E>> E getEnum(String key, E[] values) {
        JsonValue value = require(key);
        if (!(value instanceof JString s)) throw mismatch(childPath(key), value, "a string");
        for (E e : values) {
            if (e.name().equals(s.value())) return e;
        }
        String[] names = new String[values.length];
        for (int i = 0; i < values.length; i++) names[i] = values[i].name();
        throw new JsonFormatException(childPath(key), value.offset(),
                "unknown value \"" + s.value() + "\"; expected one of " + Arrays.toString(names));
    }

    JsonObjectReader getObject(String key) {
        return of(require(key), childPath(key));
    }

    /** Readers for the elements of an array of objects. */
    List<JsonObjectReader> getObjectArray(String key) {
        JsonValue value = require(key);
        if (!(value instanceof JArray array)) throw mismatch(childPath(key), value, "an array");
        List<JsonObjectReader> result = new ArrayList<>(array.elements().size());
        for (int i = 0; i < array.elements().size(); i++) {
            result.add(of(array.elements().get(i), childPath(key) + "[" + i + "]"));
        }
        return result;
    }

    float[] getFloatArray(String key) {
        JsonValue value = require(key);
        if (!(value instanceof JArray array)) throw mismatch(childPath(key), value, "an array");
        float[] result = new float[array.elements().size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = parseFloat(array.elements().get(i), childPath(key) + "[" + i + "]");
        }
        return result;
    }

    /** Fail on any member that was not read. */
    void finish() {
        for (var member : object.members().entrySet()) {
            if (!read.contains(member.getKey())) {
                List<String> expected = new ArrayList<>(read);
                expected.sort(null);
                throw new JsonFormatException(childPath(member.getKey()), member.getValue().offset(),
                        "unknown field \"" + member.getKey() + "\"; expected only " + expected);
            }
        }
    }

    private static int parseInt(JsonValue value, String path) {
        if (!(value instanceof JNumber n)) throw mismatch(path, value, "an integer");
        String text = n.text();
        if (text.indexOf('.') >= 0 || text.indexOf('e') >= 0 || text.indexOf('E') >= 0) {
            throw new JsonFormatException(path, value.offset(), "expected an integer but found " + text);
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new JsonFormatException(path, value.offset(), "integer " + text + " is out of the 32-bit range", e);
        }
    }

    private static float parseFloat(JsonValue value, String path) {
        if (value instanceof JString s) {
            return switch (s.value()) {
                case NAN -> Float.NaN;
                case POSITIVE_INFINITY -> Float.POSITIVE_INFINITY;
                case NEGATIVE_INFINITY -> Float.NEGATIVE_INFINITY;
                default -> throw mismatch(path, value, "a number, \"NaN\", \"Infinity\" or \"-Infinity\"");
            };
        }
        if (!(value instanceof JNumber n)) {
            throw mismatch(path, value, "a number, \"NaN\", \"Infinity\" or \"-Infinity\"");
        }
        // Parse the decimal text directly as a float: going through double could round twice.
        float result = Float.parseFloat(n.text());
        if (Float.isInfinite(result)) {
            throw new JsonFormatException(path, value.offset(), "number " + n.text() + " is out of float range");
        }
        return result;
    }

    private static double parseDouble(JsonValue value, String path) {
        if (value instanceof JString s) {
            return switch (s.value()) {
                case NAN -> Double.NaN;
                case POSITIVE_INFINITY -> Double.POSITIVE_INFINITY;
                case NEGATIVE_INFINITY -> Double.NEGATIVE_INFINITY;
                default -> throw mismatch(path, value, "a number, \"NaN\", \"Infinity\" or \"-Infinity\"");
            };
        }
        if (!(value instanceof JNumber n)) {
            throw mismatch(path, value, "a number, \"NaN\", \"Infinity\" or \"-Infinity\"");
        }
        double result = Double.parseDouble(n.text());
        if (Double.isInfinite(result)) {
            throw new JsonFormatException(path, value.offset(), "number " + n.text() + " is out of double range");
        }
        return result;
    }
}
