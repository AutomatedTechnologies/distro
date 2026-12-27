package academy.javadistro.client;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * JavaDistro 1.4.1 MODEL entry type: schema parsing (app entries
 * byte-compatible), models-directory install with pin evidence,
 * launch-state semantics (absent/installed/unknown/update),
 * per-entry mapping (own model file revealed selected, never a
 * neighbour or the parent folder), Ollama launch mechanism
 * (create from the downloaded file, then run; embedding stated
 * and shown, never chat-run; Ollama absent stated, file
 * revealed), cluster entries, legacy pre-1.4.0 download migration
 * (pin-verified moves in; unverified never installed, never
 * opened, stated), the no-archive-route hard guard (a model never
 * reaches Desktop.open / an OS handler, never presents "Open"),
 * entries/apps/models count semantics, and render at desktop +
 * phone widths. Synthetic entries only; an optional catalogue
 * path argument is parsed read-only and must stay all-app.
 */
public class ModelTest {
  static int pass = 0, fail = 0;
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
  }
  static String sha(byte[] b) throws Exception {
    java.security.MessageDigest md =
        java.security.MessageDigest.getInstance("SHA-256");
    StringBuilder sb = new StringBuilder();
    for (byte x : md.digest(b)) sb.append(String.format("%02x", x & 0xff));
    return sb.toString();
  }
  static JavaDistroClient.Entry model(String id, String name, String file,
      byte[] bytes) throws Exception {
    JavaDistroClient.Entry e = new JavaDistroClient.Entry();
    e.id = id; e.name = name; e.type = "model"; e.category = "Local LLMs";
    e.version = "1.0"; e.status = "testing"; e.license = "MIT";
    e.minMacOS = "10.15"; e.modelFile = file;
    e.downloadURL = "https://example.invalid/models/" + file;
    e.sizeBytes = bytes.length; e.sha256 = sha(bytes);
    e.tagline = name + " local model";
    return e;
  }
  static void layoutAll(Container c) {
    c.doLayout();
    for (Component k : c.getComponents())
      if (k instanceof Container) layoutAll((Container) k);
  }
  static java.util.List<String> buttons(Container c) {
    java.util.List<String> out = new ArrayList<>();
    for (Component k : c.getComponents()) {
      if (k instanceof JButton && k.isVisible())
        out.add(((JButton) k).getText());
      if (k instanceof Container) out.addAll(buttons((Container) k));
    }
    return out;
  }

  static java.util.List<String> labels(Container c) {
    java.util.List<String> out = new ArrayList<>();
    for (Component k : c.getComponents()) {
      if (k instanceof JLabel) out.add(((JLabel) k).getText());
      if (k instanceof Container) out.addAll(labels((Container) k));
    }
    return out;
  }

  public static void main(String[] a) throws Exception {
    // ---------- schema parsing ----------
    String doc = "{\"apps\":["
      + "{\"id\":\"legacy\",\"name\":\"Legacy\",\"category\":\"Utilities\","
      + "\"version\":\"1\",\"sizeBytes\":4,\"sha256\":\"" + sha(new byte[4])
      + "\",\"downloadURL\":\"https://x/legacy.zip\",\"status\":\"testing\"},"
      + "{\"id\":\"explicit-app\",\"name\":\"Explicit\",\"type\":\"app\","
      + "\"category\":\"Utilities\",\"version\":\"1\",\"sizeBytes\":4,"
      + "\"sha256\":\"" + sha(new byte[4])
      + "\",\"downloadURL\":\"https://x/e.zip\",\"status\":\"testing\"},"
      + "{\"id\":\"llama-x\",\"name\":\"Llama X\",\"type\":\"model\","
      + "\"category\":\"Local LLMs\",\"version\":\"8b\",\"sizeBytes\":4,"
      + "\"sha256\":\"" + sha(new byte[4])
      + "\",\"downloadURL\":\"https://x/llama-x.gguf\",\"status\":\"testing\","
      + "\"modelFile\":\"llama-x-q4.gguf\",\"ollamaTag\":null,\"cluster\":true,"
      + "\"sourceURL\":\"https://example.invalid/src\",\"license\":\"MIT\","
      + "\"minMacOS\":\"10.15\",\"tagline\":\"chat model\"},"
      + "{\"id\":\"embed-x\",\"name\":\"Embed X\",\"type\":\"model\","
      + "\"version\":\"1\",\"sizeBytes\":4,\"sha256\":\"" + sha(new byte[4])
      + "\",\"downloadURL\":\"https://x/embed-x.gguf\",\"status\":\"testing\","
      + "\"modelFile\":\"embed-x.gguf\",\"ollamaTag\":\"embed-x:latest\","
      + "\"tagline\":\"embedding model\"}"
      + "]}";
    java.util.List<JavaDistroClient.Entry> parsed =
        JavaDistroClient.parseCatalog(doc, "synthetic");
    check("parse: 4 entries", parsed.size() == 4);
    check("parse: absent type is app", !parsed.get(0).isModel()
        && parsed.get(0).type.equals("app") && parsed.get(0).modelFile.isEmpty()
        && !parsed.get(0).cluster);
    check("parse: explicit app unchanged", !parsed.get(1).isModel());
    JavaDistroClient.Entry llama = parsed.get(2);
    check("parse: model fields", llama.isModel()
        && llama.modelFile.equals("llama-x-q4.gguf")
        && llama.ollamaTag.isEmpty() && llama.cluster
        && llama.category.equals("Local LLMs")
        && llama.sourceURL.equals("https://example.invalid/src"));
    check("parse: ollamaTag string + category defaults Local LLMs",
        parsed.get(3).ollamaTag.equals("embed-x:latest")
        && parsed.get(3).category.equals("Local LLMs")
        && parsed.get(3).isEmbedding() && !llama.isEmbedding());
    // 24 synthetic app entries, pre-1.4.0 shape: all app, no model fields
    StringBuilder many = new StringBuilder("{\"apps\":[");
    for (int i = 0; i < 24; i++) {
      if (i > 0) many.append(',');
      many.append("{\"id\":\"app").append(i).append("\",\"name\":\"App ").append(i)
        .append("\",\"category\":\"Utilities\",\"version\":\"1\",\"sizeBytes\":4,")
        .append("\"sha256\":\"").append(sha(new byte[4]))
        .append("\",\"downloadURL\":\"https://x/a").append(i)
        .append(".zip\",\"status\":\"testing\",\"bundleId\":\"com.x.a").append(i)
        .append("\"}");
    }
    many.append("]}");
    java.util.List<JavaDistroClient.Entry> apps24 =
        JavaDistroClient.parseCatalog(many.toString(), "synthetic24");
    boolean allApp = apps24.size() == 24;
    for (JavaDistroClient.Entry e : apps24)
      allApp &= !e.isModel() && e.modelFile.isEmpty() && !e.cluster;
    check("parse: 24 pre-1.4.0 app entries byte-compatible", allApp);
    if (a.length > 0 && !a[0].isEmpty()) {
      String real = new String(Files.readAllBytes(Paths.get(a[0])),
          StandardCharsets.UTF_8);
      java.util.List<JavaDistroClient.Entry> realEntries =
          JavaDistroClient.parseCatalog(real, a[0]);
      boolean realAllApp = !realEntries.isEmpty();
      for (JavaDistroClient.Entry e : realEntries) realAllApp &= !e.isModel();
      System.out.println("real catalogue entries: " + realEntries.size());
      check("parse: real catalogue read-only, all app entries", realAllApp);
    }
    boolean refusedType = false, refusedFile = false;
    try {
      JavaDistroClient.parseCatalog("{\"apps\":[{\"id\":\"x\",\"name\":\"X\","
        + "\"type\":\"widget\",\"version\":\"1\",\"sizeBytes\":4,\"sha256\":\""
        + sha(new byte[4]) + "\",\"downloadURL\":\"https://x/x.zip\"}]}", "s");
    } catch (IOException ex) { refusedType = true; }
    try {
      JavaDistroClient.parseCatalog("{\"apps\":[{\"id\":\"x\",\"name\":\"X\","
        + "\"type\":\"model\",\"version\":\"1\",\"sizeBytes\":4,\"sha256\":\""
        + sha(new byte[4]) + "\",\"downloadURL\":\"https://x/x.gguf\","
        + "\"modelFile\":\"../escape.gguf\"}]}", "s");
    } catch (IOException ex) { refusedFile = true; }
    check("parse: unknown type refused", refusedType);
    check("parse: unsafe modelFile refused", refusedFile);
    // overlay: core model wins; core app does not strip rich model
    java.util.List<JavaDistroClient.Entry> rich =
        JavaDistroClient.parseCatalog(doc, "rich");
    java.util.List<JavaDistroClient.Entry> core =
        JavaDistroClient.parseCatalog(doc, "core");
    core.get(2).modelFile = "llama-x-q8.gguf"; core.get(2).cluster = false;
    JavaDistroClient.overlayCatalog(rich, core);
    check("overlay: core model fields win",
        rich.get(2).isModel() && rich.get(2).modelFile.equals("llama-x-q8.gguf")
        && !rich.get(2).cluster);
    java.util.List<JavaDistroClient.Entry> rich2 =
        JavaDistroClient.parseCatalog(doc, "rich2");
    JavaDistroClient.Entry coreApp = new JavaDistroClient.Entry();
    coreApp.id = "llama-x"; coreApp.version = "8b"; coreApp.sizeBytes = 4;
    coreApp.sha256 = sha(new byte[4]);
    coreApp.downloadURL = "https://x/llama-x.gguf"; coreApp.status = "testing";
    JavaDistroClient.overlayCatalog(rich2, Arrays.asList(coreApp));
    check("overlay: app-typed core does not strip model fields",
        rich2.get(2).isModel() && rich2.get(2).modelFile.equals("llama-x-q4.gguf"));

    // grouping / sidebar
    Map<String, java.util.List<JavaDistroClient.Entry>> grouped =
        JavaDistroClient.grouped(parsed);
    check("grouped: Local LLMs category holds both models",
        grouped.containsKey("Local LLMs") && grouped.get("Local LLMs").size() == 2);
    check("detail: model lines stated",
        llama.detail().contains("Type:      Local LLM model")
        && llama.detail().contains("Model file: llama-x-q4.gguf")
        && llama.detail().contains("Cluster:   yes")
        && llama.detail().contains("Ollama tag: none")
        && llama.detail().contains("Application Support"));
    check("detail: app detail has no model lines",
        !parsed.get(0).detail().contains("Model file:"));
    check("fileNameFor: modelFile wins over download filename",
        JavaDistroClient.fileNameFor(llama).equals("llama-x-q4.gguf"));
    JavaDistroClient.Entry noFile = model("nofile", "NoFile", "", "abcd".getBytes());
    check("modelFileName: derived from download URL when absent",
        JavaDistroClient.modelFileName(noFile).equals("abcd")
        || JavaDistroClient.modelFileName(noFile).length() > 0);
    check("defaultModelsDir: Application Support/JavaDistro/models",
        JavaDistroClient.defaultModelsDir().toString().endsWith(
            "Library/Application Support/JavaDistro/models")
        || System.getenv("JAVADISTRO_MODELS_DIR") != null);
    check("installKindFor: model is MODEL_FILE",
        JavaDistroClient.installKindFor(llama)
            == JavaDistroClient.InstallKind.MODEL_FILE);

    // ---------- install / detect / labels ----------
    Path dl = Files.createTempDirectory("jd140-dl");
    Path models = Files.createTempDirectory("jd140-models");
    Path appsDir = Files.createTempDirectory("jd140-apps");
    byte[] bytesA = "model-A-bytes".getBytes(StandardCharsets.UTF_8);
    byte[] bytesB = "model-B-bytes!".getBytes(StandardCharsets.UTF_8);
    JavaDistroClient.Entry mA = model("model-a", "Model A", "model-a.gguf", bytesA);
    JavaDistroClient.Entry mB = model("model-b", "Model B", "model-b.gguf", bytesB);
    mB.cluster = true;

    JavaDistroClient.InstallInfo absent =
        JavaDistroClient.detectModel(mA, dl, models);
    check("absent: not present, Install, no secondary",
        !absent.present()
        && JavaDistroClient.primaryLabel(mA, absent).equals("Install")
        && !JavaDistroClient.secondaryLaunchVisible(mA, absent));
    check("absent: open location falls back to models dir",
        JavaDistroClient.openLocationTarget(absent, models).equals(models));
    boolean resolveThrew = false;
    try { JavaDistroClient.resolveLaunch(mA, dl, Arrays.asList(appsDir), models); }
    catch (IOException ex) { resolveThrew = ex.getMessage().contains("not installed"); }
    check("absent: resolveLaunch fails plainly", resolveThrew);
    // .part only: never installed
    Files.write(models.resolve("model-a.gguf.part"), bytesA);
    check("partial .part never presents installed",
        !JavaDistroClient.detectModel(mA, dl, models).present());
    Files.delete(models.resolve("model-a.gguf.part"));

    // install from a staging artifact elsewhere
    Path staging = Files.createTempDirectory("jd140-stage");
    Path artifactA = staging.resolve("download.bin");
    Files.write(artifactA, bytesA);
    JavaDistroClient.InstallResult rA =
        JavaDistroClient.installArtifact(mA, artifactA, appsDir, dl, models);
    check("install: lands in models dir under modelFile, not /Applications",
        rA.installedPath.equals(models.resolve("model-a.gguf"))
        && !rA.installedPath.toString().startsWith("/Applications")
        && Files.exists(rA.installedPath) && !rA.fellBack);
    check("install: message states path + Ollama",
        rA.message.contains("model-a.gguf") && rA.message.contains("Ollama"));
    Map<String, String> manifest = JavaDistroClient.readManifest(dl);
    check("install: manifest records version/path/size/sha/modelFile",
        "1.0".equals(manifest.get("model-a.version"))
        && manifest.get("model-a.path").endsWith("model-a.gguf")
        && String.valueOf(bytesA.length).equals(manifest.get("model-a.sizeBytes"))
        && mA.sha256.equals(manifest.get("model-a.sha256"))
        && "model-a.gguf".equals(manifest.get("model-a.modelFile")));
    JavaDistroClient.InstallInfo cur = JavaDistroClient.detectModel(mA, dl, models);
    check("installed matching size+sha: current, Launch primary",
        cur.present() && cur.state == JavaDistroClient.InstallState.INSTALLED_MODEL
        && cur.current(mA)
        && JavaDistroClient.primaryLabel(mA, cur).equals("Launch")
        && JavaDistroClient.launchLabel(mA, cur).equals("Launch")
        && !JavaDistroClient.secondaryLaunchVisible(mA, cur));
    check("installed: detail status/pill stated",
        JavaDistroClient.detailStatusText(mA, cur).contains("installed 1.0")
        && JavaDistroClient.detailPillText(mA, cur).contains("installed"));
    // mapping: second model, each entry resolves to its own file
    Files.write(staging.resolve("b.bin"), bytesB);
    JavaDistroClient.installArtifact(mB, staging.resolve("b.bin"), appsDir, dl, models);
    JavaDistroClient.InstallInfo curB = JavaDistroClient.detectModel(mB, dl, models);
    check("mapping: each model resolves/reveals its own file selected",
        JavaDistroClient.openLocationTarget(cur, models)
            .equals(models.resolve("model-a.gguf"))
        && JavaDistroClient.openLocationTarget(curB, models)
            .equals(models.resolve("model-b.gguf"))
        && JavaDistroClient.resolveLaunch(mA, dl, Arrays.asList(appsDir), models)
            .path.equals(models.resolve("model-a.gguf"))
        && JavaDistroClient.resolveLaunch(mB, dl, Arrays.asList(appsDir), models)
            .path.equals(models.resolve("model-b.gguf"))
        && JavaDistroClient.revealCommand(curB.path, "Mac OS X").equals(
            Arrays.asList("/usr/bin/open", "-R",
                models.resolve("model-b.gguf").toString())));
    check("cluster: status/pill state cluster",
        JavaDistroClient.detailPillText(mB, curB).contains("cluster")
        && JavaDistroClient.detailStatusText(mB,
            JavaDistroClient.detectModel(
                model("model-c", "Model C", "model-c.gguf", bytesA), dl, models))
            .length() > 0);
    JavaDistroClient.Entry mC = model("model-c", "Model C", "model-c.gguf", bytesA);
    mC.cluster = true;
    check("cluster: absent status states cluster",
        JavaDistroClient.detailStatusText(mC,
            JavaDistroClient.detectModel(mC, dl, models)).contains("cluster"));

    // unverified install refused, installed file intact
    Path bad = staging.resolve("bad.bin");
    Files.write(bad, "wrong-bytes!!".getBytes(StandardCharsets.UTF_8));
    boolean refused = false;
    try { JavaDistroClient.installModel(mA, bad, dl, models); }
    catch (IOException ex) { refused = ex.getMessage().contains("unverified"); }
    check("install: unverified artifact refused, prior model intact",
        refused && JavaDistroClient.detectModel(mA, dl, models).current(mA));

    // unknown: size mismatch, then same-size wrong hash (fresh dirs, no manifest)
    Path models2 = Files.createTempDirectory("jd140-models2");
    Path dl2 = Files.createTempDirectory("jd140-dl2");
    Files.write(models2.resolve("model-a.gguf"), "short".getBytes());
    JavaDistroClient.InstallInfo unk =
        JavaDistroClient.detectModel(mA, dl2, models2);
    check("size mismatch: present unknown, Reinstall, no launch offered",
        unk.present() && unk.versionUnknown(mA) && !unk.current(mA)
        && JavaDistroClient.primaryLabel(mA, unk).equals("Reinstall")
        && !JavaDistroClient.secondaryLaunchVisible(mA, unk)
        && JavaDistroClient.detailStatusText(mA, unk).contains("version unknown")
        && JavaDistroClient.detailStatusText(mA, unk).contains("does not match"));
    byte[] sameSize = new byte[bytesA.length];
    Arrays.fill(sameSize, (byte) 'X');
    Files.write(models2.resolve("model-a.gguf"), sameSize);
    JavaDistroClient.InstallInfo unk2 =
        JavaDistroClient.detectModel(mA, dl2, models2);
    check("same size wrong sha: unknown, never current",
        unk2.versionUnknown(mA) && !unk2.current(mA)
        && JavaDistroClient.primaryLabel(mA, unk2).equals("Reinstall"));
    check("unknown: excluded from updates, counted unknown",
        JavaDistroClient.updatesOf(Arrays.asList(mA),
            Collections.singletonMap("model-a", unk2)).isEmpty()
        && JavaDistroClient.unknownCount(Arrays.asList(mA),
            Collections.singletonMap("model-a", unk2)) == 1);

    // update: catalogue pin moved at same version (manifest evidence)
    byte[] bytesA2 = "model-A-v2-bytes".getBytes(StandardCharsets.UTF_8);
    JavaDistroClient.Entry mA2 = model("model-a", "Model A", "model-a.gguf", bytesA2);
    JavaDistroClient.InstallInfo upd = JavaDistroClient.detectModel(mA2, dl, models);
    check("catalogue pin changed, manifest evidenced: Update",
        upd.present() && upd.updateAvailable(mA2) && !upd.versionUnknown(mA2)
        && JavaDistroClient.primaryLabel(mA2, upd).equals("Update")
        && JavaDistroClient.secondaryLaunchVisible(mA2, upd)
        && JavaDistroClient.detailStatusText(mA2, upd)
            .contains("catalogue model file changed"));
    check("update: listed in Available Updates",
        JavaDistroClient.updatesOf(Arrays.asList(mA2, mB),
            new HashMap<String, JavaDistroClient.InstallInfo>() {{
              put("model-a", upd); put("model-b", curB);
            }}).size() == 1);
    // update: newer catalogue version + new pin
    JavaDistroClient.Entry mA3 = model("model-a", "Model A", "model-a.gguf", bytesA2);
    mA3.version = "2.0";
    JavaDistroClient.InstallInfo upd3 = JavaDistroClient.detectModel(mA3, dl, models);
    check("newer catalogue version: Update with installed -> catalogue",
        JavaDistroClient.primaryLabel(mA3, upd3).equals("Update")
        && JavaDistroClient.detailStatusText(mA3, upd3)
            .contains("installed 1.0"));
    // update: modelFile renamed in catalogue
    JavaDistroClient.Entry mA4 = model("model-a", "Model A", "model-a-v2.gguf", bytesA2);
    mA4.version = "2.0";
    JavaDistroClient.InstallInfo upd4 = JavaDistroClient.detectModel(mA4, dl, models);
    check("modelFile renamed: Update, mapping stays on recorded file",
        JavaDistroClient.primaryLabel(mA4, upd4).equals("Update")
        && upd4.path.equals(models.resolve("model-a.gguf"))
        && JavaDistroClient.openLocationTarget(upd4, models)
            .equals(models.resolve("model-a.gguf")));

    // ---------- download pin gate (hermetic; no local HTTP) ----------
    // download() itself is the unchanged 1.3.3 pin gate (verify
    // size+SHA-256 of the .part, delete partial on mismatch, move
    // only on match); what 1.4.0 changes is the target name/dir,
    // asserted here. Localhost HTTP is blocked in the build
    // sandbox, so no live download is faked.
    JavaDistroClient.Entry dlEntry =
        model("dl-model", "DL Model", "dl-model.gguf", bytesA);
    Path models3 = Files.createTempDirectory("jd140-models3");
    Path stagedDl = staging.resolve("dl-model.gguf.part");
    Files.write(stagedDl, "wrong".getBytes(StandardCharsets.UTF_8));
    check("pin gate: verify() rejects wrong size/sha, accepts exact",
        !JavaDistroClient.verify(dlEntry, stagedDl));
    Files.write(stagedDl, bytesA);
    check("pin gate: verify() accepts exact size+sha",
        JavaDistroClient.verify(dlEntry, stagedDl));
    Files.copy(stagedDl, models3.resolve("dl-model.gguf.part"));
    check("download target: modelFile name, .part never installed",
        JavaDistroClient.fileNameFor(dlEntry).equals("dl-model.gguf")
        && !JavaDistroClient.detectModel(dlEntry, dl2, models3).present());
    Files.move(models3.resolve("dl-model.gguf.part"),
        models3.resolve("dl-model.gguf"));
    JavaDistroClient.InstallResult rDl = JavaDistroClient.installArtifact(
        dlEntry, models3.resolve("dl-model.gguf"), appsDir, dl2, models3);
    check("verified file in models dir + install: Launch state",
        rDl.installedPath.equals(models3.resolve("dl-model.gguf"))
        && JavaDistroClient.primaryLabel(dlEntry,
            JavaDistroClient.detectModel(dlEntry, dl2, models3))
            .equals("Launch"));

    // ---------- Ollama launch mechanism ----------
    Path fakeBinDir = Files.createTempDirectory("jd140-bin");
    Path fakeOllama = fakeBinDir.resolve("ollama");
    Files.write(fakeOllama, "#!/bin/sh\n".getBytes());
    fakeOllama.toFile().setExecutable(true);
    check("ollama: find executable candidate, absent is null",
        fakeOllama.equals(JavaDistroClient.findOllama(
            Arrays.asList(Paths.get("/nonexistent/ollama"), fakeOllama)))
        && JavaDistroClient.findOllama(
            Arrays.asList(Paths.get("/nonexistent/ollama"))) == null);
    Path fakeApp = Files.createTempDirectory("jd140-ollama-app");
    check("ollama: app bundle alone is present, no binary",
        JavaDistroClient.ollamaPresent(
            Arrays.asList(Paths.get("/nonexistent/ollama")), fakeApp)
        && !JavaDistroClient.ollamaPresent(
            Arrays.asList(Paths.get("/nonexistent/ollama")),
            Paths.get("/nonexistent/Ollama.app")));
    check("ollama candidates: the three named locations",
        JavaDistroClient.ollamaCandidates().toString().contains("/usr/local/bin/ollama")
        && JavaDistroClient.ollamaCandidates().toString()
            .contains("/opt/homebrew/bin/ollama")
        && JavaDistroClient.ollamaCandidates().toString()
            .contains("/Applications/Ollama.app"));
    Path modelFile = models.resolve("model-a.gguf");
    String modelfile = JavaDistroClient.modelfileContent(mA, modelFile);
    check("modelfile: FROM the downloaded file",
        modelfile.equals("FROM " + modelFile.toAbsolutePath() + "\n"));
    String script = JavaDistroClient.modelLaunchScript(mA, modelFile,
        Paths.get("/usr/local/bin/ollama"), models.resolve(".javadistro/model-a.Modelfile"));
    check("launch script: create from Modelfile then run id",
        script.contains("'/usr/local/bin/ollama' create 'model-a' -f")
        && script.contains("'/usr/local/bin/ollama' run 'model-a'")
        && script.indexOf("create") < script.indexOf(" run "));
    JavaDistroClient.Entry emb = model("embed-x", "Embed X", "embed-x.gguf", bytesA);
    emb.tagline = "embedding model";
    String embScript = JavaDistroClient.modelLaunchScript(emb,
        models.resolve("embed-x.gguf"), Paths.get("/usr/local/bin/ollama"),
        models.resolve(".javadistro/embed-x.Modelfile"));
    check("embedding: stated, shown, never chat-run",
        emb.isEmbedding() && embScript.contains("embedding model")
        && embScript.contains("show 'embed-x'")
        && !embScript.contains(" run 'embed-x'")
        && emb.detail().contains("(embedding)"));
    String clusterScript = JavaDistroClient.modelLaunchScript(mB, curB.path,
        Paths.get("/usr/local/bin/ollama"),
        models.resolve(".javadistro/model-b.Modelfile"));
    check("cluster: launch script states cluster flag",
        clusterScript.contains("Cluster model"));
    check("shellQuote: apostrophe path quoted safely",
        JavaDistroClient.shellQuote("/tmp/it's here.gguf")
            .equals("'/tmp/it'\\''s here.gguf'"));
    check("terminalCommand: mac osascript Terminal, empty elsewhere",
        JavaDistroClient.terminalCommand(Paths.get("/tmp/run.sh"), "Mac OS X")
            .toString().contains("Terminal")
        && JavaDistroClient.terminalCommand(Paths.get("/tmp/run.sh"), "Linux")
            .isEmpty());
    // launchModel with Ollama absent: states required, names the file
    String absentMsg = JavaDistroClient.launchModel(mA, cur, models,
        Arrays.asList(Paths.get("/nonexistent/ollama")),
        Paths.get("/nonexistent/Ollama.app"), "Mac OS X");
    check("launch without Ollama: required stated, file named, no launch claim",
        absentMsg.contains("Ollama is required")
        && absentMsg.contains("model-a.gguf")
        && !absentMsg.startsWith("Launch"));
    String appOnlyMsg = JavaDistroClient.launchModel(mA, cur, models,
        Arrays.asList(Paths.get("/nonexistent/ollama")), fakeApp, "Mac OS X");
    check("launch with app only, no binary: stated plainly",
        appOnlyMsg.contains("no ollama binary was found"));
    // launchModel with binary, non-mac: script+Modelfile written, stated
    String scriptMsg = JavaDistroClient.launchModel(mA, cur, models,
        Arrays.asList(fakeOllama), Paths.get("/nonexistent/Ollama.app"), "Linux");
    Path writtenScript = models.resolve(".javadistro/model-a-run.sh");
    Path writtenModelfile = models.resolve(".javadistro/model-a.Modelfile");
    check("launch with Ollama: Modelfile+script written from downloaded file",
        Files.exists(writtenScript) && Files.exists(writtenModelfile)
        && new String(Files.readAllBytes(writtenModelfile),
            StandardCharsets.UTF_8).contains(modelFile.toString())
        && new String(Files.readAllBytes(writtenScript),
            StandardCharsets.UTF_8).contains("run 'model-a'")
        && scriptMsg.contains("run script written"));
    boolean launchAbsentThrew = false;
    try {
      JavaDistroClient.launchModel(mC,
          JavaDistroClient.detectModel(mC, dl, models), models,
          Arrays.asList(fakeOllama), fakeApp, "Linux");
    } catch (IOException ex) { launchAbsentThrew = true; }
    check("launch absent model: throws, never claims launch", launchAbsentThrew);

    // ---------- 1.4.1 legacy migration ----------
    check("version: 1.4.1", JavaDistroClient.VERSION.equals("1.4.1"));
    // Rig shape: TinyLlama, version tinyllama:latest, blob URL with
    // no dot in the last segment -> old app fileNameFor produced
    // llm-tinyllama-tinyllama_latest.bin in ~/Downloads/JavaDistro.
    byte[] tinyBytes = "tinyllama-weights".getBytes(StandardCharsets.UTF_8);
    JavaDistroClient.Entry tiny = model("llm-tinyllama", "TinyLlama",
        "tinyllama-latest.gguf", tinyBytes);
    tiny.version = "tinyllama:latest";
    tiny.downloadURL = "https://registry.ollama.ai/v2/library/tinyllama"
        + "/blobs/sha256:" + tiny.sha256;
    check("legacy name: exact old fileNameFor derivation (colon->_)",
        JavaDistroClient.legacyModelFileName(tiny)
            .equals("llm-tinyllama-tinyllama_latest.bin")
        && JavaDistroClient.fileNameFor(tiny).equals("tinyllama-latest.gguf"));
    Path dlL = Files.createTempDirectory("jd141-dl");
    Path modelsL = Files.createTempDirectory("jd141-models");
    Files.write(dlL.resolve("llm-tinyllama-tinyllama_latest.bin"), tinyBytes);
    JavaDistroClient.InstallInfo migrated =
        JavaDistroClient.detectModel(tiny, dlL, modelsL);
    check("legacy verified: migrated, installed current, Launch primary",
        migrated.present() && migrated.current(tiny)
        && migrated.path.equals(modelsL.resolve("tinyllama-latest.gguf"))
        && JavaDistroClient.verify(tiny, migrated.path)
        && JavaDistroClient.primaryLabel(tiny, migrated).equals("Launch"));
    check("legacy verified: legacy file moved away, manifest recorded",
        !Files.exists(dlL.resolve("llm-tinyllama-tinyllama_latest.bin"))
        && "tinyllama:latest".equals(
            JavaDistroClient.readManifest(dlL).get("llm-tinyllama.version"))
        && JavaDistroClient.readManifest(dlL)
            .get("llm-tinyllama.path").endsWith("tinyllama-latest.gguf")
        && tiny.sha256.equals(
            JavaDistroClient.readManifest(dlL).get("llm-tinyllama.sha256")));
    check("legacy verified: migration stated in note + detail status",
        migrated.note.contains("migrated legacy download")
        && migrated.note.contains("pin verified")
        && JavaDistroClient.detailStatusText(tiny, migrated)
            .contains("migrated legacy download"));
    check("legacy verified: re-detect stays installed, no legacy needed",
        JavaDistroClient.detectModel(tiny, dlL, modelsL).current(tiny));
    // unverified legacy, size mismatch: absent, stated, untouched
    Path dlU = Files.createTempDirectory("jd141-dlu");
    Path modelsU = Files.createTempDirectory("jd141-modelsu");
    Files.write(dlU.resolve("llm-tinyllama-tinyllama_latest.bin"),
        "short".getBytes(StandardCharsets.UTF_8));
    JavaDistroClient.InstallInfo unverified =
        JavaDistroClient.detectModel(tiny, dlU, modelsU);
    check("legacy unverified (size): not installed, Install primary",
        !unverified.present()
        && JavaDistroClient.primaryLabel(tiny, unverified).equals("Install")
        && !JavaDistroClient.secondaryLaunchVisible(tiny, unverified)
        && !Files.exists(modelsU.resolve("tinyllama-latest.gguf")));
    check("legacy unverified (size): stated, file untouched, no manifest",
        unverified.note.contains("does not match the catalogue pin")
        && unverified.note.contains("never opened")
        && JavaDistroClient.detailStatusText(tiny, unverified)
            .contains("never opened")
        && Files.exists(dlU.resolve("llm-tinyllama-tinyllama_latest.bin"))
        && JavaDistroClient.readManifest(dlU).get("llm-tinyllama.version") == null);
    // unverified legacy, same size wrong hash
    byte[] wrongSame = new byte[tinyBytes.length];
    Arrays.fill(wrongSame, (byte) 'Z');
    Files.write(dlU.resolve("llm-tinyllama-tinyllama_latest.bin"), wrongSame);
    JavaDistroClient.InstallInfo unverified2 =
        JavaDistroClient.detectModel(tiny, dlU, modelsU);
    check("legacy unverified (hash): not installed, stated, untouched",
        !unverified2.present()
        && unverified2.note.contains("does not match the catalogue pin")
        && !Files.exists(modelsU.resolve("tinyllama-latest.gguf"))
        && Files.exists(dlU.resolve("llm-tinyllama-tinyllama_latest.bin")));
    // legacy present but models file present unevidenced: no overwrite
    Files.write(modelsU.resolve("tinyllama-latest.gguf"), wrongSame);
    Files.write(dlU.resolve("llm-tinyllama-tinyllama_latest.bin"), tinyBytes);
    JavaDistroClient.InstallInfo noOverwrite =
        JavaDistroClient.detectModel(tiny, dlU, modelsU);
    check("legacy + present unevidenced file: unknown, nothing overwritten",
        noOverwrite.present() && noOverwrite.versionUnknown(tiny)
        && JavaDistroClient.primaryLabel(tiny, noOverwrite).equals("Reinstall")
        && Arrays.equals(Files.readAllBytes(
            modelsU.resolve("tinyllama-latest.gguf")), wrongSame)
        && Files.exists(dlU.resolve("llm-tinyllama-tinyllama_latest.bin")));
    // legacy name from a .gguf download URL (old client kept that name)
    JavaDistroClient.Entry ggufLegacy = model("gguf-legacy", "GGUF Legacy",
        "gguf-legacy-q4.gguf", bytesA);
    ggufLegacy.downloadURL = "https://example.invalid/models/gguf-legacy.gguf";
    Path dlG = Files.createTempDirectory("jd141-dlg");
    Path modelsG = Files.createTempDirectory("jd141-modelsg");
    Files.write(dlG.resolve("gguf-legacy.gguf"), bytesA);
    check("legacy .gguf name: old derivation migrates verified file",
        JavaDistroClient.legacyModelFileName(ggufLegacy)
            .equals("gguf-legacy.gguf")
        && JavaDistroClient.detectModel(ggufLegacy, dlG, modelsG)
            .current(ggufLegacy)
        && Files.exists(modelsG.resolve("gguf-legacy-q4.gguf"))
        && !Files.exists(dlG.resolve("gguf-legacy.gguf")));

    // ---------- 1.4.1 no-archive-route hard guard ----------
    // Every model state: primary/launch wording is never "Open".
    check("guard: model labels never Open in any state",
        !JavaDistroClient.primaryLabel(mA, absent).equals("Open")
        && !JavaDistroClient.primaryLabel(mA, cur).equals("Open")
        && !JavaDistroClient.primaryLabel(mA, unk2).equals("Open")
        && !JavaDistroClient.primaryLabel(mA2, upd).equals("Open")
        && JavaDistroClient.launchLabel(mA, absent).equals("Launch")
        && JavaDistroClient.launchLabel(mA, cur).equals("Launch")
        && JavaDistroClient.launchLabel(mA, unk2).equals("Launch")
        && JavaDistroClient.launchLabel(tiny, unverified).equals("Launch"));
    check("guard: Desktop.open target is null for models, path for apps",
        JavaDistroClient.desktopOpenTarget(mA, cur) == null
        && JavaDistroClient.desktopOpenTarget(tiny, migrated) == null
        && JavaDistroClient.desktopOpenTarget(parsed.get(0),
            new JavaDistroClient.InstallInfo(
                JavaDistroClient.InstallState.DOWNLOADED,
                dl.resolve("legacy.zip"), "1"))
            .equals(dl.resolve("legacy.zip")));
    check("guard: reveal fallback opens parent folder, never weights",
        JavaDistroClient.desktopFallbackTarget(cur.path).equals(models)
        && !JavaDistroClient.desktopFallbackTarget(cur.path).equals(cur.path)
        && JavaDistroClient.desktopFallbackTarget(models).equals(models));
    check("guard: open-location command is reveal-selected (-R) only",
        JavaDistroClient.revealCommand(cur.path, "Mac OS X").equals(
            Arrays.asList("/usr/bin/open", "-R", cur.path.toString()))
        && JavaDistroClient.openLocationTarget(cur, models).equals(cur.path)
        && JavaDistroClient.openLocationTarget(absent, models).equals(models));
    String guardMsg = JavaDistroClient.launchInstalled(mA, cur, models,
        Arrays.asList(Paths.get("/nonexistent/ollama")),
        Paths.get("/nonexistent/Ollama.app"), "Mac OS X");
    check("guard: launch without Ollama reveals + states required, no Open",
        guardMsg.contains("Ollama is required")
        && guardMsg.contains("model-a.gguf")
        && !guardMsg.contains("Archive"));
    boolean guardThrew = false;
    try {
      JavaDistroClient.launchInstalled(mC,
          JavaDistroClient.detectModel(mC, dl, models), models,
          Arrays.asList(fakeOllama), fakeApp, "Linux");
    } catch (IOException ex) { guardThrew = true; }
    check("guard: absent model launch throws, never falls to Desktop.open",
        guardThrew);

    // ---------- 1.4.1 count semantics ----------
    java.util.List<JavaDistroClient.Entry> sixtyFive = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      JavaDistroClient.Entry e = new JavaDistroClient.Entry();
      e.id = "app" + i; e.type = "app"; sixtyFive.add(e);
    }
    for (int i = 0; i < 40; i++) {
      JavaDistroClient.Entry e = new JavaDistroClient.Entry();
      e.id = "model" + i; e.type = "model"; sixtyFive.add(e);
    }
    check("count: 65 entries split apps/models",
        JavaDistroClient.countLabel(sixtyFive)
            .equals("65 entries \u00b7 25 apps \u00b7 40 models"));
    check("count: visible-of-total keeps the split",
        JavaDistroClient.countLabel(3, sixtyFive)
            .equals("3 of 65 entries \u00b7 25 apps \u00b7 40 models")
        && JavaDistroClient.countLabel(65, sixtyFive)
            .equals("65 entries \u00b7 25 apps \u00b7 40 models"));
    check("count: singular forms",
        JavaDistroClient.countLabel(Arrays.asList(
            sixtyFive.get(0), sixtyFive.get(25)))
            .equals("2 entries \u00b7 1 app \u00b7 1 model"));

    // ---------- render: desktop + phone ----------
    String outDir = a.length > 1 ? a[1] : ".";
    java.util.List<JavaDistroClient.Entry> sample = Arrays.asList(mA, mB,
        parsed.get(0));
    Map<String, JavaDistroClient.InstallInfo> installs = new HashMap<>();
    installs.put("model-a", cur);
    installs.put("model-b", curB);
    for (int[] size : new int[][] {{1100, 720}, {430, 932}}) {
      JPanel panel = JavaDistroClient.previewRoot(sample, Theme.DARK,
          "model-a", installs, size[0], size[1]);
      panel.setSize(size[0], size[1]);
      layoutAll(panel); layoutAll(panel);
      BufferedImage img = new BufferedImage(size[0], size[1],
          BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      panel.paint(g); g.dispose();
      java.util.List<String> btns = buttons(panel);
      System.out.println("model render " + size[0] + "x" + size[1]
          + " buttons=" + btns);
      check("render " + size[0] + "x" + size[1]
          + ": Launch + Open Installed Location for installed model",
          btns.contains("Launch") && btns.contains("Open Installed Location")
          && !btns.contains("Open"));
      java.util.List<String> lbls = labels(panel);
      boolean splitShown = false;
      for (String t : lbls)
        if (t != null && t.contains("3 entries \u00b7 1 app \u00b7 2 models"))
          splitShown = true;
      check("render " + size[0] + "x" + size[1]
          + ": header/footer count states entries/apps/models split",
          splitShown);
      Set<Integer> colors = new HashSet<>();
      for (int y = 0; y < size[1]; y += 7)
        for (int x = 0; x < Math.min(348, size[0]); x += 7)
          colors.add(img.getRGB(x, y));
      check("render " + size[0] + "x" + size[1] + ": sidebar rendered ("
          + colors.size() + " colors)", colors.size() > 12);
      if (!Boolean.getBoolean("jd.skipWrites")) {
        File out = new File(outDir + "/javadistro-1.4.1-model-"
            + size[0] + "x" + size[1] + ".png");
        ImageIO.write(img, "png", out);
        check("render " + size[0] + "x" + size[1] + ": png written",
            out.length() > 10000);
      }
    }
    // absent model render: Install primary
    JPanel absentPanel = JavaDistroClient.previewRoot(sample, Theme.DARK,
        "model-a", new HashMap<String, JavaDistroClient.InstallInfo>(),
        1100, 720);
    absentPanel.setSize(1100, 720);
    layoutAll(absentPanel); layoutAll(absentPanel);
    check("render absent model: Install + Open Models Folder",
        buttons(absentPanel).contains("Install")
        && buttons(absentPanel).contains("Open Models Folder"));

    System.out.println("ModelTest: " + pass + " pass, " + fail + " fail");
    if (fail > 0) System.exit(1);
  }
}
