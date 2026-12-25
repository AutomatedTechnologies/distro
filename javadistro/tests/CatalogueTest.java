package academy.javadistro.client;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class CatalogueTest {
  static int pass=0, fail=0;
  static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(ok)pass++; else fail++; }
  static JavaDistroClient.Entry e(String id,String name,String cat,String url){
    JavaDistroClient.Entry e=new JavaDistroClient.Entry();
    e.id=id; e.name=name; e.category=cat; e.version="1"; e.downloadURL=url;
    e.sha256="0000000000000000000000000000000000000000000000000000000000000000";
    e.sizeBytes=4; return e;
  }
  public static void main(String[] a) throws Exception {
    // sort + grouping
    List<JavaDistroClient.Entry> in=Arrays.asList(
      e("z","zeta","Utilities","https://x/z.zip"),
      e("b","Beta","development","https://x/b.zip"),
      e("a","alpha","Development","https://x/a.zip"),
      e("n","NoCat","","https://x/n.zip"),
      e("s","Spotify","Audio","https://x/Spotify.dmg"),
      e("j","JUnit 5","Development","https://x/junit.jar"));
    List<Object> rows=JavaDistroClient.sidebarRows(in);
    List<String> seq=new ArrayList<>();
    for(Object r:rows) seq.add(r instanceof String ? "["+r+"]" : ((JavaDistroClient.Entry)r).name);
    System.out.println("rows: "+seq);
    // 1.3.0 (2026-12-20): Available Updates header always at top,
    // empty-state row when no installs evidence; categories follow.
    check("categories A-Z, Other last", seq.equals(Arrays.asList(
      "[Available Updates]","[No updates available]","[Audio]","Spotify","[development]","alpha","Beta","JUnit 5","[Utilities]","zeta","[Other]","NoCat"))
      || seq.equals(Arrays.asList("[Available Updates]","[No updates available]","[Audio]","Spotify","[Development]","alpha","Beta","JUnit 5","[Utilities]","zeta","[Other]","NoCat")));
    check("sorted() alphabetical case-insensitive",
      JavaDistroClient.sorted(in).get(0).name.equals("alpha"));
    // search keeps alphabetical order (same filter rule as GUI)
    List<JavaDistroClient.Entry> vis=new ArrayList<>();
    for(JavaDistroClient.Entry x: JavaDistroClient.sorted(in))
      if((x.id+" "+x.name+" "+JavaDistroClient.categoryOf(x)).toLowerCase(Locale.US).contains("a")) vis.add(x);
    boolean alpha=true; for(int i=1;i<vis.size();i++)
      if(vis.get(i-1).name.compareToIgnoreCase(vis.get(i).name)>0) alpha=false;
    check("search results alphabetical", alpha && vis.size()>2);

    // installed detection
    Path dl=Files.createTempDirectory("jd-dl"), apps=Files.createTempDirectory("jd-apps");
    JavaDistroClient.Entry junit=e("junit-5","JUnit 5","Development",
      "https://repo1.maven.org/maven2/junit-platform-console-standalone-1.14.5.jar");
    byte[] jar="jar!".getBytes(StandardCharsets.UTF_8);
    Files.write(dl.resolve("junit-platform-console-standalone-1.14.5.jar"), jar);
    junit.sizeBytes=jar.length;
    junit.sha256=JavaDistroClient.sha256(dl.resolve("junit-platform-console-standalone-1.14.5.jar"));
    JavaDistroClient.InstallInfo info=JavaDistroClient.detectInstalled(junit,dl,Arrays.asList(apps));
    check("JUnit jar detected downloaded (pin verified)", info.present()
      && info.state==JavaDistroClient.InstallState.DOWNLOADED);
    check("JUnit jar label is Open, not Launch", JavaDistroClient.primaryLabel(junit,info).equals("Open"));
    // corrupt same-size file must not count
    Files.write(dl.resolve("junit-platform-console-standalone-1.14.5.jar"),
      "XXXX".getBytes(StandardCharsets.UTF_8));
    // mtime may collide; use fresh entry hash of original -> cache key differs by mtime only if changed; force new dir
    Path dl2=Files.createTempDirectory("jd-dl2");
    Files.write(dl2.resolve("junit-platform-console-standalone-1.14.5.jar"),
      "XXXX".getBytes(StandardCharsets.UTF_8));
    check("same-size wrong-hash artifact not installed",
      !JavaDistroClient.detectInstalled(junit,dl2,Arrays.asList(apps)).present());
    check("absent artifact label Install", JavaDistroClient.primaryLabel(junit,
      JavaDistroClient.detectInstalled(junit,Files.createTempDirectory("jd-empty"),
        Arrays.asList(apps))).equals("Install"));
    // dmg -> Launch
    JavaDistroClient.Entry sp=e("spotify","Spotify","Audio","https://x/Spotify.dmg");
    Files.write(dl.resolve("Spotify.dmg"), jar); sp.sizeBytes=jar.length;
    sp.sha256=JavaDistroClient.sha256(dl.resolve("Spotify.dmg"));
    check("dmg label Launch", JavaDistroClient.primaryLabel(sp,
      JavaDistroClient.detectInstalled(sp,dl,Arrays.asList(apps))).equals("Launch"));
    // installed .app by bundle id
    Path app=apps.resolve("Spotify.app/Contents"); Files.createDirectories(app);
    Files.write(app.resolve("Info.plist"), ("<plist><dict><key>CFBundleIdentifier</key>"
      +"<string>com.spotify.client</string></dict></plist>").getBytes(StandardCharsets.UTF_8));
    sp.bundleId="com.spotify.client";
    JavaDistroClient.InstallInfo appInfo=JavaDistroClient.detectInstalled(sp,
      Files.createTempDirectory("jd-empty2"), Arrays.asList(apps));
    check("installed .app detected by bundleId", appInfo.present()
      && appInfo.state==JavaDistroClient.InstallState.INSTALLED_APP);
    check("installed .app no version evidence label Reinstall (unknown, not Launch)", JavaDistroClient.primaryLabel(sp,appInfo).equals("Reinstall") && appInfo.versionUnknown(sp));

    // em dash end-to-end: raw UTF-8 bytes and \u2014 escape both parse to —
    String raw="{\"apps\":[{\"name\":\"Photos — Academy\",\"tagline\":\"framework — runner\"}]}";
    Map<String,Object> root=Json.asObject(Json.parse(
      new String(raw.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8)));
    Map<String,Object> app0=Json.asObject(Json.asArray(root.get("apps")).get(0));
    check("em dash raw UTF-8 round-trip", Json.str(app0,"name").equals("Photos — Academy")
      && Json.str(app0,"tagline").contains("—") && !Json.str(app0,"tagline").contains("?"));
    Map<String,Object> root2=Json.asObject(Json.parse(
      "{\"apps\":[{\"name\":\"Photos \\u2014 Academy\"}]}"));
    check("em dash \\u2014 escape round-trip",
      Json.str(Json.asObject(Json.asArray(root2.get("apps")).get(0)),"name")
        .equals("Photos — Academy"));
    System.out.println("CatalogueTest: "+pass+" pass, "+fail+" fail");
    if(fail>0) System.exit(1);
  }
}
