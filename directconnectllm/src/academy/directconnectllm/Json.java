package academy.directconnectllm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal JSON parser: objects, arrays, strings, numbers, booleans, null. No dependencies. */
final class Json {
  private final String s;
  private int i;

  private Json(String s) { this.s = s; }

  static Object parse(String text) {
    Json p = new Json(text);
    Object v = p.value();
    p.ws();
    if (p.i != p.s.length()) throw new IllegalArgumentException("trailing JSON at " + p.i);
    return v;
  }

  private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

  private Object value() {
    ws();
    if (i >= s.length()) throw new IllegalArgumentException("unexpected end of JSON");
    char c = s.charAt(i);
    if (c == '{') return object();
    if (c == '[') return array();
    if (c == '"') return string();
    if (c == 't') { expect("true"); return Boolean.TRUE; }
    if (c == 'f') { expect("false"); return Boolean.FALSE; }
    if (c == 'n') { expect("null"); return null; }
    return number();
  }

  private void expect(String lit) {
    if (!s.startsWith(lit, i)) throw new IllegalArgumentException("bad JSON literal at " + i);
    i += lit.length();
  }

  private Map<String, Object> object() {
    Map<String, Object> m = new LinkedHashMap<String, Object>();
    i++; ws();
    if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
    while (true) {
      ws();
      String k = string();
      ws();
      if (i >= s.length() || s.charAt(i) != ':') throw new IllegalArgumentException("expected ':' at " + i);
      i++;
      m.put(k, value());
      ws();
      if (i >= s.length()) throw new IllegalArgumentException("unterminated object");
      char c = s.charAt(i++);
      if (c == '}') return m;
      if (c != ',') throw new IllegalArgumentException("expected ',' at " + (i - 1));
    }
  }

  private List<Object> array() {
    List<Object> list = new ArrayList<Object>();
    i++; ws();
    if (i < s.length() && s.charAt(i) == ']') { i++; return list; }
    while (true) {
      list.add(value());
      ws();
      if (i >= s.length()) throw new IllegalArgumentException("unterminated array");
      char c = s.charAt(i++);
      if (c == ']') return list;
      if (c != ',') throw new IllegalArgumentException("expected ',' at " + (i - 1));
    }
  }

  private String string() {
    if (s.charAt(i) != '"') throw new IllegalArgumentException("expected string at " + i);
    i++;
    StringBuilder b = new StringBuilder();
    while (i < s.length()) {
      char c = s.charAt(i++);
      if (c == '"') return b.toString();
      if (c == '\\') {
        if (i >= s.length()) break;
        char e = s.charAt(i++);
        switch (e) {
          case '"': b.append('"'); break;
          case '\\': b.append('\\'); break;
          case '/': b.append('/'); break;
          case 'b': b.append('\b'); break;
          case 'f': b.append('\f'); break;
          case 'n': b.append('\n'); break;
          case 'r': b.append('\r'); break;
          case 't': b.append('\t'); break;
          case 'u':
            if (i + 4 > s.length()) throw new IllegalArgumentException("bad \\u escape");
            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
            i += 4;
            break;
          default: throw new IllegalArgumentException("bad escape \\" + e);
        }
      } else {
        b.append(c);
      }
    }
    throw new IllegalArgumentException("unterminated string");
  }

  private Number number() {
    int start = i;
    while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
    if (start == i) throw new IllegalArgumentException("bad JSON value at " + i);
    String n = s.substring(start, i);
    try {
      if (n.indexOf('.') < 0 && n.indexOf('e') < 0 && n.indexOf('E') < 0) return Long.valueOf(n);
      return Double.valueOf(n);
    } catch (NumberFormatException ex) {
      throw new IllegalArgumentException("bad number " + n);
    }
  }

  @SuppressWarnings("unchecked")
  static Map<String, Object> asObject(Object o) {
    if (!(o instanceof Map)) throw new IllegalArgumentException("expected JSON object");
    return (Map<String, Object>) o;
  }

  @SuppressWarnings("unchecked")
  static List<Object> asArray(Object o) {
    if (!(o instanceof List)) throw new IllegalArgumentException("expected JSON array");
    return (List<Object>) o;
  }

  static String str(Map<String, Object> m, String key) {
    Object v = m.get(key);
    return v == null ? "" : String.valueOf(v);
  }

  /** Boolean field; absent or non-boolean reads as false. */
  static boolean bool(Map<String, Object> m, String key) {
    Object v = m.get(key);
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  /** JSON string literal for s, quotes included. */
  static String quote(String s) {
    StringBuilder b = new StringBuilder("\"");
    for (int k = 0; k < s.length(); k++) {
      char c = s.charAt(k);
      switch (c) {
        case '"': b.append("\\\""); break;
        case '\\': b.append("\\\\"); break;
        case '\n': b.append("\\n"); break;
        case '\r': b.append("\\r"); break;
        case '\t': b.append("\\t"); break;
        default:
          if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
          else b.append(c);
      }
    }
    return b.append('"').toString();
  }

  static long lng(Map<String, Object> m, String key) {
    Object v = m.get(key);
    if (v instanceof Number) return ((Number) v).longValue();
    return Long.parseLong(String.valueOf(v));
  }
}
