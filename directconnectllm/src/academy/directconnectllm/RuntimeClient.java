package academy.directconnectllm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Direct connect to a local runtime. Two dialects:
 *  - Ollama native API at http://localhost:11434
 *    (/api/tags, /api/chat streaming NDJSON, /api/pull, /api/embed)
 *  - User-entered local OpenAI-compatible base URL (LM Studio,
 *    llama.cpp server): /v1/chat/completions SSE, /v1/embeddings.
 *    An API key, if entered, is memory-only: never persisted,
 *    never logged.
 * No cloud endpoints. When nothing answers, callers state that
 * plainly; nothing here simulates a reply.
 */
final class RuntimeClient {
  static final String OLLAMA_BASE = "http://localhost:11434";

  interface TokenSink { void onToken(String token); }
  interface PullSink { void onPull(String status, long completed, long total); }

  static final class Message {
    final String role, content;
    Message(String role, String content) { this.role = role; this.content = content; }
  }

  private static HttpURLConnection open(String url, String method,
      String apiKey, int readTimeoutMs) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setRequestMethod(method);
    c.setConnectTimeout(3000);
    c.setReadTimeout(readTimeoutMs);
    c.setRequestProperty("User-Agent", "DirectConnectLLM/0.1.0");
    if (apiKey != null && !apiKey.isEmpty())
      c.setRequestProperty("Authorization", "Bearer " + apiKey);
    return c;
  }

  private static void postJson(HttpURLConnection c, String json)
      throws IOException {
    byte[] body = json.getBytes(StandardCharsets.UTF_8);
    c.setDoOutput(true);
    c.setRequestProperty("Content-Type", "application/json");
    c.setFixedLengthStreamingMode(body.length);
    try (OutputStream out = c.getOutputStream()) { out.write(body); }
  }

  private static InputStream okStream(HttpURLConnection c, String what)
      throws IOException {
    int code = c.getResponseCode();
    if (code < 200 || code >= 300) {
      String detail = "";
      try (InputStream err = c.getErrorStream()) {
        if (err != null)
          detail = new String(Catalogue.readAll(err), StandardCharsets.UTF_8);
      } catch (Exception ignored) { }
      if (detail.length() > 300) detail = detail.substring(0, 300);
      throw new IOException(what + " failed: HTTP " + code
          + (detail.isEmpty() ? "" : " — " + detail.trim()));
    }
    return c.getInputStream();
  }

  private static String messagesJson(List<Message> msgs) {
    StringBuilder b = new StringBuilder("[");
    for (int i = 0; i < msgs.size(); i++) {
      if (i > 0) b.append(',');
      b.append("{\"role\":").append(Json.quote(msgs.get(i).role))
       .append(",\"content\":").append(Json.quote(msgs.get(i).content))
       .append('}');
    }
    return b.append(']').toString();
  }

  static String trimBase(String base) {
    String b = base.trim();
    while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
    return b;
  }

  /** OpenAI-compatible root: accept ".../v1" or a bare host root. */
  static String openAiRoot(String base) {
    String b = trimBase(base);
    return b.endsWith("/v1") ? b : b + "/v1";
  }

  // ---------- Ollama ----------

  /** Model names from GET /api/tags; throws when Ollama is absent. */
  static List<String> ollamaTags(String base) throws IOException {
    HttpURLConnection c = open(trimBase(base) + "/api/tags", "GET", null, 5000);
    String text;
    try (InputStream in = okStream(c, "Ollama /api/tags")) {
      text = new String(Catalogue.readAll(in), StandardCharsets.UTF_8);
    }
    Map<String, Object> root = Json.asObject(Json.parse(text));
    List<String> names = new ArrayList<String>();
    Object models = root.get("models");
    if (models instanceof List) {
      for (Object o : Json.asArray(models)) {
        String n = Json.str(Json.asObject(o), "name").trim();
        if (!n.isEmpty()) names.add(n);
      }
    }
    return names;
  }

  static boolean ollamaPresent(String base) {
    try { ollamaTags(base); return true; }
    catch (Exception e) { return false; }
  }

  /** Streaming chat; returns the full reply text. */
  static String ollamaChat(String base, String model, List<Message> msgs,
      TokenSink sink) throws IOException {
    String json = "{\"model\":" + Json.quote(model)
        + ",\"stream\":true,\"messages\":" + messagesJson(msgs) + "}";
    HttpURLConnection c = open(trimBase(base) + "/api/chat", "POST", null, 0);
    postJson(c, json);
    StringBuilder full = new StringBuilder();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(
        okStream(c, "Ollama /api/chat"), StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (line.trim().isEmpty()) continue;
        Map<String, Object> o = Json.asObject(Json.parse(line));
        Object msg = o.get("message");
        if (msg instanceof Map) {
          String tok = Json.str(Json.asObject(msg), "content");
          if (!tok.isEmpty()) { full.append(tok); if (sink != null) sink.onToken(tok); }
        }
        if (Json.bool(o, "done")) break;
      }
    }
    return full.toString();
  }

  /** Embedding via /api/embed; returns the vector. */
  static List<Double> ollamaEmbed(String base, String model, String input)
      throws IOException {
    String json = "{\"model\":" + Json.quote(model)
        + ",\"input\":" + Json.quote(input) + "}";
    HttpURLConnection c = open(trimBase(base) + "/api/embed", "POST", null, 120000);
    postJson(c, json);
    String text;
    try (InputStream in = okStream(c, "Ollama /api/embed")) {
      text = new String(Catalogue.readAll(in), StandardCharsets.UTF_8);
    }
    Map<String, Object> root = Json.asObject(Json.parse(text));
    Object emb = root.get("embeddings");
    if (emb instanceof List && !Json.asArray(emb).isEmpty())
      return doubles(Json.asArray(Json.asArray(emb).get(0)));
    Object single = root.get("embedding");
    if (single instanceof List) return doubles(Json.asArray(single));
    throw new IOException("Ollama /api/embed returned no embedding vector");
  }

  /** Pull a model through Ollama, streaming progress. */
  static void ollamaPull(String base, String model, PullSink sink)
      throws IOException {
    String json = "{\"model\":" + Json.quote(model) + ",\"stream\":true}";
    HttpURLConnection c = open(trimBase(base) + "/api/pull", "POST", null, 0);
    postJson(c, json);
    try (BufferedReader r = new BufferedReader(new InputStreamReader(
        okStream(c, "Ollama /api/pull"), StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (line.trim().isEmpty()) continue;
        Map<String, Object> o = Json.asObject(Json.parse(line));
        String status = Json.str(o, "status");
        long completed = o.get("completed") instanceof Number
            ? ((Number) o.get("completed")).longValue() : -1;
        long total = o.get("total") instanceof Number
            ? ((Number) o.get("total")).longValue() : -1;
        if (sink != null) sink.onPull(status, completed, total);
        if (o.get("error") != null)
          throw new IOException("Ollama pull error: " + o.get("error"));
      }
    }
  }

  // ---------- OpenAI-compatible (user-entered local endpoint) ----------

  static String openAiChat(String base, String apiKey, String model,
      List<Message> msgs, TokenSink sink) throws IOException {
    String json = "{\"model\":" + Json.quote(model)
        + ",\"stream\":true,\"messages\":" + messagesJson(msgs) + "}";
    HttpURLConnection c = open(openAiRoot(base) + "/chat/completions",
        "POST", apiKey, 0);
    postJson(c, json);
    StringBuilder full = new StringBuilder();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(
        okStream(c, "OpenAI-compatible /v1/chat/completions"),
        StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        line = line.trim();
        if (!line.startsWith("data:")) continue;
        String data = line.substring(5).trim();
        if (data.equals("[DONE]")) break;
        Map<String, Object> o = Json.asObject(Json.parse(data));
        Object choices = o.get("choices");
        if (!(choices instanceof List) || Json.asArray(choices).isEmpty())
          continue;
        Map<String, Object> first = Json.asObject(Json.asArray(choices).get(0));
        Object delta = first.get("delta");
        if (delta instanceof Map) {
          String tok = Json.str(Json.asObject(delta), "content");
          if (!tok.isEmpty()) { full.append(tok); if (sink != null) sink.onToken(tok); }
        }
      }
    }
    return full.toString();
  }

  static List<Double> openAiEmbed(String base, String apiKey, String model,
      String input) throws IOException {
    String json = "{\"model\":" + Json.quote(model)
        + ",\"input\":" + Json.quote(input) + "}";
    HttpURLConnection c = open(openAiRoot(base) + "/embeddings",
        "POST", apiKey, 120000);
    postJson(c, json);
    String text;
    try (InputStream in = okStream(c, "OpenAI-compatible /v1/embeddings")) {
      text = new String(Catalogue.readAll(in), StandardCharsets.UTF_8);
    }
    Map<String, Object> root = Json.asObject(Json.parse(text));
    Object data = root.get("data");
    if (data instanceof List && !Json.asArray(data).isEmpty()) {
      Object emb = Json.asObject(Json.asArray(data).get(0)).get("embedding");
      if (emb instanceof List) return doubles(Json.asArray(emb));
    }
    throw new IOException("/v1/embeddings returned no embedding vector");
  }

  /**
   * Route by model kind: embedding models go to the embed
   * endpoint and never to chat; everything else chats.
   * Returns reply text (chat) or a vector summary (embed).
   */
  static String send(Model m, boolean useOllama, String base, String apiKey,
      String runtimeModel, List<Message> history, String userText,
      TokenSink sink) throws IOException {
    if (m != null && m.isEmbedding()) {
      List<Double> v = useOllama
          ? ollamaEmbed(base, runtimeModel, userText)
          : openAiEmbed(base, apiKey, runtimeModel, userText);
      StringBuilder b = new StringBuilder();
      b.append("Embedding from ").append(runtimeModel).append(": ")
       .append(v.size()).append(" dimensions, first values [");
      for (int i = 0; i < Math.min(6, v.size()); i++) {
        if (i > 0) b.append(", ");
        b.append(String.format(java.util.Locale.US, "%.5f", v.get(i)));
      }
      return b.append(", …]").toString();
    }
    List<Message> msgs = new ArrayList<Message>(history);
    msgs.add(new Message("user", userText));
    return useOllama
        ? ollamaChat(base, runtimeModel, msgs, sink)
        : openAiChat(base, apiKey, runtimeModel, msgs, sink);
  }

  private static List<Double> doubles(List<Object> a) {
    List<Double> out = new ArrayList<Double>();
    for (Object o : a)
      if (o instanceof Number) out.add(((Number) o).doubleValue());
    return out;
  }
}
