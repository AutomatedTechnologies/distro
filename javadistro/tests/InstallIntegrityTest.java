package academy.javadistro.client;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.CRC32;

/**
 * JavaDistro 1.3.3: install integrity. Rig defect 2026-12-25
 * 15:09 EST: Minion 0.4.4 installed, launch crash DYLD Library
 * missing, Electron Framework "file too short". Mechanism:
 * extraction wrote symlink entries as regular text files.
 * This suite crafts archives with unix modes (symlinks,
 * executables) byte by byte and pins: symlink fidelity,
 * size+CRC read-back verification, truncation/CRC refusal,
 * free-space preflight, prior bundle intact on corrupt
 * archive, large-file byte-identical install.
 */
public class InstallIntegrityTest {
  static int pass = 0, fail = 0;
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
  }

  static final class ZEntry {
    String name; byte[] data; int mode; long claimSize = -1; long claimCrc = -1;
    ZEntry(String n, byte[] d, int m) { name = n; data = d; mode = m; }
  }

  static void w16(ByteArrayOutputStream o, int v) {
    o.write(v & 0xff); o.write((v >> 8) & 0xff);
  }
  static void w32(ByteArrayOutputStream o, long v) {
    o.write((int) v & 0xff); o.write((int) (v >> 8) & 0xff);
    o.write((int) (v >> 16) & 0xff); o.write((int) (v >> 24) & 0xff);
  }

  /** Stored (uncompressed) zip with unix modes in central directory. */
  static byte[] makeZip(List<ZEntry> entries) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    List<long[]> central = new ArrayList<long[]>();
    List<byte[]> names = new ArrayList<byte[]>();
    for (ZEntry e : entries) {
      byte[] name = e.name.getBytes(StandardCharsets.UTF_8);
      CRC32 crc = new CRC32(); crc.update(e.data);
      long crcVal = e.claimCrc >= 0 ? e.claimCrc : crc.getValue();
      long size = e.claimSize >= 0 ? e.claimSize : e.data.length;
      long offset = out.size();
      w32(out, 0x04034b50L); w16(out, 20); w16(out, 0x800); w16(out, 0);
      w16(out, 0); w16(out, 0x21); w32(out, crcVal);
      w32(out, e.data.length); w32(out, size);
      w16(out, name.length); w16(out, 0);
      out.write(name); out.write(e.data);
      central.add(new long[]{crcVal, e.data.length, size, offset, e.mode});
      names.add(name);
    }
    long cdOff = out.size();
    for (int i = 0; i < entries.size(); i++) {
      long[] c = central.get(i); byte[] name = names.get(i);
      w32(out, 0x02014b50L); w16(out, 0x0314); w16(out, 20);
      w16(out, 0x800); w16(out, 0); w16(out, 0); w16(out, 0x21);
      w32(out, c[0]); w32(out, c[1]); w32(out, c[2]);
      w16(out, name.length); w16(out, 0); w16(out, 0); w16(out, 0);
      w16(out, 0); w32(out, c[4] << 16); w32(out, c[3]);
      out.write(name);
    }
    long cdSize = out.size() - cdOff;
    w32(out, 0x06054b50L); w16(out, 0); w16(out, 0);
    w16(out, entries.size()); w16(out, entries.size());
    w32(out, cdSize); w32(out, cdOff); w16(out, 0);
    return out.toByteArray();
  }

  static byte[] pattern(int n, int seed) {
    byte[] b = new byte[n];
    for (int i = 0; i < n; i++) b[i] = (byte) ((i * 31 + seed) & 0xff);
    return b;
  }
  static String sha(byte[] b) throws Exception {
    byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
    StringBuilder s = new StringBuilder();
    for (byte x : d) s.append(String.format("%02x", x));
    return s.toString();
  }

  static List<ZEntry> fixtureApp(byte[] big) {
    String base = "Fixture.app/Contents/";
    String fw = base + "Frameworks/Electron Framework.framework/";
    List<ZEntry> z = new ArrayList<ZEntry>();
    z.add(new ZEntry(base + "Info.plist",
        ("<?xml version=\"1.0\"?><plist><dict>"
        + "<key>CFBundleIdentifier</key>"
        + "<string>com.example.fixture</string>"
        + "<key>CFBundleShortVersionString</key><string>1.0</string>"
        + "</dict></plist>").getBytes(StandardCharsets.UTF_8), 0100644));
    z.add(new ZEntry(base + "MacOS/Fixture", pattern(4096, 7), 0100755));
    z.add(new ZEntry(fw + "Versions/A/Electron Framework", big, 0100755));
    z.add(new ZEntry(fw + "Versions/Current",
        "A".getBytes(StandardCharsets.UTF_8), 0120777));
    z.add(new ZEntry(fw + "Electron Framework",
        "Versions/Current/Electron Framework"
            .getBytes(StandardCharsets.UTF_8), 0120777));
    z.add(new ZEntry(fw + "Resources",
        "Versions/Current/Resources".getBytes(StandardCharsets.UTF_8),
        0120777));
    return z;
  }

  public static void main(String[] a) throws Exception {
    check("VERSION is 1.3.3", JavaDistroClient.VERSION.equals("1.3.3"));
    Path tmp = Files.createTempDirectory("jd-integrity");
    byte[] big = pattern(8 * 1024 * 1024 + 12345, 3);
    Path zip = tmp.resolve("fixture.zip");
    Files.write(zip, makeZip(fixtureApp(big)));

    List<JavaDistroClient.ZipManifestEntry> man =
        JavaDistroClient.readZipManifest(zip);
    check("manifest entries 6", man.size() == 6);
    long links = man.stream().filter(
        JavaDistroClient.ZipManifestEntry::isSymlink).count();
    check("manifest symlinks 3", links == 3);
    check("manifest big size exact", man.stream().anyMatch(
        e -> e.size == big.length && e.name.endsWith("Versions/A/Electron Framework")));

    Path staging = tmp.resolve("staging");
    Files.createDirectories(staging);
    JavaDistroClient.unzip(zip, staging, man);
    Path fwLink = staging.resolve(
        "Fixture.app/Contents/Frameworks/Electron Framework.framework/Electron Framework");
    check("framework link is symlink", Files.isSymbolicLink(fwLink));
    check("framework link target exact",
        Files.readSymbolicLink(fwLink).toString()
            .equals("Versions/Current/Electron Framework"));
    check("framework binary through link full size",
        Files.size(fwLink) == big.length);
    check("executable mode restored", Files.isExecutable(
        staging.resolve("Fixture.app/Contents/MacOS/Fixture")));
    boolean cleanOk = true;
    try { JavaDistroClient.verifyExtracted(staging, man, ""); }
    catch (IOException ex) { cleanOk = false; System.out.println(ex); }
    check("verifyExtracted clean pass", cleanOk);

    // Truncated extracted file: refuse, naming expected/actual.
    Path bigOut = staging.resolve(
        "Fixture.app/Contents/Frameworks/Electron Framework.framework/Versions/A/Electron Framework");
    try (OutputStream os = Files.newOutputStream(bigOut)) {
      os.write(big, 0, 35);
    }
    String truncMsg = "";
    try { JavaDistroClient.verifyExtracted(staging, man, ""); }
    catch (IOException ex) { truncMsg = ex.getMessage(); }
    check("truncated file refused with bytes",
        truncMsg.contains("expected " + big.length)
        && truncMsg.contains("actual 35"));

    // Same-size corruption: CRC refusal.
    byte[] corrupt = big.clone(); corrupt[1000] ^= 0x5a;
    Files.write(bigOut, corrupt);
    String crcMsg = "";
    try { JavaDistroClient.verifyExtracted(staging, man, ""); }
    catch (IOException ex) { crcMsg = ex.getMessage(); }
    check("CRC mismatch refused", crcMsg.contains("CRC mismatch"));

    // Symlink materialized as regular file (the 1.3.2 defect): refuse.
    Files.write(bigOut, big);
    Files.delete(fwLink);
    Files.write(fwLink, "Versions/Current/Electron Framework"
        .getBytes(StandardCharsets.UTF_8));
    String linkMsg = "";
    try { JavaDistroClient.verifyExtracted(staging, man, ""); }
    catch (IOException ex) { linkMsg = ex.getMessage(); }
    check("symlink-as-file refused", linkMsg.contains("must be a symlink"));

    // Free-space preflight.
    String spaceMsg = "";
    try {
      JavaDistroClient.checkFreeSpace(tmp, big.length, 1024);
    } catch (IOException ex) { spaceMsg = ex.getMessage(); }
    check("insufficient space STOP with numbers",
        spaceMsg.contains("Insufficient free space")
        && spaceMsg.contains("usable is 1024"));
    boolean spaceOk = true;
    try {
      JavaDistroClient.checkFreeSpace(tmp, big.length,
          big.length + 128L * 1024 * 1024);
    } catch (IOException ex) { spaceOk = false; }
    check("sufficient space passes", spaceOk);

    // End-to-end install over a prior bundle.
    Path apps = tmp.resolve("Applications");
    Path downloads = tmp.resolve("downloads");
    Files.createDirectories(apps.resolve("Fixture.app/Contents"));
    Files.write(apps.resolve("Fixture.app/Contents/old.txt"),
        "prior".getBytes(StandardCharsets.UTF_8));
    Files.createDirectories(downloads);
    JavaDistroClient.Entry e = new JavaDistroClient.Entry();
    e.id = "fixture"; e.name = "Fixture"; e.version = "1.0";
    e.bundleId = "com.example.fixture";
    e.downloadURL = "https://x/fixture.zip";
    JavaDistroClient.InstallResult r =
        JavaDistroClient.installArtifact(e, zip, apps, downloads);
    check("install lands in Applications",
        r.installedPath.equals(apps.resolve("Fixture.app")) && !r.fellBack);
    Path destLink = apps.resolve(
        "Fixture.app/Contents/Frameworks/Electron Framework.framework/Electron Framework");
    check("installed framework link is symlink",
        Files.isSymbolicLink(destLink));
    check("installed big file byte-identical",
        sha(Files.readAllBytes(apps.resolve(
          "Fixture.app/Contents/Frameworks/Electron Framework.framework/Versions/A/Electron Framework")))
          .equals(sha(big)));
    check("installed executable mode",
        Files.isExecutable(apps.resolve("Fixture.app/Contents/MacOS/Fixture")));

    // Corrupt archive (central directory claims more than data):
    // install refuses, prior bundle intact.
    List<ZEntry> bad = fixtureApp(pattern(100000, 9));
    bad.get(2).claimSize = 100000 + 5000;
    CRC32 full = new CRC32(); full.update(pattern(105000, 9));
    bad.get(2).claimCrc = full.getValue();
    Path badZip = tmp.resolve("bad.zip");
    Files.write(badZip, makeZip(bad));
    String priorHash = sha(Files.readAllBytes(apps.resolve(
        "Fixture.app/Contents/Frameworks/Electron Framework.framework/Versions/A/Electron Framework")));
    boolean refused = false;
    try {
      JavaDistroClient.installArtifact(e, badZip, apps, downloads);
    } catch (IOException ex) { refused = true; System.out.println(ex); }
    check("corrupt archive install refused", refused);
    check("prior bundle intact after refusal",
        sha(Files.readAllBytes(apps.resolve(
          "Fixture.app/Contents/Frameworks/Electron Framework.framework/Versions/A/Electron Framework")))
          .equals(priorHash)
        && Files.isSymbolicLink(destLink));

    System.out.println(pass + " pass, " + fail + " fail");
    if (fail > 0) System.exit(1);
  }
}
