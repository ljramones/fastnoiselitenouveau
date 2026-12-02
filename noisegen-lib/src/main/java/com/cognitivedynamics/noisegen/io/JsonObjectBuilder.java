package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.io.JsonValue.JArray;
import com.cognitivedynamics.noisegen.io.JsonValue.JBool;
import com.cognitivedynamics.noisegen.io.JsonValue.JNumber;
import com.cognitivedynamics.noisegen.io.JsonValue.JObject;
import com.cognitivedynamics.noisegen.io.JsonValue.JString;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Builds a JSON object in member order. Floats and doubles are written in the shortest
 * decimal form that parses back to the same value ({@link Float#toString(float)} and
 * {@link Double#toString(double)}, which are shortest-round-trip since JDK 19); non-finite
 * values become the strings {@code "NaN"}, {@code "Infinity"} and {@code "-Infinity"}.
 */
final class JsonObjectBuilder {

    private final LinkedHashMap<String, JsonValue> members = new LinkedHashMap<>();

    JsonObjectBuilder put(String key, JsonValue value) {
        members.put(key, value);
        return this;
    }

    JsonObjectBuilder put(String key, int value) {
        return put(key, new JNumber(Integer.toString(value), -1));
    }

    JsonObjectBuilder put(String key, float value) {
        return put(key, number(value));
    }

    JsonObjectBuilder put(String key, double value) {
        return put(key, number(value));
    }

    JsonObjectBuilder put(String key, boolean value) {
        return put(key, new JBool(value, -1));
    }

    JsonObjectBuilder put(String key, String value) {
        return put(key, new JString(value, -1));
    }

    JsonObjectBuilder put(String key, Enum<?> value) {
        return put(key, value.name());
    }

    JsonObjectBuilder put(String key, float[] values) {
        List<JsonValue> elements = new ArrayList<>(values.length);
        for (float v : values) elements.add(number(v));
        return put(key, new JArray(elements, -1));
    }

    JObject build() {
        return new JObject(members, -1);
    }

    static JsonValue number(float value) {
        if (Float.isNaN(value)) return new JString(JsonObjectReader.NAN, -1);
        if (Float.isInfinite(value)) {
            return new JString(value > 0 ? JsonObjectReader.POSITIVE_INFINITY : JsonObjectReader.NEGATIVE_INFINITY, -1);
        }
        return new JNumber(Float.toString(value), -1);
    }

    static JsonValue number(double value) {
        if (Double.isNaN(value)) return new JString(JsonObjectReader.NAN, -1);
        if (Double.isInfinite(value)) {
            return new JString(value > 0 ? JsonObjectReader.POSITIVE_INFINITY : JsonObjectReader.NEGATIVE_INFINITY, -1);
        }
        return new JNumber(Double.toString(value), -1);
    }
}
