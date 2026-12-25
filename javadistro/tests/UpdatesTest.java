package academy.javadistro.client;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * JavaDistro 1.3.1: Available Updates, install to /Applications,
 * launch-link resolution, About identity, fresh-install partial
 * cleanup. Version table uses the REAL live
 * catalogue versions (software/catalog.json, 20 apps, read
 * 2026-12-20). -Djd.skipWrites=true skips checks that write files
 * (sandboxed builder); the build script runs the full suite.
 */
public class UpdatesTest {
  static int pass = 0, fail = 0, skipped = 0;
  static final boolean SKIP_WRITES = Boolean.getBoolean("jd.skipWrites");
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
  }
  static void checkW(String n, boolean ok) {
    if (SKIP_WRITES) { skipped++; System.out.println("SKIP(write) " + n); return; }
    check(n, ok);
  }
  static JavaDistroClient.Entry e(String id, String name, String cat,
      String version, String url) {
    JavaDistroClient.Entry e = new JavaDistroClient.Entry();
    e.id = id; e.name = name; e.category = cat; e.version = version;
    e.downloadURL = url; e.tagline = name + " tagline"; e.status = "testing";
    e.license = "MIT"; e.minMacOS = "10.15";
    e.sha256 = "0000000000000000000000000000000000000000000000000000000000000000";
    e.sizeBytes = 4;
    return e;
  }
  static Integer cmp(String a, String b) {
    return JavaDistroClient.compareVersions(a, b);
  }

  public static void main(String[] a) throws Exception {
    // ---- version comparison: real live catalogue versions (20) ----
    String[][] live = {
      {"kismac", "test-build-20"}, {"spectacle", "spectacle-test-22"},
      {"macdown", "macdown-test-13"}, {"sequelpro", "sequelpro-test-8"},
      {"switchboard", "staged-v1-27"}, {"distro", "1.2.1"},
      {"minion", "0.4.4"}, {"airpods-max-diag", "apd-test-6"},
      {"snowfell", "snowfell-test-9"}, {"tachometer", "tachometer-test-1"},
      {"arcadia", "arcadia-test-1"}, {"googlephotos", "googlephotos-test-2"},
      {"macos-catalina-upgrade", "test-6"}, {"spotify", "1.2.32.997"},
      {"temurin-openjdk-21", "21.0.13.1+2"}, {"apache-maven", "3.10.3"},
      {"gradle", "9.9.4"}, {"junit-5", "5.14.5"},
      {"fleet-audit-cli", "0.1.0"}, {"macos-monterey-migration", "0.2.1"},
    };
    check("live table has 20 entries", live.length == 20);
    for (String[] row : live) {
      String v = row[1];
      check(row[0] + " " + v + " equal = no update",
          cmp(v, v) != null && cmp(v, v) == 0);
      // bump last numeric token: catalogue newer than installed v
      String bumped = bumpLast(v);
      check(row[0] + " " + bumped + " > " + v,
          cmp(bumped, v) != null && cmp(bumped, v) > 0);
      check(row[0] + " older catalogue = no update",
          cmp(v, bumped) != null && cmp(v, bumped) < 0);
    }
    check("spotify 1.2.37.701 > 1.2.32.997", cmp("1.2.37.701", "1.2.32.997") > 0);
    check("1.3.1 > 1.3.0 (this release)", cmp("1.3.1", "1.3.0") > 0);
    check("1.2 == 1.2.0", cmp("1.2", "1.2.0") == 0);
    check("v1.2.1 == 1.2.1", cmp("v1.2.1", "1.2.1") == 0);
    check("date 2026-12-20 > 2026-12-19", cmp("2026-12-20", "2026-12-19") > 0);
    check("test-6 > test-5", cmp("test-6", "test-5") > 0);
    check("incomparable alpha = unknown", cmp("test-build-20", "0.3.3") == null);
    check("different test family = unknown",
        cmp("spectacle-test-22", "macdown-test-13") == null);
    check("empty = unknown", cmp("", "1.0") == null && cmp("1.0", "") == null);
    check("beta suffix = unknown", cmp("1.0-beta", "1.0") == null);
    // MontereyMigration rig defect (2026-12-20 15:40 EST): bundle
    // CFBundleVersion is a bare build number ("3" in both 0.2.1 and
    // 0.2.2), CFBundleShortVersionString is the release version. A
    // bare integer is not comparable to a dotted release version.
    check("bare build number vs dotted version = unknown",
        cmp("0.2.2", "3") == null && cmp("3", "0.2.2") == null
        && cmp("1", "1") == 0);

    // ---- updates category population + empty state ----
    JavaDistroClient.Entry distro = e("distro", "JavaDistro", "Distribution",
        "1.3.1", "https://x/JavaDistro-1.3.1.zip");
    JavaDistroClient.Entry spot = e("spotify", "Spotify", "Audio",
        "1.2.32.997", "https://x/Spotify.dmg");
    JavaDistroClient.Entry junit = e("junit-5", "JUnit 5", "Development",
        "5.14.5", "https://x/junit.jar");
    List<JavaDistroClient.Entry> all = Arrays.asList(distro, spot, junit);
    Map<String, JavaDistroClient.InstallInfo> installs = new HashMap<>();
    installs.put("distro", new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/JavaDistro.app"), "1.2.1"));
    installs.put("spotify", new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/Spotify.app"), "1.2.32.997"));
    List<JavaDistroClient.Entry> updates =
        JavaDistroClient.updatesOf(all, installs);
    check("updates = only evidenced newer (distro)",
        updates.size() == 1 && updates.get(0).id.equals("distro"));
    List<Object> rows = JavaDistroClient.sidebarRows(all, installs);
    check("Available Updates header at top",
        rows.get(0).equals(JavaDistroClient.UPDATES_HEADER)
        && rows.get(1) == distro);
    check("updated app keeps category row",
        rows.stream().filter(r -> r == distro).count() == 2);
    check("primary label Update", JavaDistroClient.primaryLabel(distro,
        installs.get("distro")).equals("Update"));
    check("equal installed label Launch", JavaDistroClient.primaryLabel(spot,
        installs.get("spotify")).equals("Launch"));
    Map<String, JavaDistroClient.InstallInfo> none = new HashMap<>();
    List<Object> emptyRows = JavaDistroClient.sidebarRows(all, none);
    check("empty state row second",
        emptyRows.get(0).equals(JavaDistroClient.UPDATES_HEADER)
        && emptyRows.get(1).equals(JavaDistroClient.NO_UPDATES));
    check("unknown installed version never updates",
        !new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/JavaDistro.app"), "")
            .updateAvailable(distro));
    check("newer installed than catalogue never updates",
        !new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/JavaDistro.app"), "9.9.9")
            .updateAvailable(distro));

    // ---- launch-state semantics (1.3.1 identity+launch gate) ----
    // Minion case: present in /Applications, no plist version
    // evidence. Never Launch primary, never dressed as current.
    JavaDistroClient.Entry minion = e("minion", "Minion", "Productivity",
        "0.4.4", "https://x/Minion-0.4.4.zip");
    JavaDistroClient.InstallInfo minionUnknown =
        new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/Minion.app"), "");
    check("present, no version evidence = version unknown",
        minionUnknown.versionUnknown(minion)
        && !minionUnknown.updateAvailable(minion)
        && !minionUnknown.current(minion));
    check("unknown version primary Reinstall, not Launch",
        JavaDistroClient.primaryLabel(minion, minionUnknown)
            .equals("Reinstall"));
    check("unknown version detail states unknown + catalogue",
        JavaDistroClient.detailStatusText(minion, minionUnknown)
            .equals("installed · version unknown · catalogue 0.4.4"));
    check("unknown version pill states unknown",
        JavaDistroClient.detailPillText(minion, minionUnknown)
            .equals("installed · version unknown"));
    // incomparable evidence (bundle build stamp vs catalogue semver)
    JavaDistroClient.InstallInfo minionIncomparable =
        new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/Minion.app"), "build-7");
    check("incomparable version = unknown, primary Reinstall",
        minionIncomparable.versionUnknown(minion)
        && JavaDistroClient.primaryLabel(minion, minionIncomparable)
            .equals("Reinstall"));
    check("incomparable detail names evidence + unknown",
        JavaDistroClient.detailStatusText(minion, minionIncomparable)
            .equals("installed · version unknown (build-7)"
                + " · catalogue 0.4.4"));
    check("absent primary Install",
        JavaDistroClient.primaryLabel(minion,
            new JavaDistroClient.InstallInfo(
                JavaDistroClient.InstallState.NOT_INSTALLED, null))
            .equals("Install"));
    JavaDistroClient.InstallInfo minionNewer =
        new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/Minion.app"), "0.5.0");
    check("installed newer primary Launch",
        JavaDistroClient.primaryLabel(minion, minionNewer)
            .equals("Launch"));
    check("installed newer detail stated as newer",
        JavaDistroClient.detailStatusText(minion, minionNewer)
            .equals("installed 0.5.0 · newer than catalogue 0.4.4"));
    // Spotify rig case: self-updated 1.2.37.701, catalogue
    // 1.2.32.997. Detail pane evidences the installed version and
    // states newer-than-catalogue; never an update, never current.
    JavaDistroClient.InstallInfo spotNewer =
        new JavaDistroClient.InstallInfo(
            JavaDistroClient.InstallState.INSTALLED_APP,
            Paths.get("/Applications/Spotify.app"), "1.2.37.701");
    check("spotify installed newer detail evidences version",
        JavaDistroClient.detailStatusText(spot, spotNewer)
            .equals("installed 1.2.37.701"
                + " · newer than catalogue 1.2.32.997")
        && spotNewer.installedNewer(spot)
        && !spotNewer.updateAvailable(spot)
        && !spotNewer.current(spot));
    check("spotify installed newer pill + primary Launch",
        JavaDistroClient.detailPillText(spot, spotNewer)
            .equals("installed · newer than catalogue")
        && JavaDistroClient.primaryLabel(spot, spotNewer)
            .equals("Launch"));
    // count wording: zero updates never claimed as fact over unknowns
    Map<String, JavaDistroClient.InstallInfo> withUnknown =
        new HashMap<>();
    withUnknown.put("minion", minionUnknown);
    withUnknown.put("spotify", installs.get("spotify"));
    List<JavaDistroClient.Entry> minionAll =
        Arrays.asList(minion, spot, junit);
    check("summary qualifies zero updates with unknown count",
        JavaDistroClient.updatesSummary(minionAll, withUnknown)
            .equals("0 updates available · 1 version unknown"));
    check("sidebar empty state qualified by unknown",
        JavaDistroClient.noUpdatesText(minionAll, withUnknown)
            .equals("No known updates · 1 version unknown")
        && JavaDistroClient.sidebarRows(minionAll, withUnknown).get(1)
            .equals("No known updates · 1 version unknown"));
    check("summary clean when no unknowns",
        JavaDistroClient.updatesSummary(all, installs)
            .equals("1 update available"));
    Map<String, JavaDistroClient.InstallInfo> twoUnknown =
        new HashMap<>(withUnknown);
    twoUnknown.put("distro", new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/JavaDistro.app"), ""));
    check("summary plural unknowns",
        JavaDistroClient.updatesSummary(
            Arrays.asList(minion, distro, spot), twoUnknown)
            .equals("0 updates available · 2 versions unknown"));

    // ---- install-target resolution per artifact type ----
    check("zip -> app bundle kind", JavaDistroClient.installKindFor(distro)
        == JavaDistroClient.InstallKind.APP_BUNDLE);
    check("dmg -> app bundle kind", JavaDistroClient.installKindFor(spot)
        == JavaDistroClient.InstallKind.APP_BUNDLE);
    check("pkg -> installer kind", JavaDistroClient.installKindFor(
        e("p", "P", "Utilities", "1", "https://x/P.pkg"))
        == JavaDistroClient.InstallKind.INSTALLER_PKG);
    check("jar -> plain file kind", JavaDistroClient.installKindFor(junit)
        == JavaDistroClient.InstallKind.PLAIN_FILE);
    check("tar.gz -> plain file kind", JavaDistroClient.installKindFor(
        e("m", "Maven", "Development", "3.10.3", "https://x/maven.tar.gz"))
        == JavaDistroClient.InstallKind.PLAIN_FILE);

    // ---- legacy artifact + plist parsing (no writes) ----
    check("legacy version captured",
        JavaDistroClient.legacyVersion(distro, "JavaDistro-1.2.1.zip")
            .equals("1.2.1"));
    check("legacy non-match empty",
        JavaDistroClient.legacyVersion(distro, "Other-1.2.1.zip").isEmpty());
    String plist = "<plist><dict><key>CFBundleIdentifier</key>"
        + "<string>com.example.app</string><key>CFBundleVersion</key>"
        + "<string>spectacle-test-21</string>"
        + "<key>CFBundleShortVersionString</key><string>1.2</string>"
        + "</dict></plist>";
    check("plist CFBundleVersion parsed",
        JavaDistroClient.plistValue(plist, "CFBundleVersion")
            .equals("spectacle-test-21"));

    // ---- About identity (1.3.1): product name/version, no runtime ----
    check("about text is JavaDistro identity, no runtime version",
        JavaDistroClient.aboutText().equals(
            "JavaDistro\nVersion " + JavaDistroClient.VERSION
            + "\nDetroit Automation Academy")
        && !JavaDistroClient.aboutText().contains("17.0"));

    // ---- reveal-selected mapping (1.3.1): exact bundle, no parent ----
    check("reveal command macOS is open -R exact bundle path",
        JavaDistroClient.revealCommand(
            Paths.get("/Applications/Minion.app"), "Mac OS X")
            .equals(Arrays.asList("/usr/bin/open", "-R",
                "/Applications/Minion.app")));
    check("reveal command non-mac empty (Desktop.open parent fallback)",
        JavaDistroClient.revealCommand(
            Paths.get("/Applications/Minion.app"), "Linux").isEmpty());
    check("stale installed path open-location falls back to downloads",
        JavaDistroClient.openLocationTarget(
            new JavaDistroClient.InstallInfo(
                JavaDistroClient.InstallState.INSTALLED_APP,
                Paths.get("/Applications/Gone-131.app"), "0.4.4"),
            Paths.get("/tmp/jd131-downloads"))
            .equals(Paths.get("/tmp/jd131-downloads")));

    if (!SKIP_WRITES) {
      Path dl = Files.createTempDirectory("jd130-dl");
      Path apps = Files.createTempDirectory("jd130-apps");

      // zip containing nested .app -> /Applications (temp apps dir)
      Path zip = dl.resolve("JavaDistro-1.3.1.zip");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
        z.putNextEntry(new ZipEntry("JavaDistro-1.3.1/JavaDistro.app/Contents/Info.plist"));
        z.write(("<plist><dict><key>CFBundleIdentifier</key>"
            + "<string>com.detroitautomationacademy.distro</string>"
            + "<key>CFBundleShortVersionString</key><string>1.3.1</string>"
            + "</dict></plist>").getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
        z.putNextEntry(new ZipEntry("JavaDistro-1.3.1/JavaDistro.app/Contents/MacOS/JavaDistro"));
        z.write("#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
      }
      // pre-existing older bundle gets backed up, not silently deleted
      Path oldApp = apps.resolve("JavaDistro.app/Contents");
      Files.createDirectories(oldApp);
      Files.write(oldApp.resolve("Info.plist"),
          "<plist><dict><key>CFBundleShortVersionString</key><string>1.2.1</string></dict></plist>"
              .getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallResult r =
          JavaDistroClient.installArtifact(distro, zip, apps, dl);
      check("zip-app installs to Applications dir",
          !r.fellBack && r.installedPath.equals(apps.resolve("JavaDistro.app"))
          && Files.isRegularFile(r.installedPath.resolve("Contents/Info.plist")));
      check("installed launcher executable",
          Files.isExecutable(r.installedPath.resolve("Contents/MacOS/JavaDistro")));
      boolean backup = false;
      try (java.util.stream.Stream<Path> s = Files.list(dl)) {
        for (Path p : (Iterable<Path>) s::iterator)
          if (p.getFileName().toString().startsWith(".backup-JavaDistro.app"))
            backup = true;
      }
      check("replaced bundle backed up in downloads", backup);
      JavaDistroClient.InstallInfo detected =
          JavaDistroClient.detectInstalled(distro, dl, Arrays.asList(apps));
      check("detect installed 1.3.1, no update",
          detected.present() && detected.installedVersion.equals("1.3.1")
          && !detected.updateAvailable(distro));
      check("launch resolves to Applications bundle",
          JavaDistroClient.resolveLaunch(distro, dl, Arrays.asList(apps))
              .path.equals(apps.resolve("JavaDistro.app")));

      // partial-copy failure restore: partial dest replaced by backup
      Path partialDest = apps.resolve("Partial.app/Contents");
      Files.createDirectories(partialDest);
      Files.write(partialDest.resolve("Info.plist"),
          "partial".getBytes(StandardCharsets.UTF_8));
      Path backupApp = dl.resolve(".backup-Partial.app-1/Contents");
      Files.createDirectories(backupApp);
      Files.write(backupApp.resolve("Info.plist"),
          "original".getBytes(StandardCharsets.UTF_8));
      String restoreNote = JavaDistroClient.restoreBackup(
          dl.resolve(".backup-Partial.app-1"), apps.resolve("Partial.app"));
      check("restore replaces partial dest with backup",
          restoreNote.contains("restored")
          && new String(Files.readAllBytes(
              partialDest.resolve("Info.plist")), StandardCharsets.UTF_8)
              .equals("original"));

      // fresh-install mid-copy failure (1.3.1): partial dest created
      // by this install is removed; a pre-existing dest never is
      Path freshPartial = apps.resolve("Fresh.app/Contents");
      Files.createDirectories(freshPartial);
      Files.write(freshPartial.resolve("Info.plist"),
          "partial".getBytes(StandardCharsets.UTF_8));
      String cleanupNote = JavaDistroClient.cleanupPartialDest(
          apps.resolve("Fresh.app"), true);
      check("fresh partial dest removed, note names it",
          cleanupNote.contains("removed")
          && cleanupNote.contains("Fresh.app")
          && !Files.exists(apps.resolve("Fresh.app")));
      Path keptApp = apps.resolve("Kept.app/Contents");
      Files.createDirectories(keptApp);
      Files.write(keptApp.resolve("Info.plist"),
          "pre-existing".getBytes(StandardCharsets.UTF_8));
      check("pre-existing dest never cleaned up",
          JavaDistroClient.cleanupPartialDest(
              apps.resolve("Kept.app"), false).isEmpty()
          && Files.isRegularFile(keptApp.resolve("Info.plist")));

      // permission failure: applicationsDir is a regular file
      Path notDir = dl.resolve("not-a-dir");
      Files.write(notDir, "x".getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallResult rf =
          JavaDistroClient.installArtifact(distro, zip, notDir, dl);
      check("permission failure plain + fallback in downloads",
          rf.fellBack && rf.message.contains("Could not install to")
          && rf.installedPath.equals(dl.resolve("JavaDistro.app"))
          && Files.isDirectory(rf.installedPath));

      // zip without .app -> extracted under downloads, not /Applications
      JavaDistroClient.Entry cli = e("fleet-audit-cli", "Fleet Audit CLI",
          "Utilities", "0.1.0", "https://x/Fleet-Audit-CLI-0.1.0.zip");
      Path cliZip = dl.resolve("Fleet-Audit-CLI-0.1.0.zip");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(cliZip))) {
        z.putNextEntry(new ZipEntry("fleet-audit.sh"));
        z.write("#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
      }
      JavaDistroClient.InstallResult rc =
          JavaDistroClient.installArtifact(cli, cliZip, apps, dl);
      check("non-app zip extracts under downloads",
          rc.installedPath.equals(dl.resolve("fleet-audit-cli-0.1.0"))
          && Files.isRegularFile(rc.installedPath.resolve("fleet-audit.sh")));

      // jar plain file stays in downloads; manifest records version
      Path jar = dl.resolve("junit.jar");
      Files.write(jar, "jar!".getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallResult rj =
          JavaDistroClient.installArtifact(junit, jar, apps, dl);
      check("jar stays in downloads",
          rj.installedPath.equals(jar) && rj.message.contains("Plain file"));
      check("manifest recorded junit version",
          "5.14.5".equals(JavaDistroClient.readManifest(dl).get("junit-5.version")));

      // pkg handed to installer, artifact kept
      JavaDistroClient.Entry pkg = e("p", "P", "Utilities", "1.0",
          "https://x/P-1.0.pkg");
      Path pkgFile = dl.resolve("P-1.0.pkg");
      Files.write(pkgFile, "pkg!".getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallResult rp =
          JavaDistroClient.installArtifact(pkg, pkgFile, apps, dl);
      check("pkg installer target message",
          rp.installedPath.equals(pkgFile)
          && rp.message.contains("macOS Installer"));

      // dmg on non-mac: plain fallback, artifact kept (hdiutil absent)
      Path dmg = dl.resolve("Spotify.dmg");
      Files.write(dmg, "dmg!".getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallResult rd =
          JavaDistroClient.installArtifact(spot, dmg, apps, dl);
      check("dmg unmountable here: plain fallback",
          rd.fellBack && rd.installedPath.equals(dmg));

      // legacy downloads artifact recognized in place, update evidenced
      Path dl2 = Files.createTempDirectory("jd130-legacy");
      Files.write(dl2.resolve("JavaDistro-1.2.1.zip"),
          "old".getBytes(StandardCharsets.UTF_8));
      JavaDistroClient.InstallInfo legacy = JavaDistroClient.detectInstalled(
          distro, dl2, Arrays.asList(Files.createTempDirectory("jd130-none")));
      check("legacy 1.2.1 artifact recognized, update available",
          legacy.present() && legacy.installedVersion.equals("1.2.1")
          && legacy.updateAvailable(distro));
      check("legacy file not deleted",
          Files.isRegularFile(dl2.resolve("JavaDistro-1.2.1.zip")));

      // stale launch link reports plainly
      Path dl3 = Files.createTempDirectory("jd130-stale");
      JavaDistroClient.recordInstall(distro, dl3.resolve("Gone.app"), dl3);
      String staleMsg = "";
      try {
        JavaDistroClient.resolveLaunch(distro, dl3,
            Arrays.asList(Files.createTempDirectory("jd130-none2")));
      } catch (java.io.IOException ex) { staleMsg = ex.getMessage(); }
      check("stale launch names last path",
          staleMsg.contains("no longer exists") && staleMsg.contains("Gone.app"));

      // per-entry mapping (identity+launch gate): neighbouring
      // bundles in one /Applications; each entry's launch target
      // and Open Installed Location resolve to its OWN bundle,
      // revealed selected — never a neighbour or bare parent.
      Path mapApps = Files.createTempDirectory("jd131-map-apps");
      Path mapDl = Files.createTempDirectory("jd131-map-dl");
      String[][] mapRows = {
        {"minion", "Minion", "0.4.4", "com.example.minion", "Minion.app"},
        {"macos-monterey-migration", "MontereyMigration", "0.2.2",
         "com.example.monterey", "MontereyMigration.app"},
        {"distro", "JavaDistro", "1.3.1",
         "com.detroitautomationacademy.javadistro", "JavaDistro.app"},
      };
      for (String[] row : mapRows) {
        Path contents = mapApps.resolve(row[4] + "/Contents");
        Files.createDirectories(contents);
        Files.write(contents.resolve("Info.plist"),
            ("<plist><dict><key>CFBundleIdentifier</key><string>" + row[3]
             + "</string><key>CFBundleShortVersionString</key><string>"
             + row[2] + "</string></dict></plist>")
                .getBytes(StandardCharsets.UTF_8));
        JavaDistroClient.Entry entry = e(row[0], row[1], "Utilities",
            row[2], "https://x/" + row[4] + ".zip");
        entry.bundleId = row[3];
        JavaDistroClient.InstallInfo mapped = JavaDistroClient
            .resolveLaunch(entry, mapDl, Arrays.asList(mapApps));
        check("mapping " + row[0] + " launch target is own bundle",
            mapped.path.equals(mapApps.resolve(row[4]))
            && mapped.current(entry));
        if (row[0].equals("minion"))
          check("mapping minion open-location target is Minion.app, "
              + "not MontereyMigration.app or parent",
              JavaDistroClient.openLocationTarget(mapped, mapDl)
                  .equals(mapApps.resolve("Minion.app")));
      }
      // ---- detection-miss regression (rig 2026-12-20 15:40 EST) ----
      // MontereyMigration installed 0.2.1 (CFBundleVersion "3",
      // Short "0.2.1", exact bundleId, catalogue name with suffix),
      // catalogue 0.2.2. Manifest claims 0.2.2 and a pin-verified
      // 0.2.2 artifact sits in downloads: neither is an installed
      // update taken. Installed bundle evidence must win -> Update.
      Path monApps = Files.createTempDirectory("jd131-mon-apps");
      Path monDl = Files.createTempDirectory("jd131-mon-dl");
      writeBundle(monApps.resolve("MontereyMigration.app"),
          "com.detroitautomationacademy.monterey-migration", "3", "0.2.1");
      JavaDistroClient.Entry mon = e("macos-monterey-migration",
          "macOS Monterey Migration — MacBookAir5,2", "Utilities",
          "0.2.2", "https://x/MontereyMigration-0.2.2.zip");
      mon.bundleId = "com.detroitautomationacademy.monterey-migration";
      Path monZip = monDl.resolve("MontereyMigration-0.2.2.zip");
      Files.write(monZip, "mon022".getBytes(StandardCharsets.UTF_8));
      mon.sizeBytes = Files.size(monZip);
      mon.sha256 = JavaDistroClient.sha256(monZip);
      JavaDistroClient.recordInstall(mon,
          monApps.resolve("MontereyMigration.app"), monDl);
      JavaDistroClient.InstallInfo monInfo = JavaDistroClient
          .detectInstalled(mon, monDl, Arrays.asList(monApps));
      check("monterey rig: bundle 0.2.1 wins over manifest+pin 0.2.2",
          monInfo.present()
          && monInfo.state == JavaDistroClient.InstallState.INSTALLED_APP
          && monInfo.path.equals(monApps.resolve("MontereyMigration.app"))
          && monInfo.installedVersion.equals("0.2.1")
          && monInfo.updateAvailable(mon) && !monInfo.current(mon)
          && !monInfo.installedNewer(mon));
      Map<String, JavaDistroClient.InstallInfo> monInstalls =
          new HashMap<>();
      monInstalls.put(mon.id, monInfo);
      check("monterey rig: Update primary, detail, count, sidebar",
          JavaDistroClient.primaryLabel(mon, monInfo).equals("Update")
          && JavaDistroClient.detailStatusText(mon, monInfo)
              .equals("installed 0.2.1 · update 0.2.2")
          && JavaDistroClient.updatesOf(
              Arrays.asList(mon), monInstalls).size() == 1
          && JavaDistroClient.updatesSummary(
              Arrays.asList(mon), monInstalls)
              .equals("1 update available")
          && JavaDistroClient.sidebarRows(
              Arrays.asList(mon), monInstalls).get(1) == mon);

      // Bare CFBundleVersion only: build number is not a release
      // version -> unknown, Reinstall, never newer/current.
      Path bareApps = Files.createTempDirectory("jd131-bare-apps");
      writeBundle(bareApps.resolve("MontereyMigration.app"),
          "com.detroitautomationacademy.monterey-migration", "3", null);
      JavaDistroClient.InstallInfo bareInfo = JavaDistroClient
          .detectInstalled(mon,
              Files.createTempDirectory("jd131-bare-dl"),
              Arrays.asList(bareApps));
      check("bare CFBundleVersion only = unknown, Reinstall",
          bareInfo.present() && bareInfo.versionUnknown(mon)
          && !bareInfo.updateAvailable(mon) && !bareInfo.current(mon)
          && !bareInfo.installedNewer(mon)
          && JavaDistroClient.primaryLabel(mon, bareInfo)
              .equals("Reinstall"));

      // Catalina shape: CFBundleVersion "6", Short "test-6".
      JavaDistroClient.Entry cat = e("macos-catalina-upgrade",
          "macOS Catalina Upgrade — MacBookAir5,2", "Utilities",
          "test-6", "https://x/CatalinaUpgrade-test-6.zip");
      cat.bundleId = "com.detroitautomationacademy.catalina-upgrade";
      Path catApps = Files.createTempDirectory("jd131-cat-apps");
      writeBundle(catApps.resolve("CatalinaUpgrade.app"),
          cat.bundleId, "6", "test-6");
      JavaDistroClient.InstallInfo catInfo = JavaDistroClient
          .detectInstalled(cat,
              Files.createTempDirectory("jd131-cat-dl"),
              Arrays.asList(catApps));
      check("catalina Ver 6 / Short test-6 = current test-6",
          catInfo.installedVersion.equals("test-6")
          && catInfo.current(cat) && !catInfo.updateAvailable(cat));
      Path catOldApps = Files.createTempDirectory("jd131-catold-apps");
      writeBundle(catOldApps.resolve("CatalinaUpgrade.app"),
          cat.bundleId, "5", "test-5");
      JavaDistroClient.InstallInfo catOldInfo = JavaDistroClient
          .detectInstalled(cat,
              Files.createTempDirectory("jd131-catold-dl"),
              Arrays.asList(catOldApps));
      check("catalina Short test-5 vs catalogue test-6 = update",
          catOldInfo.installedVersion.equals("test-5")
          && catOldInfo.updateAvailable(cat));

      // Test-family shape: catalogue version stamped in
      // CFBundleVersion, upstream Short incomparable -> Ver chosen.
      JavaDistroClient.Entry spec = e("spectacle", "Spectacle",
          "Utilities", "spectacle-test-22",
          "https://x/Spectacle-test.zip");
      Path specApps = Files.createTempDirectory("jd131-spec-apps");
      writeBundle(specApps.resolve("Spectacle.app"),
          "com.detroitautomationacademy.spectacle",
          "spectacle-test-21", "1.2");
      JavaDistroClient.InstallInfo specInfo = JavaDistroClient
          .detectInstalled(spec,
              Files.createTempDirectory("jd131-spec-dl"),
              Arrays.asList(specApps));
      check("test-family CFBundleVersion chosen over upstream Short",
          specInfo.installedVersion.equals("spectacle-test-21")
          && specInfo.updateAvailable(spec));

      // Manifest claim re-verified: recorded .app exists outside
      // the scanned dirs, manifest says 0.2.2, bundle says 0.2.1.
      Path elsewhere = Files.createTempDirectory("jd131-elsewhere");
      writeBundle(elsewhere.resolve("MontereyMigration.app"),
          "com.detroitautomationacademy.monterey-migration",
          "3", "0.2.1");
      Path manDl = Files.createTempDirectory("jd131-man-dl");
      JavaDistroClient.recordInstall(mon,
          elsewhere.resolve("MontereyMigration.app"), manDl);
      JavaDistroClient.InstallInfo manInfo = JavaDistroClient
          .detectInstalled(mon, manDl,
              Arrays.asList(Files.createTempDirectory("jd131-man-none")));
      check("manifest .app claim re-verified against bundle plist",
          manInfo.installedVersion.equals("0.2.1")
          && manInfo.updateAvailable(mon));

      // Spotify bundle newer than catalogue wins over manifest +
      // pin-verified catalogue artifact in downloads.
      Path spotApps = Files.createTempDirectory("jd131-spot-apps");
      Path spotDl = Files.createTempDirectory("jd131-spot-dl");
      writeBundle(spotApps.resolve("Spotify.app"),
          "com.spotify.client", "1.2.37.701", "1.2.37.701");
      JavaDistroClient.Entry spotCat = e("spotify", "Spotify",
          "Audio", "1.2.32.997", "https://x/Spotify.dmg");
      spotCat.bundleId = "com.spotify.client";
      Path spotDmg = spotDl.resolve("Spotify.dmg");
      Files.write(spotDmg, "spot".getBytes(StandardCharsets.UTF_8));
      spotCat.sizeBytes = Files.size(spotDmg);
      spotCat.sha256 = JavaDistroClient.sha256(spotDmg);
      JavaDistroClient.recordInstall(spotCat, spotDmg, spotDl);
      JavaDistroClient.InstallInfo spotInfo = JavaDistroClient
          .detectInstalled(spotCat, spotDl, Arrays.asList(spotApps));
      check("spotify bundle 1.2.37.701 wins over manifest+pin",
          spotInfo.installedVersion.equals("1.2.37.701")
          && spotInfo.installedNewer(spotCat)
          && !spotInfo.updateAvailable(spotCat)
          && JavaDistroClient.detailStatusText(spotCat, spotInfo)
              .equals("installed 1.2.37.701"
                  + " · newer than catalogue 1.2.32.997")
          && JavaDistroClient.primaryLabel(spotCat, spotInfo)
              .equals("Launch"));
      // Audit L-1 shapes: [CFBundleVersion, Short] vs catalogue.
      // [2, 0.2.1] and the real rig [3, 0.2.1] both Update;
      // [3, 0.2.2] equal/Launch; a Version exact-string match must
      // not suppress an update Short evidences ([0.2.2, 0.2.1]).
      String[][] monShapes = {
        {"2", "0.2.1", "update"}, {"3", "0.2.2", "current"},
        {"0.2.2", "0.2.1", "update"},
      };
      for (String[] shape : monShapes) {
        Path shapeApps = Files.createTempDirectory("jd131-shape-apps");
        writeBundle(shapeApps.resolve("MontereyMigration.app"),
            mon.bundleId, shape[0], shape[1]);
        JavaDistroClient.InstallInfo shapeInfo = JavaDistroClient
            .detectInstalled(mon,
                Files.createTempDirectory("jd131-shape-dl"),
                Arrays.asList(shapeApps));
        boolean ok = shape[2].equals("update")
            ? shapeInfo.installedVersion.equals("0.2.1")
                && shapeInfo.updateAvailable(mon)
                && JavaDistroClient.primaryLabel(mon, shapeInfo)
                    .equals("Update")
            : shapeInfo.installedVersion.equals("0.2.2")
                && shapeInfo.current(mon)
                && !shapeInfo.updateAvailable(mon)
                && JavaDistroClient.primaryLabel(mon, shapeInfo)
                    .equals("Launch");
        check("monterey shape [Ver " + shape[0] + ", Short "
            + shape[1] + "] vs 0.2.2 = " + shape[2], ok);
      }

      // M-7 live-shape mapping table (audit 2026-12-20, catalogue
      // after bundleId fixes): id, catalogue name, catalogue
      // version, bundleId, bundle filename, CFBundleVersion,
      // CFBundleShortVersionString. Every .app entry must carry a
      // non-empty bundleId and detect its OWN bundle among
      // neighbours with installed version == catalogue.
      String[][] appTable = {
        {"kismac", "KisMac", "test-build-20",
         "com.detroitautomationacademy.kismac", "KisMac2.app",
         "test-build-20", "0.3.4"},
        {"spectacle", "Spectacle", "spectacle-test-22",
         "com.detroitautomationacademy.spectacle", "Spectacle.app",
         "spectacle-test-22", "1.2"},
        {"macdown", "MacDown", "macdown-test-13",
         "com.detroitautomationacademy.macdown", "MacDown.app",
         "macdown-test-13", "0.1"},
        {"sequelpro", "Sequel Pro", "sequelpro-test-8",
         "com.detroitautomationacademy.sequelpro", "Sequel Pro.app",
         "sequelpro-test-8", "1.2 Snapshot"},
        {"switchboard", "Workbench", "staged-v1-27",
         "com.detroitautomationacademy.workbench", "Workbench.app",
         "staged-v1-27", "1.27"},
        {"distro", "JavaDistro", "1.3.1",
         "com.detroitautomationacademy.javadistro", "JavaDistro.app",
         "1.3.1", "1.3.1"},
        {"minion", "Minion", "0.4.4",
         "com.detroitautomationacademy.minion", "Minion.app",
         "0.4.4", "0.4.4"},
        {"airpods-max-diag", "AirPods Max Diagnostics", "apd-test-6",
         "com.detroitautomationacademy.airpodsmaxdiag",
         "AirPodsMaxDiag.app", "apd-test-6", "1.0"},
        {"snowfell", "Snowfell", "snowfell-test-9",
         "com.detroitautomationacademy.snowfell", "Snowfell.app",
         "snowfell-test-9", "0.1.0"},
        {"tachometer", "Tachometer", "tachometer-test-1",
         "com.detroitautomationacademy.analytics", "Tachometer.app",
         "tachometer-test-1", "0.1.0"},
        {"arcadia", "Arcadia", "arcadia-test-1",
         "com.detroitautomationacademy.arcadia", "Arcadia.app",
         "arcadia-test-1", "1.0.0"},
        {"googlephotos", "Photos — Academy Build",
         "googlephotos-test-2",
         "com.detroitautomationacademy.googlephotos",
         "Academy Photos.app", "googlephotos-test-2", "1.0"},
        {"macos-catalina-upgrade",
         "macOS Catalina Upgrade — MacBookAir5,2", "test-6",
         "com.detroitautomationacademy.catalina-upgrade",
         "CatalinaUpgrade.app", "6", "test-6"},
        {"spotify", "Spotify", "1.2.32.997",
         "com.spotify.client", "Spotify.app",
         "1.2.32.997", "1.2.32.997"},
        {"macos-monterey-migration",
         "macOS Monterey Migration — MacBookAir5,2", "0.2.2",
         "com.detroitautomationacademy.monterey-migration",
         "MontereyMigration.app", "3", "0.2.2"},
      };
      // Non-.app catalogue entries: no bundle, bundleId empty.
      String[] nonAppIds = {"temurin-openjdk-21", "apache-maven",
        "gradle", "junit-5", "fleet-audit-cli"};
      check("M-7 table covers all 20 catalogue entries",
          appTable.length + nonAppIds.length == 20);
      check("M-7 every .app entry has non-empty bundleId + .app name",
          Arrays.stream(appTable).allMatch(row -> !row[3].isEmpty()
              && row[4].endsWith(".app")));
      check("M-7 ids unique across table",
          Arrays.stream(appTable).map(row -> row[0]).distinct().count()
              + Arrays.stream(nonAppIds).distinct().count() == 20);
      Path tableApps = Files.createTempDirectory("jd131-table-apps");
      Path tableDl = Files.createTempDirectory("jd131-table-dl");
      for (String[] row : appTable)
        writeBundle(tableApps.resolve(row[4]), row[3], row[5], row[6]);
      for (String[] row : appTable) {
        JavaDistroClient.Entry entry = e(row[0], row[1], "Utilities",
            row[2], "https://x/" + row[0]
                + (row[0].equals("spotify") ? ".dmg" : ".zip"));
        entry.bundleId = row[3];
        JavaDistroClient.InstallInfo info = JavaDistroClient
            .detectInstalled(entry, tableDl, Arrays.asList(tableApps));
        check("M-7 " + row[0] + " detects own " + row[4]
            + " at catalogue " + row[2],
            info.path != null
            && info.path.equals(tableApps.resolve(row[4]))
            && info.installedVersion.equals(row[2])
            && info.current(entry) && !info.updateAvailable(entry)
            && JavaDistroClient.primaryLabel(entry, info)
                .equals("Launch")
            && JavaDistroClient.openLocationTarget(info, tableDl)
                .equals(tableApps.resolve(row[4])));
      }
    } else {
      skipped += 50;
      System.out.println("SKIP(write) install/detect/launch file checks x21");
    }

    System.out.println("UpdatesTest: " + pass + " pass, " + fail + " fail, "
        + skipped + " skipped");
    if (fail > 0) System.exit(1);
  }

  static void writeBundle(Path app, String bundleId, String ver,
      String shortVer) throws Exception {
    Path contents = app.resolve("Contents");
    Files.createDirectories(contents);
    StringBuilder b = new StringBuilder("<plist><dict>");
    if (bundleId != null)
      b.append("<key>CFBundleIdentifier</key><string>")
       .append(bundleId).append("</string>");
    if (ver != null)
      b.append("<key>CFBundleVersion</key><string>")
       .append(ver).append("</string>");
    if (shortVer != null)
      b.append("<key>CFBundleShortVersionString</key><string>")
       .append(shortVer).append("</string>");
    b.append("</dict></plist>");
    Files.write(contents.resolve("Info.plist"),
        b.toString().getBytes(StandardCharsets.UTF_8));
  }

  static String bumpLast(String v) {
    int i = v.length() - 1;
    while (i >= 0 && Character.isDigit(v.charAt(i))) i--;
    long n = Long.parseLong(v.substring(i + 1));
    return v.substring(0, i + 1) + (n + 1);
  }
}
