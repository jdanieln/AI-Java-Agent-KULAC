package agent.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal, dependency-free JSON parser and serializer using standard Java types:
 * {@link Map} for objects, {@link List} for arrays, {@link String}, {@link Number},
 * {@link Boolean}, and {@code null}.
 *
 * <p>This keeps the project 100% pure JDK with zero external JAR dependencies while
 * supporting nested payloads required by the Gemini REST API and local storage.
 */
public final class JsonUtil {

    private JsonUtil() {
        // Utility class; prevent instantiation.
    }

    /**
     * Parses a JSON string into standard Java objects.
     *
     * @param json Raw JSON text.
     * @return Parsed object ({@code Map}, {@code List}, {@code String}, {@code Number}, {@code Boolean}, or {@code null}).
     */
    public static Object parse(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON input must not be blank.");
        }
        Parser parser = new Parser(json);
        Object value = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd()) {
            throw new IllegalArgumentException("Unexpected trailing characters in JSON at index " + parser.pos);
        }
        return value;
    }

    /**
     * Convenience wrapper that parses a JSON string expected to represent a JSON object.
     *
     * @param json Raw JSON object string.
     * @return Parsed map preserving insertion order.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        Object parsed = parse(json);
        if (!(parsed instanceof Map<?, ?>)) {
            throw new IllegalArgumentException("Expected a JSON object at root.");
        }
        return (Map<String, Object>) parsed;
    }

    /**
     * Serializes standard Java types into compact JSON text.
     *
     * @param value Value to serialize.
     * @return Valid JSON string.
     */
    public static String stringify(Object value) {
        StringBuilder sb = new StringBuilder();
        writeJson(value, sb, false, 0);
        return sb.toString();
    }

    /**
     * Serializes standard Java types into indented human-readable JSON text.
     *
     * @param value Value to serialize.
     * @return Pretty-printed JSON string.
     */
    public static String stringifyPretty(Object value) {
        StringBuilder sb = new StringBuilder();
        writeJson(value, sb, true, 0);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeJson(Object value, StringBuilder sb, boolean pretty, int indent) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String str) {
            writeEscapedString(str, sb);
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> rawMap) {
            Map<Object, Object> map = (Map<Object, Object>) rawMap;
            if (map.isEmpty()) {
                sb.append("{}");
                return;
            }
            sb.append('{');
            int i = 0;
            for (Map.Entry<Object, Object> entry : map.entrySet()) {
                if (i++ > 0) {
                    sb.append(',');
                }
                if (pretty) {
                    sb.append('\n').append("  ".repeat(indent + 1));
                }
                writeEscapedString(String.valueOf(entry.getKey()), sb);
                sb.append(pretty ? ": " : ":");
                writeJson(entry.getValue(), sb, pretty, indent + 1);
            }
            if (pretty) {
                sb.append('\n').append("  ".repeat(indent));
            }
            sb.append('}');
        } else if (value instanceof List<?> list) {
            if (list.isEmpty()) {
                sb.append("[]");
                return;
            }
            sb.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                if (pretty) {
                    sb.append('\n').append("  ".repeat(indent + 1));
                }
                writeJson(list.get(i), sb, pretty, indent + 1);
            }
            if (pretty) {
                sb.append('\n').append("  ".repeat(indent));
            }
            sb.append(']');
        } else {
            writeEscapedString(String.valueOf(value), sb);
        }
    }

    private static void writeEscapedString(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    private static final class Parser {
        private final String input;
        private int pos;

        Parser(String input) {
            this.input = input;
        }

        boolean isAtEnd() {
            return pos >= input.length();
        }

        void skipWhitespace() {
            while (!isAtEnd() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        Object parseValue() {
            skipWhitespace();
            if (isAtEnd()) {
                throw new IllegalArgumentException("Unexpected end of JSON.");
            }
            char c = input.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't', 'f' -> parseBoolean();
                case 'n' -> parseNull();
                default -> {
                    if (c == '-' || Character.isDigit(c)) {
                        yield parseNumber();
                    }
                    throw new IllegalArgumentException("Unexpected token '" + c + "' at index " + pos);
                }
            };
        }

        Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (peek('}')) {
                    pos++;
                    break;
                }
                expect(',');
            }
            return map;
        }

        List<Object> parseArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    pos++;
                    break;
                }
                expect(',');
            }
            return list;
        }

        String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (!isAtEnd()) {
                char c = input.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (isAtEnd()) {
                        throw new IllegalArgumentException("Incomplete escape sequence at end of JSON.");
                    }
                    char esc = input.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > input.length()) {
                                throw new IllegalArgumentException("Incomplete unicode escape at index " + pos);
                            }
                            String hex = input.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape '\\" + esc + "' at index " + pos);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string literal.");
        }

        Boolean parseBoolean() {
            if (input.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (input.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("Invalid boolean at index " + pos);
        }

        Object parseNull() {
            if (input.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new IllegalArgumentException("Invalid null literal at index " + pos);
        }

        Number parseNumber() {
            int start = pos;
            if (peek('-')) {
                pos++;
            }
            while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
            boolean isDecimal = false;
            if (peek('.')) {
                isDecimal = true;
                pos++;
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            if (peek('e') || peek('E')) {
                isDecimal = true;
                pos++;
                if (peek('+') || peek('-')) {
                    pos++;
                }
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            String numStr = input.substring(start, pos);
            if (isDecimal) {
                return Double.parseDouble(numStr);
            }
            long longVal = Long.parseLong(numStr);
            if (longVal >= Integer.MIN_VALUE && longVal <= Integer.MAX_VALUE) {
                return (int) longVal;
            }
            return longVal;
        }

        boolean peek(char expected) {
            return !isAtEnd() && input.charAt(pos) == expected;
        }

        void expect(char expected) {
            if (isAtEnd() || input.charAt(pos) != expected) {
                throw new IllegalArgumentException(
                        "Expected '" + expected + "' at index " + pos
                );
            }
            pos++;
        }
    }
}
