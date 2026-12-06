package vn.noma.shop.http;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bộ đọc/ghi JSON tối giản (không cần thư viện ngoài).
 * parse: object -> LinkedHashMap, array -> ArrayList, số nguyên -> Long, số thực -> Double, true/false -> Boolean, null -> null.
 * stringify: nhận Map, Collection, String, Number, Boolean, null.
 */
public final class Json {
    private Json() {}

    public static final class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public JsonException(String message) {
            super(message, null, false, false);
        }
    }

    public static Object parse(String text) {
        Parser p = new Parser(text);
        Object v = p.value(0);
        p.skipWs();
        if (p.i != p.s.length()) throw p.error("Unexpected trailing characters");
        return v;
    }

    /* ------------------------------ parser ------------------------------ */

    private static final class Parser {
        final String s;
        int i = 0;

        Parser(String s) {
            this.s = s;
        }

        JsonException error(String msg) {
            return new JsonException(msg + " at position " + i);
        }

        void skipWs() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
                else break;
            }
        }

        Object value(int depth) {
            if (depth > 64) throw error("Nesting too deep");
            skipWs();
            if (i >= s.length()) throw error("Unexpected end of input");
            char c = s.charAt(i);
            switch (c) {
                case '{': return object(depth);
                case '[': return array(depth);
                case '"': return string();
                case 't': return literal("true", Boolean.TRUE);
                case 'f': return literal("false", Boolean.FALSE);
                case 'n': return literal("null", null);
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) return number();
                    throw error("Unexpected character '" + c + "'");
            }
        }

        Object literal(String word, Object result) {
            if (!s.startsWith(word, i)) throw error("Invalid literal");
            i += word.length();
            return result;
        }

        Map<String, Object> object(int depth) {
            i++; // {
            Map<String, Object> map = new LinkedHashMap<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return map;
            }
            while (true) {
                skipWs();
                if (i >= s.length() || s.charAt(i) != '"') throw error("Expected string key");
                String key = string();
                skipWs();
                if (i >= s.length() || s.charAt(i) != ':') throw error("Expected ':'");
                i++;
                map.put(key, value(depth + 1));
                skipWs();
                if (i >= s.length()) throw error("Unexpected end of input");
                char c = s.charAt(i++);
                if (c == ',') continue;
                if (c == '}') return map;
                throw error("Expected ',' or '}'");
            }
        }

        List<Object> array(int depth) {
            i++; // [
            List<Object> list = new ArrayList<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return list;
            }
            while (true) {
                list.add(value(depth + 1));
                skipWs();
                if (i >= s.length()) throw error("Unexpected end of input");
                char c = s.charAt(i++);
                if (c == ',') continue;
                if (c == ']') return list;
                throw error("Expected ',' or ']'");
            }
        }

        String string() {
            i++; // opening quote
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw error("Unterminated string");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw error("Control character in string");
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (i >= s.length()) throw error("Unterminated escape");
                char e = s.charAt(i++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw error("Invalid unicode escape");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw error("Invalid unicode escape");
                        }
                        i += 4;
                        break;
                    default:
                        throw error("Invalid escape");
                }
            }
        }

        boolean digitAt(int pos) {
            return pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9';
        }

        Object number() {
            int start = i;
            if (s.charAt(i) == '-') i++;
            if (!digitAt(i)) throw error("Invalid number");
            if (s.charAt(i) == '0') i++;
            else while (digitAt(i)) i++;
            boolean fractional = false;
            if (i < s.length() && s.charAt(i) == '.') {
                fractional = true;
                i++;
                if (!digitAt(i)) throw error("Invalid number");
                while (digitAt(i)) i++;
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                fractional = true;
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                if (!digitAt(i)) throw error("Invalid number");
                while (digitAt(i)) i++;
            }
            String text = s.substring(start, i);
            if (!fractional) {
                try {
                    return Long.parseLong(text);
                } catch (NumberFormatException ex) {
                    return Double.parseDouble(text);
                }
            }
            return Double.parseDouble(text);
        }
    }

    /* ----------------------------- stringify ----------------------------- */

    public static String stringify(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value);
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object v) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String str) {
            writeString(sb, str);
        } else if (v instanceof Boolean b) {
            sb.append(b ? "true" : "false");
        } else if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new IllegalArgumentException("Cannot serialize " + d);
            sb.append(d);
        } else if (v instanceof Number n) {
            sb.append(n);
        } else if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                writeString(sb, String.valueOf(e.getKey()));
                sb.append(':');
                write(sb, e.getValue());
            }
            sb.append('}');
        } else if (v instanceof Collection<?> c) {
            sb.append('[');
            boolean first = true;
            for (Object o : c) {
                if (!first) sb.append(',');
                first = false;
                write(sb, o);
            }
            sb.append(']');
        } else {
            throw new IllegalArgumentException("Cannot serialize " + v.getClass().getName());
        }
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }
}
