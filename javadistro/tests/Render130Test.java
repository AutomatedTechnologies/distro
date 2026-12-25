package academy.javadistro.client;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Renders 1.3.0 states: updates present, updates empty, detail+Update. */
public class Render130Test {
  static int pass = 0, fail = 0;
  static void check(String n, boolean ok) {
    System.out.println((ok ? "PASS " : "FAIL ") + n);
    if (ok) pass++; else fail++;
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
  static JavaDistroClient.Entry e(String id, String name, String cat,
      String version, String url, String tagline) {
    JavaDistroClient.Entry e = new JavaDistroClient.Entry();
    e.id = id; e.name = name; e.category = cat; e.version = version;
    e.downloadURL = url; e.tagline = tagline; e.description = tagline;
    e.status = "testing"; e.license = "MIT"; e.minMacOS = "10.15";
    e.sha256 = "3849d1dc9b571be000fbb9ec5ed1f4a4b21a8d62db7188324c966724037738ea";
    e.sizeBytes = 30583703;
    return e;
  }
  static BufferedImage render(JPanel panel, int w, int h) {
    panel.setSize(w, h);
    layoutAll(panel); layoutAll(panel);
    BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    panel.paint(g); g.dispose();
    return img;
  }

  public static void main(String[] a) throws Exception {
    java.util.List<JavaDistroClient.Entry> sample = Arrays.asList(
      e("distro", "JavaDistro", "Distribution", "1.3.0",
        "https://x/JavaDistro-1.3.0.zip",
        "The Academy's application store — categorized, alphabetical, self-contained."),
      e("spotify", "Spotify", "Audio", "1.2.32.997",
        "https://x/Spotify.dmg", "Music streaming — Spotify for macOS Catalina."),
      e("junit-5", "JUnit 5", "Development", "5.14.5",
        "https://x/junit.jar", "Java test framework — console-standalone runner."),
      e("minion", "Minion", "Productivity", "0.4.4",
        "https://x/Minion.zip", "The Academy's Minion client — under its own name and mark."));
    Map<String, JavaDistroClient.InstallInfo> withUpdate = new HashMap<>();
    withUpdate.put("distro", new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/JavaDistro.app"), "1.2.1"));
    withUpdate.put("spotify", new JavaDistroClient.InstallInfo(
        JavaDistroClient.InstallState.INSTALLED_APP,
        Paths.get("/Applications/Spotify.app"), "1.2.32.997"));
    Map<String, JavaDistroClient.InstallInfo> noUpdate = new HashMap<>();
    noUpdate.put("spotify", withUpdate.get("spotify"));

    boolean skipWrites = Boolean.getBoolean("jd.skipWrites");
    String outDir = a.length > 0 ? a[0] : ".";
    Object[][] states = {
      {"updates-present", withUpdate, "distro"},
      {"updates-empty", noUpdate, "spotify"},
      {"detail-update", withUpdate, "distro"},
    };
    for (Object[] st : states) {
      String name = (String) st[0];
      @SuppressWarnings("unchecked")
      Map<String, JavaDistroClient.InstallInfo> installs =
          (Map<String, JavaDistroClient.InstallInfo>) st[1];
      for (int[] size : new int[][] {{1100, 720}, {430, 932}}) {
        JPanel panel = JavaDistroClient.previewRoot(sample, Theme.DARK,
            (String) st[2], installs, size[0], size[1]);
        BufferedImage img = render(panel, size[0], size[1]);
        String label = name + "-" + size[0] + "x" + size[1];
        java.util.List<String> btns = buttons(panel);
        System.out.println(label + " buttons=" + btns);
        if (name.equals("updates-empty"))
          check(label + " no Update button", !btns.contains("Update"));
        else
          check(label + " Update + Launch + Open Installed Location",
              btns.contains("Update") && btns.contains("Launch")
              && btns.contains("Open Installed Location"));
        Color corner = new Color(img.getRGB(6, 6));
        check(label + " dark surface", Theme.luminance(corner) < 0.15);
        // non-blank: many distinct colors in sidebar region
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < size[1]; y += 7)
          for (int x = 0; x < Math.min(348, size[0]); x += 7)
            colors.add(img.getRGB(x, y));
        check(label + " sidebar rendered (" + colors.size() + " colors)",
            colors.size() > 12);
        if (!skipWrites) {
          File out = new File(outDir + "/javadistro-1.3.0-" + label + ".png");
          ImageIO.write(img, "png", out);
          check(label + " png written", out.length() > 10000);
        }
      }
    }
    System.out.println("Render130Test: " + pass + " pass, " + fail + " fail");
    if (fail > 0) System.exit(1);
  }
}
