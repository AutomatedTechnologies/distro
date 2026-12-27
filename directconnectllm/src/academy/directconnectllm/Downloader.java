package academy.directconnectllm;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/**
 * Direct download from the entry's vendor URL with resume
 * (.part + HTTP Range), free-space preflight, cancel, and
 * size + SHA-256 verification before the file is moved into
 * place. A partial, cancelled, or pin-mismatched download never
 * presents as installed. Cancel keeps the .part for resume;
 * a pin mismatch deletes it (corrupt bytes must not resume).
 */
final class Downloader {
  interface Progress { void onProgress(long done, long total); }

  static final class Cancelled extends IOException {
    Cancelled() { super("download cancelled; partial kept for resume"); }
  }

  private volatile boolean cancelled;
  void cancel() { cancelled = true; }
  boolean isCancelled() { return cancelled; }

  /**
   * Download m into modelsDir/<modelFile>. urlOverride is for tests
   * (mock server); production passes null and the pinned vendor URL
   * is used. Returns the installed path after verification.
   */
  Path download(Model m, Path modelsDir, String urlOverride, Progress progress)
      throws IOException {
    if (!m.downloadable())
      throw new IOException("not downloadable: " + m.name
          + (m.gated ? " (gated family)" : " (no pin)"));
    Files.createDirectories(modelsDir);
    Path target = m.installedPath(modelsDir);
    Path part = modelsDir.resolve(m.modelFileName() + ".part");
    long have = Files.isRegularFile(part) ? Files.size(part) : 0;
    if (have > m.sizeBytes) { Files.delete(part); have = 0; }

    // Free-space preflight: remaining bytes plus headroom.
    long remaining = m.sizeBytes - have;
    long usable = Files.getFileStore(modelsDir).getUsableSpace();
    if (usable < remaining)
      throw new IOException("not enough free space: need "
          + Model.human(remaining) + " more, " + Model.human(usable)
          + " usable on the models volume");

    if (have == m.sizeBytes) {
      verifyAndInstall(m, part, target);
      if (progress != null) progress.onProgress(m.sizeBytes, m.sizeBytes);
      return target;
    }

    String url = urlOverride != null ? urlOverride : m.downloadURL;
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(20000);
    c.setReadTimeout(60000);
    c.setInstanceFollowRedirects(true);
    c.setRequestProperty("User-Agent", "DirectConnectLLM/0.2.0");
    if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
    int code = c.getResponseCode();
    boolean append;
    if (code == 206) {
      append = have > 0;
    } else if (code == 200) {
      append = false;               // server ignored Range: restart
      have = 0;
    } else if (code == 416 && have == m.sizeBytes) {
      verifyAndInstall(m, part, target);
      return target;
    } else {
      throw new IOException("HTTP " + code + " from " + url);
    }

    long done = have;
    try (InputStream in = c.getInputStream();
         OutputStream out = Files.newOutputStream(part,
             append ? new java.nio.file.OpenOption[]{
                 java.nio.file.StandardOpenOption.CREATE,
                 java.nio.file.StandardOpenOption.APPEND}
                    : new java.nio.file.OpenOption[]{
                 java.nio.file.StandardOpenOption.CREATE,
                 java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                 java.nio.file.StandardOpenOption.WRITE})) {
      byte[] buf = new byte[262144];
      int n;
      while ((n = in.read(buf)) >= 0) {
        if (cancelled) throw new Cancelled();
        out.write(buf, 0, n);
        done += n;
        if (done > m.sizeBytes)
          throw new IOException("server sent more than the pinned size ("
              + done + " > " + m.sizeBytes + "); refusing");
        if (progress != null) progress.onProgress(done, m.sizeBytes);
      }
    } catch (Cancelled e) {
      throw e;                      // .part kept for resume
    } catch (IOException e) {
      if (cancelled) throw new Cancelled();
      throw e;                      // .part kept; resume continues it
    }
    if (done != m.sizeBytes)
      throw new IOException("incomplete download: " + done + " of "
          + m.sizeBytes + " bytes; partial kept for resume");
    verifyAndInstall(m, part, target);
    return target;
  }

  private void verifyAndInstall(Model m, Path part, Path target)
      throws IOException {
    long size = Files.size(part);
    if (size != m.sizeBytes) {
      throw new IOException("size mismatch: " + size + " bytes, pin is "
          + m.sizeBytes + "; not installed, partial kept for resume");
    }
    String sha = sha256(part);
    if (!sha.equals(m.sha256)) {
      Files.deleteIfExists(part);
      throw new IOException("SHA-256 mismatch: got " + sha + ", pin is "
          + m.sha256 + "; partial deleted, nothing installed");
    }
    try {
      Files.move(part, target, StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    } catch (java.nio.file.AtomicMoveNotSupportedException e) {
      Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    }
    // This app hashed these exact bytes at download; record that
    // provenance so copy can distinguish it from a pre-existing
    // same-size file this app has never verified.
    Catalogue.recordShaProvenance(m, target.getParent(), "download");
  }

  static String sha256(Path f) throws IOException {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      try (InputStream in = Files.newInputStream(f)) {
        byte[] buf = new byte[262144];
        int n;
        while ((n = in.read(buf)) >= 0) md.update(buf, 0, n);
      }
      StringBuilder b = new StringBuilder();
      for (byte x : md.digest()) b.append(String.format("%02x", x));
      return b.toString();
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }
}
