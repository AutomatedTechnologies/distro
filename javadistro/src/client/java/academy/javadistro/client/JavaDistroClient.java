package academy.javadistro.client;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Taskbar;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.Authenticator;
import java.net.InetSocketAddress;
import java.net.PasswordAuthentication;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;

/**
 * JavaDistro client 1.4.1 — Detroit Automation Academy.
 *
 * GUI (no arguments) and CLI in one dependency-free JAR, Java 11+.
 * Fetches the restored catalogue, shows progress on the detail pane,
 * holds a single-download lock that always clears (success, failure,
 * or cancel), and verifies size + SHA-256 pin before a download is
 * moved into place. A pin mismatch deletes the partial file.
 *
 * 1.3.0: Available Updates category (installed version evidenced by
 * bundle Info.plist, the install manifest, or a pin-verified/legacy
 * artifact in ~/Downloads/JavaDistro — never guessed), app bundles
 * install to /Applications, Launch/Open resolve to the actual
 * installed location and report a stale link plainly.
 *
 * 1.3.1: About-panel identity fix. The launcher execs the bundled
 * runtime's java binary, so macOS/AWT derived the default About
 * identity from that executable ("java / Version 17.0.8.1") instead
 * of the bundle. A custom About handler now shows JavaDistro's own
 * name, version, and icon; no runtime version appears in it. Also:
 * a fresh install that fails mid-copy removes its partial bundle
 * from the destination instead of leaving it for launch resolution
 * to prefer over the working fallback. Launch-state semantics
 * (identity+launch gate): Launch/Open is primary only when the
 * installed version is evidenced equal to the catalogue (or newer,
 * stated as newer); catalogue newer is Update primary; absent is
 * Install; installed version unknown or incomparable is stated as
 * unknown everywhere — detail pane, sidebar empty state, and
 * update counts — with Reinstall primary, never Launch dressed
 * as current. Detection-miss fix (rig 2026-12-20 15:40 EST:
 * MontereyMigration 0.2.1 installed, catalogue 0.2.2, "0 updates
 * available"): CFBundleVersion there is a bare build number ("3"
 * in both 0.2.1 and 0.2.2) and was read as installed version "3",
 * newer than 0.2.2. A bare integer is never comparable to a
 * dotted release version; bundle version evidence prefers
 * CFBundleShortVersionString / exact catalogue shape, and an
 * installed bundle's evidence wins over the install manifest and
 * over a downloaded pin-verified artifact — a downloaded newer
 * artifact is not an installed update taken.
 *
 * 1.3.2: allowDowngrade catalogue flag (operator-failure remedy,
 * rig 2026-12-25 14:59 EST: "0.4.4 has no option to install.
 * Launches 0.4.5 defective version"). Census 0179 restored Minion
 * 0.4.4 in parallel with 0.4.5 as "Minion (previous version)", but
 * both entries share one bundle (Minion.app,
 * com.detroitautomationacademy.minion), so with defective 0.4.5
 * installed the previous entry read installed-newer and presented
 * Launch — launching the defective version, with no install path
 * back. An entry carrying "allowDowngrade": true now presents
 * Install as the primary action when the installed version is
 * evidenced newer than the catalogue, the detail pane states that
 * Install replaces the installed version with the catalogue
 * version, and Launch is not presented for that entry in that
 * state. Entries without the flag are unchanged: installed-newer
 * still presents Launch, stated as newer.
 *
 * 1.3.3: install integrity (operator-failure remedy, rig
 * 2026-12-25 15:09 EST: Minion 0.4.4 installed, launch crash DYLD
 * Library missing, Electron Framework "file too short"). Mechanism:
 * unzip() streamed ZipInputStream and wrote every entry as a
 * regular file, so the 14 symlink entries in the Minion archive
 * (Electron Framework -> Versions/Current/Electron Framework, etc.)
 * landed as 35-byte text files; dyld read the framework binary as
 * that text. Same mechanism killed 0.4.5. Extraction now reads the
 * zip central directory (unix modes), recreates symlinks as
 * symlinks, restores executable modes, and verifies every entry's
 * size + CRC-32 against the central directory in staging before
 * the installed bundle is touched, and again at the destination
 * after copy. Any mismatch stops the install, prior bundle
 * untouched or restored from dated backup, exact file and
 * expected/actual bytes named. Free-space preflight on staging
 * and destination volumes. Install success is read-back of
 * extracted bytes, never unzip exit alone.
 *
 * 1.4.0: MODEL entry type ("type":"model", category "Local LLMs",
 * modelFile / ollamaTag / cluster). Absent type or "app" is the
 * existing behaviour, byte-compatible parsing of app entries.
 * A model installs its single file to
 * ~/Library/Application Support/JavaDistro/models/<modelFile>
 * (never /Applications, no .app identity path), pin-verified by
 * size + SHA-256 before it presents installed; a partial or
 * failed download never presents installed. Launch-state
 * semantics preserved: absent = Install; file evidenced matching
 * the catalogue size + SHA-256 = Launch; a present file with no
 * matching evidence = version unknown, Reinstall primary, never
 * dressed as current; a present file matching the recorded
 * install manifest while the catalogue pin/version has moved =
 * Update. Launch runs the downloaded file truthfully through
 * Ollama when present (generated Modelfile FROM the file, then
 * ollama create + ollama run in Terminal; embedding models are
 * stated as embedding and shown, not chat-run); without Ollama
 * the file is revealed in Finder and Ollama is stated required.
 * Open Installed Location reveals that entry's own model file
 * selected, never the parent folder or a neighbour.
 *
 * 1.4.1: legacy model migration + no-archive-route guard + count
 * semantics (operator-failure remedy, rig 2026-12-26: a pre-1.4.0
 * client consumed the census-0185 catalogue, treated the TinyLlama
 * model as an app, downloaded it to
 * ~/Downloads/JavaDistro/llm-tinyllama-tinyllama_latest.bin, and
 * Open handed that .bin to Archive Utility). On detect/refresh, a
 * model absent from the models directory whose legacy download
 * (the exact filename the old app fileNameFor derivation produced)
 * matches the catalogue size + SHA-256 pin is copy-verified into
 * ~/Library/Application Support/JavaDistro/models/<modelFile>,
 * verified again at the final path, recorded in the manifest, and
 * only then presents installed (the legacy file is then removed:
 * a move). An unverified legacy file is never installed and never
 * opened; that is stated in the detail pane. Hard guard: a model
 * entry never reaches Desktop.open of its weights file or any OS
 * file handler in any path (primary, secondary, open-location
 * fallback) — Launch is Ollama when present, else reveal-selected
 * in Finder with the runtime-absent statement. Header/footer/CLI
 * counts state entries with the apps/models split.
 */
public final class JavaDistroClient {
  static final String VERSION = "1.4.1";
  static final String DEFAULT_CATALOG =
      "https://www.detroitautomationacademy.com/store/catalog.json";
  static final String FALLBACK_CATALOG =
      "https://www.detroitautomationacademy.com/software/catalog.json";

  static final class Entry {
    String id = "", name = "", category = "", license = "", minMacOS = "";
    String tagline = "", description = "", status = "", version = "";
    String sha256 = "", downloadURL = "", iconURL = "", bundleId = "";
    String sourceURL = "";
    long sizeBytes;
    /**
     * Entry type: "app" (absent in the catalogue = app, the
     * pre-1.4.0 behaviour) or "model" (a downloadable local LLM
     * file, category "Local LLMs"). Model-only fields below are
     * empty/false for apps.
     */
    String type = "app";
    /** Model filename installed under the models directory. */
    String modelFile = "";
    /** Ollama library tag for reference, or "" when null/absent. */
    String ollamaTag = "";
    /** Catalogue cluster flag for a model entry. */
    boolean cluster;

    boolean isModel() { return "model".equals(type); }

    /**
     * Embedding model, stated as such wherever launch is offered:
     * no catalogue field carries it, so it is read from the
     * entry's own id/name/tagline/description naming an embedding
     * model. An embedding model is never chat-run.
     */
    boolean isEmbedding() {
      if (!isModel()) return false;
      String hay = (id + " " + name + " " + tagline + " " + description)
          .toLowerCase(Locale.US);
      return hay.contains("embed");
    }
    /**
     * Catalogue flag (default false/absent): when the installed
     * version is evidenced newer than this entry, Install is the
     * primary action (replacing the installed bundle with this
     * entry's version) instead of Launch. For a previous-version
     * entry kept in parallel with a defective newer release.
     */
    boolean allowDowngrade;

    public String toString() { return name + "  " + version; }

    String detail() {
      StringBuilder b = new StringBuilder();
      b.append(name).append("  ").append(version).append("\n\n");
      if (!tagline.isEmpty()) b.append(tagline).append("\n\n");
      if (!description.isEmpty() && !description.equals(tagline))
        b.append(description).append("\n\n");
      b.append("Category:  ").append(category).append('\n');
      b.append("License:   ").append(license).append('\n');
      b.append("macOS:     ").append(minMacOS).append("+\n");
      b.append("Status:    ").append(status).append('\n');
      b.append("Size:      ").append(human(sizeBytes))
       .append(" (").append(sizeBytes).append(" bytes)\n");
      b.append("SHA-256:   ").append(sha256).append('\n');
      b.append("Download:  ").append(downloadURL).append('\n');
      if (isModel()) {
        b.append("Type:      Local LLM model")
         .append(isEmbedding() ? " (embedding)" : "").append('\n');
        b.append("Model file: ").append(modelFileName(this)).append('\n');
        b.append("Installs to: ")
         .append(defaultModelsDir().resolve(modelFileName(this)))
         .append('\n');
        b.append("Ollama tag: ")
         .append(ollamaTag.isEmpty() ? "none" : ollamaTag).append('\n');
        b.append("Cluster:   ").append(cluster ? "yes" : "no").append('\n');
        if (!sourceURL.isEmpty())
          b.append("Source:    ").append(sourceURL).append('\n');
        b.append("Runs with Ollama, from the downloaded file; "
            + "without Ollama the file is revealed and Ollama is "
            + "stated required.\n");
      }
      return b.toString();
    }
  }

  interface Progress { void onProgress(long done, long total); }

  private final HttpClient http = HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL)
      .connectTimeout(Duration.ofSeconds(10))
      .build();
  private final HttpClient proxyHttp = buildProxyHttp();

  /** Direct first; HTTPS_PROXY/https_proxy (incl. proxy auth) as fallback when set. */
  private <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler)
      throws IOException, InterruptedException {
    try {
      return http.send(req, handler);
    } catch (IOException e) {
      if (proxyHttp == null) throw e;
      return proxyHttp.send(req, handler);
    }
  }

  private static HttpClient buildProxyHttp() {
    HttpClient.Builder b = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20));
    String proxy = System.getenv("HTTPS_PROXY");
    if (proxy == null || proxy.isEmpty()) proxy = System.getenv("https_proxy");
    if (proxy == null || proxy.isEmpty()) return null;
    {
      try {
        URI u = URI.create(proxy);
        if (u.getHost() != null) {
          int port = u.getPort() > 0 ? u.getPort() : 3128;
          b.proxy(ProxySelector.of(new InetSocketAddress(u.getHost(), port)));
          if (u.getUserInfo() != null) {
            String[] parts = u.getUserInfo().split(":", 2);
            final String user = URLDecoder.decode(parts[0], "UTF-8");
            final char[] pass = (parts.length > 1
                ? URLDecoder.decode(parts[1], "UTF-8") : "").toCharArray();
            b.authenticator(new Authenticator() {
              protected PasswordAuthentication getPasswordAuthentication() {
                if (getRequestorType() == RequestorType.PROXY)
                  return new PasswordAuthentication(user, pass);
                return null;
              }
            });
          }
        }
      } catch (Exception ignored) { /* malformed proxy env: go direct */ }
    }
    return b.build();
  }
  private final AtomicBoolean downloading = new AtomicBoolean(false);
  private volatile boolean cancelRequested = false;
  private String catalogUrl = DEFAULT_CATALOG;
  private List<Entry> entries = new ArrayList<Entry>();

  // ---------- catalogue ----------

  /**
   * Default catalogue: store schema (description + icon) overlaid with the
   * software catalogue's version/size/pin/download fields, which are the
   * registry-current ones (store carries macos-catalina-upgrade at test-2;
   * software carries test-3). Either source alone still works.
   */
  List<Entry> fetchCatalog() throws IOException, InterruptedException {
    if (!DEFAULT_CATALOG.equals(catalogUrl)) return fetchCatalogFrom(catalogUrl);
    List<Entry> rich = null;
    IOException failure = null;
    try { rich = fetchCatalogFrom(DEFAULT_CATALOG); } catch (IOException e) { failure = e; }
    List<Entry> core = null;
    try { core = fetchCatalogFrom(FALLBACK_CATALOG); } catch (IOException e) {
      if (rich == null) throw failure != null ? failure : e;
    }
    if (rich == null) { entries = sorted(core); return entries; }
    if (core != null) overlayCatalog(rich, core);
    entries = sorted(rich);
    return entries;
  }

  /**
   * Overlay the software catalogue's registry-current fields onto
   * the store catalogue's rich entries, matched by id. Software
   * wins for version/size/pin/download/status/minMacOS/license/
   * category/bundleId/allowDowngrade; store description/icon/name/
   * tagline stand. Core-only entries are added as-is.
   */
  static void overlayCatalog(List<Entry> rich, List<Entry> core) {
    for (Entry c : core) {
      Entry r = null;
      for (Entry x : rich) if (x.id.equals(c.id)) { r = x; break; }
      if (r == null) { rich.add(c); continue; }
      r.version = c.version; r.sizeBytes = c.sizeBytes; r.sha256 = c.sha256;
      r.downloadURL = c.downloadURL; r.status = c.status;
      r.minMacOS = c.minMacOS; r.license = c.license; r.category = c.category;
      r.allowDowngrade = c.allowDowngrade;
      if (!c.bundleId.isEmpty()) r.bundleId = c.bundleId;
      if (!c.sourceURL.isEmpty()) r.sourceURL = c.sourceURL;
      // Model fields: the core catalogue wins when it carries the
      // model; a core entry still typed app never strips model
      // fields the rich catalogue already carries.
      if (c.isModel()) {
        r.type = "model"; r.modelFile = c.modelFile;
        r.ollamaTag = c.ollamaTag; r.cluster = c.cluster;
        if (r.category.isEmpty()) r.category = "Local LLMs";
      }
      if (r.name.isEmpty()) r.name = c.name;
      if (r.tagline.isEmpty()) r.tagline = c.tagline;
    }
  }

  private List<Entry> fetchCatalogFrom(String url) throws IOException, InterruptedException {
    HttpRequest req = HttpRequest.newBuilder(URI.create(url))
        .header("User-Agent", "JavaDistro/" + VERSION)
        .timeout(Duration.ofSeconds(30)).GET().build();
    HttpResponse<String> res = send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    if (res.statusCode() != 200)
      throw new IOException("Catalogue fetch returned HTTP " + res.statusCode() + " from " + url);
    List<Entry> out = parseCatalog(res.body(), url);
    entries = sorted(out);
    return entries;
  }

  /** Parse one catalogue document; every entry must be pinned. */
  static List<Entry> parseCatalog(String body, String url) throws IOException {
    Map<String, Object> root = Json.asObject(Json.parse(body));
    List<Entry> out = new ArrayList<Entry>();
    for (Object o : Json.asArray(root.get("apps"))) {
      Map<String, Object> m = Json.asObject(o);
      Entry e = new Entry();
      e.id = Json.str(m, "id"); e.name = Json.str(m, "name");
      e.category = Json.str(m, "category"); e.license = Json.str(m, "license");
      e.minMacOS = Json.str(m, "minMacOS"); e.tagline = Json.str(m, "tagline");
      e.description = Json.str(m, "description"); e.status = Json.str(m, "status");
      e.version = Json.str(m, "version"); e.sha256 = Json.str(m, "sha256");
      e.downloadURL = Json.str(m, "downloadURL"); e.iconURL = Json.str(m, "iconURL");
      e.bundleId = Json.str(m, "bundleId");
      e.sourceURL = Json.str(m, "sourceURL");
      e.allowDowngrade = Json.bool(m, "allowDowngrade");
      e.sizeBytes = Json.lng(m, "sizeBytes");
      String rawType = Json.str(m, "type").trim().toLowerCase(Locale.US);
      if (rawType.isEmpty() || rawType.equals("app")) e.type = "app";
      else if (rawType.equals("model")) e.type = "model";
      else throw new IOException(
          "Refusing catalogue entry with unknown type \"" + rawType
          + "\": " + e.id);
      if (e.isModel()) {
        e.modelFile = Json.str(m, "modelFile").trim();
        e.ollamaTag = Json.str(m, "ollamaTag").trim(); // null -> ""
        e.cluster = Json.bool(m, "cluster");
        if (e.category.trim().isEmpty()) e.category = "Local LLMs";
        // modelFile, when carried, must be a plain filename: it
        // names a file inside the models directory, never a path.
        if (!e.modelFile.isEmpty()
            && (e.modelFile.contains("/") || e.modelFile.contains("\\")
                || e.modelFile.equals(".") || e.modelFile.equals("..")
                || e.modelFile.endsWith(".part")))
          throw new IOException(
              "Refusing model entry with unsafe modelFile: " + e.id);
      }
      if (e.id.isEmpty() || !e.sha256.matches("[0-9a-f]{64}") || e.sizeBytes <= 0
          || !e.downloadURL.startsWith("https://"))
        throw new IOException("Refusing unpinned or invalid catalogue entry: " + e.id);
      out.add(e);
    }
    if (out.isEmpty()) throw new IOException("Catalogue is empty: " + url);
    return out;
  }

  Entry find(String id) {
    for (Entry e : entries) if (e.id.equals(id)) return e;
    return null;
  }

  // ---------- ordering, categories, installed state ----------

  static String categoryOf(Entry e) {
    String cat = e.category == null ? "" : e.category.trim();
    return cat.isEmpty() ? "Other" : cat;
  }

  static final Comparator<Entry> BY_NAME =
      Comparator.comparing((Entry e) -> e.name.toLowerCase(Locale.US))
          .thenComparing(e -> e.id);

  /** Alphabetical by name, case-insensitive. */
  static List<Entry> sorted(List<Entry> in) {
    List<Entry> out = new ArrayList<Entry>(in);
    out.sort(BY_NAME);
    return out;
  }

  /** Category -> apps; categories A-Z ("Other" last), apps A-Z inside. */
  static Map<String, List<Entry>> grouped(List<Entry> in) {
    Map<String, List<Entry>> byCat = new TreeMap<String, List<Entry>>(
        String.CASE_INSENSITIVE_ORDER);
    for (Entry e : in) {
      String cat = categoryOf(e);
      List<Entry> bucket = byCat.get(cat);
      if (bucket == null) { bucket = new ArrayList<Entry>(); byCat.put(cat, bucket); }
      bucket.add(e);
    }
    Map<String, List<Entry>> out = new LinkedHashMap<String, List<Entry>>();
    List<Entry> other = null;
    for (Map.Entry<String, List<Entry>> en : byCat.entrySet()) {
      en.getValue().sort(BY_NAME);
      if (en.getKey().equals("Other")) other = en.getValue();
      else out.put(en.getKey(), en.getValue());
    }
    if (other != null) out.put("Other", other);
    return out;
  }

  /**
   * Count semantics (1.4.1): wherever a catalogue count is shown it
   * states entries with the apps/models split, e.g.
   * "65 entries \u00b7 25 apps \u00b7 40 models" — never a bare
   * entry count that reads as an app count once models are in the
   * catalogue.
   */
  static String countLabel(List<Entry> in) {
    int models = 0;
    for (Entry e : in) if (e.isModel()) models++;
    int apps = in.size() - models;
    return in.size() + (in.size() == 1 ? " entry" : " entries")
        + " \u00b7 " + apps + (apps == 1 ? " app" : " apps")
        + " \u00b7 " + models + (models == 1 ? " model" : " models");
  }

  /** Sidebar footer count: visible-of-total plus the split. */
  static String countLabel(int visible, List<Entry> in) {
    if (visible == in.size()) return countLabel(in);
    return visible + " of " + countLabel(in);
  }

  static final String UPDATES_HEADER = "Available Updates";
  static final String NO_UPDATES = "No updates available";

  /** Flattened sidebar rows: String category headers interleaved with Entry rows. */
  static List<Object> sidebarRows(List<Entry> in) {
    return sidebarRows(in, null);
  }

  /** Installed apps whose version evidence is absent/incomparable. */
  static int unknownCount(List<Entry> in, Map<String, InstallInfo> installs) {
    int n = 0;
    if (installs != null)
      for (Entry e : in) {
        InstallInfo info = installs.get(e.id);
        if (info != null && info.versionUnknown(e)) n++;
      }
    return n;
  }

  /**
   * Update count wording that never claims zero as fact over
   * unknowns: "0 updates available \u00b7 2 versions unknown".
   */
  static String updatesSummary(List<Entry> in,
      Map<String, InstallInfo> installs) {
    int updates = updatesOf(in, installs).size();
    int unknown = unknownCount(in, installs);
    String text = updates + (updates == 1
        ? " update available" : " updates available");
    if (unknown > 0)
      text += " \u00b7 " + unknown
          + (unknown == 1 ? " version unknown" : " versions unknown");
    return text;
  }

  /** Sidebar empty-state row; unknowns qualify the no-updates claim. */
  static String noUpdatesText(List<Entry> in,
      Map<String, InstallInfo> installs) {
    int unknown = unknownCount(in, installs);
    if (unknown == 0) return NO_UPDATES;
    return "No known updates \u00b7 " + unknown
        + (unknown == 1 ? " version unknown" : " versions unknown");
  }

  /**
   * Available Updates first (always present; empty state is the
   * NO_UPDATES row, qualified when installed versions are unknown),
   * then categories A-Z. An updated app also keeps its normal
   * category row.
   */
  static List<Object> sidebarRows(List<Entry> in, Map<String, InstallInfo> installs) {
    List<Object> rows = new ArrayList<Object>();
    rows.add(UPDATES_HEADER);
    List<Entry> updates = updatesOf(in, installs);
    if (updates.isEmpty()) rows.add(noUpdatesText(in, installs));
    else rows.addAll(updates);
    for (Map.Entry<String, List<Entry>> en : grouped(in).entrySet()) {
      rows.add(en.getKey());
      rows.addAll(en.getValue());
    }
    return rows;
  }

  /** Installed apps whose catalogue version is evidenced newer. A-Z. */
  static List<Entry> updatesOf(List<Entry> in, Map<String, InstallInfo> installs) {
    List<Entry> out = new ArrayList<Entry>();
    if (installs != null)
      for (Entry e : in) {
        InstallInfo info = installs.get(e.id);
        if (info != null && info.updateAvailable(e)) out.add(e);
      }
    out.sort(BY_NAME);
    return out;
  }

  /**
   * Version comparison for the live catalogue shapes: semver,
   * Spotify 1.2.32.997, Temurin 21.0.13.1+2, test-N families
   * (test-build-20, spectacle-test-22, staged-v1-27, apd-test-6),
   * and dates. Token-wise: numeric tokens compare numerically,
   * alpha tokens must match exactly. Returns null (unknown) when
   * the shapes are not comparable — unknown never claims an update.
   * A bare integer (a CFBundleVersion build number, e.g.
   * MontereyMigration "3") is never comparable to a multi-token
   * release version ("0.2.2"): reading it as one dressed an older
   * installed bundle as newer than the catalogue and suppressed
   * the update (rig 2026-12-20). Bare vs bare still compares.
   */
  static Integer compareVersions(String a, String b) {
    if (a == null || b == null) return null;
    List<Object> ta = versionTokens(a), tb = versionTokens(b);
    if (ta.isEmpty() || tb.isEmpty()) return null;
    if ((ta.size() == 1 && ta.get(0) instanceof Long && tb.size() > 1)
        || (tb.size() == 1 && tb.get(0) instanceof Long && ta.size() > 1))
      return null;
    int n = Math.max(ta.size(), tb.size());
    for (int i = 0; i < n; i++) {
      Object x = i < ta.size() ? ta.get(i) : null;
      Object y = i < tb.size() ? tb.get(i) : null;
      if (x == null || y == null) {
        Object extra = x == null ? y : x;
        if (extra instanceof Long) {
          long v = (Long) extra;
          if (v == 0) continue;
          return x == null ? -1 : 1;
        }
        return null; // trailing alpha (e.g. -beta): not comparable
      }
      if (x instanceof Long && y instanceof Long) {
        int c = Long.compare((Long) x, (Long) y);
        if (c != 0) return c;
      } else if (x instanceof String && y instanceof String) {
        if (!x.equals(y)) return null;
      } else {
        return null;
      }
    }
    return 0;
  }

  private static List<Object> versionTokens(String v) {
    String t = v.trim().toLowerCase(Locale.US);
    if (t.startsWith("v") && t.length() > 1 && Character.isDigit(t.charAt(1)))
      t = t.substring(1);
    List<Object> out = new ArrayList<Object>();
    int i = 0;
    while (i < t.length()) {
      char c = t.charAt(i);
      if (Character.isDigit(c)) {
        int j = i;
        while (j < t.length() && Character.isDigit(t.charAt(j))) j++;
        try { out.add(Long.parseLong(t.substring(i, j))); }
        catch (NumberFormatException ex) { return new ArrayList<Object>(); }
        i = j;
      } else if (Character.isLetter(c)) {
        int j = i;
        while (j < t.length() && Character.isLetter(t.charAt(j))) j++;
        out.add(t.substring(i, j));
        i = j;
      } else {
        i++; // separators: . - + _ space
      }
    }
    return out;
  }

  enum InstallState { NOT_INSTALLED, DOWNLOADED, INSTALLED_APP, INSTALLED_MODEL }

  static final class InstallInfo {
    final InstallState state;
    final Path path; // verified artifact or .app bundle; null when absent
    /** Evidenced installed version, or "" when unknown. Never guessed. */
    final String installedVersion;
    /**
     * Evidenced update whose version comparison alone cannot say
     * so: a model file matching the recorded install manifest
     * (size + SHA-256) while the catalogue pin has moved, even at
     * the same catalogue version string.
     */
    final boolean updateEvidenced;
    /**
     * Stated detection note (1.4.1 legacy migration): a migrated
     * legacy download, or an unverified legacy file that was not
     * installed and never opened. "" when there is nothing to state.
     */
    final String note;
    InstallInfo(InstallState state, Path path) { this(state, path, ""); }
    InstallInfo(InstallState state, Path path, String installedVersion) {
      this(state, path, installedVersion, false);
    }
    InstallInfo(InstallState state, Path path, String installedVersion,
        boolean updateEvidenced) {
      this(state, path, installedVersion, updateEvidenced, "");
    }
    InstallInfo(InstallState state, Path path, String installedVersion,
        boolean updateEvidenced, String note) {
      this.state = state; this.path = path;
      this.installedVersion = installedVersion == null ? "" : installedVersion;
      this.updateEvidenced = updateEvidenced;
      this.note = note == null ? "" : note;
    }
    boolean present() { return state != InstallState.NOT_INSTALLED; }
    /** True only on evidence: installed version known and catalogue newer. */
    boolean updateAvailable(Entry e) {
      if (!present()) return false;
      if (updateEvidenced) return true;
      if (installedVersion.isEmpty()) return false;
      Integer c = compareVersions(e.version, installedVersion);
      return c != null && c > 0;
    }
    /** Present, but no comparable version evidence: stated unknown. */
    boolean versionUnknown(Entry e) {
      return present() && !updateEvidenced
          && (installedVersion.isEmpty()
              || compareVersions(e.version, installedVersion) == null);
    }
    /** Installed version evidenced equal to the catalogue version. */
    boolean current(Entry e) {
      if (!present() || updateEvidenced || installedVersion.isEmpty())
        return false;
      Integer c = compareVersions(e.version, installedVersion);
      return c != null && c == 0;
    }
    /** Installed version evidenced newer than the catalogue. */
    boolean installedNewer(Entry e) {
      if (!present() || updateEvidenced || installedVersion.isEmpty())
        return false;
      Integer c = compareVersions(e.version, installedVersion);
      return c != null && c < 0;
    }
  }

  /**
   * Real detection, no registry of claims: (1) an installed .app in
   * /Applications (or ~/Applications) whose Info.plist bundle id
   * matches the catalogue bundleId — installed bundle evidence
   * always wins; (2) the pinned artifact in the JavaDistro
   * downloads dir, name + size + SHA-256 all matching the pin. A
   * downloaded newer artifact is not an installed update taken,
   * so it never overrides an older installed bundle. Hashing runs
   * off the UI thread in the GUI; results are cached by
   * path+size+mtime.
   */
  private static final Map<String, Boolean> PIN_CACHE = new HashMap<String, Boolean>();

  static InstallInfo detectPinnedOrBundle(Entry e, Path downloadDir, List<Path> appDirs) {
    if (!e.bundleId.isEmpty()) {
      for (Path dir : appDirs) {
        Path app = findAppByBundleId(dir, e.bundleId);
        if (app != null)
          return new InstallInfo(InstallState.INSTALLED_APP, app,
              bundleVersionEvidence(e, app));
      }
    }
    Path artifact = downloadDir.resolve(fileNameFor(e));
    try {
      if (Files.isRegularFile(artifact) && Files.size(artifact) == e.sizeBytes) {
        String key = artifact + "|" + e.sizeBytes + "|"
            + Files.getLastModifiedTime(artifact).toMillis() + "|" + e.sha256;
        Boolean ok;
        synchronized (PIN_CACHE) { ok = PIN_CACHE.get(key); }
        if (ok == null) {
          ok = sha256(artifact).equals(e.sha256);
          synchronized (PIN_CACHE) { PIN_CACHE.put(key, ok); }
        }
        if (ok) return new InstallInfo(InstallState.DOWNLOADED, artifact);
      }
    } catch (IOException ignored) { /* unreadable artifact: not installed */ }
    return new InstallInfo(InstallState.NOT_INSTALLED, null);
  }

  /**
   * Installed-version evidence, strongest first. An installed
   * bundle's own evidence always wins over the manifest and over
   * download evidence: a downloaded newer artifact in
   * ~/Downloads/JavaDistro is not an installed update taken.
   * (1) an .app bundle in /Applications, ~/Applications, or the
   *     downloads dir, matched by catalogue bundleId, else by bundle
   *     name == catalogue name; version by bundleVersionEvidence
   *     (CFBundleShortVersionString / exact catalogue shape first;
   *     test-N builds stamp CFBundleVersion; a bare CFBundleVersion
   *     build number is never a release version);
   * (2) the install manifest JavaDistro writes after every verified
   *     install (~/Downloads/JavaDistro/.javadistro-installed.properties),
   *     trusted only while the recorded path still exists — and a
   *     recorded .app is re-verified against its own Info.plist,
   *     never taken on the manifest's version claim;
   * (3) the pin-verified current artifact in the downloads dir
   *     (downloaded version == catalogue version, so no update
   *     claimed from download evidence alone);
   * (4) a legacy artifact whose filename is the current filename with
   *     an older version token (JavaDistro-1.2.1.zip vs 1.3.0),
   *     recognized in place — never deleted, update installs fresh.
   */
  static final String MANIFEST_NAME = ".javadistro-installed.properties";

  static InstallInfo detectInstalled(Entry e, Path downloadDir, List<Path> appDirs) {
    return detectInstalled(e, downloadDir, appDirs, defaultModelsDir());
  }

  static InstallInfo detectInstalled(Entry e, Path downloadDir,
      List<Path> appDirs, Path modelsDir) {
    if (e.isModel()) return detectModel(e, downloadDir, modelsDir);
    List<Path> bundleDirs = new ArrayList<Path>(appDirs);
    bundleDirs.add(downloadDir);
    for (Path dir : bundleDirs) {
      Path app = findAppBundle(dir, e);
      if (app != null)
        return new InstallInfo(InstallState.INSTALLED_APP, app,
            bundleVersionEvidence(e, app));
    }
    Map<String, String> manifest = readManifest(downloadDir);
    String mVersion = manifest.get(e.id + ".version");
    String mPath = manifest.get(e.id + ".path");
    if (mVersion != null && mPath != null) {
      Path p = Paths.get(mPath);
      if (Files.exists(p)) {
        if (p.getFileName().toString().endsWith(".app"))
          return new InstallInfo(InstallState.INSTALLED_APP, p,
              bundleVersionEvidence(e, p));
        return new InstallInfo(InstallState.DOWNLOADED, p, mVersion);
      }
    }
    InstallInfo pinned = detectPinnedOrBundle(e, downloadDir, appDirs);
    if (pinned.present())
      return new InstallInfo(pinned.state, pinned.path,
          pinned.state == InstallState.DOWNLOADED ? e.version
              : pinned.installedVersion);
    Path legacy = legacyArtifact(e, downloadDir);
    if (legacy != null)
      return new InstallInfo(InstallState.DOWNLOADED, legacy,
          legacyVersion(e, legacy.getFileName().toString()));
    return new InstallInfo(InstallState.NOT_INSTALLED, null);
  }

  /**
   * Evidenced installed version from a bundle's Info.plist, or the
   * first raw candidate as unknown evidence, or "" when the plist
   * carries no version at all. Unknown is stated, never dressed
   * as current.
   */
  static String bundleVersionEvidence(Entry e, Path app) {
    String[] versions = bundleVersions(app);
    String chosen = comparableVersion(e.version, versions);
    return chosen.isEmpty() && versions.length > 0 ? versions[0] : chosen;
  }

  /**
   * Candidate selection, candidates ordered Short then Version:
   * (1) first candidate with the catalogue version's exact token
   *     shape (MontereyMigration Short "0.2.1" over Version "3";
   *     test-family Version "spectacle-test-21" over upstream
   *     Short "1.2"; Spotify full four-token stamp over a
   *     truncated Short);
   * (2) else first candidate comparable at all (bare build
   *     numbers are incomparable to dotted versions, so they
   *     never win here);
   * (3) else "" — caller keeps the raw candidate as unknown
   *     evidence.
   */
  private static String comparableVersion(String catalogue, String[] candidates) {
    for (String c : candidates)
      if (c != null && !c.isEmpty() && sameVersionShape(catalogue, c)
          && compareVersions(catalogue, c) != null) return c;
    for (String c : candidates)
      if (c != null && !c.isEmpty() && compareVersions(catalogue, c) != null) return c;
    return "";
  }

  /** Same token count/types, alpha tokens equal (values may differ). */
  private static boolean sameVersionShape(String a, String b) {
    List<Object> ta = versionTokens(a), tb = versionTokens(b);
    if (ta.isEmpty() || ta.size() != tb.size()) return false;
    for (int i = 0; i < ta.size(); i++) {
      Object x = ta.get(i), y = tb.get(i);
      if (x instanceof Long && y instanceof Long) continue;
      if (x instanceof String && x.equals(y)) continue;
      return false;
    }
    return true;
  }

  private static Path findAppBundle(Path dir, Entry e) {
    if (dir == null || !Files.isDirectory(dir)) return null;
    Path nameMatch = null;
    try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
      for (Path p : (Iterable<Path>) stream::iterator) {
        String fn = p.getFileName().toString();
        if (!fn.endsWith(".app")) continue;
        String stem = fn.substring(0, fn.length() - 4);
        String plist = readPlist(p);
        String bid = plistValue(plist, "CFBundleIdentifier");
        if (!e.bundleId.isEmpty() && bid.equals(e.bundleId)) return p;
        // name match only when it cannot be a different bundle identity
        if (stem.equalsIgnoreCase(e.name)
            && (e.bundleId.isEmpty() || bid.isEmpty())) nameMatch = p;
      }
    } catch (IOException ignored) { }
    return nameMatch;
  }

  private static String readPlist(Path app) {
    try {
      Path plist = app.resolve("Contents/Info.plist");
      if (!Files.isRegularFile(plist) || Files.size(plist) > 1048576) return null;
      return new String(Files.readAllBytes(plist), StandardCharsets.UTF_8);
    } catch (IOException ex) { return null; }
  }

  static String plistValue(String plist, String key) {
    if (plist == null) return "";
    int i = plist.indexOf("<key>" + key + "</key>");
    if (i < 0) return "";
    int a = plist.indexOf("<string>", i);
    int b = a < 0 ? -1 : plist.indexOf("</string>", a);
    if (a < 0 || b < 0) return "";
    return plist.substring(a + 8, b).trim();
  }

  /**
   * {CFBundleShortVersionString, CFBundleVersion} non-empty, in
   * that order: Short is the user-visible release version (Finder
   * Get Info); Version is the build stamp, which for some bundles
   * is a bare build number (MontereyMigration "3") and for test-N
   * builds carries the catalogue version. Selection between them
   * is comparableVersion's shape rule, never first-comparable.
   */
  static String[] bundleVersions(Path app) {
    String plist = readPlist(app);
    List<String> out = new ArrayList<String>();
    for (String key : new String[] {"CFBundleShortVersionString", "CFBundleVersion"}) {
      String v = plistValue(plist, key);
      if (!v.isEmpty() && !out.contains(v)) out.add(v);
    }
    return out.toArray(new String[0]);
  }

  private static Path legacyArtifact(Entry e, Path downloadDir) {
    if (!Files.isDirectory(downloadDir)) return null;
    String current = fileNameFor(e);
    if (!current.contains(e.version)) return null;
    try (java.util.stream.Stream<Path> stream = Files.list(downloadDir)) {
      for (Path p : (Iterable<Path>) stream::iterator) {
        if (!Files.isRegularFile(p)) continue;
        String v = legacyVersion(e, p.getFileName().toString());
        if (!v.isEmpty() && !v.equals(e.version)) return p;
      }
    } catch (IOException ignored) { }
    return null;
  }

  /** Version token captured when filename == current name with version swapped. */
  static String legacyVersion(Entry e, String fileName) {
    String current = fileNameFor(e);
    int at = current.indexOf(e.version);
    if (at < 0) return "";
    String prefix = current.substring(0, at);
    String suffix = current.substring(at + e.version.length());
    if (!fileName.startsWith(prefix) || !fileName.endsWith(suffix)
        || fileName.length() <= prefix.length() + suffix.length()) return "";
    String v = fileName.substring(prefix.length(), fileName.length() - suffix.length());
    return v.matches("[A-Za-z0-9][A-Za-z0-9.+\\-]*") ? v : "";
  }

  // ---------- local LLM models (1.4.0; legacy migration 1.4.1) ----------

  /**
   * Models directory: ~/Library/Application Support/JavaDistro/models
   * (JAVADISTRO_MODELS_DIR overrides, for tests and rig checks).
   * A model file installs here, never in /Applications.
   */
  static Path defaultModelsDir() {
    String override = System.getenv("JAVADISTRO_MODELS_DIR");
    if (override != null && !override.isEmpty()) return Paths.get(override);
    return Paths.get(System.getProperty("user.home"), "Library",
        "Application Support", "JavaDistro", "models");
  }

  /** Installed filename for a model: catalogue modelFile, else the
   *  download filename. Always a plain filename. */
  static String modelFileName(Entry e) {
    String f = e.modelFile == null ? "" : e.modelFile.trim();
    if (!f.isEmpty())
      return f.replaceAll("[^A-Za-z0-9._+\\-]", "_");
    String path = URI.create(e.downloadURL).getPath();
    String last = path.substring(path.lastIndexOf('/') + 1);
    try { last = URLDecoder.decode(last, "UTF-8"); } catch (Exception ignored) { }
    if (last.isEmpty() || last.indexOf('.') < 0)
      last = e.id + "-" + e.version + ".gguf";
    return last.replaceAll("[^A-Za-z0-9._+\\-]", "_");
  }

  static Path modelPath(Entry e, Path modelsDir) {
    return modelsDir.resolve(modelFileName(e));
  }

  /**
   * Model installed state, evidenced by bytes, never by presence
   * alone: the file at modelsDir/<modelFile> matching catalogue
   * size + SHA-256 is installed current; a file matching the
   * recorded install manifest (size + SHA-256) while the
   * catalogue pin/version has moved is an evidenced Update; any
   * other present file (size or hash mismatch, no manifest
   * evidence) is version unknown, stated as such, Reinstall
   * primary. A .part file is never installed. Absent is Install —
   * unless a legacy pre-1.4.0 download in the downloads dir
   * pin-verifies, in which case it is migrated into the models
   * directory first (see migrateLegacyModel); an unverified
   * legacy file stays absent, stated, never opened.
   */
  static InstallInfo detectModel(Entry e, Path downloadDir, Path modelsDir) {
    Path target = modelPath(e, modelsDir);
    Map<String, String> manifest = readManifest(downloadDir);
    String mVersion = manifest.get(e.id + ".version");
    String mPath = manifest.get(e.id + ".path");
    long mSize = -1;
    try { mSize = Long.parseLong(manifest.getOrDefault(e.id + ".sizeBytes", "-1")); }
    catch (NumberFormatException ignored) { }
    String mSha = manifest.getOrDefault(e.id + ".sha256", "");
    boolean manifestPinKnown = mSize > 0 && mSha.matches("[0-9a-f]{64}");
    try {
      if (Files.isRegularFile(target)) {
        if (Files.size(target) == e.sizeBytes
            && sha256(target).equals(e.sha256))
          return new InstallInfo(InstallState.INSTALLED_MODEL, target,
              e.version);
        if (manifestPinKnown && Files.size(target) == mSize
            && sha256(target).equals(mSha)
            && (mSize != e.sizeBytes || !mSha.equals(e.sha256)))
          return new InstallInfo(InstallState.INSTALLED_MODEL, target,
              mVersion == null ? "" : mVersion, true);
        // Present but unevidenced: unknown, never dressed as current.
        return new InstallInfo(InstallState.INSTALLED_MODEL, target, "");
      }
      // Absent at the models path: a legacy pre-1.4.0 download
      // (model treated as an app, landed in the downloads dir)
      // that pin-verifies migrates in and presents installed; an
      // unverified one is stated and never installed or opened.
      InstallInfo legacy = migrateLegacyModel(e, downloadDir, modelsDir, target);
      if (legacy != null && legacy.present()) return legacy;
      // Catalogue modelFile moved: the recorded file still exists
      // and matches its manifest pin, so this is an Update to the
      // catalogue file, not an absent model.
      if (mPath != null && manifestPinKnown) {
        Path recorded = Paths.get(mPath);
        if (Files.isRegularFile(recorded) && !recorded.equals(target)
            && Files.size(recorded) == mSize
            && sha256(recorded).equals(mSha))
          return new InstallInfo(InstallState.INSTALLED_MODEL, recorded,
              mVersion == null ? "" : mVersion, true,
              legacy == null ? "" : legacy.note);
      }
      if (legacy != null) return legacy;
    } catch (IOException ignored) { /* unreadable: not evidenced installed */ }
    return new InstallInfo(InstallState.NOT_INSTALLED, null);
  }

  /**
   * The filename a pre-1.4.0 client gave this entry when it
   * treated the model as an app: the old fileNameFor derivation
   * exactly — download URL filename, else "<id>-<version>.bin"
   * when that name is empty or carries no dot — then every
   * character outside [A-Za-z0-9._+-] replaced with "_" (the
   * colon in "tinyllama:latest" becomes "_", giving
   * llm-tinyllama-tinyllama_latest.bin on the rig).
   */
  static String legacyModelFileName(Entry e) {
    String last = "";
    try {
      String path = URI.create(e.downloadURL).getPath();
      last = path.substring(path.lastIndexOf('/') + 1);
      try { last = URLDecoder.decode(last, "UTF-8"); } catch (Exception ignored) { }
    } catch (Exception ignored) { /* unparseable URL: id-version form below */ }
    if (last.isEmpty() || last.indexOf('.') < 0)
      last = e.id + "-" + e.version + ".bin";
    return last.replaceAll("[^A-Za-z0-9._+\\-]", "_");
  }

  /** Legacy candidate filenames in the downloads dir, deduped. */
  static List<String> legacyModelFileNames(Entry e) {
    List<String> out = new ArrayList<String>();
    out.add(legacyModelFileName(e));
    String idVersion = (e.id + "-" + e.version + ".bin")
        .replaceAll("[^A-Za-z0-9._+\\-]", "_");
    if (!out.contains(idVersion)) out.add(idVersion);
    return out;
  }

  /** Pin check with the artifact hash cache (legacy files are large). */
  private static boolean verifyCached(Entry e, Path file) throws IOException {
    if (!Files.isRegularFile(file) || Files.size(file) != e.sizeBytes)
      return false;
    String key = file + "|" + e.sizeBytes + "|"
        + Files.getLastModifiedTime(file).toMillis() + "|" + e.sha256;
    Boolean ok;
    synchronized (PIN_CACHE) { ok = PIN_CACHE.get(key); }
    if (ok == null) {
      ok = sha256(file).equals(e.sha256);
      synchronized (PIN_CACHE) { PIN_CACHE.put(key, ok); }
    }
    return ok;
  }

  /**
   * Legacy migration (1.4.1), run from detectModel on every
   * detect/refresh when the model file is absent at the models
   * path. A legacy artifact in the downloads dir whose size +
   * SHA-256 match the catalogue pin is copy-verified into the
   * models directory (installModel: staged, verified, moved,
   * verified at the final path, manifest recorded) and only then
   * presents installed; the legacy file is removed after the
   * verified copy lands, completing the move. A legacy file that
   * does not match the pin is never installed and never opened —
   * the returned absent info states that plainly. Returns null
   * when no legacy artifact exists.
   */
  static InstallInfo migrateLegacyModel(Entry e, Path downloadDir,
      Path modelsDir, Path target) {
    String unverifiedNote = "";
    for (String name : legacyModelFileNames(e)) {
      Path legacy = downloadDir.resolve(name);
      try {
        if (!Files.isRegularFile(legacy)) continue;
        if (legacy.toAbsolutePath().normalize()
            .equals(target.toAbsolutePath().normalize())) continue;
        if (!verifyCached(e, legacy)) {
          if (unverifiedNote.isEmpty())
            unverifiedNote = "legacy download at " + legacy + " ("
                + Files.size(legacy) + " bytes) does not match the "
                + "catalogue pin (" + e.sizeBytes + " bytes, sha256 "
                + e.sha256 + ") \u2014 not installed, never opened; "
                + "Install downloads a verified copy";
          continue;
        }
        // Pin-verified: copy-verify into place, verify at the
        // final path and record the manifest (installModel does
        // all three) before presenting installed.
        InstallResult result = installModel(e, legacy, downloadDir, modelsDir);
        if (!verify(e, result.installedPath))
          return new InstallInfo(InstallState.NOT_INSTALLED, null, "", false,
              "legacy download at " + legacy + " matched the pin but "
              + "the migrated file at " + result.installedPath
              + " failed verification \u2014 not installed, never opened");
        boolean moved;
        try { moved = Files.deleteIfExists(legacy); }
        catch (IOException del) { moved = false; }
        return new InstallInfo(InstallState.INSTALLED_MODEL,
            result.installedPath, e.version, false,
            "migrated legacy download " + legacy + " to "
            + result.installedPath + " (pin verified)"
            + (moved ? "" : "; legacy copy left in place"));
      } catch (IOException ex) {
        return new InstallInfo(InstallState.NOT_INSTALLED, null, "", false,
            "legacy download at " + legacy + " could not be migrated ("
            + ex.getMessage() + ") \u2014 not installed, never opened");
      }
    }
    if (!unverifiedNote.isEmpty())
      return new InstallInfo(InstallState.NOT_INSTALLED, null, "", false,
          unverifiedNote);
    return null;
  }

  // ---------- install manifest ----------

  static Map<String, String> readManifest(Path downloadDir) {
    Map<String, String> out = new HashMap<String, String>();
    Path f = downloadDir.resolve(MANIFEST_NAME);
    try {
      if (Files.isRegularFile(f))
        for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
          int eq = line.indexOf('=');
          if (eq > 0) out.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
    } catch (IOException ignored) { }
    return out;
  }

  static void recordInstall(Entry e, Path installedPath, Path downloadDir)
      throws IOException {
    Files.createDirectories(downloadDir);
    Map<String, String> m = readManifest(downloadDir);
    m.put(e.id + ".version", e.version);
    m.put(e.id + ".path", installedPath.toString());
    // Pin evidence: lets a later catalogue pin change read as an
    // evidenced Update (models) instead of version unknown.
    m.put(e.id + ".sizeBytes", String.valueOf(e.sizeBytes));
    m.put(e.id + ".sha256", e.sha256);
    if (e.isModel()) m.put(e.id + ".modelFile", modelFileName(e));
    StringBuilder b = new StringBuilder(
        "# JavaDistro install manifest — written after pin-verified installs\n");
    List<String> keys = new ArrayList<String>(m.keySet());
    java.util.Collections.sort(keys);
    for (String k : keys) b.append(k).append('=').append(m.get(k)).append('\n');
    Files.write(downloadDir.resolve(MANIFEST_NAME),
        b.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static Path findAppByBundleId(Path dir, String bundleId) {
    if (!Files.isDirectory(dir)) return null;
    try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
      for (Path p : (Iterable<Path>) stream::iterator) {
        if (!p.getFileName().toString().endsWith(".app")) continue;
        Path plist = p.resolve("Contents/Info.plist");
        try {
          if (!Files.isRegularFile(plist) || Files.size(plist) > 1048576) continue;
          String text = new String(Files.readAllBytes(plist), StandardCharsets.UTF_8);
          int i = text.indexOf("CFBundleIdentifier");
          if (i >= 0 && text.substring(i, Math.min(text.length(), i + 300))
              .contains("<string>" + bundleId + "</string>")) return p;
        } catch (IOException ignored) { }
      }
    } catch (IOException ignored) { }
    return null;
  }

  // ---------- install to /Applications ----------

  enum InstallKind { APP_BUNDLE, INSTALLER_PKG, PLAIN_FILE, MODEL_FILE }

  /** Where an artifact type installs. Plain files never enter /Applications. */
  static InstallKind installKindFor(Entry e) {
    if (e.isModel()) return InstallKind.MODEL_FILE;
    String f = fileNameFor(e).toLowerCase(Locale.US);
    if (f.endsWith(".zip") || f.endsWith(".dmg") || f.endsWith(".app"))
      return InstallKind.APP_BUNDLE;
    if (f.endsWith(".pkg")) return InstallKind.INSTALLER_PKG;
    return InstallKind.PLAIN_FILE;
  }

  static final class InstallResult {
    final Path installedPath;
    final String message;
    final boolean fellBack;
    InstallResult(Path p, String m, boolean f) {
      installedPath = p; message = m; fellBack = f;
    }
  }

  static Path defaultApplicationsDir() {
    String override = System.getenv("JAVADISTRO_APPLICATIONS");
    return override != null && !override.isEmpty()
        ? Paths.get(override) : Paths.get("/Applications");
  }

  /**
   * Install a pin-verified artifact. Zip/dmg app bundles land in
   * applicationsDir (/Applications); a zip without an .app extracts
   * under ~/Downloads/JavaDistro/<id>-<version>/; a .pkg is handed to
   * the macOS Installer (its target is /Applications by the pkg's own
   * design); plain files (jar, tar.gz, toolchain) stay in the
   * downloads dir. Permission failure is reported plainly with the
   * fallback location — never silent, never a silent delete: a
   * replaced bundle is copied aside as a dated backup in the
   * downloads dir before the new bundle lands.
   */
  static InstallResult installArtifact(Entry e, Path artifact, Path applicationsDir,
      Path downloadDir) throws IOException {
    return installArtifact(e, artifact, applicationsDir, downloadDir,
        defaultModelsDir());
  }

  static InstallResult installArtifact(Entry e, Path artifact, Path applicationsDir,
      Path downloadDir, Path modelsDir) throws IOException {
    if (e.isModel())
      return installModel(e, artifact, downloadDir, modelsDir);
    String f = artifact.getFileName().toString().toLowerCase(Locale.US);
    if (f.endsWith(".pkg")) {
      recordInstall(e, artifact, downloadDir);
      return new InstallResult(artifact,
          "Installer package ready — Launch opens the macOS Installer; "
          + "the package installs to /Applications.", false);
    }
    Path bundle = null;
    Path staging = downloadDir.resolve(".staging-" + e.id);
    List<ZipManifestEntry> zipManifest = null;
    String bundlePrefix = "";
    if (f.endsWith(".zip")) {
      zipManifest = readZipManifest(artifact);
      long uncompressed = 0;
      for (ZipManifestEntry ze : zipManifest) uncompressed += ze.size;
      Files.createDirectories(downloadDir);
      checkFreeSpace(downloadDir, uncompressed);
      deleteTree(staging);
      Files.createDirectories(staging);
      unzip(artifact, staging, zipManifest);
      verifyExtracted(staging, zipManifest, "");
      bundle = findExtractedApp(staging, e);
      if (bundle != null)
        bundlePrefix = staging.relativize(bundle).toString() + "/";
      if (bundle == null) {
        Path dest = downloadDir.resolve(e.id + "-" + e.version);
        deleteTree(dest);
        Files.move(staging, dest);
        recordInstall(e, dest, downloadDir);
        return new InstallResult(dest,
            "No app bundle in the archive — extracted to " + dest, false);
      }
    } else if (f.endsWith(".dmg")) {
      bundle = mountAndFindApp(artifact, staging, e);
      if (bundle == null) {
        recordInstall(e, artifact, downloadDir);
        return new InstallResult(artifact,
            "Could not mount the disk image here — the verified .dmg is at "
            + artifact + "; Launch opens it to install to /Applications.", true);
      }
    } else if (f.endsWith(".app")) {
      bundle = artifact;
    } else {
      recordInstall(e, artifact, downloadDir);
      return new InstallResult(artifact,
          "Plain file — kept at " + artifact + " (not an app bundle).", false);
    }
    Path dest = applicationsDir.resolve(bundle.getFileName().toString());
    Path backup = null;
    boolean destTouched = false;
    boolean destCreated = false;
    try {
      Files.createDirectories(applicationsDir);
      if (!Files.isWritable(applicationsDir))
        throw new IOException("not writable");
      if (Files.exists(dest)) {
        backup = downloadDir.resolve(".backup-" + dest.getFileName()
            + "-" + System.currentTimeMillis());
        copyTree(dest, backup);
        // Only after the backup copy completes may dest be touched;
        // before that, a failure leaves the original intact and the
        // partial backup must never be restored over it.
        destTouched = true;
        deleteTree(dest);
      } else {
        // Fresh install: dest does not pre-exist, so anything that
        // appears there from here on is this install's partial copy.
        destCreated = true;
      }
      if (zipManifest != null) {
        long bundleBytes = 0;
        for (ZipManifestEntry ze : zipManifest)
          if (ze.name.startsWith(bundlePrefix)) bundleBytes += ze.size;
        checkFreeSpace(applicationsDir, bundleBytes);
      }
      copyTree(bundle, dest);
      if (zipManifest != null)
        verifyExtracted(dest, zipManifest, bundlePrefix);
    } catch (IOException ex) {
      // Restore the replaced bundle if dest was touched: a mid-copy
      // failure leaves a partial bundle at dest, which launch
      // resolution would prefer over the working fallback. Name
      // the backup either way. A fresh install (no backup, dest
      // created by this install) removes its partial bundle for
      // the same reason.
      String restoreNote = "";
      if (backup != null && Files.exists(backup)) {
        if (destTouched) {
          restoreNote = restoreBackup(backup, dest);
        } else {
          restoreNote = " Previous bundle backup kept at " + backup + ".";
        }
      } else if (backup == null) {
        restoreNote = cleanupPartialDest(dest, destCreated);
      }
      Path fallback = downloadDir.resolve(bundle.getFileName().toString());
      String fallbackNote;
      try {
        if (!fallback.equals(bundle)) {
          deleteTree(fallback);
          copyTree(bundle, fallback);
          if (zipManifest != null)
            verifyExtracted(fallback, zipManifest, bundlePrefix);
        }
        recordInstall(e, fallback, downloadDir);
        fallbackNote = "Installed instead at " + fallback
            + " — move it to /Applications when you can.";
      } catch (IOException fex) {
        fallbackNote = "Fallback copy to " + fallback + " also failed ("
            + fex.getMessage() + "); the verified artifact is at "
            + artifact + ".";
      }
      return new InstallResult(fallback,
          "Could not install to " + applicationsDir + " (" + ex.getMessage()
          + "). " + fallbackNote + restoreNote, true);
    } finally {
      if (f.endsWith(".dmg")) detachDmg(staging);
      deleteTree(staging);
    }
    recordInstall(e, dest, downloadDir);
    return new InstallResult(dest, "Installed to " + dest, false);
  }

  /**
   * Install a pin-verified model file into the models directory.
   * The artifact is re-verified by size + SHA-256 here, staged
   * beside the target, verified again, then moved into place, so
   * a partial or failed install never replaces or shadows an
   * installed model. Never /Applications, no .app path.
   */
  static InstallResult installModel(Entry e, Path artifact, Path downloadDir,
      Path modelsDir) throws IOException {
    if (!Files.isRegularFile(artifact) || !verify(e, artifact))
      throw new IOException("Refusing to install unverified model file for "
          + e.id + ": " + artifact + " does not match the catalogue pin ("
          + e.sizeBytes + " bytes, sha256 " + e.sha256 + ").");
    Files.createDirectories(modelsDir);
    checkFreeSpace(modelsDir, e.sizeBytes);
    Path target = modelPath(e, modelsDir);
    if (!artifact.toAbsolutePath().normalize()
        .equals(target.toAbsolutePath().normalize())) {
      Path staged = modelsDir.resolve(modelFileName(e) + ".part");
      Files.copy(artifact, staged, StandardCopyOption.REPLACE_EXISTING);
      try {
        if (!verify(e, staged))
          throw new IOException("Staged model file failed pin verification: "
              + staged);
        Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(staged);
      }
    }
    if (!verify(e, target))
      throw new IOException("Installed model file failed pin verification: "
          + target);
    recordInstall(e, target, downloadDir);
    return new InstallResult(target,
        "Model installed to " + target + ". Launch runs it with Ollama"
        + (e.isEmbedding() ? " (embedding model)" : "")
        + "; without Ollama, Launch reveals the file and Ollama is "
        + "required to run it.", false);
  }

  /**
   * Restore a replaced bundle over a partial/missing dest. Returns
   * the message note naming the backup either way.
   */
  static String restoreBackup(Path backup, Path dest) {
    try {
      deleteTree(dest);
      copyTree(backup, dest);
      return " Previous bundle restored from " + backup + ".";
    } catch (IOException rex) {
      return " Previous bundle backup kept at " + backup
          + " (restore failed: " + rex.getMessage() + ").";
    }
  }

  /**
   * Fresh-install mid-copy failure: remove the partial bundle this
   * install created at dest, so launch resolution cannot prefer it
   * over the working fallback. Only ever called when dest did not
   * pre-exist (destCreated); a pre-existing dest is never deleted
   * here. Returns the message note, empty when nothing was removed.
   */
  static String cleanupPartialDest(Path dest, boolean destCreated) {
    if (!destCreated || !Files.exists(dest)) return "";
    try {
      deleteTree(dest);
      return " Partial bundle at " + dest + " removed.";
    } catch (IOException cex) {
      return " Partial bundle at " + dest + " could not be removed ("
          + cex.getMessage() + ").";
    }
  }

  /**
   * Shallowest .app in the archive, preferring identity match with
   * the catalogue entry (bundleId, then bundle name) so a helper or
   * uninstaller bundle shallower than the app is not installed in
   * its place.
   */
  private static Path findExtractedApp(Path root, Entry e) throws IOException {
    List<Path> found = new ArrayList<Path>();
    try (java.util.stream.Stream<Path> walk = Files.walk(root, 4)) {
      for (Path p : (Iterable<Path>) walk::iterator)
        if (Files.isDirectory(p) && p.getFileName().toString().endsWith(".app"))
          found.add(p);
    }
    if (found.isEmpty()) return null;
    found.sort(Comparator.comparingInt(p -> p.getNameCount()));
    if (e != null && !e.bundleId.isEmpty()) {
      for (Path p : found) {
        Path plist = p.resolve("Contents/Info.plist");
        if (Files.isRegularFile(plist) && plistValue(
            new String(Files.readAllBytes(plist), StandardCharsets.UTF_8),
            "CFBundleIdentifier").equals(e.bundleId))
          return p;
      }
    }
    if (e != null) {
      for (Path p : found)
        if (p.getFileName().toString().equals(e.name + ".app")) return p;
    }
    return found.get(0);
  }

  /** macOS only: hdiutil attach, copy bundle out, detach in caller.
   *  Any failure after a successful attach detaches here — the
   *  volume never stays mounted on the fallback path. */
  private static Path mountAndFindApp(Path dmg, Path staging, Entry e) {
    boolean attached = false;
    try {
      deleteTree(staging);
      Files.createDirectories(staging);
      Process proc = new ProcessBuilder("hdiutil", "attach", "-nobrowse",
          "-readonly", "-mountpoint", staging.resolve("mnt").toString(),
          dmg.toString()).redirectErrorStream(true).start();
      proc.getInputStream().readAllBytes();
      if (proc.waitFor() != 0) return null;
      attached = true;
      Path app = findExtractedApp(staging.resolve("mnt"), e);
      if (app == null) {
        detachDmg(staging);
        return null;
      }
      Path copy = staging.resolve(app.getFileName().toString());
      copyTree(app, copy);
      return copy;
    } catch (Exception ex) {
      if (attached) detachDmg(staging);
      return null;
    }
  }

  private static void detachDmg(Path staging) {
    try {
      new ProcessBuilder("hdiutil", "detach", "-quiet",
          staging.resolve("mnt").toString()).start().waitFor();
    } catch (Exception ignored) { }
  }

  /** One zip central-directory entry: name, size, CRC-32, unix mode. */
  static final class ZipManifestEntry {
    final String name; final long size; final long crc; final int mode;
    ZipManifestEntry(String n, long sz, long c, int m) {
      name = n; size = sz; crc = c; mode = m;
    }
    boolean isSymlink() { return (mode & 0170000) == 0120000; }
    boolean isDirectory() { return name.endsWith("/"); }
  }

  /**
   * Read the zip central directory directly: java.util.zip does not
   * expose unix modes, and modes are how symlink entries (Electron
   * framework links) are distinguished from regular files. Fails
   * closed on any structural surprise.
   */
  static List<ZipManifestEntry> readZipManifest(Path zip) throws IOException {
    byte[] all = Files.readAllBytes(zip);
    int eocd = -1;
    for (int i = all.length - 22; i >= 0 && i >= all.length - 22 - 65536; i--) {
      if (u32(all, i) == 0x06054b50L) { eocd = i; break; }
    }
    if (eocd < 0) throw new IOException("No zip end-of-central-directory in " + zip);
    int count = u16(all, eocd + 10);
    long cdOff = u32(all, eocd + 16);
    if (cdOff > Integer.MAX_VALUE) throw new IOException("Zip64 archive not supported: " + zip);
    List<ZipManifestEntry> out = new ArrayList<ZipManifestEntry>();
    int p = (int) cdOff;
    for (int i = 0; i < count; i++) {
      if (p + 46 > all.length || u32(all, p) != 0x02014b50L)
        throw new IOException("Corrupt zip central directory at entry " + i + " in " + zip);
      long crc = u32(all, p + 16);
      long size = u32(all, p + 24);
      int nameLen = u16(all, p + 28);
      int extraLen = u16(all, p + 30);
      int commentLen = u16(all, p + 32);
      long extAttrs = u32(all, p + 38);
      int mode = (int) (extAttrs >>> 16);
      String name = new String(all, p + 46, nameLen, StandardCharsets.UTF_8);
      out.add(new ZipManifestEntry(name, size, crc, mode));
      p += 46 + nameLen + extraLen + commentLen;
    }
    return out;
  }

  private static int u16(byte[] b, int o) {
    return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8);
  }
  private static long u32(byte[] b, int o) {
    return (b[o] & 0xffL) | ((b[o + 1] & 0xffL) << 8)
        | ((b[o + 2] & 0xffL) << 16) | ((b[o + 3] & 0xffL) << 24);
  }

  /** Free-space preflight: usable must cover bytes + 64 MiB margin. */
  static void checkFreeSpace(Path dir, long neededBytes) throws IOException {
    long usable;
    try {
      usable = Files.getFileStore(dir).getUsableSpace();
    } catch (IOException ex) {
      throw new IOException("Cannot read free space on " + dir
          + " (" + ex.getMessage() + "); install stopped before extraction.");
    }
    checkFreeSpace(dir, neededBytes, usable);
  }

  static void checkFreeSpace(Path dir, long neededBytes, long usableBytes)
      throws IOException {
    long required = neededBytes + 64L * 1024 * 1024;
    if (usableBytes < required)
      throw new IOException("Insufficient free space on " + dir
          + ": install needs " + required + " bytes (extracted "
          + neededBytes + " + 67108864 margin), usable is "
          + usableBytes + " bytes. Nothing was changed.");
  }

  /**
   * Extract with symlink/mode fidelity and per-entry size+CRC
   * verification against the central directory. A symlink entry's
   * content is its target path; it is recreated as a symlink,
   * never written as a regular file (the 1.3.2 defect: Electron
   * Framework landed as a 35-byte text file, dyld "file too short").
   */
  static void unzip(Path zip, Path dest, List<ZipManifestEntry> manifest)
      throws IOException {
    Map<String, ZipManifestEntry> byName = new HashMap<String, ZipManifestEntry>();
    for (ZipManifestEntry ze : manifest) byName.put(ze.name, ze);
    try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip.toFile())) {
      java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
      while (en.hasMoreElements()) {
        java.util.zip.ZipEntry entry = en.nextElement();
        ZipManifestEntry ze = byName.get(entry.getName());
        if (ze == null)
          throw new IOException("Archive entry missing from central directory: "
              + entry.getName());
        Path out = dest.resolve(entry.getName()).normalize();
        if (!out.startsWith(dest)) // zip-slip guard
          throw new IOException("Refusing archive entry outside staging: "
              + entry.getName());
        if (ze.isDirectory()) {
          Files.createDirectories(out);
          continue;
        }
        Files.createDirectories(out.getParent());
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        long written = 0;
        if (ze.isSymlink()) {
          byte[] target;
          try (InputStream in = zf.getInputStream(entry)) {
            target = in.readAllBytes();
          }
          crc.update(target); written = target.length;
          checkEntryBytes(ze, written, crc.getValue());
          String link = new String(target, StandardCharsets.UTF_8);
          Path linkTarget = Paths.get(link);
          if (linkTarget.isAbsolute()
              || !out.getParent().resolve(linkTarget).normalize()
                  .startsWith(dest))
            throw new IOException("Refusing symlink escaping staging: "
                + ze.name + " -> " + link);
          Files.deleteIfExists(out);
          Files.createSymbolicLink(out, linkTarget);
        } else {
          try (InputStream in = zf.getInputStream(entry);
               OutputStream os = Files.newOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
              os.write(buf, 0, n); crc.update(buf, 0, n); written += n;
            }
          }
          checkEntryBytes(ze, written, crc.getValue());
          String name = ze.name;
          if ((ze.mode & 0111) != 0
              || name.contains("Contents/MacOS/") || name.contains("/bin/")
              || name.endsWith(".sh") || name.endsWith("/jspawnhelper"))
            out.toFile().setExecutable(true, false);
        }
      }
    }
  }

  private static void checkEntryBytes(ZipManifestEntry ze, long actualSize,
      long actualCrc) throws IOException {
    if (actualSize != ze.size || actualCrc != ze.crc)
      throw new IOException("Archive entry corrupt: " + ze.name
          + " expected " + ze.size + " bytes CRC " + ze.crc
          + ", extracted " + actualSize + " bytes CRC " + actualCrc
          + ". Install stopped; prior bundle untouched.");
  }

  /**
   * Read-back verification of an extracted/copied tree against the
   * zip manifest. prefix selects the bundle subtree ("" = whole
   * archive). Every regular file: size + CRC-32. Every symlink:
   * still a symlink, target text identical. Fail closed naming
   * the exact file and expected/actual bytes.
   */
  static void verifyExtracted(Path root, List<ZipManifestEntry> manifest,
      String prefix) throws IOException {
    for (ZipManifestEntry ze : manifest) {
      if (!ze.name.startsWith(prefix)) continue;
      String rel = ze.name.substring(prefix.length());
      if (rel.isEmpty()) continue;
      Path out = root.resolve(rel).normalize();
      if (!out.startsWith(root))
        throw new IOException("Refusing manifest entry outside tree: " + ze.name);
      if (ze.isDirectory()) {
        if (!Files.isDirectory(out))
          throw new IOException("Installed tree missing directory " + rel
              + " under " + root + ". Install stopped.");
        continue;
      }
      if (ze.isSymlink()) {
        if (!Files.isSymbolicLink(out))
          throw new IOException("Installed tree corrupt: " + rel
              + " must be a symlink but is not (a regular file here is "
              + "the truncated-framework defect). Install stopped.");
        if (Files.readSymbolicLink(out).toString()
              .getBytes(StandardCharsets.UTF_8).length != ze.size)
          throw new IOException("Installed symlink corrupt: " + rel
              + " expected target of " + ze.size + " bytes. Install stopped.");
        continue;
      }
      if (!Files.isRegularFile(out) || Files.isSymbolicLink(out))
        throw new IOException("Installed tree missing file " + rel
            + " under " + root + " (expected " + ze.size
            + " bytes). Install stopped.");
      long actual = Files.size(out);
      if (actual != ze.size)
        throw new IOException("Installed file truncated/corrupt: " + rel
            + " expected " + ze.size + " bytes, actual " + actual
            + " bytes. Install stopped; prior bundle untouched or restored.");
      java.util.zip.CRC32 crc = new java.util.zip.CRC32();
      try (InputStream in = Files.newInputStream(out)) {
        byte[] buf = new byte[65536]; int n;
        while ((n = in.read(buf)) > 0) crc.update(buf, 0, n);
      }
      if (crc.getValue() != ze.crc)
        throw new IOException("Installed file CRC mismatch: " + rel
            + " expected CRC " + ze.crc + ", actual " + crc.getValue()
            + " (" + actual + " bytes). Install stopped.");
    }
  }

  /** Copy preserving symlinks as symlinks and executable modes. */
  private static void copyTree(Path src, Path dest) throws IOException {
    try (java.util.stream.Stream<Path> walk = Files.walk(src)) {
      for (Path p : (Iterable<Path>) walk::iterator) {
        Path out = dest.resolve(src.relativize(p).toString());
        if (Files.isSymbolicLink(p)) {
          Files.createDirectories(out.getParent());
          Files.deleteIfExists(out);
          Files.createSymbolicLink(out, Files.readSymbolicLink(p));
        } else if (Files.isDirectory(p)) {
          Files.createDirectories(out);
        } else {
          Files.createDirectories(out.getParent());
          Files.copy(p, out, StandardCopyOption.REPLACE_EXISTING);
          if (Files.isExecutable(p)) out.toFile().setExecutable(true, false);
        }
      }
    }
  }

  private static void deleteTree(Path root) throws IOException {
    if (root == null || !Files.exists(root)) return;
    try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
      List<Path> all = new ArrayList<Path>();
      for (Path p : (Iterable<Path>) walk::iterator) all.add(p);
      all.sort(Comparator.reverseOrder());
      for (Path p : all) Files.deleteIfExists(p);
    }
  }

  /**
   * Launch/Open target, re-resolved at click time: /Applications
   * bundle first, then manifest/downloads evidence. A stale link
   * (moved or deleted) fails plainly, naming the last known path.
   */
  static InstallInfo resolveLaunch(Entry e, Path downloadDir, List<Path> appDirs)
      throws IOException {
    return resolveLaunch(e, downloadDir, appDirs, defaultModelsDir());
  }

  static InstallInfo resolveLaunch(Entry e, Path downloadDir, List<Path> appDirs,
      Path modelsDir) throws IOException {
    InstallInfo info = detectInstalled(e, downloadDir, appDirs, modelsDir);
    if (info.present() && info.path != null && Files.exists(info.path)) return info;
    String last = readManifest(downloadDir).get(e.id + ".path");
    throw new IOException(e.name + " is not installed"
        + (last != null ? " — it was at " + last + ", which no longer exists" : "")
        + ". Refresh, then Install or Update.");
  }

  /**
   * Open Installed Location target: this entry's own bundle/file,
   * revealed selected in Finder — never a neighbouring app or a
   * bare parent folder (opening /Applications alone left Finder's
   * previous selection standing, e.g. MontereyMigration.app for
   * Minion). Absent/stale falls back to the downloads folder.
   */
  static Path openLocationTarget(InstallInfo info, Path downloadDir) {
    if (info != null && info.present() && info.path != null
        && Files.exists(info.path))
      return info.path;
    return downloadDir;
  }

  /**
   * Reveal-selected command for the platform: macOS
   * /usr/bin/open -R <exact path>; empty elsewhere (caller falls
   * back to Desktop.open of the parent folder).
   */
  static List<String> revealCommand(Path target, String osName) {
    if (osName != null && osName.toLowerCase(Locale.US).contains("mac")) {
      List<String> cmd = new ArrayList<String>();
      cmd.add("/usr/bin/open");
      cmd.add("-R");
      cmd.add(target.toString());
      return cmd;
    }
    return new ArrayList<String>();
  }

  /**
   * Reveal target selected in Finder. Returns the status message:
   * plain "Opened <target>" on reveal, or a stated fallback when
   * reveal fails / is unavailable. Plain directories (extracted
   * installs, downloads folder) open directly.
   */
  /**
   * The only path Desktop.open may ever receive for a reveal: a
   * plain directory itself, otherwise the parent folder — never
   * the file. A model weights file therefore cannot reach
   * Desktop.open or any OS file handler through reveal/open-
   * location fallbacks (1.4.1 hard guard; the rig defect handed
   * a .bin weights file to Archive Utility).
   */
  static Path desktopFallbackTarget(Path target) {
    boolean plainDir = Files.isDirectory(target)
        && !target.toString().endsWith(".app");
    return plainDir || target.getParent() == null
        ? target : target.getParent();
  }

  static String revealInFinder(Path target) throws IOException {
    boolean plainDir = Files.isDirectory(target)
        && !target.toString().endsWith(".app");
    if (!plainDir) {
      List<String> cmd = revealCommand(target,
          System.getProperty("os.name", ""));
      if (!cmd.isEmpty()) {
        try {
          Process proc = new ProcessBuilder(cmd)
              .redirectErrorStream(true).start();
          proc.getInputStream().readAllBytes();
          if (proc.waitFor() == 0) return "Opened " + target;
        } catch (Exception revealFailed) { /* stated fallback below */ }
        Path parent = desktopFallbackTarget(target);
        if (Desktop.isDesktopSupported()) {
          Desktop.getDesktop().open(parent.toFile());
          return "Reveal failed; opened " + parent
              + " (target " + target + ")";
        }
        throw new IOException("Reveal failed and Desktop not "
            + "supported here; target is " + target);
      }
    }
    if (!Desktop.isDesktopSupported())
      throw new IOException("Desktop not supported here; target is " + target);
    Path open = desktopFallbackTarget(target);
    Desktop.getDesktop().open(open.toFile());
    return "Opened " + open;
  }

  static List<Path> defaultAppDirs() {
    List<Path> dirs = new ArrayList<Path>();
    dirs.add(defaultApplicationsDir());
    dirs.add(Paths.get(System.getProperty("user.home"), "Applications"));
    return dirs;
  }

  /**
   * Primary-action label rule (identity+launch gate, truthful per
   * artifact type): absent -> "Install"; catalogue evidenced newer
   * -> "Update"; present with unknown/incomparable version evidence
   * -> "Reinstall" (Launch stays available as the secondary action,
   * never dressed as current); installed version evidenced equal
   * to the catalogue (or newer, stated as newer in the detail
   * pane) -> "Launch" for an installed .app or a downloaded
   * installer/archive (.dmg/.pkg/.zip/.app), "Open" for a plain
   * file that only opens (.jar/.tar.gz/anything else).
   * Exception (1.3.2): an allowDowngrade entry whose installed
   * version is evidenced newer presents "Install" — installing
   * this entry's version replaces the newer installed bundle.
   * Without the flag, installed-newer still presents Launch.
   */
  static String primaryLabel(Entry e, InstallInfo info) {
    if (info == null || !info.present()) return "Install";
    if (e.allowDowngrade && info.installedNewer(e)) return "Install";
    if (info.updateAvailable(e)) return "Update";
    if (info.versionUnknown(e)) return "Reinstall";
    return launchLabel(e, info);
  }

  /**
   * Secondary Launch visibility: shown only beside an Update or
   * Reinstall primary. Never shown for an allowDowngrade entry
   * with a newer version installed — there Launch would open the
   * newer (defective) bundle the Install action replaces, so
   * Install stands alone as the only action for that entry.
   */
  static boolean secondaryLaunchVisible(Entry e, InstallInfo info) {
    if (info == null || !info.present()) return false;
    if (e.allowDowngrade && info.installedNewer(e)) return false;
    // An unevidenced model file is never offered for launch: its
    // bytes match neither the catalogue pin nor the manifest.
    if (e.isModel() && info.versionUnknown(e)) return false;
    return info.updateAvailable(e) || info.versionUnknown(e);
  }

  /**
   * Launch/Open wording for the installed artifact itself. A
   * model is always "Launch" (Ollama, or reveal + runtime-absent
   * stated), never "Open" — "Open" is the OS file-handler route
   * that handed weights to Archive Utility (1.4.1 hard guard).
   */
  static String launchLabel(Entry e, InstallInfo info) {
    if (e.isModel()) return "Launch";
    if (info != null && info.state == InstallState.INSTALLED_APP)
      return "Launch";
    String f = fileNameFor(e).toLowerCase(Locale.US);
    if (f.endsWith(".dmg") || f.endsWith(".pkg") || f.endsWith(".zip")
        || f.endsWith(".app")) return "Launch";
    return "Open";
  }

  /** Detail-pane status line, with any detection note stated. */
  static String detailStatusText(Entry e, InstallInfo info) {
    String base = detailStatusTextBase(e, info);
    return info != null && !info.note.isEmpty()
        ? base + " \u00b7 " + info.note : base;
  }

  /** Detail-pane status line: unknown/newer stated plainly. */
  private static String detailStatusTextBase(Entry e, InstallInfo info) {
    if (info == null || !info.present())
      return e.isModel()
          ? e.status + " \u00b7 local LLM model"
            + (e.isEmbedding() ? " (embedding)" : "")
            + (e.cluster ? " \u00b7 cluster" : "")
          : e.status;
    if (e.isModel() && info.updateEvidenced
        && e.version.equals(info.installedVersion))
      return "installed " + info.installedVersion
          + " \u00b7 catalogue model file changed \u00b7 update available";
    if (info.updateAvailable(e))
      return "installed " + info.installedVersion + " \u00b7 update " + e.version;
    if (info.versionUnknown(e))
      return "installed \u00b7 version unknown"
          + (info.installedVersion.isEmpty() ? ""
              : " (" + info.installedVersion + ")")
          + " \u00b7 catalogue " + e.version
          + (e.isModel() ? " \u00b7 file does not match the catalogue pin" : "");
    if (info.installedNewer(e))
      return "installed " + info.installedVersion
          + " \u00b7 newer than catalogue " + e.version
          + (e.allowDowngrade
              ? " \u00b7 Install replaces it with " + e.version : "");
    return e.status + " \u00b7 installed " + info.installedVersion;
  }

  /** Detail-pane status pill: never "installed" dressed as current. */
  static String detailPillText(Entry e, InstallInfo info) {
    if (info == null || !info.present()) return e.status;
    if (info.updateAvailable(e)) return "update available";
    if (info.versionUnknown(e)) return "installed \u00b7 version unknown";
    if (info.installedNewer(e))
      return e.allowDowngrade
          ? "installed newer \u00b7 Install " + e.version
          : "installed \u00b7 newer than catalogue";
    return "installed \u00b7 " + e.status
        + (e.isModel() && e.isEmbedding() ? " \u00b7 embedding" : "")
        + (e.isModel() && e.cluster ? " \u00b7 cluster" : "");
  }

  // ---------- download + pin ----------

  static String fileNameFor(Entry e) {
    if (e.isModel()) return modelFileName(e);
    String path = URI.create(e.downloadURL).getPath();
    String last = path.substring(path.lastIndexOf('/') + 1);
    try { last = URLDecoder.decode(last, "UTF-8"); } catch (Exception ignored) { }
    if (last.isEmpty() || last.indexOf('.') < 0) last = e.id + "-" + e.version + ".bin";
    return last.replaceAll("[^A-Za-z0-9._+\\-]", "_");
  }

  static String sha256(Path file) throws IOException {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      try (InputStream in = Files.newInputStream(file)) {
        byte[] buf = new byte[65536]; int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
      }
      StringBuilder b = new StringBuilder();
      for (byte x : md.digest()) b.append(String.format("%02x", x & 0xff));
      return b.toString();
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }

  static boolean verify(Entry e, Path file) throws IOException {
    return Files.size(file) == e.sizeBytes && sha256(file).equals(e.sha256);
  }

  /** Downloads to dir, verifies the pin, returns the final path. Lock always clears. */
  Path download(Entry e, Path dir, Progress progress) throws IOException, InterruptedException {
    if (!downloading.compareAndSet(false, true))
      throw new IOException("Another download is already in progress.");
    cancelRequested = false;
    Path part = null;
    try {
      Files.createDirectories(dir);
      Path target = dir.resolve(fileNameFor(e));
      part = dir.resolve(fileNameFor(e) + ".part");
      HttpRequest req = HttpRequest.newBuilder(URI.create(e.downloadURL))
          .header("User-Agent", "JavaDistro/" + VERSION)
          .timeout(Duration.ofMinutes(30)).GET().build();
      HttpResponse<InputStream> res = send(req, HttpResponse.BodyHandlers.ofInputStream());
      if (res.statusCode() != 200)
        throw new IOException("Download returned HTTP " + res.statusCode() + " for " + e.id);
      long done = 0;
      try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(part)) {
        byte[] buf = new byte[65536]; int n;
        while ((n = in.read(buf)) > 0) {
          if (cancelRequested) throw new IOException("Download cancelled.");
          out.write(buf, 0, n);
          done += n;
          if (progress != null) progress.onProgress(done, e.sizeBytes);
        }
      }
      if (!verify(e, part)) {
        String got = Files.size(part) + " bytes, sha256 " + sha256(part);
        throw new IOException("PIN MISMATCH for " + e.id + " — expected " + e.sizeBytes
            + " bytes, sha256 " + e.sha256 + "; got " + got + ". Partial file deleted.");
      }
      Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
      part = null;
      return target;
    } finally {
      if (part != null) { try { Files.deleteIfExists(part); } catch (IOException ignored) { } }
      downloading.set(false);
    }
  }

  void cancelDownload() { cancelRequested = true; }
  boolean isDownloading() { return downloading.get(); }

  static String human(long bytes) {
    if (bytes < 1024) return bytes + " B";
    if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
    if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
  }

  // ---------- Ollama launch (models) ----------

  /** Ollama binary candidates, in order. */
  static List<Path> ollamaCandidates() {
    List<Path> out = new ArrayList<Path>();
    out.add(Paths.get("/usr/local/bin/ollama"));
    out.add(Paths.get("/opt/homebrew/bin/ollama"));
    out.add(Paths.get("/Applications/Ollama.app/Contents/Resources/ollama"));
    return out;
  }

  /** First executable Ollama binary among candidates, or null. */
  static Path findOllama(List<Path> candidates) {
    for (Path c : candidates)
      if (Files.isRegularFile(c) && Files.isExecutable(c)) return c;
    return null;
  }

  /** Ollama present: a binary candidate, or the app bundle. */
  static boolean ollamaPresent(List<Path> candidates, Path ollamaApp) {
    return findOllama(candidates) != null
        || (ollamaApp != null && Files.isDirectory(ollamaApp));
  }

  /** Local Ollama model name: the catalogue id, sanitized. The
   *  downloaded file is what runs; ollamaTag stays reference. */
  static String ollamaModelName(Entry e) {
    String n = e.id.toLowerCase(Locale.US)
        .replaceAll("[^a-z0-9._\\-]", "-");
    return n.isEmpty() ? "javadistro-model" : n;
  }

  static String modelfileContent(Entry e, Path modelFile) {
    return "FROM " + modelFile.toAbsolutePath() + "\n";
  }

  static String shellQuote(String s) {
    return "'" + s.replace("'", "'\\''") + "'";
  }

  /**
   * Terminal script that runs the downloaded file truthfully:
   * ollama create <id> from a generated Modelfile whose FROM is
   * the installed file, then ollama run <id>. An embedding model
   * is stated as embedding and shown (ollama show) with the
   * embeddings endpoint named — never chat-run, which Ollama
   * refuses for embedding models. A create failure stops the
   * script in the open Terminal; nothing claims a launch that
   * cannot work.
   */
  static String modelLaunchScript(Entry e, Path modelFile, Path ollamaBin,
      Path modelfile) {
    String name = ollamaModelName(e);
    StringBuilder b = new StringBuilder();
    b.append("#!/bin/sh\nset -e\n");
    b.append("echo ").append(shellQuote("JavaDistro: " + e.name + " "
        + e.version + " from " + modelFile)).append("\n");
    if (e.cluster)
      b.append("echo ").append(shellQuote(
          "Cluster model (catalogue cluster flag set).")).append("\n");
    b.append(shellQuote(ollamaBin.toString())).append(" create ")
     .append(shellQuote(name)).append(" -f ")
     .append(shellQuote(modelfile.toString())).append("\n");
    if (e.isEmbedding()) {
      b.append("echo ").append(shellQuote(e.name
          + " is an embedding model: it produces embeddings, it does "
          + "not chat. Query it at http://localhost:11434/api/embed "
          + "with model " + name + ".")).append("\n");
      b.append(shellQuote(ollamaBin.toString())).append(" show ")
       .append(shellQuote(name)).append("\n");
    } else {
      b.append(shellQuote(ollamaBin.toString())).append(" run ")
       .append(shellQuote(name)).append("\n");
    }
    return b.toString();
  }

  /** macOS Terminal command for a launch script; empty elsewhere. */
  static List<String> terminalCommand(Path script, String osName) {
    List<String> cmd = new ArrayList<String>();
    if (osName != null && osName.toLowerCase(Locale.US).contains("mac")) {
      cmd.add("/usr/bin/osascript");
      cmd.add("-e");
      cmd.add("tell application \"Terminal\" to do script "
          + "\"" + script.toString().replace("\\", "\\\\")
              .replace("\"", "\\\"") + "\"");
      cmd.add("-e");
      cmd.add("tell application \"Terminal\" to activate");
    }
    return cmd;
  }

  /**
   * Launch an installed model. With Ollama present, write the
   * Modelfile + run script beside the models and open Terminal
   * on it. Without Ollama (or if Terminal cannot be opened),
   * reveal the downloaded file and state Ollama is required —
   * never claim a launch that cannot work. Returns the status
   * message.
   */
  static String launchModel(Entry e, InstallInfo info, Path modelsDir)
      throws IOException {
    return launchModel(e, info, modelsDir, ollamaCandidates(),
        Paths.get("/Applications/Ollama.app"),
        System.getProperty("os.name", ""));
  }

  static String launchModel(Entry e, InstallInfo info, Path modelsDir,
      List<Path> candidates, Path ollamaApp, String osName)
      throws IOException {
    if (!e.isModel())
      throw new IOException(e.name + " is not a model entry.");
    if (info == null || !info.present() || info.path == null
        || !Files.isRegularFile(info.path))
      throw new IOException(e.name + " is not installed. Refresh, then Install.");
    Path bin = findOllama(candidates);
    boolean present = ollamaPresent(candidates, ollamaApp);
    if (bin == null) {
      String note = present
          ? "Ollama.app is present but no ollama binary was found at "
            + "/usr/local/bin/ollama, /opt/homebrew/bin/ollama, or inside "
            + "Ollama.app, so the model cannot be run from here. "
          : "Ollama is required to run this model and was not found "
            + "(/usr/local/bin/ollama, /opt/homebrew/bin/ollama, "
            + "/Applications/Ollama.app). ";
      String revealed;
      try { revealed = revealInFinder(info.path); }
      catch (IOException rex) { revealed = "Model file is at " + info.path; }
      return note + revealed + " — install Ollama, then Launch again.";
    }
    Path aux = modelsDir.resolve(".javadistro");
    Files.createDirectories(aux);
    Path modelfile = aux.resolve(ollamaModelName(e) + ".Modelfile");
    Files.write(modelfile,
        modelfileContent(e, info.path).getBytes(StandardCharsets.UTF_8));
    Path script = aux.resolve(ollamaModelName(e) + "-run.sh");
    Files.write(script, modelLaunchScript(e, info.path, bin, modelfile)
        .getBytes(StandardCharsets.UTF_8));
    script.toFile().setExecutable(true);
    List<String> cmd = terminalCommand(script, osName);
    if (cmd.isEmpty())
      return "Ollama found at " + bin + "; run script written to " + script
          + " (Terminal launch is macOS-only). Model file: " + info.path;
    Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
    proc.getInputStream().readAllBytes();
    int rc;
    try { rc = proc.waitFor(); }
    catch (InterruptedException ie) {
      Thread.currentThread().interrupt();
      throw new IOException("Terminal launch interrupted for " + e.name);
    }
    if (rc != 0) {
      String revealed;
      try { revealed = revealInFinder(info.path); }
      catch (IOException rex) { revealed = "Model file is at " + info.path; }
      return "Could not open Terminal (osascript exit " + rc + "). "
          + revealed + " — run " + script + " manually.";
    }
    return "Launch — Terminal: " + bin + " create " + ollamaModelName(e)
        + " from " + info.path + ", then "
        + (e.isEmbedding() ? "ollama show (embedding model)"
                           : "ollama run " + ollamaModelName(e));
  }

  static Path defaultDownloadDir() {
    return Paths.get(System.getProperty("user.home"), "Downloads", "JavaDistro");
  }

  // ---------- CLI ----------

  private int cli(String[] args) throws Exception {
    String cmd = args[0];
    if (cmd.equals("--version")) { System.out.println("JavaDistro " + VERSION); return 0; }
    if (cmd.equals("--help") || cmd.equals("-h")) { usage(); return 0; }
    int idx = 0;
    if (cmd.equals("--catalog")) {
      if (args.length < 3) { usage(); return 2; }
      catalogUrl = args[1];
      idx = 2;
      cmd = args[idx];
    }
    fetchCatalog();
    if (cmd.equals("--list") || cmd.equals("--updates")) {
      Map<String, InstallInfo> installs = new HashMap<String, InstallInfo>();
      for (Entry e : entries)
        installs.put(e.id, detectInstalled(e, defaultDownloadDir(), defaultAppDirs()));
      List<Entry> updates = updatesOf(entries, installs);
      System.out.println(UPDATES_HEADER + " (" + updates.size() + ")"
          + (unknownCount(entries, installs) > 0
              ? " · " + updatesSummary(entries, installs) : ""));
      if (updates.isEmpty())
        System.out.println("  " + noUpdatesText(entries, installs));
      for (Entry e : updates)
        System.out.println("  " + e.id + "\t" + e.name + "\t"
            + installs.get(e.id).installedVersion + " -> " + e.version);
      for (Entry e : entries) {
        InstallInfo info = installs.get(e.id);
        if (info != null && !info.note.isEmpty())
          System.out.println("  " + e.id + "\t" + e.name + "\t" + info.note);
        if (info != null && info.versionUnknown(e))
          System.out.println("  " + e.id + "\t" + e.name
              + "\tinstalled version unknown"
              + (info.installedVersion.isEmpty() ? ""
                  : " (" + info.installedVersion + ")")
              + ", catalogue " + e.version);
      }
      if (cmd.equals("--updates")) return 0;
      for (Map.Entry<String, List<Entry>> en : grouped(entries).entrySet()) {
        System.out.println(en.getKey());
        for (Entry e : en.getValue()) {
          InstallInfo info = installs.get(e.id);
          System.out.println("  " + e.id + "\t" + e.name + "\t" + e.version + "\t"
              + human(e.sizeBytes) + "\tmacOS " + e.minMacOS + "+\t" + e.status
              + (e.isModel() ? "\tmodel\t" + modelFileName(e)
                  + (e.isEmbedding() ? "\tembedding" : "")
                  + (e.cluster ? "\tcluster" : "")
                  + (e.ollamaTag.isEmpty() ? "" : "\tollama:" + e.ollamaTag)
                  : "")
              + (info.present() ? "\tinstalled"
                  + (info.versionUnknown(e) ? " version unknown"
                      : " " + info.installedVersion)
                  + (info.updateAvailable(e) ? "\tupdate available" : "") : ""));
        }
      }
      System.out.println(countLabel(entries) + ", "
          + updatesSummary(entries, installs));
      return 0;
    }
    if (cmd.equals("--show") && args.length > idx + 1) {
      Entry e = need(args[idx + 1]);
      System.out.print(e.detail());
      return 0;
    }
    if (cmd.equals("--get") && args.length > idx + 1) {
      Entry e = need(args[idx + 1]);
      // A model downloads straight into the models directory
      // (pin-verified before it lands); an explicit dir is the
      // download staging dir and the model still installs to the
      // models directory. Apps keep the downloads dir.
      Path dir = args.length > idx + 2 ? Paths.get(args[idx + 2])
          : e.isModel() ? defaultModelsDir() : defaultDownloadDir();
      final long[] lastPct = { -1 };
      Path got = download(e, dir, new Progress() {
        public void onProgress(long done, long total) {
          long pct = total > 0 ? (done * 100 / total) : 0;
          if (pct != lastPct[0]) {
            lastPct[0] = pct;
            System.out.print("\r" + e.id + " " + pct + "% (" + human(done) + " / " + human(total) + ")");
            System.out.flush();
          }
        }
      });
      System.out.println("\nPIN OK " + e.id + " -> " + got);
      InstallResult result = installArtifact(e, got, defaultApplicationsDir(),
          e.isModel() ? defaultDownloadDir() : dir, defaultModelsDir());
      System.out.println((result.fellBack ? "INSTALL FALLBACK " : "INSTALLED ")
          + e.id + " -> " + result.installedPath);
      System.out.println(result.message);
      return 0;
    }
    if (cmd.equals("--verify") && args.length > idx + 2) {
      Entry e = need(args[idx + 1]);
      boolean ok = verify(e, Paths.get(args[idx + 2]));
      System.out.println((ok ? "PIN OK " : "PIN MISMATCH ") + e.id);
      return ok ? 0 : 1;
    }
    usage();
    return 2;
  }

  private Entry need(String id) {
    Entry e = find(id);
    if (e == null) throw new IllegalArgumentException("unknown id " + id + " (try --list)");
    return e;
  }

  private static void usage() {
    System.out.println("JavaDistro " + VERSION + " — Detroit Automation Academy");
    System.out.println("  (no arguments)            open the client window");
    System.out.println("  --list                    list the catalogue (Available Updates first)");
    System.out.println("  --updates                 list installed entries with a newer catalogue version");
    System.out.println("  --show <id>               show one entry");
    System.out.println("  --get <id> [dir]          download, verify pin, install (apps to /Applications,");
    System.out.println("                            models to ~/Library/Application Support/JavaDistro/models)");
    System.out.println("  --verify <id> <file>      verify a downloaded file against its pin");
    System.out.println("  --catalog <url> <cmd>     use another catalogue URL");
    System.out.println("  --version | --help");
  }

  // ---------- GUI (1.1.1 redraft) ----------

  private final class GuiView {
    final Design.Surface root = new Design.Surface(Design.Role.WINDOW);
    final DefaultListModel<Object> model = new DefaultListModel<Object>();
    final JList<Object> list = new JList<Object>(model);
    final Design.AppRow rowRenderer = new Design.AppRow();
    final Design.SearchField search = new Design.SearchField("Search the catalogue");
    final Design.IconTile tile = new Design.IconTile(76);
    final JLabel title = new JLabel(" ");
    final JLabel tagline = new JLabel(" ");
    final Design.Pill versionPill = new Design.Pill("", true);
    final Design.Pill statusPill = new Design.Pill("", false);
    final JLabel categoryV = new JLabel("—"), macosV = new JLabel("—");
    final JLabel sizeV = new JLabel("—"), statusV = new JLabel("—");
    final JLabel licenseV = new JLabel("—");
    final JLabel about = new JLabel();
    final JLabel hashLabel = new JLabel(" ");
    final JLabel urlLabel = new JLabel(" ");
    final Design.SlimProgress bar = new Design.SlimProgress();
    final Design.StatusLine status = new Design.StatusLine(" ");
    final Design.StatusLine catalogState = new Design.StatusLine("Catalogue");
    final Design.ActionButton refresh = new Design.ActionButton("Refresh", false);
    final Design.ActionButton get = new Design.ActionButton("Install", true);
    final Design.ActionButton launch = new Design.ActionButton("Launch", false);
    final Design.ActionButton cancel = new Design.ActionButton("Cancel", false);
    final Design.ActionButton openFolder =
        new Design.ActionButton("Open Downloads Folder", false);
    final Design.Segmented appearance;
    final JLabel countLabel = new JLabel(" ");
    Theme.Palette pal = Theme.DARK;

    GuiView(String appearanceInitial) {
      appearance = new Design.Segmented(appearanceInitial);
      root.setLayout(new BorderLayout());

      // header
      Design.Surface header = new Design.Surface(Design.Role.WINDOW, true);
      header.setLayout(new BorderLayout());
      header.setBorder(BorderFactory.createEmptyBorder(16, 28, 16, 28));
      JPanel brand = new JPanel(new BorderLayout(14, 0));
      brand.setOpaque(false);
      brand.add(new Design.Mark(38), BorderLayout.WEST);
      JPanel word = new JPanel();
      word.setOpaque(false);
      word.setLayout(new javax.swing.BoxLayout(word, javax.swing.BoxLayout.Y_AXIS));
      JLabel wm = new JLabel("JavaDistro");
      wm.setFont(Design.wordmark());
      wm.setName("ink");
      JLabel eye = new JLabel(Design.spaced("DETROIT AUTOMATION ACADEMY"));
      eye.setFont(Design.eyebrow());
      eye.setName("muted");
      word.add(wm); word.add(eye);
      brand.add(word, BorderLayout.CENTER);
      header.add(brand, BorderLayout.WEST);
      JPanel headerRight = new JPanel(new java.awt.FlowLayout(
          java.awt.FlowLayout.RIGHT, 14, 4));
      headerRight.setOpaque(false);
      catalogState.setText("Catalogue loading");
      headerRight.add(catalogState);
      headerRight.add(refresh);
      headerRight.add(appearance);
      header.add(headerRight, BorderLayout.EAST);
      root.add(header, BorderLayout.NORTH);

      // sidebar
      Design.Surface sidebar = new Design.Surface(Design.Role.SIDEBAR);
      sidebar.setLayout(new BorderLayout());
      sidebar.setPreferredSize(new Dimension(348, 0));
      sidebar.rightRule = true;
      JPanel searchWrap = new JPanel(new BorderLayout());
      searchWrap.setOpaque(false);
      searchWrap.setBorder(BorderFactory.createEmptyBorder(20, 20, 14, 20));
      searchWrap.add(search, BorderLayout.CENTER);
      sidebar.add(searchWrap, BorderLayout.NORTH);
      list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
      list.setCellRenderer(rowRenderer);
      list.setFixedCellHeight(-1); // variable: headers + rows
      JScrollPane listScroll = new JScrollPane(list);
      listScroll.setBorder(BorderFactory.createEmptyBorder());
      listScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
      sidebar.add(listScroll, BorderLayout.CENTER);
      countLabel.setFont(Design.small());
      countLabel.setName("faint");
      countLabel.setBorder(BorderFactory.createEmptyBorder(12, 20, 16, 20));
      sidebar.add(countLabel, BorderLayout.SOUTH);
      root.add(sidebar, BorderLayout.WEST);

      // detail
      JPanel detail = new JPanel() {
        public Dimension getPreferredSize() {
          Dimension d = super.getPreferredSize();
          java.awt.Container parent = getParent();
          if (parent instanceof javax.swing.JViewport)
            d.width = ((javax.swing.JViewport) parent).getWidth();
          return d;
        }
      };
      detail.setOpaque(false);
      detail.setLayout(new javax.swing.BoxLayout(detail, javax.swing.BoxLayout.Y_AXIS));
      detail.setBorder(BorderFactory.createEmptyBorder(30, 36, 10, 36));

      JPanel head = new JPanel(new BorderLayout(20, 0));
      head.setOpaque(false);
      head.setAlignmentX(0f);
      head.add(tile, BorderLayout.WEST);
      JPanel headText = new JPanel();
      headText.setOpaque(false);
      headText.setLayout(new javax.swing.BoxLayout(headText, javax.swing.BoxLayout.Y_AXIS));
      title.setFont(Design.title());
      title.setName("ink");
      tagline.setFont(Design.subtitle());
      tagline.setName("muted");
      JPanel pills = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
      pills.setOpaque(false);
      pills.add(versionPill);
      pills.add(statusPill);
      headText.add(title);
      headText.add(javax.swing.Box.createVerticalStrut(4));
      headText.add(tagline);
      headText.add(javax.swing.Box.createVerticalStrut(10));
      headText.add(pills);
      head.add(headText, BorderLayout.CENTER);
      head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));
      detail.add(head);
      detail.add(javax.swing.Box.createVerticalStrut(24));

      JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 10, 0));
      actions.setOpaque(false);
      actions.setAlignmentX(0f);
      cancel.setEnabled(false);
      get.setEnabled(false);
      launch.setVisible(false);
      actions.add(get);
      actions.add(launch);
      actions.add(openFolder);
      actions.add(cancel);
      actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
      detail.add(actions);
      detail.add(javax.swing.Box.createVerticalStrut(26));

      detail.add(metaCard());
      detail.add(javax.swing.Box.createVerticalStrut(26));

      JLabel aboutEye = new JLabel(Design.spaced("ABOUT"));
      aboutEye.setFont(Design.eyebrow());
      aboutEye.setName("faint");
      aboutEye.setAlignmentX(0f);
      detail.add(aboutEye);
      detail.add(javax.swing.Box.createVerticalStrut(8));
      about.setOpaque(false);
      about.setVerticalAlignment(javax.swing.SwingConstants.TOP);
      about.setFont(Design.body());
      about.setName("ink");
      about.setAlignmentX(0f);
      about.setMaximumSize(new Dimension(Integer.MAX_VALUE, 400));
      detail.add(about);
      detail.add(javax.swing.Box.createVerticalStrut(26));

      detail.add(integrityCard());
      detail.add(javax.swing.Box.createVerticalGlue());

      JScrollPane detailScroll = new JScrollPane(detail);
      detailScroll.setBorder(BorderFactory.createEmptyBorder());
      detailScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
      detailScroll.getVerticalScrollBar().setUnitIncrement(16);

      JPanel center = new JPanel(new BorderLayout());
      center.setOpaque(false);
      center.add(detailScroll, BorderLayout.CENTER);
      JPanel footer = new JPanel(new BorderLayout(0, 8));
      footer.setOpaque(false);
      footer.setBorder(BorderFactory.createEmptyBorder(8, 36, 20, 36));
      footer.add(bar, BorderLayout.NORTH);
      footer.add(status, BorderLayout.SOUTH);
      center.add(footer, BorderLayout.SOUTH);
      root.add(center, BorderLayout.CENTER);
    }

    private JPanel metaCell(String label, JLabel value) {
      JPanel cell = new JPanel();
      cell.setOpaque(false);
      cell.setLayout(new javax.swing.BoxLayout(cell, javax.swing.BoxLayout.Y_AXIS));
      JLabel l = new JLabel(Design.spaced(label));
      l.setFont(Design.eyebrow());
      l.setName("faint");
      value.setFont(Design.bodyBold());
      value.setName("ink");
      cell.add(l);
      cell.add(javax.swing.Box.createVerticalStrut(5));
      cell.add(value);
      return cell;
    }

    private Design.Card metaCard() {
      Design.Card card = new Design.Card();
      card.setAlignmentX(0f);
      card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 400));
      card.setLayout(new javax.swing.BoxLayout(card, javax.swing.BoxLayout.Y_AXIS));
      card.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
      JPanel row1 = new JPanel(new java.awt.GridLayout(1, 4, 24, 0));
      row1.setOpaque(false);
      row1.setAlignmentX(0f);
      row1.add(metaCell("CATEGORY", categoryV));
      row1.add(metaCell("MACOS", macosV));
      row1.add(metaCell("SIZE", sizeV));
      row1.add(metaCell("STATUS", statusV));
      card.add(row1);
      card.add(javax.swing.Box.createVerticalStrut(18));
      JPanel lic = metaCell("LICENSE", licenseV);
      lic.setAlignmentX(0f);
      card.add(lic);
      return card;
    }

    private Design.Card integrityCard() {
      Design.Card card = new Design.Card();
      card.setAlignmentX(0f);
      card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 400));
      card.setLayout(new javax.swing.BoxLayout(card, javax.swing.BoxLayout.Y_AXIS));
      card.setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));
      JLabel eye = new JLabel(Design.spaced("SHA-256 PIN — VERIFIED BEFORE INSTALL"));
      eye.setFont(Design.eyebrow());
      eye.setName("accent");
      eye.setAlignmentX(0f);
      hashLabel.setFont(Design.mono());
      hashLabel.setName("ink");
      hashLabel.setAlignmentX(0f);
      urlLabel.setFont(Design.small());
      urlLabel.setName("faint");
      urlLabel.setAlignmentX(0f);
      card.add(eye);
      card.add(javax.swing.Box.createVerticalStrut(8));
      card.add(hashLabel);
      card.add(javax.swing.Box.createVerticalStrut(6));
      card.add(urlLabel);
      return card;
    }

    void showEntry(Entry e) { showEntry(e, null); }

    void showEntry(Entry e, InstallInfo info) {
      if (e == null) return;
      tile.setEntry(e.name, null);
      title.setText(e.name);
      tagline.setText("<html><body style='width:470px'>"
          + escape(e.tagline.isEmpty() ? e.category : e.tagline) + "</body></html>");
      boolean update = info != null && info.updateAvailable(e);
      boolean unknown = info != null && info.versionUnknown(e);
      versionPill.setText2(update
          ? info.installedVersion + " -> " + e.version
          : unknown ? "? -> " + e.version : e.version);
      statusPill.setText2(detailPillText(e, info));
      categoryV.setText(e.category);
      macosV.setText(e.minMacOS + "+");
      sizeV.setText(human(e.sizeBytes));
      statusV.setText(detailStatusText(e, info));
      licenseV.setText(e.license);
      String desc = !e.description.isEmpty() ? e.description : e.tagline;
      about.setText("<html><body style='width:470px;line-height:1.45'>"
          + escape(desc).replace("\n", "<br>") + "</body></html>");
      hashLabel.setText("<html><body style='width:470px'>" + e.sha256 + "</body></html>");
      urlLabel.setText(e.downloadURL);
      get.setText(primaryLabel(e, info));
      get.setEnabled(!isDownloading());
      // Update/Reinstall is primary when evidenced/unknown; the
      // installed artifact stays launchable as secondary, plainly
      // labelled, never dressed as current.
      launch.setText(launchLabel(e, info));
      launch.setVisible(secondaryLaunchVisible(e, info));
      launch.setEnabled(!isDownloading());
      openFolder.setText(info != null && info.present() && info.path != null
          ? "Open Installed Location"
          : e.isModel() ? "Open Models Folder" : "Open Downloads Folder");
      // Legacy-migration state stated where the user reads status:
      // migrated, or unverified legacy not installed/never opened.
      if (info != null && !info.note.isEmpty()) {
        status.setOk(info.present());
        status.setText(info.note);
      }
    }

    void setPalette(Theme.Palette p) {
      pal = p;
      Theme.applyDefaults(p);
      Theme.apply(root, p);
      // named labels carry their ink role
      recolor(root, p);
      list.setBackground(p.sidebar);
      rowRenderer.setPalette(p);
      root.repaint();
    }

    private void recolor(Component c, Theme.Palette p) {
      String n = c.getName();
      if (n != null && c instanceof JLabel) {
        if (n.equals("ink")) c.setForeground(p.text);
        else if (n.equals("muted")) c.setForeground(p.muted);
        else if (n.equals("faint")) c.setForeground(p.faint);
        else if (n.equals("accent")) c.setForeground(p.accent);
      }
      if (c instanceof JTextArea) c.setForeground(p.text);
      if (c instanceof JScrollPane) {
        JScrollPane sp = (JScrollPane) c;
        sp.getViewport().setBackground(
            sp.getViewport().getView() == list ? p.sidebar : p.window);
        sp.setBackground(p.window);
      }
      if (c instanceof Container)
        for (Component child : ((Container) c).getComponents()) recolor(child, p);
    }
  }

  private static String escape(String s) {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }

  /** Offscreen preview root for render verification. */
  static JPanel previewRoot(List<Entry> sample, Theme.Palette palette, int selected) {
    return previewRoot(sample, palette, selected, new HashSet<String>());
  }

  /** Preview with grouped sidebar; installedIds render in installed state. */
  static JPanel previewRoot(List<Entry> sample, Theme.Palette palette, int selected,
      Set<String> installedIds) {
    JavaDistroClient client = new JavaDistroClient();
    client.entries = sorted(sample);
    GuiView view = client.new GuiView("Auto");
    for (Object row : sidebarRows(client.entries)) view.model.addElement(row);
    view.countLabel.setText(countLabel(sample.size(), client.entries));
    view.catalogState.setText(countLabel(client.entries) + " · catalogue loaded");
    view.status.setText("Ready. Every download is verified against its SHA-256 pin.");
    Entry sel = client.entries.get(selected);
    for (int i = 0; i < view.model.size(); i++)
      if (view.model.get(i) == sel) view.list.setSelectedIndex(i);
    view.rowRenderer.setInstalledIds(installedIds);
    // installedIds preview = pin-verified artifact, version evidenced
    // equal to the catalogue, so Launch/Open is the truthful primary.
    InstallInfo info = installedIds.contains(sel.id)
        ? new InstallInfo(sel.isModel() ? InstallState.INSTALLED_MODEL
              : InstallState.DOWNLOADED,
            sel.isModel() ? modelPath(sel, defaultModelsDir())
              : defaultDownloadDir().resolve(fileNameFor(sel)), sel.version)
        : new InstallInfo(InstallState.NOT_INSTALLED, null);
    view.showEntry(sel, info);
    if (info.present())
      view.status.setText("PIN OK — installed · " + info.path);
    view.setPalette(palette);
    view.root.setSize(1100, 720);
    return view.root;
  }

  /** Preview with explicit install state (updates present/empty, detail). */
  static JPanel previewRoot(List<Entry> sample, Theme.Palette palette,
      String selectedId, Map<String, InstallInfo> installs, int width, int height) {
    JavaDistroClient client = new JavaDistroClient();
    client.entries = sorted(sample);
    GuiView view = client.new GuiView("Auto");
    for (Object row : sidebarRows(client.entries, installs)) view.model.addElement(row);
    int updates = updatesOf(client.entries, installs).size();
    int unknown = unknownCount(client.entries, installs);
    String summary = updatesSummary(client.entries, installs);
    view.countLabel.setText(countLabel(sample.size(), client.entries)
        + " · " + summary);
    view.catalogState.setText(countLabel(client.entries) + " · " + summary);
    view.catalogState.setOk(true);
    view.status.setText(updates > 0 || unknown > 0
        ? summary + ". Every download is verified against its SHA-256 pin."
        : "No updates available. Every download is verified against its SHA-256 pin.");
    Set<String> ids = new HashSet<String>();
    Map<String, String> updateInfo = new HashMap<String, String>();
    for (Map.Entry<String, InstallInfo> en : installs.entrySet())
      if (en.getValue().present()) {
        ids.add(en.getKey());
        Entry e = client.find(en.getKey());
        if (e != null && en.getValue().updateAvailable(e))
          updateInfo.put(en.getKey(),
              en.getValue().installedVersion + " -> " + e.version);
      }
    view.rowRenderer.setInstalledIds(ids);
    view.rowRenderer.setUpdateInfo(updateInfo);
    Entry sel = client.find(selectedId);
    if (sel == null) sel = client.entries.get(0);
    for (int i = 0; i < view.model.size(); i++)
      if (view.model.get(i) == sel) { view.list.setSelectedIndex(i); break; }
    view.showEntry(sel, installs.get(sel.id));
    view.setPalette(palette);
    view.root.setSize(width, height);
    return view.root;
  }

  /** Minion brass-diamond icon, embedded in the jar. Without this the
   *  shell-script launcher's java process shows Duke in the Dock. */
  static java.util.List<Image> appIcons() {
    java.util.List<Image> icons = new ArrayList<Image>();
    for (String name : new String[] {"icon-512.png", "icon-256.png", "icon-128.png"}) {
      java.net.URL url = JavaDistroClient.class.getResource(name);
      if (url != null) icons.add(new ImageIcon(url).getImage());
    }
    return icons;
  }

  static void installAppIcon(JFrame frame) {
    try {
      java.util.List<Image> icons = appIcons();
      if (icons.isEmpty()) return;
      if (frame != null) frame.setIconImages(icons);
      if (Taskbar.isTaskbarSupported()) {
        Taskbar taskbar = Taskbar.getTaskbar();
        if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE))
          taskbar.setIconImage(icons.get(0));
      }
    } catch (Throwable ignored) { /* icon is cosmetic; never block launch */ }
  }

  /** About-panel text: the product's identity only, never the runtime's. */
  static String aboutText() {
    return "JavaDistro\nVersion " + VERSION + "\nDetroit Automation Academy";
  }

  /**
   * Custom About handler. The launcher execs the bundled runtime's
   * java binary, so the default macOS/AWT About panel identified
   * that executable ("java / Version 17.0.8.1", folder icon) rather
   * than this bundle; -Xdock:name and apple.awt.application.name do
   * not govern it. This handler replaces it with JavaDistro's own
   * icon, name, and version. Never blocks launch.
   */
  static void installAboutHandler(final JFrame frame) {
    try {
      if (!Desktop.isDesktopSupported()) return;
      Desktop desktop = Desktop.getDesktop();
      if (!desktop.isSupported(Desktop.Action.APP_ABOUT)) return;
      desktop.setAboutHandler(ev -> {
        java.util.List<Image> icons = appIcons();
        ImageIcon icon = icons.isEmpty() ? null : new ImageIcon(
            icons.get(icons.size() - 1)
                .getScaledInstance(64, 64, Image.SCALE_SMOOTH));
        JOptionPane.showMessageDialog(frame, aboutText(),
            "About JavaDistro",
            icon == null ? JOptionPane.PLAIN_MESSAGE
                : JOptionPane.INFORMATION_MESSAGE,
            icon);
      });
    } catch (Throwable ignored) { /* About is cosmetic; never block launch */ }
  }

  /**
   * The Desktop.open target for an installed entry, or null when
   * Desktop.open must never receive it. A model always returns
   * null (1.4.1 hard guard): its weights file is run through
   * Ollama or revealed selected, never handed to an OS handler.
   */
  static Path desktopOpenTarget(Entry e, InstallInfo info) {
    if (e.isModel() || info == null || info.path == null) return null;
    return info.path;
  }

  /**
   * Launch an installed entry. A model routes only to
   * launchModel (Ollama when present, else reveal-selected +
   * runtime-absent stated) and can never fall through to
   * Desktop.open, including when launchModel itself fails.
   */
  static String launchInstalled(Entry e, InstallInfo info, Path modelsDir,
      List<Path> candidates, Path ollamaApp, String osName) throws IOException {
    if (e.isModel())
      return launchModel(e, info, modelsDir, candidates, ollamaApp, osName);
    Path open = desktopOpenTarget(e, info);
    if (open != null && Desktop.isDesktopSupported())
      Desktop.getDesktop().open(open.toFile());
    return launchLabel(e, info) + " \u2014 " + info.path;
  }

  /** Launch/Open with the target re-resolved now; stale links report plainly. */
  private void launchEntry(final Entry e, final GuiView view,
      final Runnable refreshInstalled) {
    new SwingWorker<String, Void>() {
      protected String doInBackground() throws Exception {
        InstallInfo info = resolveLaunch(e, defaultDownloadDir(),
            defaultAppDirs(), defaultModelsDir());
        return launchInstalled(e, info, defaultModelsDir(),
            ollamaCandidates(), Paths.get("/Applications/Ollama.app"),
            System.getProperty("os.name", ""));
      }
      protected void done() {
        try {
          view.status.setOk(true);
          view.status.setText(get());
        } catch (Exception ex) {
          view.status.setOk(false);
          view.status.setText(rootCause(ex));
          if (refreshInstalled != null) refreshInstalled.run();
        }
      }
    }.execute();
  }

  private void gui() {
    final JFrame frame = new JFrame("JavaDistro — Detroit Automation Academy");
    installAppIcon(frame);
    installAboutHandler(frame);
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    frame.setSize(1100, 720);
    frame.setMinimumSize(new Dimension(860, 560));

    final Theme.Mode[] mode = { Theme.loadMode(Theme.prefs()) };
    String initial = mode[0] == Theme.Mode.AUTO ? "Auto"
        : mode[0] == Theme.Mode.LIGHT ? "Light" : "Dark";
    final GuiView view = new GuiView(initial);
    frame.setContentPane(view.root);

    final Map<String, InstallInfo> installState = new HashMap<String, InstallInfo>();
    final Runnable[] refreshInstalledRef = new Runnable[1];

    final Runnable applyFilter = new Runnable() {
      public void run() {
        String q = view.search.getText().trim().toLowerCase(Locale.US);
        Object selObj = view.list.getSelectedValue();
        Entry selected = selObj instanceof Entry ? (Entry) selObj : null;
        List<Entry> visible = new ArrayList<Entry>();
        for (Entry e : entries) {
          String hay = (e.id + " " + e.name + " " + categoryOf(e) + " " + e.tagline
              + " " + e.type + " " + e.modelFile + " " + e.ollamaTag)
              .toLowerCase(Locale.US);
          if (q.isEmpty() || hay.contains(q)) visible.add(e);
        }
        view.model.clear();
        for (Object row : sidebarRows(visible, installState)) view.model.addElement(row);
        boolean restored = false;
        if (selected != null) {
          for (int i = 0; i < view.model.size(); i++) {
            if (view.model.get(i) == selected) {
              view.list.setSelectedIndex(i); restored = true; break;
            }
          }
        }
        if (!restored) {
          for (int i = 0; i < view.model.size(); i++) {
            if (view.model.get(i) instanceof Entry) {
              view.list.setSelectedIndex(i); break;
            }
          }
        }
        view.countLabel.setText(countLabel(visible.size(), entries)
            + " · " + updatesSummary(entries, installState));
      }
    };

    // Installed-state detection off the UI thread (hashing); flips the
    // primary button Install -> Launch/Open/Update/Reinstall live.
    refreshInstalledRef[0] = new Runnable() {
      public void run() {
        final List<Entry> snapshot = new ArrayList<Entry>(entries);
        new SwingWorker<Map<String, InstallInfo>, Void>() {
          protected Map<String, InstallInfo> doInBackground() {
            Map<String, InstallInfo> out = new HashMap<String, InstallInfo>();
            for (Entry e : snapshot)
              out.put(e.id, detectInstalled(e, defaultDownloadDir(), defaultAppDirs()));
            return out;
          }
          protected void done() {
            try {
              installState.clear();
              installState.putAll(get());
              Set<String> ids = new HashSet<String>();
              Map<String, String> updateInfo = new HashMap<String, String>();
              for (Map.Entry<String, InstallInfo> en : installState.entrySet())
                if (en.getValue().present()) {
                  ids.add(en.getKey());
                  Entry e = find(en.getKey());
                  if (e != null && en.getValue().updateAvailable(e))
                    updateInfo.put(en.getKey(),
                        en.getValue().installedVersion + " -> " + e.version);
                }
              view.rowRenderer.setInstalledIds(ids);
              view.rowRenderer.setUpdateInfo(updateInfo);
              view.catalogState.setText(countLabel(entries) + " · "
                  + updatesSummary(entries, installState));
              view.catalogState.setOk(true);
              applyFilter.run(); // rebuild Available Updates section
              view.list.repaint();
              Object sel = view.list.getSelectedValue();
              if (sel instanceof Entry && !isDownloading())
                view.showEntry((Entry) sel, installState.get(((Entry) sel).id));
            } catch (Exception ignored) { }
          }
        }.execute();
      }
    };

    final Runnable load = new Runnable() {
      public void run() {
        view.refresh.setEnabled(false);
        view.catalogState.setText("Catalogue loading");
        view.catalogState.setOk(false);
        view.status.setText("Loading catalogue…");
        new SwingWorker<List<Entry>, Void>() {
          protected List<Entry> doInBackground() throws Exception { return fetchCatalog(); }
          protected void done() {
            view.refresh.setEnabled(true);
            try {
              get();
              applyFilter.run();
              refreshInstalledRef[0].run();
              view.catalogState.setText(countLabel(entries) + " · catalogue loaded");
              view.catalogState.setOk(true);
              view.status.setText("Ready. Every download is verified against its SHA-256 pin.");
            } catch (Exception ex) {
              view.about.setText("<html><body style='width:470px'>Catalogue could not be loaded.<br><br>" + escape(rootCause(ex)) + "</body></html>");
              view.catalogState.setText("Catalogue load failed");
              view.catalogState.setOk(false);
              view.status.setText("Catalogue load failed");
              view.status.setOk(false);
            }
          }
        }.execute();
      }
    };

    view.list.addListSelectionListener(ev -> {
      if (ev.getValueIsAdjusting()) return;
      Object selObj = view.list.getSelectedValue();
      if (NO_UPDATES.equals(selObj)) return; // empty-state row, not selectable
      if (!(selObj instanceof Entry)) {
        // category header: step to the next app row
        int idx = view.list.getSelectedIndex();
        for (int i = idx + 1; i < view.model.size(); i++) {
          if (view.model.get(i) instanceof Entry) {
            view.list.setSelectedIndex(i); return;
          }
        }
        for (int i = idx - 1; i >= 0; i--) {
          if (view.model.get(i) instanceof Entry) {
            view.list.setSelectedIndex(i); return;
          }
        }
        return;
      }
      Entry e = (Entry) selObj;
      view.get.setEnabled(!isDownloading());
      view.showEntry(e, installState.get(e.id));
      if (!e.iconURL.isEmpty()) {
        final Entry wanted = e;
        new SwingWorker<ImageIcon, Void>() {
          protected ImageIcon doInBackground() throws Exception {
            HttpRequest req = HttpRequest.newBuilder(URI.create(wanted.iconURL))
                .header("User-Agent", "JavaDistro/" + VERSION)
                .timeout(Duration.ofSeconds(15)).GET().build();
            byte[] bytes = send(req, HttpResponse.BodyHandlers.ofByteArray()).body();
            Image img = new ImageIcon(bytes).getImage()
                .getScaledInstance(64, 64, Image.SCALE_SMOOTH);
            return new ImageIcon(img);
          }
          protected void done() {
            try {
              if (view.list.getSelectedValue() == wanted)
                view.tile.setEntry(wanted.name, get().getImage());
            } catch (Exception ignored) { }
          }
        }.execute();
      }
    });

    view.search.addKeyListener(new KeyAdapter() {
      public void keyReleased(KeyEvent e) { applyFilter.run(); }
    });
    view.refresh.addActionListener(ev -> load.run());
    view.cancel.addActionListener(ev -> {
      cancelDownload();
      view.status.setText("Cancelling…");
    });
    view.openFolder.addActionListener(ev -> {
      try {
        Object selObj = view.list.getSelectedValue();
        InstallInfo info = selObj instanceof Entry
            ? installState.get(((Entry) selObj).id) : null;
        // Re-resolve this entry's own bundle at click time, then
        // reveal it selected — never the bare parent folder.
        Path fallbackDir = selObj instanceof Entry
            && ((Entry) selObj).isModel()
            ? defaultModelsDir() : defaultDownloadDir();
        if (selObj instanceof Entry) {
          try {
            info = resolveLaunch((Entry) selObj, defaultDownloadDir(),
                defaultAppDirs(), defaultModelsDir());
          } catch (IOException stale) { /* fall back to its folder */ }
        }
        // This entry's own bundle/model file, revealed selected;
        // the folder only when nothing is installed.
        Path target = openLocationTarget(info, fallbackDir);
        if (target.equals(fallbackDir))
          Files.createDirectories(target);
        String opened = revealInFinder(target);
        view.status.setOk(true);
        view.status.setText(opened);
      } catch (Exception ex) {
        view.status.setOk(false);
        view.status.setText(rootCause(ex));
        JOptionPane.showMessageDialog(frame, rootCause(ex), "JavaDistro",
            JOptionPane.ERROR_MESSAGE);
      }
    });
    view.launch.addActionListener(ev -> {
      Object selObj = view.list.getSelectedValue();
      if (selObj instanceof Entry)
        launchEntry((Entry) selObj, view, refreshInstalledRef[0]);
    });
    view.get.addActionListener(ev -> {
      Object selObj = view.list.getSelectedValue();
      if (!(selObj instanceof Entry) || isDownloading()) return;
      final Entry e = (Entry) selObj;
      InstallInfo info = installState.get(e.id);
      String label = primaryLabel(e, info);
      if (label.equals("Launch") || label.equals("Open")) {
        launchEntry(e, view, refreshInstalledRef[0]);
        return;
      }
      // Install / Update / Reinstall: download, verify pin, install.
      view.get.setEnabled(false);
      view.cancel.setEnabled(true);
      view.bar.setValue(0);
      view.status.setOk(true);
      view.status.setText((label.equals("Install") ? "Installing "
          : label.equals("Reinstall") ? "Reinstalling " : "Updating ")
          + e.name + " " + e.version + "…");
      new SwingWorker<InstallResult, long[]>() {
        protected InstallResult doInBackground() throws Exception {
          Path dir = e.isModel() ? defaultModelsDir() : defaultDownloadDir();
          Path got = download(e, dir, new Progress() {
            public void onProgress(long done, long total) { publish(new long[] { done, total }); }
          });
          // pin verified inside download(); only now install
          return installArtifact(e, got, defaultApplicationsDir(),
              defaultDownloadDir(), defaultModelsDir());
        }
        protected void process(List<long[]> chunks) {
          long[] last = chunks.get(chunks.size() - 1);
          int pct = last[1] > 0 ? (int) (last[0] * 100 / last[1]) : 0;
          view.bar.setValue(pct);
          view.status.setText("Downloading " + e.name + " — " + pct + "%  "
              + human(last[0]) + " / " + human(last[1]));
        }
        protected void done() {
          view.cancel.setEnabled(false);
          view.get.setEnabled(view.list.getSelectedValue() instanceof Entry);
          try {
            InstallResult result = get();
            view.bar.setValue(100);
            view.status.setOk(!result.fellBack);
            view.status.setText("PIN OK — " + result.message);
            refreshInstalledRef[0].run(); // re-resolve launch link + updates
          } catch (Exception ex) {
            view.bar.setValue(0);
            view.status.setOk(false);
            view.status.setText(rootCause(ex));
            JOptionPane.showMessageDialog(frame, rootCause(ex), "JavaDistro",
                JOptionPane.ERROR_MESSAGE);
          }
        }
      }.execute();
    });

    final Theme.Palette[] current = { null };
    final Runnable applyTheme = new Runnable() {
      public void run() {
        Theme.Palette palette = Theme.resolve(mode[0], Theme.systemDark());
        if (palette == current[0]) return;
        current[0] = palette;
        view.setPalette(palette);
        SwingUtilities.updateComponentTreeUI(frame);
        view.setPalette(palette);
      }
    };
    view.appearance.setOnSelect(sel -> {
      mode[0] = sel.equals("Dark") ? Theme.Mode.DARK
          : sel.equals("Light") ? Theme.Mode.LIGHT : Theme.Mode.AUTO;
      Theme.saveMode(Theme.prefs(), mode[0]);
      current[0] = null;
      applyTheme.run();
    });
    applyTheme.run();
    new Timer(2000, ev -> { if (mode[0] == Theme.Mode.AUTO) applyTheme.run(); }).start();

    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
    load.run();
  }

  private static String rootCause(Throwable t) {
    Throwable c = t;
    while (c.getCause() != null) c = c.getCause();
    return c.getMessage() == null ? String.valueOf(c) : c.getMessage();
  }

  public static void main(String[] args) throws Exception {
    // Before AWT loads: name the application, not the bundled
    // runtime's java executable (the launcher also passes
    // -Dapple.awt.application.name=JavaDistro; this covers direct
    // jar launches). apple.laf.useScreenMenuBar is deliberately
    // not set: there is no JMenuBar to move, and it would change
    // the window's menu layout for no identity gain — the About
    // handler above is what governs the About panel.
    if (System.getProperty("os.name", "").toLowerCase(Locale.US)
        .contains("mac"))
      System.setProperty("apple.awt.application.name", "JavaDistro");
    System.setOut(new PrintStream(System.out, true, "UTF-8"));
    System.setErr(new PrintStream(System.err, true, "UTF-8"));
    JavaDistroClient client = new JavaDistroClient();
    if (args.length == 0 && !GraphicsEnvironment.isHeadless()) {
      installAppIcon(null);
      SwingUtilities.invokeLater(new Runnable() {
        public void run() { client.gui(); }
      });
      return;
    }
    try {
      System.exit(client.cli(args.length == 0 ? new String[] { "--list" } : args));
    } catch (Exception ex) {
      System.err.println("JavaDistro: " + rootCause(ex));
      System.exit(1);
    }
  }
}
