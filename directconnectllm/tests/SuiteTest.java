package academy.directconnectllm;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

/**
 * DirectConnectLLM gate suite. Args:
 *   model-entries.json gate-families.json models.json
 *   DirectConnectLLM.app DirectConnectLLM.jar rendersDir
 * Prints one summary line; exits non-zero on any failure.
 */
public final class SuiteTest {
  static int pass, fail;
  static final Map<String, Integer> hits = new ConcurrentHashMap<String, Integer>();
  static final Map<String, String> lastHeader = new ConcurrentHashMap<String, String>();
  static byte[] payload;
  static String catalogueBody = "";
  static int catalogueCode = 200;

  static void check(boolean cond, String name) {
    if (cond) { pass++; }
    else { fail++; System.out.println("FAIL: " + name); }
  }

  static void section(String name, int beforePass, int beforeFail) {
    System.out.println(name + ": " + (pass - beforePass) + " pass, "
        + (fail - beforeFail) + " fail");
  }

  static String sha256(byte[] b) throws Exception {
    StringBuilder s = new StringBuilder();
    for (byte x : MessageDigest.getInstance("SHA-256").digest(b))
      s.append(String.format("%02x", x));
    return s.toString();
  }

  public static void main(String[] args) throws Exception {
    Path entriesPath = Paths.get(args[0]);
    Path gatesPath = Paths.get(args[1]);
    Path modelsJson = Paths.get(args[2]);
    Path app = Paths.get(args[3]);
    Path jar = Paths.get(args[4]);
    Path renders = Paths.get(args[5]);
    int bp, bf;

    // ---------- model-list integrity / pins byte-equal ----------
    bp = pass; bf = fail;
    Catalogue cat = Catalogue.parseEmbedded(
        new String(Files.readAllBytes(modelsJson), StandardCharsets.UTF_8));
    check(cat.pinned.size() == 40, "40 pinned entries");
    check(cat.gated.size() == 6, "6 gated families");
    check(cat.all().size() == 46, "46 selectable");
    List<Object> srcEntries = Json.asArray(Json.parse(new String(
        Files.readAllBytes(entriesPath), StandardCharsets.UTF_8)));
    List<Object> srcGates = Json.asArray(Json.parse(new String(
        Files.readAllBytes(gatesPath), StandardCharsets.UTF_8)));
    Map<String, Map<String, Object>> srcById =
        new HashMap<String, Map<String, Object>>();
    for (Object o : srcEntries) {
      Map<String, Object> e = Json.asObject(o);
      srcById.put(Json.str(e, "id"), e);
    }
    Set<String> ids = new HashSet<String>();
    for (Model m : cat.pinned) {
      Map<String, Object> s = srcById.get(m.id);
      check(s != null, "source has " + m.id);
      if (s == null) continue;
      check(m.sizeBytes == ((Number) s.get("sizeBytes")).longValue(),
          m.id + " sizeBytes byte-equal");
      check(m.sha256.equals(Json.str(s, "sha256")), m.id + " sha256 byte-equal");
      check(m.downloadURL.equals(Json.str(s, "downloadURL")),
          m.id + " downloadURL byte-equal");
      check(m.modelFile.equals(Json.str(s, "modelFile")),
          m.id + " modelFile byte-equal");
      check(m.modelFileName().equals(Json.str(s, "modelFile")),
          m.id + " installed filename equals JavaDistro modelFile");
      check(m.name.equals(Json.str(s, "name")), m.id + " name byte-equal");
      check(m.version.equals(Json.str(s, "version")),
          m.id + " version byte-equal");
      check(m.license.equals(Json.str(s, "license")),
          m.id + " license byte-equal");
      Object tag = s.get("ollamaTag");
      check(m.ollamaTag.equals(tag == null ? "" : String.valueOf(tag)),
          m.id + " ollamaTag byte-equal");
      check(m.cluster == Json.bool(s, "cluster"), m.id + " cluster byte-equal");
      check(m.downloadable(), m.id + " downloadable");
      check(ids.add(m.id), m.id + " id unique");
    }
    for (int i = 0; i < cat.gated.size(); i++) {
      Model g = cat.gated.get(i);
      Map<String, Object> s = Json.asObject(srcGates.get(i));
      check(g.name.equals(Json.str(s, "family")), "gated name " + g.name);
      check(g.gateReason.equals(Json.str(s, "reason")),
          "gated reason byte-equal " + g.name);
      check(g.license.equals(Json.str(s, "license")),
          "gated license byte-equal " + g.name);
      check(!g.downloadable(), "gated not downloadable " + g.name);
      check(g.downloadURL.isEmpty() && g.sha256.isEmpty() && g.sizeBytes < 0,
          "gated carries no pin " + g.name);
    }
    // embedding set is exactly the three named models
    Set<String> emb = new HashSet<String>();
    for (Model m : cat.pinned) if (m.isEmbedding()) emb.add(m.id);
    check(emb.equals(new HashSet<String>(Arrays.asList(
        "llm-nomic-embed-text", "llm-embeddinggemma",
        "llm-mxbai-embed-large"))), "embedding set exact: " + emb);
    // licence restriction flags surfaced
    check(flag(cat, "llm-codestral").contains("NON-PRODUCTION"),
        "Codestral MNPL non-production flag");
    check(flag(cat, "llm-command-r").contains("NON-COMMERCIAL"),
        "Command R CC-BY-NC flag");
    check(flag(cat, "llm-lfm3").contains("$10"),
        "LFM $10M cap flag");
    check(flag(cat, "llm-medgemma-2").contains("HEALTH"),
        "MedGemma Health terms flag");
    check(flag(cat, "llm-gemma4").isEmpty(), "Apache entry unflagged");
    check(!flag(cat, "llm-llama3-1").isEmpty(),
        "custom licence flagged generically");
    long clusterCount = 0;
    for (Model m : cat.pinned) if (m.cluster) clusterCount++;
    check(clusterCount == 3, "3 cluster-class pins, got " + clusterCount);
    // D9 (labelling): 1024-based sizes are labelled GiB, not GB
    check(Model.human(12569157728L).equals("11.71 GiB"),
        "human size GiB-labelled: " + Model.human(12569157728L));
    check(Model.human(1024).equals("1.00 KiB"), "human size KiB-labelled");
    section("integrity", bp, bf);

    // ---------- search / filter / sort ----------
    bp = pass; bf = fail;
    Path tmp = Files.createTempDirectory("dcllm-test");
    Path modelsDir = tmp.resolve("models");
    Files.createDirectories(modelsDir);
    check(apply(cat, modelsDir, "codestral", null, null, null, null, null)
        .size() == 1, "search codestral = 1");
    check(apply(cat, modelsDir, "qwen", null, null, null, null, null)
        .size() >= 6, "search qwen >= 6");
    check(apply(cat, modelsDir, "", "Embedding", null, null, null, null)
        .size() == 3, "role Embedding = 3");
    check(apply(cat, modelsDir, "", "Gated", null, null, null, null)
        .size() == 6, "role Gated = 6");
    check(apply(cat, modelsDir, "", "Code", null, null, null, null)
        .size() >= 5, "role Code >= 5");
    check(apply(cat, modelsDir, "", null, "Apache 2.0", null, null, null)
        .size() == 16, "licence Apache 2.0 = 16");
    check(apply(cat, modelsDir, "", null, null, "Under 2 GB", null, null)
        .size() == 8, "size Under 2 GB = 8");
    check(apply(cat, modelsDir, "", null, null, "Over 20 GB", null, null)
        .size() == 3, "size Over 20 GB = 3 (cluster pins)");
    check(apply(cat, modelsDir, "", null, null, null, "Gated", null)
        .size() == 6, "state Gated = 6");
    check(apply(cat, modelsDir, "", null, null, null, "Downloadable", null)
        .size() == 40, "state Downloadable = 40");
    check(apply(cat, modelsDir, "", null, null, null, "Cluster-class", null)
        .size() == 3, "state Cluster-class = 3");
    check(apply(cat, modelsDir, "", null, null, null, "Downloaded", null)
        .size() == 0, "state Downloaded = 0 in empty dir");
    List<Model> asc = apply(cat, modelsDir, "", null, null, null, null,
        "Size (smallest first)");
    check(asc.get(0).id.equals("llm-nomic-embed-text"),
        "size asc first is smallest pin");
    check(asc.get(asc.size() - 1).gated, "size asc gated last");
    List<Model> desc = apply(cat, modelsDir, "", null, null, null, null,
        "Size (largest first)");
    check(desc.get(0).id.equals("llm-llama4"), "size desc first is Llama 4");
    List<Model> byName = apply(cat, modelsDir, "", null, null, null, null,
        "Name");
    check(byName.size() == 46, "name sort keeps 46");
    boolean sorted = true;
    for (int i = 1; i < byName.size(); i++)
      if (byName.get(i - 1).name.compareToIgnoreCase(byName.get(i).name) > 0)
        sorted = false;
    check(sorted, "name sort ascending");
    section("search/filter/sort", bp, bf);

    // ---------- mock server ----------
    payload = new byte[300000];
    for (int i = 0; i < payload.length; i++) payload[i] = (byte) (i * 31 % 251);
    // IPv6 loopback: sandbox IPv4 loopback blackholes Java sockets
    // (verified 2026-12-26); same HTTP code paths either way.
    HttpServer server = HttpServer.create(new InetSocketAddress("::1", 0), 0);
    server.createContext("/", SuiteTest::handle);
    server.start();
    String base = "http://[::1]:" + server.getAddress().getPort();
    try {
      downloadTests(cat, modelsDir, base);
      runtimeTests(cat, base);
      bundledTests(cat, tmp, modelsDir);
      refreshTests(modelsJson, base);
      uiTests(modelsJson, modelsDir, base);
    } finally {
      server.stop(0);
    }

    // ---------- identity on assembled bundle bytes ----------
    bp = pass; bf = fail;
    String plist = new String(Files.readAllBytes(
        app.resolve("Contents/Info.plist")), StandardCharsets.UTF_8);
    check(plist.contains("<key>CFBundleName</key><string>DirectConnectLLM</string>"),
        "plist CFBundleName");
    check(plist.contains(
        "<key>CFBundleDisplayName</key><string>DirectConnectLLM</string>"),
        "plist CFBundleDisplayName");
    check(plist.contains("<key>CFBundleExecutable</key>"
        + "<string>DirectConnectLLM</string>"), "plist executable");
    check(plist.contains("<key>CFBundleIdentifier</key><string>"
        + "com.detroitautomationacademy.directconnectllm</string>"),
        "plist bundle id");
    check(plist.contains("<key>CFBundleIconFile</key>"
        + "<string>DirectConnectLLM</string>"), "plist icon");
    check(plist.contains("<key>LSMinimumSystemVersion</key>"
        + "<string>10.15</string>"), "plist macOS 10.15 floor");
    check(countOccurrences(plist, "<string>0.2.0</string>") == 2,
        "both plist version strings 0.2.0");
    check(!plist.contains("0.1.0"), "no stale 0.1.0 in plist");
    check(!plist.contains("17.0.8.1"), "no runtime version in plist");
    check(!plist.contains("JavaDistro"), "no JavaDistro identity in plist");
    String launcher = new String(Files.readAllBytes(
        app.resolve("Contents/MacOS/DirectConnectLLM")),
        StandardCharsets.UTF_8);
    check(launcher.contains("-Xdock:name=DirectConnectLLM"), "dock name");
    check(launcher.contains("-Xdock:icon="), "dock icon");
    check(launcher.contains("apple.awt.application.name=DirectConnectLLM"),
        "menu bar name");
    check(Files.isExecutable(app.resolve("Contents/MacOS/DirectConnectLLM")),
        "launcher executable");
    check(Files.isExecutable(app.resolve("Contents/runtime/bin/java")),
        "bundled runtime present");
    // D2: runtime notice names this app and the actual modules
    String notice = new String(Files.readAllBytes(
        app.resolve("Contents/Resources/RUNTIME-NOTICE.txt")),
        StandardCharsets.UTF_8);
    check(notice.contains("DirectConnectLLM 0.2.0"),
        "D2 notice names DirectConnectLLM 0.2.0");
    check(notice.contains("llama.cpp b13728"),
        "notice names bundled llama.cpp pin");
    check(notice.contains("MIT"), "notice names llama.cpp licence");
    check(!notice.contains("JavaDistro"),
        "D2 notice carries no stale base-bundle identity");
    check(notice.contains("Temurin 17.0.8.1+1"),
        "D2 notice names bundled runtime");
    String release = new String(Files.readAllBytes(
        app.resolve("Contents/runtime/release")), StandardCharsets.UTF_8);
    String modules = release.substring(release.indexOf("MODULES=\"") + 9);
    modules = modules.substring(0, modules.indexOf('"'));
    for (String mod : modules.split(" "))
      check(notice.contains(mod), "D2 notice lists module " + mod);
    byte[] icns = Files.readAllBytes(
        app.resolve("Contents/Resources/DirectConnectLLM.icns"));
    check(icns.length > 1000 && new String(icns, 0, 4,
        StandardCharsets.US_ASCII).equals("icns"), "icns magic + size");
    // jar manifest + embedded resource
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
      String mf = new String(readZip(z, "META-INF/MANIFEST.MF"),
          StandardCharsets.UTF_8);
      check(mf.contains("Implementation-Title: DirectConnectLLM"),
          "manifest title");
      check(mf.contains("Implementation-Version: 0.2.0"), "manifest version");
      check(!mf.contains("17.0.8.1"), "no runtime version in manifest");
      check(z.getEntry("models.json") != null, "jar embeds models.json");
      check(z.getEntry("icon-512.png") != null, "jar embeds icon");
      byte[] embedded = readZip(z, "models.json");
      check(Arrays.equals(embedded, Files.readAllBytes(modelsJson)),
          "jar models.json byte-equal to generated resource");
    }
    // bundled llama-server binaries: Mach-O x86_64, minos
    // <= 10.15, Catalina system libraries only (the 0.2.0
    // remedy gate; official b13728 has no macOS x64 asset and
    // its arm64 minos is 13.3, so these are source-built)
    Path llamaDir = app.resolve("Contents/Resources/llama");
    for (String variant : new String[]{"avx2", "baseline"}) {
      Path bin = llamaDir.resolve("llama-server-" + variant);
      check(Files.isRegularFile(bin), "bundled binary present " + variant);
      check(Files.isExecutable(bin), "bundled binary executable " + variant);
      if (Files.isRegularFile(bin)) {
        check(Files.size(bin) > 1000000,
            "bundled binary size " + variant + ": " + Files.size(bin));
        machoChecks(bin, variant);
      }
    }
    String provenance = new String(Files.readAllBytes(
        llamaDir.resolve("PROVENANCE.txt")), StandardCharsets.UTF_8);
    check(provenance.contains("b13728"), "provenance names llama.cpp pin");
    check(provenance.contains(
        "3aac6b7107c80316abaf2920ec48f579485fca27"),
        "provenance names llama.cpp commit");
    check(provenance.contains("10.15"), "provenance names deployment target");
    String llamaLicense = new String(Files.readAllBytes(
        llamaDir.resolve("LICENSE-llama.cpp")), StandardCharsets.UTF_8);
    check(llamaLicense.contains("MIT License"),
        "llama.cpp MIT licence shipped");
    section("identity", bp, bf);

    // ---------- renders ----------
    bp = pass; bf = fail;
    String[][] shots = {
        {"directconnectllm-light-list-detail-1180x760.png", "1180", "760"},
        {"directconnectllm-light-gated-1180x760.png", "1180", "760"},
        {"directconnectllm-light-chat-bundled-1180x760.png", "1180", "760"},
        {"directconnectllm-light-chat-runtime-absent-1180x760.png", "1180", "760"},
        {"directconnectllm-dark-list-detail-1180x760.png", "1180", "760"},
        {"directconnectllm-dark-gated-1180x760.png", "1180", "760"},
        {"directconnectllm-dark-chat-bundled-1180x760.png", "1180", "760"},
        {"directconnectllm-dark-chat-runtime-absent-1180x760.png", "1180", "760"},
        {"directconnectllm-light-list-detail-480x800.png", "480", "800"},
        {"directconnectllm-light-chat-bundled-480x800.png", "480", "800"}};
    for (String[] shot : shots) {
      Path f = renders.resolve(shot[0]);
      check(Files.isRegularFile(f) && Files.size(f) > 5000,
          "render exists " + shot[0]);
      if (Files.isRegularFile(f)) {
        BufferedImage img = ImageIO.read(f.toFile());
        check(img != null
            && img.getWidth() == Integer.parseInt(shot[1])
            && img.getHeight() == Integer.parseInt(shot[2]),
            "render dimensions " + shot[0]);
      }
    }
    section("renders", bp, bf);

    System.out.println("SuiteTest: " + pass + " pass, " + fail + " fail");
    if (fail > 0) System.exit(1);
  }

  static String flag(Catalogue cat, String id) {
    for (Model m : cat.pinned) if (m.id.equals(id)) return m.licenseFlag();
    return "<missing>";
  }

  static List<Model> apply(Catalogue cat, Path dir, String q, String role,
      String license, String size, String state, String sort) {
    Catalogue.Filter f = new Catalogue.Filter();
    if (q != null) f.query = q;
    if (role != null) f.role = role;
    if (license != null) f.license = license;
    if (size != null) f.size = size;
    if (state != null) f.state = state;
    if (sort != null) f.sort = sort;
    return Catalogue.apply(cat.all(), f, dir);
  }

  static int countOccurrences(String hay, String needle) {
    int n = 0, i = 0;
    while ((i = hay.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
    return n;
  }

  static byte[] readZip(java.util.zip.ZipFile z, String name) throws IOException {
    java.util.zip.ZipEntry e = z.getEntry(name);
    if (e == null) return new byte[0];
    try (java.io.InputStream in = z.getInputStream(e)) {
      return Catalogue.readAll(in);
    }
  }

  static Model testModel(String file, byte[] bytes) throws Exception {
    Model m = new Model();
    m.id = "llm-test";
    m.name = "Test Model";
    m.version = "test";
    m.sizeBytes = bytes.length;
    m.sha256 = sha256(bytes);
    m.downloadURL = "https://example.invalid/" + file;
    m.modelFile = file;
    return m;
  }

  static void downloadTests(Catalogue cat, Path modelsDir, String base)
      throws Exception {
    int bp = pass, bf = fail;
    Model m = testModel("test-model.gguf", payload);
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.ABSENT, "absent before download");
    Path installed = new Downloader().download(m, modelsDir,
        base + "/file", null);
    check(Files.isRegularFile(installed), "download installed file");
    check(Arrays.equals(Files.readAllBytes(installed), payload),
        "downloaded bytes exact");
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.DOWNLOADED, "state downloaded");
    check(Downloader.sha256(installed).equals(m.sha256), "installed sha");
    check("download".equals(Catalogue.shaProvenance(m, modelsDir)),
        "D4 provenance: verified by this app at download");

    // resume: pre-seed half a .part, server must see Range
    Files.delete(installed);
    Path part = modelsDir.resolve("test-model.gguf.part");
    Files.write(part, Arrays.copyOf(payload, 120000));
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.PARTIAL, "partial state, not installed");
    hits.clear(); lastHeader.clear();
    new Downloader().download(m, modelsDir, base + "/file", null);
    check("bytes=120000-".equals(lastHeader.get("range")),
        "resume sent Range header: " + lastHeader.get("range"));
    check(Arrays.equals(Files.readAllBytes(installed), payload),
        "resumed bytes exact");
    check(!Files.exists(part), ".part moved into place");

    // sha mismatch: rejected, nothing installed, partial deleted
    Files.delete(installed);
    Model bad = testModel("test-model.gguf", payload);
    bad.sha256 = sha256("different".getBytes(StandardCharsets.UTF_8));
    boolean threw = false;
    try {
      new Downloader().download(bad, modelsDir, base + "/file", null);
    } catch (IOException e) {
      threw = e.getMessage().contains("SHA-256 mismatch");
    }
    check(threw, "sha mismatch rejected");
    check(!Files.exists(installed), "sha mismatch: not installed");
    check(!Files.exists(part), "sha mismatch: partial deleted");

    // cancel: partial kept, not installed
    final Downloader dl = new Downloader();
    threw = false;
    try {
      dl.download(m, modelsDir, base + "/file",
          (done, total) -> dl.cancel());
    } catch (Downloader.Cancelled e) {
      threw = true;
    }
    check(threw, "cancel raises Cancelled");
    check(!Files.exists(installed), "cancel: not installed");
    check(Files.isRegularFile(part) && Files.size(part) > 0
        && Files.size(part) < payload.length, "cancel: partial kept");
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.PARTIAL, "cancel state partial");
    // and resume from that cancelled partial completes
    new Downloader().download(m, modelsDir, base + "/file", null);
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.DOWNLOADED, "resume after cancel installs");
    Files.delete(installed);

    // free-space preflight
    Model huge = testModel("huge.gguf", payload);
    huge.sizeBytes = Files.getFileStore(modelsDir).getUsableSpace()
        + 10_000_000_000L;
    threw = false;
    try {
      new Downloader().download(huge, modelsDir, base + "/file", null);
    } catch (IOException e) {
      threw = e.getMessage().contains("free space");
    }
    check(threw, "free-space preflight refuses");

    // gated never downloads
    threw = false;
    try {
      new Downloader().download(cat.gated.get(0), modelsDir,
          base + "/file", null);
    } catch (IOException e) {
      threw = e.getMessage().contains("not downloadable");
    }
    check(threw, "gated download refused");

    // present-but-wrong-size file is unverified, never installed
    Files.write(installed, new byte[10]);
    check(Catalogue.installState(m, modelsDir)
        == Catalogue.InstallState.PRESENT_UNVERIFIED,
        "wrong-size file unverified");
    Files.delete(installed);

    // D4: pre-existing same-size file is size-match only; this app
    // has not verified it, and a failed Verify makes the state a
    // mismatch, never "downloaded"
    Model pre = testModel("pre-existing.gguf", payload);
    Path prePath = modelsDir.resolve("pre-existing.gguf");
    Files.write(prePath, payload);
    check(Catalogue.installState(pre, modelsDir)
        == Catalogue.InstallState.DOWNLOADED,
        "D4 pre-existing same-size reads size-match downloaded");
    check(Catalogue.shaProvenance(pre, modelsDir) == null,
        "D4 pre-existing provenance unknown, not claimed verified");
    Catalogue.recordShaProvenance(pre, modelsDir, "mismatch");
    check(Catalogue.installState(pre, modelsDir)
        == Catalogue.InstallState.SHA_MISMATCH,
        "D4 failed Verify state is SHA_MISMATCH, never downloaded");
    Catalogue.Filter dlFilter = new Catalogue.Filter();
    dlFilter.state = "Downloaded";
    check(Catalogue.apply(Arrays.asList(pre), dlFilter, modelsDir)
        .isEmpty(), "D4 mismatch excluded from Downloaded filter");
    Catalogue.recordShaProvenance(pre, modelsDir, "verify");
    check(Catalogue.installState(pre, modelsDir)
        == Catalogue.InstallState.DOWNLOADED
        && "verify".equals(Catalogue.shaProvenance(pre, modelsDir)),
        "D4 passed Verify provenance recorded");
    Files.delete(prePath);
    section("download", bp, bf);
  }

  static void runtimeTests(Catalogue cat, String base) throws Exception {
    int bp = pass, bf = fail;
    // absent runtime: closed port
    String dead = "http://[::1]:1";
    check(!RuntimeClient.ollamaPresent(dead), "ollama absent detected");
    boolean threw = false;
    try { RuntimeClient.ollamaTags(dead); }
    catch (IOException e) { threw = true; }
    check(threw, "ollama tags throws when absent (no simulation)");

    // mock Ollama
    List<String> tags = RuntimeClient.ollamaTags(base);
    check(tags.equals(Arrays.asList("qwen3:8b", "nomic-embed-text:latest")),
        "ollama tags parsed: " + tags);
    check(RuntimeClient.ollamaPresent(base), "ollama present detected");
    StringBuilder streamed = new StringBuilder();
    List<RuntimeClient.Message> hist = new ArrayList<RuntimeClient.Message>();
    String reply = RuntimeClient.ollamaChat(base, "qwen3:8b",
        Arrays.asList(new RuntimeClient.Message("user", "hi")),
        streamed::append);
    check(reply.equals("Hello from mock."), "ollama chat reply assembled");
    check(streamed.toString().equals(reply), "ollama chat streamed tokens");

    List<String> pullEvents = new ArrayList<String>();
    RuntimeClient.ollamaPull(base, "qwen3:8b",
        (status, completed, total) ->
            pullEvents.add(status + ":" + completed + "/" + total));
    check(pullEvents.size() == 3
        && pullEvents.get(1).equals("downloading:50/100")
        && pullEvents.get(2).startsWith("success"),
        "ollama pull progress: " + pullEvents);

    // embedding routing: embed called, chat NOT called
    Model emb = null, chat = null;
    for (Model m : cat.pinned) {
      if (m.id.equals("llm-nomic-embed-text")) emb = m;
      if (m.id.equals("llm-qwen3")) chat = m;
    }
    hits.clear();
    String summary = RuntimeClient.send(emb, true, base, "",
        "nomic-embed-text:latest", hist, "embed me", null);
    check(summary.contains("4 dimensions"), "embed summary: " + summary);
    check(hits.getOrDefault("/api/embed", 0) == 1, "embed endpoint called");
    check(hits.getOrDefault("/api/chat", 0) == 0,
        "chat endpoint NOT called for embedding model");
    hits.clear();
    String r2 = RuntimeClient.send(chat, true, base, "", "qwen3:8b",
        hist, "hi", null);
    check(r2.equals("Hello from mock."), "chat model chats");
    check(hits.getOrDefault("/api/chat", 0) == 1, "chat endpoint called");
    check(hits.getOrDefault("/api/embed", 0) == 0,
        "embed endpoint NOT called for chat model");

    // mock OpenAI-compatible (base without /v1 must normalize)
    StringBuilder oaiStream = new StringBuilder();
    String oai = RuntimeClient.openAiChat(base, "test-key-memory-only",
        "local-model",
        Arrays.asList(new RuntimeClient.Message("user", "hi")),
        oaiStream::append);
    check(oai.equals("OpenAI mock reply."), "openai chat assembled");
    check(oaiStream.toString().equals(oai), "openai chat streamed");
    check("Bearer test-key-memory-only".equals(lastHeader.get("auth")),
        "api key sent as bearer to entered endpoint only");
    List<Double> vec = RuntimeClient.openAiEmbed(base, "", "emb", "x");
    check(vec.size() == 3 && Math.abs(vec.get(0) - 0.1) < 1e-9,
        "openai embedding parsed");
    hits.clear();
    RuntimeClient.send(emb, false, base, "", "emb", hist, "x", null);
    check(hits.getOrDefault("/v1/embeddings", 0) == 1,
        "openai embed routing");
    check(hits.getOrDefault("/v1/chat/completions", 0) == 0,
        "openai chat NOT called for embedding model");
    section("runtime", bp, bf);
  }

  static void refreshTests(Path modelsJson, String base) throws Exception {
    int bp = pass, bf = fail;
    String embedded = new String(Files.readAllBytes(modelsJson),
        StandardCharsets.UTF_8);

    // valid served catalogue: 2 models + 1 app (app ignored)
    catalogueCode = 200;
    catalogueBody = "{\"name\":\"JavaDistro\",\"apps\":["
        + "{\"id\":\"some-app\",\"type\":\"app\",\"name\":\"App\"},"
        + modelJson("llm-a", "Model A") + ","
        + modelJson("llm-b", "Model B") + "]}";
    Catalogue c = Catalogue.parseEmbedded(embedded);
    Catalogue.RefreshResult r = c.refresh(base + "/catalog.json");
    check(r.ok, "refresh valid ok: " + r.message);
    check(c.pinned.size() == 2, "refresh replaced pinned with 2");
    check(c.gated.size() == 6, "refresh keeps 6 gated");
    check(c.source.contains("served catalogue"), "refresh source stated");

    // invalid JSON: embedded kept, failure stated
    catalogueBody = "not json at all";
    Catalogue c2 = Catalogue.parseEmbedded(embedded);
    r = c2.refresh(base + "/catalog.json");
    check(!r.ok && r.message.contains("Embedded list kept"),
        "refresh invalid JSON falls back: " + r.message);
    check(c2.pinned.size() == 40 && c2.gated.size() == 6,
        "fallback list intact 40+6");

    // shape-invalid (model without pin): refused wholesale
    catalogueBody = "{\"apps\":[{\"id\":\"llm-x\",\"type\":\"model\","
        + "\"name\":\"No Pin\"}]}";
    Catalogue c3 = Catalogue.parseEmbedded(embedded);
    r = c3.refresh(base + "/catalog.json");
    check(!r.ok && c3.pinned.size() == 40,
        "refresh pin-less model refused, embedded kept");

    // D9: empty modelFile refused (filename would diverge from
    // the JavaDistro convention)
    catalogueBody = "{\"apps\":["
        + modelJson("llm-a", "Model A").replace(
            "\"modelFile\":\"llm-a.gguf\"", "\"modelFile\":\"\"")
        + "]}";
    Catalogue c6 = Catalogue.parseEmbedded(embedded);
    r = c6.refresh(base + "/catalog.json");
    check(!r.ok && r.message.contains("missing modelFile"),
        "D9 refresh empty modelFile refused: " + r.message);
    check(c6.pinned.size() == 40, "D9 empty modelFile: embedded kept");

    // D9: duplicate ids refused
    catalogueBody = "{\"apps\":["
        + modelJson("llm-a", "Model A") + ","
        + modelJson("llm-a", "Model A Again") + "]}";
    Catalogue c7 = Catalogue.parseEmbedded(embedded);
    r = c7.refresh(base + "/catalog.json");
    check(!r.ok && r.message.contains("duplicate model id"),
        "D9 refresh duplicate ids refused: " + r.message);
    check(c7.pinned.size() == 40, "D9 duplicate ids: embedded kept");

    // HTTP failure
    catalogueCode = 404;
    catalogueBody = "nope";
    Catalogue c4 = Catalogue.parseEmbedded(embedded);
    r = c4.refresh(base + "/catalog.json");
    check(!r.ok && c4.pinned.size() == 40, "refresh HTTP 404 falls back");
    catalogueCode = 200;

    // unreachable
    Catalogue c5 = Catalogue.parseEmbedded(embedded);
    r = c5.refresh("http://[::1]:1/catalog.json");
    check(!r.ok && c5.pinned.size() == 40, "refresh unreachable falls back");
    section("catalogue refresh", bp, bf);
  }

  /** Remedy-round UI behaviours: D8 gated selection kills chat,
   *  D5 conversation copy, D4 row/detail provenance, D7 header
   *  counts after a count-changing refresh. Headless panel. */
  static void uiTests(Path modelsJson, Path modelsDir, String base)
      throws Exception {
    int bp = pass, bf = fail;
    String embedded = new String(Files.readAllBytes(modelsJson),
        StandardCharsets.UTF_8);
    Catalogue cat = Catalogue.parseEmbedded(embedded);
    DirectConnectLLM.AppPanel p =
        new DirectConnectLLM.AppPanel(cat, modelsDir, false);
    Model pinned = null;
    for (Model m : cat.pinned) if (m.id.equals("llm-qwen3")) pinned = m;

    // D8: pinned selection arms chat with that model's runtime name
    p.select(pinned);
    check(!p.runtimeModel.getText().isEmpty(),
        "D8 pinned selection sets runtime model");
    check(p.sendBtn.isEnabled() && p.chatInput.isEnabled(),
        "D8 pinned selection enables Send");
    // D8: gated selection clears it and disables Send
    p.select(cat.gated.get(0));
    check(p.runtimeModel.getText().isEmpty(),
        "D8 gated selection clears stale runtime model");
    check(!p.sendBtn.isEnabled(), "D8 gated selection disables Send");
    check(!p.chatInput.isEnabled() && !p.runtimeModel.isEnabled(),
        "D8 gated selection disables chat input and runtime field");
    // D8: even with a hand-filled runtime field, sendChat refuses
    p.runtimeModel.setText("qwen3:8b");
    p.chatInput.setText("hello gated");
    p.sendChat();
    check(p.transcript.getText().contains("Nothing sent")
        && p.transcript.getText().contains("gated family"),
        "D8 sendChat refuses under gated selection");
    check(p.chatInput.getText().equals("hello gated")
        && !p.sendBtn.isEnabled(),
        "D8 refused send consumes nothing, Send stays disabled");
    // D8: choosing a pinned model re-arms chat for that model
    p.select(pinned);
    check(p.sendBtn.isEnabled() && p.chatInput.isEnabled()
        && !p.runtimeModel.getText().isEmpty()
        && !p.runtimeModel.getText().equals("hello gated"),
        "D8 pinned reselection re-enables Send with its runtime model");

    // D5: conversation copy states the entered-endpoint truth
    check(p.chatNote.getText().contains(
        "only to the endpoint you entered (this device or your LAN)"),
        "D5 chat copy: conversations go only to entered endpoint");
    check(!p.chatNote.getText().contains("stay on this device"),
        "D5 chat copy: no on-this-device overclaim");

    // 0.2.0 remedy: bundled route is the default, stated plainly
    check(p.bundledRadio.isSelected() && !p.ollamaRadio.isSelected()
        && !p.customRadio.isSelected(),
        "bundled llama.cpp route selected by default");
    check(p.runtimeStatus.getText().contains("Bundled llama.cpp")
        && p.runtimeStatus.getText().contains("no Ollama needed"),
        "initial status states bundled route: "
            + p.runtimeStatus.getText());
    check(p.chatNote.getText().contains("context")
        && p.chatNote.getText().contains("2048"),
        "chat copy states context cap");
    check(!p.stopBtn.isEnabled(), "Stop disabled before generation");
    String pinnedDetail = p.detailText(pinned);
    check(pinnedDetail.contains("Runs with: bundled llama.cpp b13728")
        && pinnedDetail.contains("no Ollama needed"),
        "detail states bundled runtime route");
    Model embModel = null;
    for (Model m : cat.pinned)
      if (m.id.equals("llm-nomic-embed-text")) embModel = m;
    check(p.detailText(embModel).contains("--embedding"),
        "embedding detail states --embedding, never chat");
    // bundled send with nothing downloaded: exact refusal,
    // input kept, nothing simulated (the Catalina defect state)
    p.select(pinned);
    p.chatInput.setText("hello bundled");
    p.sendChat();
    check(p.transcript.getText().contains("Nothing sent")
        && p.transcript.getText().contains("not downloaded")
        && p.transcript.getText().contains("No reply was simulated"),
        "bundled send without download refuses exactly");
    check(p.chatInput.getText().equals("hello bundled"),
        "bundled refusal keeps the typed message");

    // D4: row/detail provenance for a pre-existing same-size file
    Model tm = testModel("ui-pre-existing.gguf", payload);
    Path tmPath = modelsDir.resolve("ui-pre-existing.gguf");
    Files.write(tmPath, payload);
    DirectConnectLLM.AppPanel.ModelRenderer renderer = p.new ModelRenderer();
    renderer.getListCellRendererComponent(p.list, tm, 0, false, false);
    check(renderer.sub.getText().contains("downloaded · size-match"),
        "D4 row reads size-match: " + renderer.sub.getText());
    String detail = p.detailText(tm);
    check(detail.contains("not yet been verified by this app"),
        "D4 detail: pre-existing file not claimed verified");
    check(!detail.contains("was verified by this app at download"),
        "D4 detail: no verified-at-download overclaim");
    Catalogue.recordShaProvenance(tm, modelsDir, "mismatch");
    renderer.getListCellRendererComponent(p.list, tm, 0, false, false);
    check(renderer.sub.getText().contains("SHA-256 mismatch")
        && !renderer.sub.getText().contains("downloaded"),
        "D4 row after failed Verify: " + renderer.sub.getText());
    check(p.detailText(tm).contains("SHA-256 MISMATCH"),
        "D4 detail after failed Verify states mismatch");
    p.select(tm);
    check(p.downloadBtn.isEnabled()
        && p.downloadBtn.getText().equals("Re-download")
        && p.verifyBtn.isEnabled() && p.deleteBtn.isEnabled(),
        "D4 mismatch offers re-download/verify/delete");
    Catalogue.recordShaProvenance(tm, modelsDir, "verify");
    renderer.getListCellRendererComponent(p.list, tm, 0, false, false);
    check(renderer.sub.getText().contains("downloaded · SHA verified"),
        "D4 row after passed Verify: " + renderer.sub.getText());
    check(p.detailText(tm).contains("verified by this app on Verify"),
        "D4 detail after passed Verify states provenance");
    Files.delete(tmPath);

    // D7: header counts recomputed after count-changing refresh
    check(p.headerCounts.getText().contains(
        "46 selectable models · 40 pinned downloads · 6 gated"),
        "D7 header counts before refresh: " + p.headerCounts.getText());
    catalogueCode = 200;
    catalogueBody = "{\"name\":\"JavaDistro\",\"apps\":["
        + modelJson("llm-a", "Model A") + ","
        + modelJson("llm-b", "Model B") + "]}";
    Catalogue.RefreshResult r = cat.refresh(base + "/catalog.json");
    check(r.ok && cat.pinned.size() == 2, "D7 refresh shrinks pinned to 2");
    p.onCatalogueRefreshed(r);
    check(p.headerCounts.getText().contains(
        "8 selectable models · 2 pinned downloads · 6 gated"),
        "D7 header counts after refresh: " + p.headerCounts.getText());
    check(p.countLabel.getText().equals("8 of 8 models"),
        "D7 list count after refresh: " + p.countLabel.getText());
    check(p.selected != null && cat.all().contains(p.selected),
        "D7 selection is a current catalogue model after refresh");
    section("ui remedy", bp, bf);
  }

  // ---------- bundled llama.cpp runtime (0.2.0 remedy) ----------

  /** Fake llama-server: --version/--help, /health,
   *  /v1/chat/completions SSE, /v1/embeddings. Behaviour is
   *  driven by files next to the binary so the suite needs no
   *  env hooks in production code:
   *    fake-mode-<basename>.txt / fake-mode.txt: ok|exit3|sigill
   *    fake-slow.txt: stream 50 tokens at 200ms (cancel test)
   *  Every spawn/request is appended to fake-record.jsonl. */
  static final String FAKE_LLAMA = String.join("\n",
      "#!/usr/bin/env python3",
      "import sys, os, json, time, signal",
      "import socket",
      "from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer",
      "args = sys.argv[1:]",
      "here = os.path.dirname(os.path.abspath(__file__))",
      "base = os.path.basename(__file__)",
      "def read(name):",
      "    p = os.path.join(here, name)",
      "    return open(p).read().strip() if os.path.exists(p) else ''",
      "def rec(obj):",
      "    with open(os.path.join(here, 'fake-record.jsonl'), 'a') as f:",
      "        f.write(json.dumps(obj) + '\\n')",
      "if '--version' in args:",
      "    print('version: 1.2.0-dev (b13728)')",
      "    print('built with fake compiler')",
      "    sys.exit(0)",
      "if '--help' in args or '-h' in args:",
      "    print('usage: llama-server -m MODEL --host --port --embedding --load-mode')",
      "    sys.exit(0)",
      "rec({'argv': args, 'pid': os.getpid(), 'bin': base})",
      "mode = read('fake-mode-' + base + '.txt') or read('fake-mode.txt') or 'ok'",
      "if mode == 'exit3':",
      "    print('fake llama-server: model file is corrupt (fake)', file=sys.stderr)",
      "    sys.exit(3)",
      "if mode == 'sigill':",
      "    os.kill(os.getpid(), signal.SIGILL)",
      "    time.sleep(5)",
      "port = int(args[args.index('--port') + 1])",
      "host = args[args.index('--host') + 1] if '--host' in args else '127.0.0.1'",
      "print('fake llama-server listening on', host, port, flush=True)",
      "class H(BaseHTTPRequestHandler):",
      "    def log_message(self, *a): pass",
      "    def reply(self, code, body, ctype='application/json'):",
      "        self.send_response(code)",
      "        self.send_header('Content-Type', ctype)",
      "        self.send_header('Content-Length', str(len(body)))",
      "        self.end_headers()",
      "        self.wfile.write(body)",
      "    def do_GET(self):",
      "        if self.path == '/health':",
      "            self.reply(200, b'{\"status\":\"ok\"}')",
      "        elif self.path == '/v1/models':",
      "            self.reply(200, b'{\"data\":[{\"id\":\"directconnectllm\"}]}')",
      "        else:",
      "            self.reply(404, b'{}')",
      "    def do_POST(self):",
      "        n = int(self.headers.get('Content-Length', 0))",
      "        req = json.loads(self.rfile.read(n) or b'{}')",
      "        rec({'path': self.path, 'req': req})",
      "        if self.path == '/v1/embeddings':",
      "            self.reply(200, json.dumps(",
      "                {'data': [{'embedding': [0.1, 0.2, 0.3, 0.4]}]}).encode())",
      "        elif self.path == '/v1/chat/completions':",
      "            self.send_response(200)",
      "            self.send_header('Content-Type', 'text/event-stream')",
      "            self.end_headers()",
      "            slow = os.path.exists(os.path.join(here, 'fake-slow.txt'))",
      "            tokens = (['tok%d ' % i for i in range(50)] if slow",
      "                      else ['Fake ', 'bundled ', 'reply.'])",
      "            try:",
      "                for t in tokens:",
      "                    chunk = 'data: ' + json.dumps(",
      "                        {'choices': [{'delta': {'content': t}}]}) + '\\n\\n'",
      "                    self.wfile.write(chunk.encode())",
      "                    self.wfile.flush()",
      "                    if slow: time.sleep(0.2)",
      "                self.wfile.write(b'data: [DONE]\\n\\n')",
      "                self.wfile.flush()",
      "            except (BrokenPipeError, ConnectionResetError):",
      "                pass",
      "        else:",
      "            self.reply(404, b'{}')",
      "class Server(ThreadingHTTPServer):",
      "    address_family = socket.AF_INET6 if ':' in host else socket.AF_INET",
      "Server((host, port), H).serve_forever()",
      "");

  static Path writeFake(Path dir, String name) throws IOException {
    Files.createDirectories(dir);
    Path fake = dir.resolve(name);
    Files.write(fake, FAKE_LLAMA.getBytes(StandardCharsets.UTF_8));
    fake.toFile().setExecutable(true);
    return fake;
  }

  static List<Map<String, Object>> fakeRecord(Path dir) throws IOException {
    List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
    Path rec = dir.resolve("fake-record.jsonl");
    if (!Files.isRegularFile(rec)) return out;
    for (String line : Files.readAllLines(rec, StandardCharsets.UTF_8))
      if (!line.trim().isEmpty())
        out.add(Json.asObject(Json.parse(line)));
    return out;
  }

  static long fakeSpawns(Path dir) throws IOException {
    long n = 0;
    for (Map<String, Object> r : fakeRecord(dir))
      if (r.containsKey("argv")) n++;
    return n;
  }

  static String lastArgv(Path dir) throws IOException {
    String last = "";
    for (Map<String, Object> r : fakeRecord(dir))
      if (r.containsKey("argv")) last = String.valueOf(r.get("argv"));
    return last;
  }

  static void bundledTests(Catalogue cat, Path tmp, Path modelsDir)
      throws Exception {
    int bp = pass, bf = fail;
    // variant choice from sysctl feature strings
    check(BundledRuntime.chooseVariant("BMI1 AVX2 BMI2", "FPU FMA F16C AVX")
        .equals("avx2"), "variant avx2 when AVX2+BMI2+FMA+F16C");
    check(BundledRuntime.chooseVariant("BMI1", "FPU AVX F16C")
        .equals("baseline"), "variant baseline without AVX2 (Ivy Bridge)");
    check(BundledRuntime.chooseVariant("AVX2 BMI2", "FPU AVX F16C")
        .equals("baseline"), "variant baseline without FMA");
    check(BundledRuntime.chooseVariant("", "").equals("baseline"),
        "variant baseline on unknown CPU");
    check(BundledRuntime.chooseVariant(null, null).equals("baseline"),
        "variant baseline on null features");
    // threads: physical-core estimate capped for a 4 GB Air
    check(BundledRuntime.threadsFor(1) == 1, "threads 1 logical = 1");
    check(BundledRuntime.threadsFor(2) == 2, "threads 2 logical = 2");
    check(BundledRuntime.threadsFor(4) == 2, "threads dual-core HT = 2");
    check(BundledRuntime.threadsFor(8) == 4, "threads 8 logical = 4");
    check(BundledRuntime.threadsFor(16) == 4, "threads capped at 4");
    // command construction: chat
    Path bin = Paths.get("/bundle/llama/llama-server-avx2");
    Path model = Paths.get("/models/qwen3-8b.gguf");
    List<String> cmd = BundledRuntime.buildCommand(bin, model, 49152, 2,
        false);
    String joined = String.join(" ", cmd);
    check(cmd.get(0).equals(bin.toString()), "command binary first");
    check(joined.contains("-m /models/qwen3-8b.gguf"),
        "command model path exact: " + joined);
    check(joined.contains("--host 127.0.0.1"), "command localhost only");
    check(joined.contains("--port 49152"), "command port");
    check(joined.contains("-c 2048"), "command chat ctx cap 2048");
    check(joined.contains("-t 2"), "command threads");
    check(joined.contains("--load-mode mmap"), "command mmap");
    check(joined.contains("--parallel 1"), "command single slot");
    check(joined.contains("--no-webui"), "command no web UI");
    check(joined.contains("--alias directconnectllm"), "command alias");
    check(!joined.contains("--embedding"),
        "chat command has no --embedding");
    // command construction: embedding
    List<String> ecmd = BundledRuntime.buildCommand(bin, model, 49152, 2,
        true);
    String ejoined = String.join(" ", ecmd);
    check(ejoined.contains("--embedding"),
        "embedding command carries --embedding");
    check(ejoined.contains("-c 1024"), "embedding ctx cap 1024");
    check(ejoined.contains("--pooling mean"),
        "embedding command explicit mean pooling");
    String gemmaCmd = String.join(" ", BundledRuntime.buildCommand(
        bin, Paths.get("/models/embeddinggemma-latest.gguf"),
        49152, 2, true));
    check(gemmaCmd.contains("--pooling cls"),
        "EmbeddingGemma command explicit cls pooling");
    // history trim keeps the most recent within budget
    List<RuntimeClient.Message> hist =
        new ArrayList<RuntimeClient.Message>();
    for (int i = 0; i < 20; i++)
      hist.add(new RuntimeClient.Message("user",
          "message-" + i + " " + "x".repeat(400)));
    List<RuntimeClient.Message> trimmed =
        BundledRuntime.trimHistory(hist, BundledRuntime.CHAT_CTX);
    check(trimmed.size() < hist.size(), "trim drops old history");
    check(trimmed.get(trimmed.size() - 1).content.startsWith("message-19"),
        "trim keeps most recent message");

    // fake binary end-to-end: no Ollama anywhere in this section
    Path fakeDir = tmp.resolve("fake-llama");
    Path fake = writeFake(fakeDir, "llama-server-fake");
    Path gguf = modelsDir.resolve("fake-model.gguf");
    Files.write(gguf, "GGUF-fake-weights".getBytes(StandardCharsets.UTF_8));
    Model chatModel = null, embModel = null;
    for (Model m : cat.pinned) {
      if (m.id.equals("llm-qwen3")) chatModel = m;
      if (m.id.equals("llm-nomic-embed-text")) embModel = m;
    }
    System.setProperty("directconnectllm.llamaServer", fake.toString());
    // Sandbox IPv4 loopback blackholes Java sockets; the fake
    // binds ::1 here. Production default stays 127.0.0.1
    // (asserted in the command-construction checks above).
    System.setProperty("directconnectllm.llamaHost", "::1");
    try {
      check(BundledRuntime.resolve("avx2").equals(fake),
          "resolution honours explicit override");
      check(BundledRuntime.versionLine(fake).contains("b13728"),
          "version line from binary: " + BundledRuntime.versionLine(fake));
      check(BundledRuntime.describe().contains("Bundled llama.cpp b13728"),
          "describe states bundled pin");

      BundledRuntime runtime = new BundledRuntime();
      String base = runtime.ensure(gguf, false);
      check(base.startsWith("http://[::1]:"),
          "bundled server on localhost: " + base);
      check(fakeSpawns(fakeDir) == 1, "one server spawn");
      check(lastArgv(fakeDir).contains("fake-model.gguf"),
          "spawn argv carries model file");
      check(lastArgv(fakeDir).contains("mmap"),
          "spawn argv carries mmap load mode");
      check(!lastArgv(fakeDir).contains("--embedding"),
          "chat spawn has no --embedding");
      StringBuilder streamed = new StringBuilder();
      String reply = RuntimeClient.send(chatModel, false, base, "",
          BundledRuntime.ALIAS,
          new ArrayList<RuntimeClient.Message>(), "hello",
          streamed::append, null, 768);
      check(reply.equals("Fake bundled reply."),
          "bundled chat reply assembled: " + reply);
      check(streamed.toString().equals(reply),
          "bundled chat streamed tokens");
      boolean sawMaxTokens = false, sawAlias = false;
      for (Map<String, Object> r : fakeRecord(fakeDir)) {
        if ("/v1/chat/completions".equals(r.get("path"))) {
          Map<String, Object> req = Json.asObject(r.get("req"));
          sawMaxTokens = req.get("max_tokens") instanceof Number
              && ((Number) req.get("max_tokens")).intValue() == 768;
          sawAlias = BundledRuntime.ALIAS.equals(req.get("model"));
        }
      }
      check(sawAlias, "chat request uses bundled alias");
      check(sawMaxTokens, "chat request caps reply at 768 tokens");
      // resident reuse: same model, no respawn
      String base2 = runtime.ensure(gguf, false);
      check(base2.equals(base) && fakeSpawns(fakeDir) == 1,
          "resident model reused, no reload per message");
      // embedding: restart with --embedding, vector not chat
      String ebase = runtime.ensure(gguf, true);
      check(fakeSpawns(fakeDir) == 2, "embedding mode respawns server");
      check(lastArgv(fakeDir).contains("--embedding"),
          "embedding spawn carries --embedding");
      String summary = RuntimeClient.send(embModel, false, ebase, "",
          BundledRuntime.ALIAS,
          new ArrayList<RuntimeClient.Message>(), "embed me", null);
      check(summary.contains("4 dimensions"),
          "bundled embedding summary: " + summary);
      // back to chat for the cancel test
      String cbase = runtime.ensure(gguf, false);
      Files.write(fakeDir.resolve("fake-slow.txt"),
          "1".getBytes(StandardCharsets.UTF_8));
      final RuntimeClient.ChatHandle handle =
          new RuntimeClient.ChatHandle();
      final StringBuilder partial = new StringBuilder();
      final String[] outcome = new String[1];
      Thread t = new Thread(() -> {
        try {
          RuntimeClient.openAiChat(cbase, "", BundledRuntime.ALIAS,
              Arrays.asList(new RuntimeClient.Message("user", "slow")),
              tok -> { synchronized (partial) { partial.append(tok); } },
              handle, 768);
          outcome[0] = "completed";
        } catch (RuntimeClient.Cancelled e) {
          outcome[0] = "cancelled";
        } catch (IOException e) {
          outcome[0] = "error: " + e.getMessage();
        }
      });
      long t0 = System.currentTimeMillis();
      t.start();
      Thread.sleep(900);
      handle.cancel();
      t.join(5000);
      long elapsed = System.currentTimeMillis() - t0;
      check(!t.isAlive(), "cancel returns promptly");
      check("cancelled".equals(outcome[0]),
          "cancel raises Cancelled: " + outcome[0]);
      synchronized (partial) {
        check(partial.length() > 0,
            "cancel keeps partial tokens: " + partial);
      }
      check(elapsed < 4500, "cancel elapsed " + elapsed + "ms");
      Files.delete(fakeDir.resolve("fake-slow.txt"));
      // server survives a cancelled generation
      String after = RuntimeClient.openAiChat(cbase, "",
          BundledRuntime.ALIAS,
          Arrays.asList(new RuntimeClient.Message("user", "again")),
          null, null, 768);
      check(after.equals("Fake bundled reply."),
          "server healthy after cancel");
      runtime.stop();
      long spawnsBefore = fakeSpawns(fakeDir);
      runtime.ensure(gguf, false);
      check(fakeSpawns(fakeDir) == spawnsBefore + 1,
          "stop then ensure respawns");
      runtime.stop();

      // missing model file: exact refusal
      boolean threw = false;
      try {
        new BundledRuntime().ensure(
            modelsDir.resolve("no-such-model.gguf"), false);
      } catch (IOException e) {
        threw = e.getMessage().contains("not downloaded");
      }
      check(threw, "missing model file refused exactly");

      // broken binary: early exit surfaces exact log tail
      Files.write(fakeDir.resolve("fake-mode.txt"),
          "exit3".getBytes(StandardCharsets.UTF_8));
      threw = false;
      String msg = "";
      try {
        new BundledRuntime().ensure(gguf, false);
      } catch (IOException e) {
        threw = true;
        msg = e.getMessage();
      }
      check(threw && msg.contains("exited 3")
          && msg.contains("corrupt (fake)"),
          "early exit exact error: " + msg);
      Files.delete(fakeDir.resolve("fake-mode.txt"));
    } finally {
      System.clearProperty("directconnectllm.llamaServer");
    }

    // missing binary: exact runtime-absent error
    System.setProperty("directconnectllm.llamaServer",
        tmp.resolve("no-such-binary").toString());
    try {
      boolean threw = false;
      String msg = "";
      try { BundledRuntime.resolve("avx2"); }
      catch (IOException e) { threw = true; msg = e.getMessage(); }
      check(threw && msg.contains("does not exist")
          && msg.contains("no-such-binary"),
          "missing binary exact error: " + msg);
      check(BundledRuntime.describe()
          .startsWith("Bundled runtime unavailable"),
          "describe states unavailable exactly");
    } finally {
      System.clearProperty("directconnectllm.llamaServer");
    }

    // SIGILL fallback: avx2 fake dies on signal, baseline serves
    Path variantDir = tmp.resolve("variant-llama");
    writeFake(variantDir, "llama-server-avx2");
    writeFake(variantDir, "llama-server-baseline");
    Files.write(variantDir.resolve("fake-mode-llama-server-avx2.txt"),
        "sigill".getBytes(StandardCharsets.UTF_8));
    System.setProperty("directconnectllm.llamaDir", variantDir.toString());
    System.setProperty("directconnectllm.llamaVariant", "avx2");
    try {
      BundledRuntime runtime = new BundledRuntime();
      String base = runtime.ensure(gguf, false);
      check(base.startsWith("http://[::1]:"),
          "SIGILL fallback server up: " + base);
      check("baseline".equals(runtime.variantUsed()),
          "SIGILL fallback used baseline variant");
      check(fakeSpawns(variantDir) == 2,
          "SIGILL fallback tried avx2 then baseline");
      String reply = RuntimeClient.openAiChat(base, "",
          BundledRuntime.ALIAS,
          Arrays.asList(new RuntimeClient.Message("user", "hi")),
          null, null, 768);
      check(reply.equals("Fake bundled reply."),
          "SIGILL fallback chat works");
      runtime.stop();
    } finally {
      System.clearProperty("directconnectllm.llamaDir");
      System.clearProperty("directconnectllm.llamaVariant");
      System.clearProperty("directconnectllm.llamaHost");
    }
    section("bundled runtime", bp, bf);
  }

  /** Mach-O gate in-suite: x86_64, minos <= 10.15, linked
   *  libraries are Catalina system libraries only. */
  static void machoChecks(Path bin, String variant) throws IOException {
    byte[] d = Files.readAllBytes(bin);
    check(d.length > 32 && u32(d, 0) == 0xFEEDFACFL,
        variant + " is 64-bit Mach-O");
    if (d.length <= 32) return;
    check(u32(d, 4) == 0x01000007L, variant + " arch x86_64");
    long ncmds = u32(d, 16);
    int off = 32;
    long[] minos = null;
    List<String> libs = new ArrayList<String>();
    for (long i = 0; i < ncmds && off + 8 <= d.length; i++) {
      long cmd = u32(d, off);
      long size = u32(d, off + 4);
      if (cmd == 0x32L || cmd == 0x24L) {
        long raw = u32(d, off + (cmd == 0x32L ? 12 : 8));
        minos = new long[]{(raw >> 16) & 0xFFFF, (raw >> 8) & 0xFF,
            raw & 0xFF};
      } else if (cmd == 0x0CL || cmd == 0x80000018L || cmd == 0x1FL
          || cmd == 0x80000023L) {
        int nameOff = (int) u32(d, off + 8);
        int end = off + nameOff;
        while (end < off + size && d[end] != 0) end++;
        libs.add(new String(d, off + nameOff,
            end - (off + nameOff), StandardCharsets.UTF_8));
      }
      if (size <= 0) break;
      off += (int) size;
    }
    check(minos != null, variant + " carries minimum-OS load command");
    if (minos != null)
      check(minos[0] < 10 || (minos[0] == 10 && minos[1] <= 15),
          variant + " minos " + minos[0] + "." + minos[1] + "."
              + minos[2] + " <= 10.15");
    check(!libs.isEmpty(), variant + " linked libraries parsed: " + libs);
    for (String lib : libs)
      check(lib.startsWith("/usr/lib/libSystem")
          || lib.startsWith("/usr/lib/libc++")
          || lib.startsWith("/usr/lib/libobjc")
          || lib.startsWith("/System/Library/Frameworks/"),
          variant + " links Catalina system library only: " + lib);
  }

  static long u32(byte[] d, int off) {
    return (d[off] & 0xFFL) | ((d[off + 1] & 0xFFL) << 8)
        | ((d[off + 2] & 0xFFL) << 16) | ((d[off + 3] & 0xFFL) << 24);
  }

  static String modelJson(String id, String name) {
    return "{\"id\":\"" + id + "\",\"type\":\"model\",\"name\":\"" + name
        + "\",\"version\":\"v1\",\"tagline\":\"t\",\"description\":\"d\","
        + "\"license\":\"MIT\",\"minMacOS\":\"10.15\",\"status\":\"testing\","
        + "\"sizeBytes\":12345,\"sha256\":\""
        + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        + "\",\"downloadURL\":\"https://example.invalid/" + id + ".gguf\","
        + "\"sourceURL\":\"https://example.invalid\",\"modelFile\":\""
        + id + ".gguf\",\"ollamaTag\":\"" + id + ":latest\",\"cluster\":false}";
  }

  // ---------- mock HTTP handler ----------

  static void handle(HttpExchange ex) throws IOException {
    String path = ex.getRequestURI().getPath();
    hits.merge(path, 1, Integer::sum);
    if ("POST".equals(ex.getRequestMethod()))
      Catalogue.readAll(ex.getRequestBody());
    switch (path) {
      case "/file": {
        String range = ex.getRequestHeaders().getFirst("Range");
        if (range != null) lastHeader.put("range", range);
        int from = 0;
        if (range != null && range.startsWith("bytes=")) {
          from = Integer.parseInt(
              range.substring(6, range.indexOf('-')));
        }
        byte[] body = Arrays.copyOfRange(payload, from, payload.length);
        if (from > 0) {
          ex.getResponseHeaders().set("Content-Range",
              "bytes " + from + "-" + (payload.length - 1)
                  + "/" + payload.length);
          respond(ex, 206, body);
        } else {
          respond(ex, 200, body);
        }
        break;
      }
      case "/api/tags":
        respond(ex, 200, ("{\"models\":[{\"name\":\"qwen3:8b\"},"
            + "{\"name\":\"nomic-embed-text:latest\"}]}")
            .getBytes(StandardCharsets.UTF_8));
        break;
      case "/api/chat":
        respond(ex, 200, ("{\"message\":{\"role\":\"assistant\","
            + "\"content\":\"Hello \"},\"done\":false}\n"
            + "{\"message\":{\"role\":\"assistant\","
            + "\"content\":\"from mock.\"},\"done\":true}\n")
            .getBytes(StandardCharsets.UTF_8));
        break;
      case "/api/pull":
        respond(ex, 200, ("{\"status\":\"pulling manifest\"}\n"
            + "{\"status\":\"downloading\",\"completed\":50,\"total\":100}\n"
            + "{\"status\":\"success\"}\n")
            .getBytes(StandardCharsets.UTF_8));
        break;
      case "/api/embed":
        respond(ex, 200, "{\"embeddings\":[[0.1,0.2,0.3,0.4]]}"
            .getBytes(StandardCharsets.UTF_8));
        break;
      case "/v1/chat/completions": {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth != null) lastHeader.put("auth", auth);
        respond(ex, 200, ("data: {\"choices\":[{\"delta\":"
            + "{\"content\":\"OpenAI \"}}]}\n\n"
            + "data: {\"choices\":[{\"delta\":"
            + "{\"content\":\"mock reply.\"}}]}\n\n"
            + "data: [DONE]\n\n").getBytes(StandardCharsets.UTF_8));
        break;
      }
      case "/v1/embeddings":
        respond(ex, 200, ("{\"data\":[{\"embedding\":[0.1,0.2,0.3]}]}")
            .getBytes(StandardCharsets.UTF_8));
        break;
      case "/catalog.json":
        respond(ex, catalogueCode,
            catalogueBody.getBytes(StandardCharsets.UTF_8));
        break;
      default:
        respond(ex, 404, "not found".getBytes(StandardCharsets.UTF_8));
    }
  }

  static void respond(HttpExchange ex, int code, byte[] body)
      throws IOException {
    ex.sendResponseHeaders(code, body.length);
    try (OutputStream out = ex.getResponseBody()) { out.write(body); }
  }
}
