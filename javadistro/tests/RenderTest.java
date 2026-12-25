package academy.javadistro.client;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

public class RenderTest {
  static int pass=0, fail=0;
  static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(ok)pass++; else fail++; }
  static void layoutAll(Container c){ c.doLayout(); for(Component k:c.getComponents()) if(k instanceof Container) layoutAll((Container)k); }
  static String buttonText(Container c){
    for(Component k:c.getComponents()){
      if(k instanceof JButton && (((JButton)k).getText().equals("Launch")
          || ((JButton)k).getText().equals("Open")
          || ((JButton)k).getText().equals("Download"))) return ((JButton)k).getText();
      if(k instanceof Container){ String r=buttonText((Container)k); if(r!=null) return r; }
    } return null;
  }
  public static void main(String[] a) throws Exception {
    String json=new String(Files.readAllBytes(Paths.get(a[0])),"UTF-8");
    Map<String,Object> root=Json.asObject(Json.parse(json));
    java.util.List<JavaDistroClient.Entry> entries=new ArrayList<>();
    for(Object o: Json.asArray(root.get("apps"))){
      Map<String,Object> m=Json.asObject(o);
      JavaDistroClient.Entry e=new JavaDistroClient.Entry();
      e.id=Json.str(m,"id"); e.name=Json.str(m,"name"); e.category=Json.str(m,"category");
      e.license=Json.str(m,"license"); e.minMacOS=Json.str(m,"minMacOS");
      e.tagline=Json.str(m,"tagline"); e.description=Json.str(m,"description");
      e.status=Json.str(m,"status"); e.version=Json.str(m,"version");
      e.sha256=Json.str(m,"sha256"); e.downloadURL=Json.str(m,"downloadURL");
      e.iconURL=Json.str(m,"iconURL"); e.bundleId=Json.str(m,"bundleId");
      e.sizeBytes=Json.lng(m,"sizeBytes");
      if(e.description.isEmpty()) e.description=e.tagline;
      // render with corrected em dashes (catalogue correction packet)
      e.name=e.name.replace(" ? "," — "); e.tagline=e.tagline.replace(" ? "," — ");
      e.description=e.description.replace(" ? "," — ");
      entries.add(e);
    }
    check("18 entries", entries.size()==18);
    java.util.List<JavaDistroClient.Entry> sorted=JavaDistroClient.sorted(entries);
    int spotifyIdx=-1; for(int i=0;i<sorted.size();i++) if(sorted.get(i).id.equals("spotify")) spotifyIdx=i;
    Set<String> installed=new HashSet<>(Arrays.asList("spotify","junit-5"));
    for(String theme : new String[]{"dark","light"}){
      Theme.Palette p=theme.equals("dark")?Theme.DARK:Theme.LIGHT;
      JPanel panel=JavaDistroClient.previewRoot(entries,p,spotifyIdx,installed);
      layoutAll(panel); layoutAll(panel);
      BufferedImage img=new BufferedImage(1100,720,BufferedImage.TYPE_INT_RGB);
      Graphics2D g=img.createGraphics(); panel.paint(g); g.dispose();
      File out=new File(a[1]+"/javadistro-1.2.0-"+theme+".png");
      ImageIO.write(img,"png",out);
      Color corner=new Color(img.getRGB(6,6));
      System.out.printf("%s corner lum=%.3f button=%s%n",theme,Theme.luminance(corner),buttonText(panel));
      check(theme+" render written", out.length()>10000);
      check(theme+" primary button Launch (installed Spotify dmg)",
        "Launch".equals(buttonText(panel)));
      if(theme.equals("dark")){
        check("dark bg dark", Theme.luminance(corner)<0.15);
        check("dark text contrast", Theme.luminance(p.text)-Theme.luminance(p.window)>0.7);
      } else {
        check("light bg light", Theme.luminance(corner)>0.8);
        check("light text contrast", Theme.luminance(p.window)-Theme.luminance(p.text)>0.7);
      }
    }
    System.out.println("RenderTest: "+pass+" pass, "+fail+" fail");
    if(fail>0) System.exit(1);
  }
}
