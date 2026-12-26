package academy.directconnectllm;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;

/**
 * One selectable model: either a pinned downloadable entry (the 40
 * census-0185 Local LLMs entries, embedded verbatim) or a gated
 * family (the 6 multi-shard / unreleased families, selectable for
 * inspection, never downloadable).
 */
final class Model {
  String id = "";
  String name = "";
  String version = "";        // variant, e.g. "e4b", "Qwen3-Coder 30.5B MoE"
  String tagline = "";
  String description = "";
  String license = "";
  String minMacOS = "";
  String status = "";
  long sizeBytes = -1;        // -1 for gated (nothing pinned)
  String sha256 = "";
  String downloadURL = "";
  String sourceURL = "";
  String modelFile = "";      // installed filename, JavaDistro convention
  String ollamaTag = "";      // "" when the entry carries none
  boolean cluster;
  boolean gated;
  String maker = "";          // gated families
  String gateReason = "";     // gated families

  boolean downloadable() { return !gated && sizeBytes > 0
      && sha256.matches("[0-9a-f]{64}") && downloadURL.startsWith("https://"); }

  /** Embedding models route to embed endpoints, never chat. Read from
   *  the entry's own naming, as JavaDistro 1.4.0 does (no catalogue
   *  field carries it). */
  boolean isEmbedding() {
    String hay = (id + " " + name + " " + ollamaTag).toLowerCase(Locale.US);
    return hay.contains("embed");
  }

  /** Coarse role for filtering, derived from the entry's own text. */
  String role() {
    if (gated) return "Gated";
    if (isEmbedding()) return "Embedding";
    String hay = (id + " " + name + " " + tagline).toLowerCase(Locale.US);
    if (id.equals("llm-medgemma-2")) return "Medical";
    if (hay.contains("coder") || hay.contains("codestral")
        || hay.contains("starcoder") || hay.contains("devstral")
        || hay.contains("code model")) return "Code";
    if (hay.contains("text+image") || hay.contains("vision")
        || hay.contains("multimodal") || id.equals("llm-llava")
        || id.equals("llm-moondream") || id.equals("llm-minicpm-v"))
      return "Vision";
    return "Chat";
  }

  /**
   * Licence restriction flag, surfaced in the detail pane. The
   * catalogue descriptions carry an explicit "Licence flag: ..."
   * sentence for restricted entries; that sentence is shown
   * verbatim. Otherwise a custom (non-Apache/MIT) licence is
   * flagged generically. Permissive licences return "".
   */
  String licenseFlag() {
    int at = description.indexOf("Licence flag:");
    if (at >= 0) {
      int end = description.indexOf(" JavaDistro installs", at);
      String s = (end > at ? description.substring(at, end)
                           : description.substring(at)).trim();
      return s;
    }
    String l = license.toLowerCase(Locale.US);
    if (l.startsWith("apache") || l.equals("mit") || l.startsWith("mit "))
      return "";
    if (gated) return "Gated family licence: " + license
        + ". Nothing is downloadable here.";
    return "Custom licence (" + license
        + ") — read the terms before commercial or production use.";
  }

  /** Installed filename: catalogue modelFile verbatim (the exact
   *  convention JavaDistro 1.4.0 uses), sanitised the same way. */
  String modelFileName() {
    String f = modelFile == null ? "" : modelFile.trim();
    if (!f.isEmpty()) return f.replaceAll("[^A-Za-z0-9._+\\-]", "_");
    return (id + "-" + version + ".gguf").replaceAll("[^A-Za-z0-9._+\\-]", "_");
  }

  Path installedPath(Path modelsDir) {
    return modelsDir.resolve(modelFileName());
  }

  /** Same directory JavaDistro uses, so both apps agree on
   *  installed state. JAVADISTRO_MODELS_DIR overrides (tests). */
  static Path defaultModelsDir() {
    String override = System.getenv("JAVADISTRO_MODELS_DIR");
    if (override != null && !override.isEmpty()) return Paths.get(override);
    return Paths.get(System.getProperty("user.home"), "Library",
        "Application Support", "JavaDistro", "models");
  }

  static String human(long bytes) {
    if (bytes < 0) return "not pinned";
    if (bytes < 1024) return bytes + " B";
    String[] u = {"KiB", "MiB", "GiB", "TiB"};  // 1024-based, labelled so
    double v = bytes;
    int i = -1;
    while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
    return String.format(Locale.US, "%.2f %s", v, u[i]);
  }

  static Model fromEntry(Map<String, Object> m) {
    Model r = new Model();
    r.id = Json.str(m, "id").trim();
    r.name = Json.str(m, "name").trim();
    r.version = Json.str(m, "version").trim();
    r.tagline = Json.str(m, "tagline").trim();
    r.description = Json.str(m, "description").trim();
    r.license = Json.str(m, "license").trim();
    r.minMacOS = Json.str(m, "minMacOS").trim();
    r.status = Json.str(m, "status").trim();
    Object sz = m.get("sizeBytes");
    r.sizeBytes = sz instanceof Number ? ((Number) sz).longValue() : -1;
    r.sha256 = Json.str(m, "sha256").trim().toLowerCase(Locale.US);
    r.downloadURL = Json.str(m, "downloadURL").trim();
    r.sourceURL = Json.str(m, "sourceURL").trim();
    r.modelFile = Json.str(m, "modelFile").trim();
    Object tag = m.get("ollamaTag");
    r.ollamaTag = tag == null ? "" : String.valueOf(tag).trim();
    r.cluster = Json.bool(m, "cluster");
    return r;
  }

  static Model fromGate(Map<String, Object> m) {
    Model r = new Model();
    r.gated = true;
    r.name = Json.str(m, "family").trim();
    r.id = "gated-" + r.name.toLowerCase(Locale.US)
        .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    r.maker = Json.str(m, "maker").trim();
    r.license = Json.str(m, "license").trim();
    r.gateReason = Json.str(m, "reason").trim();
    r.version = "gated - no single-file pin";
    r.tagline = r.maker + " — gated family. Selectable for "
        + "inspection; not downloadable.";
    r.status = "gated";
    return r;
  }

  public String toString() { return name + " " + version; }
}
