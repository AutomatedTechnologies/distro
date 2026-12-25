package academy.javadistro.client;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * JavaDistro 1.3.3: allowDowngrade previous-version Install path.
 * Rig defect 2026-12-25 14:59 EST: with defective Minion 0.4.5
 * installed, "Minion (previous version)" 0.4.4 presented Launch
 * (opening 0.4.5) and no Install. Census 0179's launch-state claim
 * refuted. This suite pins the remedy state matrix, catalogue
 * parse + overlay carry of the flag, ordinary-entry behavior
 * unchanged, and per-entry mapping for all 24 catalogue entries
 * (live ids/versions/bundleIds read 2026-12-25, census 0179;
 * distro at the 1.3.3 this build publishes).
 */
public class DowngradeTest {
  static int pass = 0, fail = 0;
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
  }
  static JavaDistroClient.Entry e(String id, String name, String version,
      boolean allowDowngrade) {
    JavaDistroClient.Entry e = new JavaDistroClient.Entry();
    e.id = id; e.name = name; e.category = "Productivity";
    e.version = version; e.status = "testing"; e.license = "MIT";
    e.minMacOS = "10.13"; e.allowDowngrade = allowDowngrade;
    e.downloadURL = "https://x/" + id + ".zip";
    e.sha256 = "0000000000000000000000000000000000000000000000000000000000000000";
    e.sizeBytes = 4;
    return e;
  }
  static JavaDistroClient.InstallInfo installed(String version) {
    return new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/Minion.app"), version);
  }

  public static void main(String[] a) throws Exception {
    check("VERSION is 1.3.3", JavaDistroClient.VERSION.equals("1.3.3"));
    check("about text carries 1.3.3, no runtime version",
        JavaDistroClient.aboutText().equals(
            "JavaDistro\nVersion 1.3.3\nDetroit Automation Academy"));

    JavaDistroClient.Entry prev = e("minion-previous",
        "Minion (previous version)", "0.4.4", true);
    prev.bundleId = "com.detroitautomationacademy.minion";
    JavaDistroClient.Entry cur = e("minion", "Minion", "0.4.5", false);
    cur.bundleId = "com.detroitautomationacademy.minion";
    JavaDistroClient.Entry plain44 = e("minion-previous",
        "Minion (previous version)", "0.4.4", false);
    plain44.bundleId = "com.detroitautomationacademy.minion";

    // Rig state: defective 0.4.5 installed, previous entry flagged.
    JavaDistroClient.InstallInfo i45 = installed("0.4.5");
    check("installed 0.4.5 + entry 0.4.4 allowDowngrade = installedNewer",
        i45.installedNewer(prev) && !i45.updateAvailable(prev)
        && !i45.current(prev) && !i45.versionUnknown(prev));
    check("installed 0.4.5 + allowDowngrade 0.4.4 primary Install",
        JavaDistroClient.primaryLabel(prev, i45).equals("Install"));
    check("installed 0.4.5 + allowDowngrade: Launch not primary",
        !JavaDistroClient.primaryLabel(prev, i45).equals("Launch"));
    check("installed 0.4.5 + allowDowngrade: no secondary Launch",
        !JavaDistroClient.secondaryLaunchVisible(prev, i45));
    check("detail states installed newer + Install replaces with 0.4.4",
        JavaDistroClient.detailStatusText(prev, i45).equals(
            "installed 0.4.5 \u00b7 newer than catalogue 0.4.4"
            + " \u00b7 Install replaces it with 0.4.4"));
    check("pill states installed newer + Install 0.4.4",
        JavaDistroClient.detailPillText(prev, i45).equals(
            "installed newer \u00b7 Install 0.4.4"));
    check("allowDowngrade newer is not an Available Update",
        JavaDistroClient.updatesOf(Arrays.asList(prev, cur),
            Collections.singletonMap("minion-previous", i45)).isEmpty());

    // Installed 0.4.4: previous entry Launch, current entry Update.
    JavaDistroClient.InstallInfo i44 = installed("0.4.4");
    check("installed 0.4.4 + entry 0.4.4 allowDowngrade primary Launch",
        JavaDistroClient.primaryLabel(prev, i44).equals("Launch")
        && i44.current(prev));
    check("installed 0.4.4 + entry 0.4.4: no secondary Launch",
        !JavaDistroClient.secondaryLaunchVisible(prev, i44));
    check("installed 0.4.4 detail current wording unchanged",
        JavaDistroClient.detailStatusText(prev, i44)
            .equals("testing \u00b7 installed 0.4.4")
        && JavaDistroClient.detailPillText(prev, i44)
            .equals("installed \u00b7 testing"));
    check("installed 0.4.4 + entry 0.4.5 primary Update",
        JavaDistroClient.primaryLabel(cur, i44).equals("Update")
        && i44.updateAvailable(cur));
    check("installed 0.4.4 + entry 0.4.5 secondary Launch visible",
        JavaDistroClient.secondaryLaunchVisible(cur, i44));
    check("installed 0.4.5 + entry 0.4.5 primary Launch",
        JavaDistroClient.primaryLabel(cur, i45).equals("Launch")
        && i45.current(cur));

    // Absent / unknown on the flagged entry: unchanged semantics.
    JavaDistroClient.InstallInfo absent = new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.NOT_INSTALLED, null);
    check("absent + allowDowngrade primary Install, no secondary",
        JavaDistroClient.primaryLabel(prev, absent).equals("Install")
        && !JavaDistroClient.secondaryLaunchVisible(prev, absent));
    check("absent detail is catalogue status",
        JavaDistroClient.detailStatusText(prev, absent).equals("testing")
        && JavaDistroClient.detailPillText(prev, absent).equals("testing"));
    JavaDistroClient.InstallInfo unknown = installed("");
    check("unknown + allowDowngrade primary Reinstall, unknown stated",
        JavaDistroClient.primaryLabel(prev, unknown).equals("Reinstall")
        && JavaDistroClient.detailStatusText(prev, unknown).equals(
            "installed \u00b7 version unknown \u00b7 catalogue 0.4.4")
        && JavaDistroClient.detailPillText(prev, unknown)
            .equals("installed \u00b7 version unknown"));
    check("unknown + allowDowngrade secondary Launch visible",
        JavaDistroClient.secondaryLaunchVisible(prev, unknown));

    // Ordinary entry (flag absent): installed-newer still Launch,
    // wording byte-for-byte the 1.3.1 strings.
    check("installed 0.4.5 + entry 0.4.4 WITHOUT flag primary Launch",
        JavaDistroClient.primaryLabel(plain44, i45).equals("Launch"));
    check("without flag detail/pill are the 1.3.1 newer strings",
        JavaDistroClient.detailStatusText(plain44, i45).equals(
            "installed 0.4.5 \u00b7 newer than catalogue 0.4.4")
        && JavaDistroClient.detailPillText(plain44, i45)
            .equals("installed \u00b7 newer than catalogue"));
    check("without flag installed-newer: no secondary Launch",
        !JavaDistroClient.secondaryLaunchVisible(plain44, i45));

    // ---- catalogue parse: flag true / absent / false / non-boolean ----
    String sha = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    String doc = "{\"apps\":["
        + "{\"id\":\"minion-previous\",\"name\":\"Minion (previous version)\","
        + "\"version\":\"0.4.4\",\"sizeBytes\":92273189,\"sha256\":\"" + sha + "\","
        + "\"downloadURL\":\"https://x/Minion-1013-x64.zip\","
        + "\"bundleId\":\"com.detroitautomationacademy.minion\","
        + "\"allowDowngrade\":true},"
        + "{\"id\":\"minion\",\"name\":\"Minion\",\"version\":\"0.4.5\","
        + "\"sizeBytes\":92281592,\"sha256\":\"" + sha + "\","
        + "\"downloadURL\":\"https://x/Minion-1013-x64.zip\","
        + "\"bundleId\":\"com.detroitautomationacademy.minion\"},"
        + "{\"id\":\"explicit-false\",\"name\":\"F\",\"version\":\"1.0\","
        + "\"sizeBytes\":4,\"sha256\":\"" + sha + "\","
        + "\"downloadURL\":\"https://x/f.zip\",\"allowDowngrade\":false},"
        + "{\"id\":\"string-flag\",\"name\":\"S\",\"version\":\"1.0\","
        + "\"sizeBytes\":4,\"sha256\":\"" + sha + "\","
        + "\"downloadURL\":\"https://x/s.zip\",\"allowDowngrade\":\"true\"}"
        + "]}";
    List<JavaDistroClient.Entry> parsed =
        JavaDistroClient.parseCatalog(doc, "test://catalog");
    check("parse: allowDowngrade true carried",
        parsed.get(0).allowDowngrade);
    check("parse: absent flag defaults false", !parsed.get(1).allowDowngrade);
    check("parse: explicit false stays false", !parsed.get(2).allowDowngrade);
    check("parse: non-boolean flag reads false (fail-closed)",
        !parsed.get(3).allowDowngrade);
    check("parse: flagged entry with 0.4.5 installed presents Install",
        JavaDistroClient.primaryLabel(parsed.get(0), i45).equals("Install"));
    check("parse: unflagged entry with 0.4.5 installed presents Launch",
        JavaDistroClient.primaryLabel(parsed.get(1), i45).equals("Launch"));

    // ---- overlay merge: software catalogue wins, flag included ----
    JavaDistroClient.Entry richPrev = e("minion-previous",
        "Minion (previous version)", "0.4.4", false);
    richPrev.description = "store description";
    richPrev.iconURL = "https://x/minion.png";
    JavaDistroClient.Entry richMinion = e("minion", "Minion", "0.4.5", true);
    List<JavaDistroClient.Entry> rich =
        new ArrayList<>(Arrays.asList(richPrev, richMinion));
    JavaDistroClient.Entry corePrev = e("minion-previous",
        "Minion (previous version)", "0.4.4", true);
    corePrev.bundleId = "com.detroitautomationacademy.minion";
    JavaDistroClient.Entry coreMinion = e("minion", "Minion", "0.4.5", false);
    coreMinion.bundleId = "com.detroitautomationacademy.minion";
    JavaDistroClient.Entry coreOnly = e("core-only", "Core Only", "1.0", true);
    JavaDistroClient.overlayCatalog(rich,
        Arrays.asList(corePrev, coreMinion, coreOnly));
    check("overlay: software allowDowngrade true wins onto store entry",
        richPrev.allowDowngrade);
    check("overlay: software absent flag wins (store true cleared)",
        !richMinion.allowDowngrade);
    check("overlay: store description/icon stand",
        richPrev.description.equals("store description")
        && richPrev.iconURL.equals("https://x/minion.png"));
    check("overlay: core-only entry added with flag",
        rich.size() == 3 && rich.get(2).id.equals("core-only")
        && rich.get(2).allowDowngrade);
    check("overlay result: previous Install, current Launch at 0.4.5",
        JavaDistroClient.primaryLabel(richPrev, i45).equals("Install")
        && JavaDistroClient.primaryLabel(richMinion, i45).equals("Launch"));

    // ---- mapping: all 24 catalogue entries resolve to own bundle ----
    // id, name, catalogue version, bundleId, bundle filename fixture,
    // installed version fixture (Minion.app carries 0.4.5, so both
    // Minion entries resolve to that one bundle at 0.4.5).
    String[][] table = {
      {"kismac", "KisMac", "test-build-21",
       "com.detroitautomationacademy.kismac", "KisMac2.app", "test-build-21"},
      {"spectacle", "Spectacle", "spectacle-test-22",
       "com.detroitautomationacademy.spectacle", "Spectacle.app",
       "spectacle-test-22"},
      {"macdown", "MacDown", "macdown-test-14",
       "com.detroitautomationacademy.macdown", "MacDown.app",
       "macdown-test-14"},
      {"sequelpro", "Sequel Pro", "sequelpro-test-9",
       "com.detroitautomationacademy.sequelpro", "Sequel Pro.app",
       "sequelpro-test-9"},
      {"switchboard", "Workbench", "staged-v1-28",
       "com.detroitautomationacademy.workbench", "Workbench.app",
       "staged-v1-28"},
      {"distro", "JavaDistro", "1.3.3",
       "com.detroitautomationacademy.javadistro", "JavaDistro.app", "1.3.3"},
      {"minion", "Minion", "0.4.5",
       "com.detroitautomationacademy.minion", "Minion.app", "0.4.5"},
      {"minion-previous", "Minion (previous version)", "0.4.4",
       "com.detroitautomationacademy.minion", "Minion.app", "0.4.5"},
      {"airpods-max-diag", "AirPods Max Diagnostics", "apd-test-8",
       "com.detroitautomationacademy.airpodsmaxdiag",
       "AirPodsMaxDiag.app", "apd-test-8"},
      {"snowfell", "Snowfell", "snowfell-test-10",
       "com.detroitautomationacademy.snowfell", "Snowfell.app",
       "snowfell-test-10"},
      {"tachometer", "Tachometer", "tachometer-test-2",
       "com.detroitautomationacademy.analytics", "Tachometer.app",
       "tachometer-test-2"},
      {"arcadia", "Arcadia", "arcadia-test-2",
       "com.detroitautomationacademy.arcadia", "Arcadia.app", "arcadia-test-2"},
      {"macos-catalina-upgrade", "macOS Catalina Upgrade",
       "test-7", "com.detroitautomationacademy.catalina-upgrade",
       "CatalinaUpgrade.app", "test-7"},
      {"spotify", "Spotify", "1.2.32.997",
       "com.spotify.client", "Spotify.app", "1.2.32.997"},
      {"fleet-audit-cli", "Fleet Audit CLI", "0.2.1",
       "com.detroitautomationacademy.fleet-audit-cli",
       "FleetAuditCLI.app", "0.2.1"},
      {"macos-monterey-migration", "macOS Monterey Migration", "0.2.6",
       "com.detroitautomationacademy.monterey-migration",
       "MontereyMigration.app", "0.2.6"},
      {"google-antigravity", "Google Antigravity", "2.42.0",
       "com.google.antigravity", "Antigravity.app", "2.42.0"},
      {"minioncli", "MinionCLI", "0.1.0",
       "com.detroitautomationacademy.minioncli", "MinionCLI.app", "0.1.0"},
      {"padcheck", "PadCheck", "0.1.0",
       "com.detroitautomationacademy.padcheck", "PadCheck.app", "0.1.0"},
      {"zeroenvelope", "ZeroEnvelope", "0.1.0",
       "com.detroitautomationacademy.zeroenvelope", "ZeroEnvelope.app",
       "0.1.0"},
    };
    String[][] nonApp = {
      {"temurin-openjdk-21", "Eclipse Temurin OpenJDK 21 LTS", "21.0.13.1+2"},
      {"apache-maven", "Apache Maven", "3.10.3"},
      {"gradle", "Gradle", "9.9.4"},
      {"junit-5", "JUnit 5", "5.14.5"},
    };
    check("mapping table covers all 24 catalogue entries",
        table.length + nonApp.length == 24);
    check("mapping ids unique across 24",
        Arrays.stream(table).map(r -> r[0]).distinct().count()
            + Arrays.stream(nonApp).map(r -> r[0]).distinct().count() == 24);
    Path apps = Files.createTempDirectory("jd132-apps");
    Path dl = Files.createTempDirectory("jd132-dl");
    Set<String> written = new HashSet<>();
    for (String[] row : table) {
      if (written.add(row[4]))
        writeBundle(apps.resolve(row[4]), row[3], row[5]);
    }
    check("19 distinct bundles for 20 bundle entries (Minion shared)",
        written.size() == 19);
    for (String[] row : table) {
      JavaDistroClient.Entry entry = e(row[0], row[1], row[2],
          row[0].equals("minion-previous"));
      entry.bundleId = row[3];
      JavaDistroClient.InstallInfo info = JavaDistroClient.detectInstalled(
          entry, dl, Arrays.asList(apps));
      JavaDistroClient.InstallInfo launch = JavaDistroClient.resolveLaunch(
          entry, dl, Arrays.asList(apps));
      String wantLabel = row[0].equals("minion-previous")
          ? "Install" : "Launch";
      check("mapping " + row[0] + " launch+location resolve to own "
              + row[4] + ", primary " + wantLabel,
          info.path != null && info.path.equals(apps.resolve(row[4]))
          && launch.path.equals(apps.resolve(row[4]))
          && JavaDistroClient.openLocationTarget(info, dl)
              .equals(apps.resolve(row[4]))
          && JavaDistroClient.revealCommand(info.path, "Mac OS X").equals(
              Arrays.asList("/usr/bin/open", "-R",
                  apps.resolve(row[4]).toString()))
          && info.installedVersion.equals(row[5])
          && JavaDistroClient.primaryLabel(entry, info).equals(wantLabel)
          && !JavaDistroClient.secondaryLaunchVisible(entry, info));
    }
    for (String[] row : nonApp) {
      JavaDistroClient.Entry entry = e(row[0], row[1], row[2], false);
      JavaDistroClient.InstallInfo info = JavaDistroClient.detectInstalled(
          entry, dl, Arrays.asList(apps));
      check("mapping " + row[0] + " non-app absent: Install, "
              + "location falls back to downloads, no neighbour bundle",
          !info.present()
          && JavaDistroClient.primaryLabel(entry, info).equals("Install")
          && JavaDistroClient.openLocationTarget(info, dl).equals(dl));
    }

    System.out.println("DowngradeTest: " + pass + " pass, " + fail + " fail");
    if (fail > 0) System.exit(1);
  }

  static void writeBundle(Path app, String bundleId, String version)
      throws Exception {
    Path contents = app.resolve("Contents");
    Files.createDirectories(contents);
    String plist = "<plist><dict>"
        + "<key>CFBundleIdentifier</key><string>" + bundleId + "</string>"
        + "<key>CFBundleVersion</key><string>" + version + "</string>"
        + "<key>CFBundleShortVersionString</key><string>" + version
        + "</string></dict></plist>";
    Files.write(contents.resolve("Info.plist"),
        plist.getBytes(StandardCharsets.UTF_8));
  }
}
