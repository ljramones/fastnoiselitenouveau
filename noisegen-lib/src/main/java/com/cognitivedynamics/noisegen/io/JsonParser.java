package com.cognitivedynamics.noisegen.io;

import com.cognitivedynamics.noisegen.io.JsonValue.JArray;
import com.cognitivedynamics.noisegen.io.JsonValue.JBool;
import com.cognitivedynamics.noisegen.io.JsonValue.JNull;
import com.cognitivedynamics.noisegen.io.JsonValue.JNumber;
import com.cognitivedynamics.noisegen.io.JsonValue.JObject;
import com.cognitivedynamics.noisegen.io.JsonValue.JString;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Strict RFC 8259 JSON parser. Rejects trailing content, duplicate object keys, unescaped
 * control characters, leading zeros, and nesting deeper than {@link #MAX_DEPTH}. Every error
 * carries the character offset at which it was detected.
 */
final class JsonParser {

    /** Maximum nesting of arrays and objects, which bounds the recursion depth. */
    static final int MAX_DEPTH = 512;

    private final String text;
    private int pos;
    private int depth;

    private JsonParser(String text) {
        this.text = text;
    }

    static JsonValue parse(String text) {
        if (text == null) throw new IllegalArgumentException("JSON text cannot be null");
        JsonParser parser = new JsonParser(text);
        parser.skipWhitespace();
        if (parser.pos >= text.length()) throw parser.error("empty input; expected a JSON value");
        JsonValue value = parser.readValue();
        parser.skipWhitespace();
        if (parser.pos < text.length()) {
            throw parser.error("unexpected " + parser.describeCurrent() + " after the end of the JSON value");
        }
        return value;
    }

    private JsonFormatException error(String detail) {
        return new JsonFormatException(null, pos, "malformed JSON: " + detail);
    }

    private String describeCurrent() {
        if (pos >= text.length()) return "end of input";
        char c = text.charAt(pos);
        if (c < 0x20) return String.format("control character U+%04X", (int) c);
        return "'" + c + "'";
    }

    private void skipWhitespace() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            pos++;
        }
    }

    private JsonValue readValue() {
        if (pos >= text.length()) throw error("unexpected end of input; expected a value");
        char c = text.charAt(pos);
        return switch (c) {
            case '{' -> readObject();
            case '[' -> readArray();
            case '"' -> {
                int start = pos;
                yield new JString(readString(), start);
            }
            case 't' -> readLiteral("true", new JBool(true, pos));
            case 'f' -> readLiteral("false", new JBool(false, pos));
            case 'n' -> readLiteral("null", new JNull(pos));
            default -> {
                if (c == '-' || (c >= '0' && c <= '9')) yield readNumber();
                throw error("unexpected " + describeCurrent() + "; expected a value");
            }
        };
    }

    private JsonValue readLiteral(String literal, JsonValue value) {
        if (!text.startsWith(literal, pos)) throw error("invalid literal; expected '" + literal + "'");
        pos += literal.length();
        return value;
    }

    private void enter() {
        if (++depth > MAX_DEPTH) throw error("nesting deeper than " + MAX_DEPTH + " levels");
    }

    private JObject readObject() {
        int start = pos;
        enter();
        pos++; // '{'
        LinkedHashMap<String, JsonValue> members = new LinkedHashMap<>();
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == '}') {
            pos++;
            depth--;
            return new JObject(members, start);
        }
        while (true) {
            skipWhitespace();
            if (pos >= text.length() || text.charAt(pos) != '"') {
                throw error("unexpected " + describeCurrent() + "; expected a string key");
            }
            int keyOffset = pos;
            String key = readString();
            if (members.containsKey(key)) {
                pos = keyOffset;
                throw error("duplicate key \"" + key + "\"");
            }
            skipWhitespace();
            expect(':');
            skipWhitespace();
            members.put(key, readValue());
            skipWhitespace();
            if (pos >= text.length()) throw error("unexpected end of input; expected ',' or '}'");
            char c = text.charAt(pos);
            if (c == ',') {
                pos++;
            } else if (c == '}') {
                pos++;
                depth--;
                return new JObject(members, start);
            } else {
                throw error("unexpected " + describeCurrent() + "; expected ',' or '}'");
            }
        }
    }

    private JArray readArray() {
        int start = pos;
        enter();
        pos++; // '['
        List<JsonValue> elements = new ArrayList<>();
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == ']') {
            pos++;
            depth--;
            return new JArray(elements, start);
        }
        while (true) {
            skipWhitespace();
            elements.add(readValue());
            skipWhitespace();
            if (pos >= text.length()) throw error("unexpected end of input; expected ',' or ']'");
            char c = text.charAt(pos);
            if (c == ',') {
                pos++;
            } else if (c == ']') {
                pos++;
                depth--;
                return new JArray(elements, start);
            } else {
                throw error("unexpected " + describeCurrent() + "; expected ',' or ']'");
            }
        }
    }

    private void expect(char expected) {
        if (pos >= text.length() || text.charAt(pos) != expected) {
            throw error("unexpected " + describeCurrent() + "; expected '" + expected + "'");
        }
        pos++;
    }

    private String readString() {
        pos++; // opening quote
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= text.length()) throw error("unterminated string");
            char c = text.charAt(pos);
            if (c == '"') {
                pos++;
                return sb.toString();
            }
            if (c < 0x20) throw error("unescaped " + describeCurrent() + " in string");
            if (c != '\\') {
                sb.append(c);
                pos++;
                continue;
            }
            pos++;
            if (pos >= text.length()) throw error("unterminated escape sequence");
            char e = text.charAt(pos);
            switch (e) {
                case '"' -> sb.append('"');
                case '\\' -> sb.append('\\');
                case '/' -> sb.append('/');
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'u' -> {
                    if (pos + 5 > text.length()) throw error("truncated \\u escape");
                    int code = 0;
                    for (int i = 1; i <= 4; i++) {
                        int digit = hexDigit(text.charAt(pos + i));
                        if (digit < 0) {
                            pos += i;
                            throw error("invalid hex digit " + describeCurrent() + " in \\u escape");
                        }
                        code = code * 16 + digit;
                    }
                    sb.append((char) code);
                    pos += 4;
                }
                default -> throw error("invalid escape sequence '\\" + e + "'");
            }
            pos++;
        }
    }

    private JNumber readNumber() {
        int start = pos;
        if (text.charAt(pos) == '-') pos++;
        if (pos >= text.length() || !isDigit(text.charAt(pos))) {
            throw error("invalid number; expected a digit");
        }
        if (text.charAt(pos) == '0') {
            pos++;
            if (pos < text.length() && isDigit(text.charAt(pos))) throw error("invalid number; leading zero");
        } else {
            while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
        }
        if (pos < text.length() && text.charAt(pos) == '.') {
            pos++;
            if (pos >= text.length() || !isDigit(text.charAt(pos))) {
                throw error("invalid number; expected a digit after '.'");
            }
            while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
        }
        if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
            pos++;
            if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) pos++;
            if (pos >= text.length() || !isDigit(text.charAt(pos))) {
                throw error("invalid number; expected a digit in the exponent");
            }
            while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
        }
        return new JNumber(text.substring(start, pos), start);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }
}
