package academy.directconnectllm;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The bundled GGUF runtime: llama.cpp llama-server (pinned
 * b13728, built for macOS 10.15 x86_64; see
 * runtime-bin/PROVENANCE.txt in the distribution). It runs the
 * downloaded GGUF weights itself — no Ollama required. Ollama
 * and a custom endpoint remain options in the UI; this is the
 * default route, and the only one that works on Catalina.
 *
 * One server process at a time, bound to 127.0.0.1 on an
 * ephemeral port, model loaded once and kept resident across
 * messages (reloading multi-GB weights per message on a 4 GB
 * Air would be the defect all over again). Chat and embeddings
 * go through the server's OpenAI-compatible endpoints, so the
 * model's own chat template applies. Embedding models start
 * the server with --embedding and are never chatted with.
 *
 * Two CPU variants ship: avx2 (Haswell/Broadwell+) and baseline
 * (SSE4.2+AVX+F16C, Ivy Bridge-era Catalina Macs). The variant
 * is chosen from sysctl CPU features; if the chosen binary
 * still dies on a signal before becoming healthy (SIGILL on a
 * CPU the feature check misread), baseline is tried once
 * before any error is reported. Runtime-absent is stated only
 * when the binary is missing or broken, with the exact error.
 */
final class BundledRuntime {
  static final String LLAMA_TAG = "b13728";
  static final String ALIAS = "directconnectllm";
  /** Context cap, stated in the UI: sane for a 4 GB Catalina
   *  Air alongside the weights. The model's larger native
   *  context is not promised here. */
  static final int CHAT_CTX = 2048;
  static final int EMBED_CTX = 1024;
  static final int BATCH = 512;
  static final int UBATCH = 128;

  private Process process;
  private Path runningModel;
  private boolean runningEmbedding;
  private String baseUrl;
  private Path logFile;
  private String variantUsed = "";

  // ---------- resolution ----------

  /** Candidate directories that may hold llama-server-<variant>,
   *  in order: explicit override, the app bundle's Resources,
   *  next to the jar (jar-only use), ./runtime-bin (dev tree). */
  static List<Path> searchDirs() {
    List<Path> dirs = new ArrayList<Path>();
    String override = System.getProperty("directconnectllm.llamaDir");
    if (override == null || override.isEmpty())
      override = System.getenv("DIRECTCONNECTLLM_LLAMA_DIR");
    if (override != null && !override.isEmpty()) dirs.add(Paths.get(override));
    Path code = codeSourceDir();
    if (code != null) {
      // .../DirectConnectLLM.app/Contents/Resources/DirectConnectLLM.jar
      dirs.add(code.resolve("llama"));
      dirs.add(code);
      Path parent = code.getParent();
      if (parent != null) dirs.add(parent.resolve("llama"));
    }
    dirs.add(Paths.get("runtime-bin"));
    dirs.add(Paths.get("llama"));
    return dirs;
  }

  private static Path codeSourceDir() {
    try {
      java.net.URL loc = BundledRuntime.class.getProtectionDomain()
          .getCodeSource().getLocation();
      if (loc == null) return null;
      Path p = Paths.get(loc.toURI());
      return Files.isDirectory(p) ? p : p.getParent();
    } catch (Exception e) {
      return null;
    }
  }

  /** Explicit single-binary override (tests, diagnosis). */
  static Path overrideBinary() {
    String o = System.getProperty("directconnectllm.llamaServer");
    if (o == null || o.isEmpty())
      o = System.getenv("DIRECTCONNECTLLM_LLAMA_SERVER");
    return (o == null || o.isEmpty()) ? null : Paths.get(o);
  }

  /** Variant from sysctl feature strings. avx2 requires AVX2 +
   *  BMI2 (leaf 7) and FMA + F16C (base features); anything
   *  else gets baseline. Pure function: unit-tested. */
  static String chooseVariant(String leaf7Features, String baseFeatures) {
    String l7 = " " + (leaf7Features == null ? "" : leaf7Features) + " ";
    String bf = " " + (baseFeatures == null ? "" : baseFeatures) + " ";
    boolean avx2 = l7.contains(" AVX2 ") && l7.contains(" BMI2 ")
        && bf.contains(" FMA ") && bf.contains(" F16C ");
    return avx2 ? "avx2" : "baseline";
  }

  static String sysctl(String key) {
    try {
      Process p = new ProcessBuilder("/usr/sbin/sysctl", "-n", key)
          .redirectErrorStream(true).start();
      StringBuilder b = new StringBuilder();
      try (BufferedReader r = new BufferedReader(new InputStreamReader(
          p.getInputStream(), StandardCharsets.UTF_8))) {
        String line;
        while ((line = r.readLine()) != null) b.append(line).append(' ');
      }
      p.waitFor(5, TimeUnit.SECONDS);
      return b.toString().trim();
    } catch (Exception e) {
      return "";
    }
  }

  static String preferredVariant() {
    String forced = System.getProperty("directconnectllm.llamaVariant");
    if (forced == null || forced.isEmpty())
      forced = System.getenv("DIRECTCONNECTLLM_LLAMA_VARIANT");
    if ("avx2".equals(forced) || "baseline".equals(forced)) return forced;
    if (System.getProperty("os.name", "").toLowerCase().contains("mac"))
      return chooseVariant(sysctl("machdep.cpu.leaf7_features"),
          sysctl("machdep.cpu.features"));
    return "avx2";
  }

  /** Resolve the binary for a variant, or throw with every
   *  searched path named — the exact runtime-absent error. */
  static Path resolve(String variant) throws IOException {
    Path override = overrideBinary();
    if (override != null) {
      if (Files.isRegularFile(override)) return override;
      throw new IOException("bundled runtime override "
          + "DIRECTCONNECTLLM_LLAMA_SERVER=" + override
          + " does not exist");
    }
    List<Path> searched = new ArrayList<Path>();
    for (Path dir : searchDirs()) {
      Path candidate = dir.resolve("llama-server-" + variant);
      searched.add(candidate.toAbsolutePath());
      if (Files.isRegularFile(candidate)) return candidate;
      // A lone un-suffixed binary (dev/smoke builds) also counts.
      Path plain = dir.resolve("llama-server");
      if (Files.isRegularFile(plain)) return plain;
    }
    throw new IOException("bundled llama-server (" + variant
        + ") not found; searched " + searched
        + ". The app bundle is incomplete — reinstall "
        + "DirectConnectLLM. Ollama/custom endpoint remain "
        + "available in the Connect & chat tab.");
  }

  /** Run --version; returns its first line. Throws with the
   *  exact failure when the binary is missing or broken. */
  static String versionLine(Path binary) throws IOException {
    Process p;
    try {
      p = new ProcessBuilder(binary.toString(), "--version")
          .redirectErrorStream(true).start();
    } catch (IOException e) {
      throw new IOException("bundled llama-server at " + binary
          + " could not start: " + e.getMessage(), e);
    }
    StringBuilder b = new StringBuilder();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(
        p.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (b.length() > 0) b.append('\n');
        b.append(line);
        if (b.length() > 2000) break;
      }
    }
    try {
      if (!p.waitFor(15, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        throw new IOException("bundled llama-server at " + binary
            + " did not answer --version within 15s");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted checking bundled runtime", e);
    }
    String out = b.toString().trim();
    if (p.exitValue() != 0)
      throw new IOException("bundled llama-server at " + binary
          + " --version exited " + p.exitValue() + ": " + out);
    int nl = out.indexOf('\n');
    return nl >= 0 ? out.substring(0, nl).trim() : out;
  }

  /** One-line runtime state for the UI / --runtime-info. */
  static String describe() {
    String variant = preferredVariant();
    try {
      Path binary = resolve(variant);
      return "Bundled llama.cpp " + LLAMA_TAG + " (" + variant
          + ") at " + binary + " — " + versionLine(binary)
          + ". Runs downloaded GGUF weights on this Mac; "
          + "no Ollama needed.";
    } catch (IOException e) {
      // Same SIGILL fallback as ensure(): an avx2 binary that
      // cannot even print --version on this CPU does not make
      // the runtime absent while baseline runs.
      if ("avx2".equals(variant) && overrideBinary() == null) {
        try {
          Path binary = resolve("baseline");
          return "Bundled llama.cpp " + LLAMA_TAG
              + " (baseline; avx2 binary failed on this CPU: "
              + e.getMessage() + ") at " + binary + " — "
              + versionLine(binary)
              + ". Runs downloaded GGUF weights on this Mac; "
              + "no Ollama needed.";
        } catch (IOException ignored) { }
      }
      return "Bundled runtime unavailable: " + e.getMessage();
    }
  }

  // ---------- command construction ----------

  /** Threads: physical-core estimate, capped for a 4 GB Air.
   *  Dual-core HT (4 logical) -> 2; 8 logical -> 4. */
  static int threadsFor(int logicalProcessors) {
    if (logicalProcessors <= 2) return Math.max(1, logicalProcessors);
    return Math.min(4, logicalProcessors / 2);
  }

  static int ctxFor(boolean embedding) {
    return embedding ? EMBED_CTX : CHAT_CTX;
  }

  /** Bind host: 127.0.0.1 always in production. The property
   *  override exists for the gate suite sandbox, whose IPv4
   *  loopback blackholes Java sockets (mock servers there bind
   *  ::1); it is never set by the app itself. */
  static String host() {
    String h = System.getProperty("directconnectllm.llamaHost");
    if (h == null || h.isEmpty())
      h = System.getenv("DIRECTCONNECTLLM_LLAMA_HOST");
    return (h == null || h.isEmpty()) ? "127.0.0.1" : h;
  }

  /** Exact server command. Unit-tested (default host). */
  static List<String> buildCommand(Path binary, Path modelFile,
      int port, int threads, boolean embedding) {
    List<String> cmd = new ArrayList<String>();
    cmd.add(binary.toString());
    cmd.add("-m"); cmd.add(modelFile.toString());
    cmd.add("--host"); cmd.add(host());
    cmd.add("--port"); cmd.add(String.valueOf(port));
    cmd.add("--alias"); cmd.add(ALIAS);
    cmd.add("-c"); cmd.add(String.valueOf(ctxFor(embedding)));
    cmd.add("-t"); cmd.add(String.valueOf(threads));
    cmd.add("-b"); cmd.add(String.valueOf(BATCH));
    cmd.add("-ub"); cmd.add(String.valueOf(UBATCH));
    cmd.add("--parallel"); cmd.add("1");
    cmd.add("--load-mode"); cmd.add("mmap");
    cmd.add("--flash-attn"); cmd.add("off");
    cmd.add("--no-warmup");
    cmd.add("--no-webui");
    if (embedding) {
      cmd.add("--embedding");
      // Explicit pooling: a GGUF without pooling metadata
      // otherwise fails /v1/embeddings with HTTP 400
      // ("Pooling type 'none' is not OAI compatible", measured
      // against b13728). EmbeddingGemma pools CLS; nomic and
      // mxbai pool mean.
      cmd.add("--pooling");
      cmd.add(modelFile.getFileName().toString().toLowerCase()
          .contains("embeddinggemma") ? "cls" : "mean");
    }
    return cmd;
  }

  // ---------- lifecycle ----------

  synchronized boolean isRunningFor(Path modelFile, boolean embedding) {
    return process != null && process.isAlive()
        && modelFile.equals(runningModel)
        && embedding == runningEmbedding && baseUrl != null;
  }

  synchronized String baseUrl() { return baseUrl; }
  synchronized String variantUsed() { return variantUsed; }

  /**
   * Ensure a healthy server for this model file; returns its
   * base URL (http://127.0.0.1:<port>). Reuses the resident
   * process when the model is unchanged. On a signal death
   * before healthy (SIGILL class), retries once with the
   * baseline variant. Any other failure throws with the exact
   * server log tail — never a simulated reply.
   */
  synchronized String ensure(Path modelFile, boolean embedding)
      throws IOException {
    if (isRunningFor(modelFile, embedding)) return baseUrl;
    stopLocked();
    if (!Files.isRegularFile(modelFile))
      throw new IOException("model file not downloaded: " + modelFile);
    String variant = preferredVariant();
    try {
      return startLocked(modelFile, embedding, variant);
    } catch (SignalDeath e) {
      if ("baseline".equals(variant) || overrideBinary() != null)
        throw e.asIOException();
      // CPU feature check said avx2, binary died on a signal:
      // fall back to baseline once, plainly.
      return startLocked(modelFile, embedding, "baseline");
    }
  }

  private static final class SignalDeath extends IOException {
    SignalDeath(String msg) { super(msg); }
    IOException asIOException() { return new IOException(getMessage()); }
  }

  private String startLocked(Path modelFile, boolean embedding,
      String variant) throws IOException {
    Path binary = resolve(variant);
    int port = freePort();
    int threads = threadsFor(
        Runtime.getRuntime().availableProcessors());
    List<String> cmd = buildCommand(binary, modelFile, port,
        threads, embedding);
    logFile = Files.createTempFile("directconnectllm-llama-", ".log");
    ProcessBuilder pb = new ProcessBuilder(cmd);
    pb.redirectErrorStream(true);
    pb.redirectOutput(logFile.toFile());
    try {
      process = pb.start();
    } catch (IOException e) {
      throw new IOException("bundled llama-server at " + binary
          + " could not start: " + e.getMessage(), e);
    }
    runningModel = modelFile;
    runningEmbedding = embedding;
    variantUsed = variant;
    String h = host();
    baseUrl = "http://" + (h.contains(":") ? "[" + h + "]" : h)
        + ":" + port;
    // Health: 503 while the model loads, 200 when ready.
    // Timeout scales with file size (mmap load + first touch
    // on a slow Catalina disk), capped at 5 minutes.
    long sizeMb = Files.size(modelFile) / (1024 * 1024);
    long timeoutMs = Math.min(300_000L, 60_000L + sizeMb * 20L);
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < deadline) {
      if (!process.isAlive()) {
        int exit = process.exitValue();
        String tail = logTail();
        stopLocked();
        String msg = "bundled llama-server (" + variant + ", "
            + binary + ") exited " + exit + " while loading "
            + modelFile.getFileName() + ". Server log tail: "
            + tail;
        if (exit >= 128) throw new SignalDeath(msg);
        throw new IOException(msg);
      }
      if (healthy(baseUrl)) return baseUrl;
      try { Thread.sleep(250); }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        stopLocked();
        throw new IOException("interrupted while the bundled "
            + "runtime loaded " + modelFile.getFileName(), e);
      }
    }
    String tail = logTail();
    stopLocked();
    throw new IOException("bundled llama-server (" + variant
        + ") did not become healthy within " + (timeoutMs / 1000)
        + "s loading " + modelFile.getFileName()
        + ". Server log tail: " + tail);
  }

  private boolean healthy(String base) {
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL(base + "/health").openConnection();
      c.setConnectTimeout(1000);
      c.setReadTimeout(2000);
      return c.getResponseCode() == 200;
    } catch (Exception e) {
      return false;
    } finally {
      if (c != null) c.disconnect();
    }
  }

  private String logTail() {
    try {
      if (logFile == null || !Files.isRegularFile(logFile)) return "(no log)";
      byte[] all = Files.readAllBytes(logFile);
      int from = Math.max(0, all.length - 2000);
      String tail = new String(all, from, all.length - from,
          StandardCharsets.UTF_8).trim();
      return tail.isEmpty() ? "(empty log)" : tail;
    } catch (Exception e) {
      return "(log unreadable: " + e.getMessage() + ")";
    }
  }

  private static int freePort() throws IOException {
    try (ServerSocket s = new ServerSocket(0)) {
      return s.getLocalPort();
    }
  }

  synchronized void stop() { stopLocked(); }

  private void stopLocked() {
    if (process != null) {
      process.destroy();
      try {
        if (!process.waitFor(3, TimeUnit.SECONDS))
          process.destroyForcibly();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        process.destroyForcibly();
      }
      process = null;
    }
    runningModel = null;
    baseUrl = null;
  }

  /** Trim history to an approximate token budget for the capped
   *  context, keeping the most recent messages. Estimate:
   *  4 chars/token; budget leaves room for the reply. */
  static List<RuntimeClient.Message> trimHistory(
      List<RuntimeClient.Message> history, int ctxTokens) {
    int budgetChars = Math.max(1000, (ctxTokens - 768)) * 4;
    List<RuntimeClient.Message> kept =
        new ArrayList<RuntimeClient.Message>();
    int used = 0;
    for (int i = history.size() - 1; i >= 0; i--) {
      int len = history.get(i).content.length() + 16;
      if (used + len > budgetChars && !kept.isEmpty()) break;
      kept.add(0, history.get(i));
      used += len;
    }
    return kept;
  }

  static String logFileHint(File f) { return f == null ? "" : f.getPath(); }
}
