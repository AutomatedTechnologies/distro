package academy.javadistro.client;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.*;

public class ThemeTest {
  static int pass=0, fail=0;
  static void check(String name, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+name); if(ok)pass++; else fail++; }
  static JPanel sample(){
    JPanel root=new JPanel(new BorderLayout(10,0));
    root.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
    DefaultListModel<String> m=new DefaultListModel<>();
    m.addElement("JavaDistro  1.1.0"); m.addElement("Minion  0.4.4"); m.addElement("KisMac  test-build-20");
    JList<String> list=new JList<>(m); list.setSelectedIndex(0);
    list.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,14));
    JTextField search=new JTextField("Search apps");
    JPanel left=new JPanel(new BorderLayout(0,6));
    left.add(search,BorderLayout.NORTH); left.add(new JScrollPane(list),BorderLayout.CENTER);
    left.setPreferredSize(new Dimension(280,0));
    JTextArea detail=new JTextArea("JavaDistro  1.1.0\n\nThe Academy application store client, with full Dark Mode support.\n\nCategory:  Distribution\nLicense:   Academy License (revocable)\nmacOS:     10.14+\nStatus:    release-candidate");
    detail.setEditable(false); detail.setLineWrap(true); detail.setWrapStyleWord(true);
    detail.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,13));
    JProgressBar bar=new JProgressBar(0,100); bar.setValue(56); bar.setStringPainted(true); bar.setString("56%");
    JLabel status=new JLabel("18 apps — catalogue loaded");
    JButton refresh=new JButton("Refresh"), get=new JButton("Download"), cancel=new JButton("Cancel");
    cancel.setEnabled(false);
    JComboBox<String> appearance=new JComboBox<>(new String[]{"Auto","Light","Dark"});
    JPanel buttons=new JPanel(); buttons.add(new JLabel("Appearance:")); buttons.add(appearance);
    buttons.add(refresh); buttons.add(get); buttons.add(cancel);
    JPanel bottom=new JPanel(new BorderLayout(0,4));
    bottom.add(bar,BorderLayout.NORTH); bottom.add(status,BorderLayout.CENTER); bottom.add(buttons,BorderLayout.SOUTH);
    JPanel right=new JPanel(new BorderLayout(0,6));
    right.add(new JScrollPane(detail),BorderLayout.CENTER); right.add(bottom,BorderLayout.SOUTH);
    root.add(left,BorderLayout.WEST); root.add(right,BorderLayout.CENTER);
    root.setSize(920,600);
    return root;
  }
  static double[] render(Theme.Palette p, String path) throws Exception {
    Theme.applyDefaults(p);
    JPanel root=sample();
    Theme.apply(root,p);
    root.doLayout(); layoutAll(root);
    BufferedImage img=new BufferedImage(920,600,BufferedImage.TYPE_INT_RGB);
    Graphics2D g=img.createGraphics();
    root.paint(g); g.dispose();
    ImageIO.write(img,"png",new File(path));
    // sample window background (corner) and detail text contrast via palette
    Color corner=new Color(img.getRGB(4,4));
    return new double[]{Theme.luminance(corner), Theme.luminance(p.text), Theme.luminance(p.window)};
  }
  static void layoutAll(Container c){ c.doLayout(); for(Component k:c.getComponents()) if(k instanceof Container) layoutAll((Container)k); }
  public static void main(String[] a) throws Exception {
    check("parse Dark", Theme.parseAppleInterfaceStyle("Dark"));
    check("parse Dark newline", Theme.parseAppleInterfaceStyle("Dark\n"));
    check("parse absent=light", !Theme.parseAppleInterfaceStyle(null));
    check("parse empty=light", !Theme.parseAppleInterfaceStyle(""));
    check("parse Light=light", !Theme.parseAppleInterfaceStyle("Light"));
    check("resolve AUTO dark", Theme.resolve(Theme.Mode.AUTO,true)==Theme.DARK);
    check("resolve AUTO light", Theme.resolve(Theme.Mode.AUTO,false)==Theme.LIGHT);
    check("resolve DARK overrides light system", Theme.resolve(Theme.Mode.DARK,false)==Theme.DARK);
    check("resolve LIGHT overrides dark system", Theme.resolve(Theme.Mode.LIGHT,true)==Theme.LIGHT);
    Preferences prefs=Preferences.userRoot().node("academy/javadistro/themetest");
    Theme.saveMode(prefs,Theme.Mode.DARK);
    check("persistence DARK round-trip", Theme.loadMode(prefs)==Theme.Mode.DARK);
    Theme.saveMode(prefs,Theme.Mode.AUTO);
    check("persistence AUTO round-trip", Theme.loadMode(prefs)==Theme.Mode.AUTO);
    prefs.removeNode();
    String dir=a.length>0?a[0]:".";
    double[] light=render(Theme.LIGHT,dir+"/javadistro-light.png");
    double[] dark=render(Theme.DARK,dir+"/javadistro-dark.png");
    System.out.printf("light corner lum=%.3f text lum=%.3f window lum=%.3f%n",light[0],light[1],light[2]);
    System.out.printf("dark  corner lum=%.3f text lum=%.3f window lum=%.3f%n",dark[0],dark[1],dark[2]);
    check("rendered dark background darker than light", dark[0]<light[0]);
    check("dark text contrast", dark[1]-dark[2]>0.7);
    check("light text contrast", light[2]-light[1]>0.7);
    System.out.println("ThemeTest: "+pass+" pass, "+fail+" fail");
    if(fail>0) System.exit(1);
  }
}
