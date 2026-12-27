package academy.directconnectllm;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The selectable model list: 40 pinned entries + 6 gated families,
 * embedded as /models.json (generated at build time from
 * model-entries.json + gate-families.json; pins byte-equal).
 * Refresh replaces the pinned set only from a valid served
 * catalogue; any failure keeps the embedded list and says so.
 */
final class Catalogue {
  static final String CATALOGUE_URL =
      "https://detroitautomationacademy.com/software/catalog.json";

  final List<Model> pinned = new ArrayList<Model>();
  final List<Model> gated = new ArrayList<Model>();
  String source = "embedded catalogue (census 0185 pins)";

  List<Model> all() {
    List<Model> out = new ArrayList<Model>(pinned);
    out.addAll(gated);
    return out;
  }

  static Catalogue embedded() throws Exception {
    try (InputStream in = Catalogue.class.getResourceAsStream("/models.json")) {
      if (in == null) throw new IllegalStateException("embedded models.json missing");
      return parseEmbedded(new String(readAll(in), StandardCharsets.UTF_8));
    }
  }

  static Catalogue parseEmbedded(String text) {
    Map<String, Object> root = Json.asObject(Json.parse(text));
    Catalogue c = new Catalogue();
    for (Object o : Json.asArray(root.get("models")))
      c.pinned.add(Model.fromEntry(Json.asObject(o)));
    for (Object o : Json.asArray(root.get("gated")))
      c.gated.add(Model.fromGate(Json.asObject(o)));
    validatePinned(c.pinned);
    if (c.gated.size() != 6)
      throw new IllegalArgumentException("expected 6 gated families, got "
          + c.gated.size());
    for (Model g : c.gated)
      if (g.gateReason.isEmpty() || g.downloadable())
        throw new IllegalArgumentException("gated family malformed: " + g.name);
    return c;
  }

  /** Every pinned entry must carry a usable pin and a plain,
   *  non-empty modelFile, and ids must be unique, or the whole
   *  set is refused (fail-closed). An empty modelFile would make
   *  the installed filename diverge from the JavaDistro
   *  convention; a duplicate id makes selection ambiguous. */
  static void validatePinned(List<Model> models) {
    if (models.isEmpty()) throw new IllegalArgumentException("no model entries");
    java.util.Set<String> seen = new java.util.HashSet<String>();
    for (Model m : models) {
      if (m.id.isEmpty() || m.name.isEmpty())
        throw new IllegalArgumentException("model entry missing id/name");
      if (!seen.add(m.id))
        throw new IllegalArgumentException("duplicate model id " + m.id);
      if (!m.downloadable())
        throw new IllegalArgumentException("model entry " + m.id
            + " lacks size/SHA-256/https pin");
      String f = m.modelFile;
      if (f.isEmpty())
        throw new IllegalArgumentException("model entry " + m.id
            + " missing modelFile");
      if (f.contains("/") || f.contains("\\")
          || f.equals(".") || f.equals("..") || f.endsWith(".part"))
        throw new IllegalArgumentException("unsafe modelFile for " + m.id);
    }
  }

  /**
   * Parse a served catalogue ({name, apps:[...]} as published, or a
   * bare list). Only type=model entries are taken; app entries are
   * ignored. Returns the validated pinned set, or throws.
   */
  static List<Model> parseServed(String text) {
    Object root = Json.parse(text);
    List<Object> entries;
    if (root instanceof List) {
      entries = Json.asArray(root);
    } else {
      Map<String, Object> m = Json.asObject(root);
      Object apps = m.get("apps");
      if (apps == null) apps = m.get("entries");
      if (apps == null) apps = m.get("models");
      if (apps == null)
        throw new IllegalArgumentException("catalogue has no apps/entries list");
      entries = Json.asArray(apps);
    }
    List<Model> models = new ArrayList<Model>();
    for (Object o : entries) {
      Map<String, Object> e = Json.asObject(o);
      if ("model".equals(Json.str(e, "type").trim()))
        models.add(Model.fromEntry(e));
    }
    if (models.isEmpty())
      throw new IllegalArgumentException("served catalogue carries no model entries");
    validatePinned(models);
    return models;
  }

  static final class RefreshResult {
    final boolean ok;
    final String message;
    RefreshResult(boolean ok, String message) { this.ok = ok; this.message = message; }
  }

  /**
   * Refresh pinned entries from url. On any failure (network, HTTP,
   * parse, shape) the current list is kept untouched and the
   * failure is stated. Gated families always stay embedded.
   */
  RefreshResult refresh(String url) {
    try {
      String text = fetch(url, 15000);
      List<Model> fresh = parseServed(text);
      pinned.clear();
      pinned.addAll(fresh);
      source = "served catalogue " + url + " (" + fresh.size()
          + " model entries) + embedded gated families";
      return new RefreshResult(true, "Catalogue refreshed: " + fresh.size()
          + " model entries from " + url + ". Gated families unchanged.");
    } catch (Exception e) {
      return new RefreshResult(false, "Catalogue refresh failed ("
          + String.valueOf(e.getMessage())
          + "). Embedded list kept: " + pinned.size() + " pinned + "
          + gated.size() + " gated.");
    }
  }

  static String fetch(String url, int timeoutMs) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(timeoutMs);
    c.setReadTimeout(timeoutMs);
    c.setRequestProperty("User-Agent", "DirectConnectLLM/0.2.0");
    int code = c.getResponseCode();
    if (code != 200) throw new java.io.IOException("HTTP " + code + " from " + url);
    try (InputStream in = c.getInputStream()) {
      return new String(readAll(in), StandardCharsets.UTF_8);
    }
  }

  static byte[] readAll(InputStream in) throws java.io.IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    byte[] buf = new byte[65536];
    int n;
    while ((n = in.read(buf)) >= 0) b.write(buf, 0, n);
    return b.toByteArray();
  }

  // ---------- installed state (evidenced, never assumed) ----------

  enum InstallState { ABSENT, PARTIAL, DOWNLOADED, PRESENT_UNVERIFIED,
      SHA_MISMATCH, GATED }

  /**
   * SHA-256 provenance for files this app has itself hashed, this
   * session only: "download" (verified by this app at download),
   * "verify" (verified by this app on Verify), or "mismatch"
   * (Verify found the file does not match the pin). A pre-existing
   * same-size file has no entry: its state is size-match only and
   * copy must not claim this app verified it. Keyed by installed
   * path + pin + file size/mtime, so replacing the file drops the
   * recorded outcome back to unknown.
   */
  private static final java.util.Map<String, String> SHA_PROVENANCE =
      new java.util.concurrent.ConcurrentHashMap<String, String>();

  private static String shaKey(Model m, Path modelsDir) {
    Path target = m.installedPath(modelsDir).toAbsolutePath().normalize();
    String stamp = "missing";
    try {
      if (Files.isRegularFile(target))
        stamp = Files.size(target) + "@"
            + Files.getLastModifiedTime(target).toMillis();
    } catch (java.io.IOException ignored) { }
    return target + "|" + m.sha256 + "|" + stamp;
  }

  static void recordShaProvenance(Model m, Path modelsDir, String outcome) {
    SHA_PROVENANCE.put(shaKey(m, modelsDir), outcome);
  }

  /** "download" / "verify" / "mismatch", or null when this app has
   *  not hashed the file currently in place. */
  static String shaProvenance(Model m, Path modelsDir) {
    return SHA_PROVENANCE.get(shaKey(m, modelsDir));
  }

  static InstallState installState(Model m, Path modelsDir) {
    if (m.gated) return InstallState.GATED;
    Path target = m.installedPath(modelsDir);
    try {
      if (Files.isRegularFile(target)) {
        if ("mismatch".equals(shaProvenance(m, modelsDir)))
          return InstallState.SHA_MISMATCH;
        return Files.size(target) == m.sizeBytes
            ? InstallState.DOWNLOADED : InstallState.PRESENT_UNVERIFIED;
      }
      Path part = modelsDir.resolve(m.modelFileName() + ".part");
      if (Files.isRegularFile(part) && Files.size(part) > 0)
        return InstallState.PARTIAL;
    } catch (java.io.IOException ignored) { }
    return InstallState.ABSENT;
  }

  // ---------- search / filter / sort ----------

  static final class Filter {
    String query = "";
    String role = "All roles";
    String license = "All licences";
    String size = "All sizes";
    String state = "All states";   // All/Downloaded/Not downloaded/Cluster/Gated/Downloadable
    String sort = "Name";
  }

  static List<Model> apply(List<Model> models, Filter f, Path modelsDir) {
    List<Model> out = new ArrayList<Model>();
    String q = f.query.trim().toLowerCase(Locale.US);
    for (Model m : models) {
      if (!q.isEmpty()) {
        String hay = (m.name + " " + m.version + " " + m.id + " "
            + m.ollamaTag + " " + m.tagline + " " + m.license + " "
            + m.maker).toLowerCase(Locale.US);
        if (!hay.contains(q)) continue;
      }
      if (!"All roles".equals(f.role) && !m.role().equals(f.role)) continue;
      if (!"All licences".equals(f.license) && !m.license.equals(f.license))
        continue;
      if (!sizeMatches(m, f.size)) continue;
      if (!stateMatches(m, f.state, modelsDir)) continue;
      out.add(m);
    }
    if ("Size (smallest first)".equals(f.sort)) {
      out.sort(Comparator.comparingLong(
          (Model m) -> m.gated ? Long.MAX_VALUE : m.sizeBytes)
          .thenComparing(m -> m.name.toLowerCase(Locale.US)));
    } else if ("Size (largest first)".equals(f.sort)) {
      out.sort(Comparator.comparingLong(
          (Model m) -> m.gated ? -1L : m.sizeBytes).reversed()
          .thenComparing(m -> m.name.toLowerCase(Locale.US)));
    } else {
      out.sort(Comparator.comparing((Model m) -> m.name.toLowerCase(Locale.US))
          .thenComparing(m -> m.version.toLowerCase(Locale.US)));
    }
    return out;
  }

  private static boolean sizeMatches(Model m, String size) {
    long gb = 1000L * 1000 * 1000;
    switch (size) {
      case "All sizes": return true;
      case "Under 2 GB": return !m.gated && m.sizeBytes < 2 * gb;
      case "2–8 GB": return !m.gated && m.sizeBytes >= 2 * gb && m.sizeBytes < 8 * gb;
      case "8–20 GB": return !m.gated && m.sizeBytes >= 8 * gb && m.sizeBytes < 20 * gb;
      case "Over 20 GB": return !m.gated && m.sizeBytes >= 20 * gb;
      default: return true;
    }
  }

  private static boolean stateMatches(Model m, String state, Path modelsDir) {
    switch (state) {
      case "All states": return true;
      case "Downloaded":
        return installState(m, modelsDir) == InstallState.DOWNLOADED;
      case "Not downloaded":
        return !m.gated
            && installState(m, modelsDir) != InstallState.DOWNLOADED;
      case "Cluster-class": return m.cluster;
      case "Gated": return m.gated;
      case "Downloadable": return m.downloadable();
      default: return true;
    }
  }
}
