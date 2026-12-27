package academy.javadistro.client;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * JavaDistro 1.4.1 enumeration gate over the real served
 * catalogue (slim census-0186 snapshot fixture,
 * store-catalog-0186-models.json: 65 entries = 25 apps + 40
 * Local LLMs models). Every model entry is enumerated and
 * asserted: type=model, category Local LLMs, plain .gguf
 * modelFile, size + 64-hex SHA-256 pin, https download URL,
 * license present, legacy pre-1.4.0 filename derivation, install
 * path under the models directory, and no OS-open route
 * (Launch wording only, Desktop.open target null, reveal is
 * reveal-selected / parent-folder fallback, never the weights).
 * Argument: fixture path. Regenerate the fixture when the
 * served catalogue changes; a count change fails this suite
 * closed until the fixture and counts are updated together.
 */
public class ModelCatalogueTest {
  static int pass = 0, fail = 0;
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
  }

  public static void main(String[] a) throws Exception {
    if (a.length < 1) {
      System.out.println("ModelCatalogueTest: fixture path argument required");
      System.exit(2);
    }
    String doc = new String(Files.readAllBytes(Paths.get(a[0])),
        StandardCharsets.UTF_8);
    List<JavaDistroClient.Entry> entries =
        JavaDistroClient.parseCatalog(doc, a[0]);
    List<JavaDistroClient.Entry> models = new ArrayList<>();
    List<JavaDistroClient.Entry> apps = new ArrayList<>();
    for (JavaDistroClient.Entry e : entries)
      (e.isModel() ? models : apps).add(e);
    check("catalogue: 65 entries", entries.size() == 65);
    check("catalogue: 25 apps + 40 models",
        apps.size() == 25 && models.size() == 40);
    check("catalogue: count label states the split",
        JavaDistroClient.countLabel(entries)
            .equals("65 entries \u00b7 25 apps \u00b7 40 models"));
    Set<String> ids = new HashSet<>(), files = new HashSet<>();
    for (JavaDistroClient.Entry e : entries) ids.add(e.id);
    for (JavaDistroClient.Entry e : models) files.add(e.modelFile);
    check("catalogue: ids unique, modelFiles unique",
        ids.size() == entries.size() && files.size() == models.size());
    int embedding = 0, cluster = 0;
    for (JavaDistroClient.Entry e : models) {
      if (e.isEmbedding()) embedding++;
      if (e.cluster) cluster++;
    }
    check("catalogue: 3 embedding models, 3 cluster models",
        embedding == 3 && cluster == 3);

    Path modelsDir = Files.createTempDirectory("jd141-enumeration-models");
    JavaDistroClient.InstallInfo absent = new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.NOT_INSTALLED, null);
    for (JavaDistroClient.Entry e : models) {
      Path target = JavaDistroClient.modelPath(e, modelsDir);
      Files.write(target, new byte[0]); // exists, for open-location mapping
      JavaDistroClient.InstallInfo installed =
          new JavaDistroClient.InstallInfo(
              JavaDistroClient.InstallState.INSTALLED_MODEL, target, e.version);
      String legacy = JavaDistroClient.legacyModelFileName(e);
      boolean legacyOk = !legacy.isEmpty()
          && legacy.matches("[A-Za-z0-9._+\\-]+")
          && (legacy.endsWith(".bin") || legacy.endsWith(".gguf"))
          && JavaDistroClient.legacyModelFileNames(e).contains(legacy);
      boolean ok = e.isModel()
          && e.category.equals("Local LLMs")
          && e.modelFile.endsWith(".gguf")
          && !e.modelFile.contains("/") && !e.modelFile.contains("..")
          && e.sizeBytes > 0
          && e.sha256.matches("[0-9a-f]{64}")
          && e.downloadURL.startsWith("https://")
          && !e.license.isEmpty()
          && legacyOk
          && JavaDistroClient.fileNameFor(e).equals(e.modelFile)
          && JavaDistroClient.installKindFor(e)
              == JavaDistroClient.InstallKind.MODEL_FILE
          && target.equals(modelsDir.resolve(e.modelFile))
          && JavaDistroClient.primaryLabel(e, absent).equals("Install")
          && JavaDistroClient.primaryLabel(e, installed).equals("Launch")
          && JavaDistroClient.launchLabel(e, installed).equals("Launch")
          && JavaDistroClient.desktopOpenTarget(e, installed) == null
          && JavaDistroClient.desktopFallbackTarget(target).equals(modelsDir)
          && JavaDistroClient.revealCommand(target, "Mac OS X").equals(
              Arrays.asList("/usr/bin/open", "-R", target.toString()))
          && JavaDistroClient.openLocationTarget(installed, modelsDir)
              .equals(target)
          && e.detail().contains("Model file: " + e.modelFile);
      if (!ok)
        System.out.println("  defective: " + e.id + " modelFile=" + e.modelFile
            + " legacy=" + legacy + " license=" + e.license);
      check("model " + e.id + ": pin/gguf/legacy/no-os-open", ok);
    }
    System.out.println("ModelCatalogueTest: " + pass + " pass, " + fail
        + " fail (" + models.size() + " models enumerated)");
    if (fail > 0) System.exit(1);
  }
}
