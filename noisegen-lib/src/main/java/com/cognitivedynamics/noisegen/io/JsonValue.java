package com.cognitivedynamics.noisegen.io;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * Minimal JSON document model. Numbers keep their source text so that each reader can parse
 * them at the target precision (a float parsed through a double can round twice).
 * {@code offset} is the value's position in the parsed text, or -1 for values built in memory.
 */
sealed interface JsonValue {

    int offset();

    /** Human-readable kind for error messages. */
    String kind();

    record JObject(LinkedHashMap<String, JsonValue> members, int offset) implements JsonValue {
        public String kind() {
            return "an object";
        }
    }

    record JArray(List<JsonValue> elements, int offset) implements JsonValue {
        public String kind() {
            return "an array";
        }
    }

    record JString(String value, int offset) implements JsonValue {
        public String kind() {
            return "a string";
        }
    }

    record JNumber(String text, int offset) implements JsonValue {
        public String kind() {
            return "a number";
        }
    }

    record JBool(boolean value, int offset) implements JsonValue {
        public String kind() {
            return "a boolean";
        }
    }

    record JNull(int offset) implements JsonValue {
        public String kind() {
            return "null";
        }
    }
}
