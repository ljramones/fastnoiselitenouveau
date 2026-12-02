package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.io.JsonValue.JArray;
import com.cognitivedynamics.noisegen.io.JsonValue.JBool;
import com.cognitivedynamics.noisegen.io.JsonValue.JNull;
import com.cognitivedynamics.noisegen.io.JsonValue.JNumber;
import com.cognitivedynamics.noisegen.io.JsonValue.JObject;
import com.cognitivedynamics.noisegen.io.JsonValue.JString;

import java.util.Iterator;
import java.util.Map;

/**
 * Canonical pretty printer: two-space indentation, members in insertion order, arrays of
 * scalars on one line, numbers written with their stored text. The same tree always produces
 * the same text.
 */
final class JsonWriter {

    private final StringBuilder out = new StringBuilder();

    private JsonWriter() {
    }

    static String write(JsonValue value) {
        JsonWriter writer = new JsonWriter();
        writer.value(value, 0);
        return writer.out.toString();
    }

    private void indent(int level) {
        for (int i = 0; i < level; i++) out.append("  ");
    }

    private void value(JsonValue value, int level) {
        switch (value) {
            case JObject o -> object(o, level);
            case JArray a -> array(a, level);
            case JString s -> string(s.value());
            case JNumber n -> out.append(n.text());
            case JBool b -> out.append(b.value());
            case JNull n -> out.append("null");
        }
    }

    private void object(JObject object, int level) {
        if (object.members().isEmpty()) {
            out.append("{}");
            return;
        }
        out.append("{\n");
        Iterator<Map.Entry<String, JsonValue>> it = object.members().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, JsonValue> member = it.next();
            indent(level + 1);
            string(member.getKey());
            out.append(": ");
            value(member.getValue(), level + 1);
            if (it.hasNext()) out.append(',');
            out.append('\n');
        }
        indent(level);
        out.append('}');
    }

    private void array(JArray array, int level) {
        if (array.elements().isEmpty()) {
            out.append("[]");
            return;
        }
        boolean scalars = array.elements().stream().noneMatch(e -> e instanceof JObject || e instanceof JArray);
        if (scalars) {
            out.append('[');
            for (int i = 0; i < array.elements().size(); i++) {
                if (i > 0) out.append(", ");
                value(array.elements().get(i), level);
            }
            out.append(']');
            return;
        }
        out.append("[\n");
        for (int i = 0; i < array.elements().size(); i++) {
            indent(level + 1);
            value(array.elements().get(i), level + 1);
            if (i + 1 < array.elements().size()) out.append(',');
            out.append('\n');
        }
        indent(level);
        out.append(']');
    }

    private void string(String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
