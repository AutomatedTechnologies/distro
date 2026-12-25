package academy.javadistro.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.JScrollBar;
import javax.swing.plaf.basic.BasicScrollBarUI;

/**
 * JavaDistro designed components (1.1.1 redraft).
 *
 * One brass accent, warm charcoal / warm paper surfaces, ruled rows,
 * quiet pills. Every component paints itself from Theme.Palette;
 * nothing here hard-codes a color.
 */
final class Design {
  private Design() { }

  interface Themable { void setPalette(Theme.Palette p); }

  // ---- type scale ----
  static Font wordmark() { return new Font(Font.SANS_SERIF, Font.BOLD, 19); }
  static Font eyebrow()  { return new Font(Font.SANS_SERIF, Font.BOLD, 10); }
  static Font title()    { return new Font(Font.SANS_SERIF, Font.BOLD, 27); }
  static Font subtitle() { return new Font(Font.SANS_SERIF, Font.PLAIN, 14); }
  static Font body()     { return new Font(Font.SANS_SERIF, Font.PLAIN, 13); }
  static Font bodyBold() { return new Font(Font.SANS_SERIF, Font.BOLD, 13); }
  static Font rowName()  { return new Font(Font.SANS_SERIF, Font.BOLD, 14); }
  static Font rowSub()   { return new Font(Font.SANS_SERIF, Font.PLAIN, 12); }
  static Font small()    { return new Font(Font.SANS_SERIF, Font.PLAIN, 12); }
  static Font pill()     { return new Font(Font.SANS_SERIF, Font.BOLD, 10); }
  static Font mono()     { return new Font(Font.MONOSPACED, Font.PLAIN, 11); }

  static Graphics2D aa(Graphics g) {
    Graphics2D g2 = (Graphics2D) g.create();
    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    return g2;
  }

  static String spaced(String s) { // letterspaced eyebrow text
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      if (i > 0) b.append(' ');
      b.append(s.charAt(i));
    }
    return b.toString();
  }

  static String initials(String name) {
    String clean = name.replaceAll("[^A-Za-z0-9 ]", " ").trim();
    if (clean.isEmpty()) return "?";
    String[] parts = clean.split("\\s+");
    if (parts.length > 1) return "" + parts[0].charAt(0) + parts[1].charAt(0);
    String caps = parts[0].replaceAll("[^A-Z]", "");
    if (caps.length() >= 2) return caps.substring(0, 2);
    return parts[0].substring(0, Math.min(2, parts[0].length()));
  }

  enum Role { WINDOW, SIDEBAR, SURFACE, RAISED, INSET, FIELD }

  static Color roleColor(Role r, Theme.Palette p) {
    switch (r) {
      case SIDEBAR: return p.sidebar;
      case SURFACE: return p.surface;
      case RAISED:  return p.raised;
      case INSET:   return p.inset;
      case FIELD:   return p.field;
      default:      return p.window;
    }
  }

  /** Flat panel in a palette role; optional hairline edge / bottom rule. */
  static class Surface extends JPanel implements Themable {
    private final Role role;
    private final boolean bottomRule;
    boolean rightRule;
    Theme.Palette pal = Theme.DARK;
    Surface(Role role) { this(role, false); }
    Surface(Role role, boolean bottomRule) {
      this.role = role; this.bottomRule = bottomRule;
      setOpaque(true);
    }
    public void setPalette(Theme.Palette p) { pal = p; setBackground(roleColor(role, p)); repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      g2.setColor(roleColor(role, pal));
      g2.fillRect(0, 0, getWidth(), getHeight());
      if (bottomRule) {
        g2.setColor(pal.hairline);
        g2.fillRect(0, getHeight() - 1, getWidth(), 1);
      }
      if (rightRule) {
        g2.setColor(pal.hairline);
        g2.fillRect(getWidth() - 1, 0, 1, getHeight());
      }
      g2.dispose();
    }
  }

  /** Rounded inset card with hairline border. */
  static class Card extends JPanel implements Themable {
    Theme.Palette pal = Theme.DARK;
    Card() { setOpaque(false); }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      g2.setColor(pal.surface);
      g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
      g2.setColor(pal.hairline);
      g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
      g2.dispose();
      super.paintComponent(g);
    }
  }

  /** Academy mark (Minion logo, 2026-12-19): charcoal body, layered brass
      diamond, ink cut, paper core — same geometry as the app icon. */
  static class Mark extends JComponent implements Themable {
    Theme.Palette pal = Theme.DARK;
    Mark(int size) { setPreferredSize(new Dimension(size, size)); }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      int w = getWidth(), h = getHeight();
      Color body = pal.dark ? pal.raised : pal.text;
      Color core = pal.dark ? pal.text : pal.window;
      g2.setColor(body);
      g2.fillRoundRect(0, 0, w, h, 9, 9);
      g2.setColor(pal.border);
      g2.drawRoundRect(0, 0, w - 1, h - 1, 9, 9);
      int cx = w / 2, cy = h / 2;
      diamond(g2, cx, cy, Math.max(6, w * 252 / 824), pal.accent);
      diamond(g2, cx, cy, Math.max(4, w * 158 / 824), body);
      diamond(g2, cx, cy, Math.max(2, w * 66 / 824), core);
      g2.dispose();
    }
  }

  private static void diamond(Graphics2D g2, int cx, int cy, int r, Color color) {
    g2.setColor(color);
    g2.fillPolygon(new int[] { cx, cx + r, cx, cx - r },
        new int[] { cy - r, cy, cy + r, cy }, 4);
  }

  /** Monogram tile for an app; shows the fetched icon when present. */
  static class IconTile extends JComponent implements Themable {
    Theme.Palette pal = Theme.DARK;
    private String letters = "?";
    private Image image;
    private final int radius;
    IconTile(int size) {
      setPreferredSize(new Dimension(size, size));
      radius = Math.max(8, size / 4);
    }
    void setEntry(String name, Image img) { letters = initials(name); image = img; repaint(); }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      int w = getWidth(), h = getHeight();
      g2.setColor(pal.accentSoft);
      g2.fillRoundRect(0, 0, w, h, radius, radius);
      g2.setColor(pal.hairline);
      g2.drawRoundRect(0, 0, w - 1, h - 1, radius, radius);
      if (image != null) {
        int pad = Math.max(4, w / 8);
        g2.drawImage(image, pad, pad, w - 2 * pad, h - 2 * pad, null);
      } else {
        g2.setColor(pal.accent);
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, h / 3)));
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(letters, (w - fm.stringWidth(letters)) / 2,
            (h - fm.getHeight()) / 2 + fm.getAscent());
      }
      g2.dispose();
    }
  }

  /** Quiet status/version pill. */
  static class Pill extends JLabel implements Themable {
    Theme.Palette pal = Theme.DARK;
    private final boolean accent;
    Pill(String text, boolean accent) {
      super(text);
      this.accent = accent;
      setFont(pill());
      setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
      setOpaque(false);
    }
    void setText2(String t) { setText(t); }
    public void setPalette(Theme.Palette p) {
      pal = p;
      setForeground(accent ? p.accent : p.muted);
      repaint();
    }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      g2.setColor(accent ? pal.accentSoft : pal.inset);
      g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
      g2.setColor(pal.hairline);
      g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
      g2.dispose();
      super.paintComponent(g);
    }
  }

  /** Primary (brass) and ghost buttons, custom-painted, hover/pressed/disabled. */
  static class ActionButton extends JButton implements Themable {
    Theme.Palette pal = Theme.DARK;
    private final boolean primary;
    private boolean hover;
    ActionButton(String text, boolean primary) {
      super(text);
      this.primary = primary;
      setFont(bodyBold());
      setFocusPainted(false);
      setBorderPainted(false);
      setContentAreaFilled(false);
      setOpaque(false);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      setBorder(BorderFactory.createEmptyBorder(9, 20, 9, 20));
      addMouseListener(new MouseAdapter() {
        public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
        public void mouseExited(MouseEvent e) { hover = false; repaint(); }
      });
    }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      boolean enabled = isEnabled();
      boolean pressed = getModel().isPressed();
      Color bg, fg, edge;
      if (primary) {
        bg = !enabled ? pal.progressTrack : pressed ? pal.accent.darker()
            : hover ? pal.accent.brighter() : pal.accent;
        fg = enabled ? pal.accentText : pal.disabledText;
        edge = bg;
      } else {
        bg = !enabled ? pal.surface : pressed ? pal.accentSoft
            : hover ? pal.raised : pal.surface;
        fg = enabled ? pal.text : pal.disabledText;
        edge = pal.border;
      }
      g2.setColor(bg);
      g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
      g2.setColor(edge);
      g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
      if (isFocusOwner()) {
        g2.setColor(pal.accent);
        g2.setStroke(new BasicStroke(1.6f));
        g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
      }
      g2.setFont(getFont());
      FontMetrics fm = g2.getFontMetrics();
      g2.setColor(fg);
      g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2,
          (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
      g2.dispose();
    }
  }

  /** Auto / Light / Dark segmented control. */
  static class Segmented extends JPanel implements Themable {
    Theme.Palette pal = Theme.DARK;
    private final String[] labels = { "Auto", "Light", "Dark" };
    private int selected;
    private Consumer<String> onSelect;
    Segmented(String initial) {
      setOpaque(false);
      setPreferredSize(new Dimension(196, 30));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      select(initial, false);
      addMouseListener(new MouseAdapter() {
        public void mouseClicked(MouseEvent e) {
          int idx = Math.min(2, e.getX() * 3 / Math.max(1, getWidth()));
          if (idx != selected) {
            selected = idx;
            repaint();
            if (onSelect != null) onSelect.accept(labels[selected]);
          }
        }
      });
    }
    void setOnSelect(Consumer<String> c) { onSelect = c; }
    void select(String label, boolean fire) {
      for (int i = 0; i < labels.length; i++)
        if (labels[i].equals(label)) selected = i;
      repaint();
      if (fire && onSelect != null) onSelect.accept(labels[selected]);
    }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      int w = getWidth(), h = getHeight(), seg = w / 3;
      g2.setColor(pal.inset);
      g2.fillRoundRect(0, 0, w, h, 9, 9);
      g2.setColor(pal.hairline);
      g2.drawRoundRect(0, 0, w - 1, h - 1, 9, 9);
      g2.setColor(pal.raised);
      g2.fillRoundRect(selected * seg + 2, 2, seg - 4, h - 4, 7, 7);
      g2.setColor(pal.border);
      g2.drawRoundRect(selected * seg + 2, 2, seg - 5, h - 5, 7, 7);
      g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
      FontMetrics fm = g2.getFontMetrics();
      for (int i = 0; i < 3; i++) {
        g2.setColor(i == selected ? pal.text : pal.muted);
        g2.drawString(labels[i], i * seg + (seg - fm.stringWidth(labels[i])) / 2,
            (h - fm.getHeight()) / 2 + fm.getAscent());
      }
      g2.dispose();
    }
  }

  /** Rounded search field with placeholder. */
  static class SearchField extends JTextField implements Themable {
    Theme.Palette pal = Theme.DARK;
    private final String placeholder;
    SearchField(String placeholder) {
      this.placeholder = placeholder;
      setFont(body());
      setOpaque(false);
      setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
    }
    public void setPalette(Theme.Palette p) {
      pal = p;
      setForeground(p.text);
      setCaretColor(p.accent);
      setSelectionColor(p.accentSoft);
      setSelectedTextColor(p.text);
      repaint();
    }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      g2.setColor(pal.field);
      g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
      g2.setColor(isFocusOwner() ? pal.accent : pal.border);
      g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
      g2.dispose();
      super.paintComponent(g);
      if (getText().isEmpty()) {
        Graphics2D g3 = aa(g);
        g3.setFont(getFont());
        g3.setColor(pal.faint);
        FontMetrics fm = g3.getFontMetrics();
        Insets in = getInsets();
        g3.drawString(placeholder, in.left,
            (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        g3.dispose();
      }
    }
  }

  /** Slim progress bar, brass on inset track. */
  static class SlimProgress extends JComponent implements Themable {
    Theme.Palette pal = Theme.DARK;
    private int value;
    SlimProgress() { setPreferredSize(new Dimension(10, 6)); }
    void setValue(int v) { value = Math.max(0, Math.min(100, v)); repaint(); }
    int getValue() { return value; }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      int w = getWidth(), h = getHeight();
      g2.setColor(pal.progressTrack);
      g2.fillRoundRect(0, 0, w, h, h, h);
      if (value > 0) {
        g2.setColor(pal.accent);
        g2.fillRoundRect(0, 0, Math.max(h, w * value / 100), h, h, h);
      }
      g2.dispose();
    }
  }

  /** Status dot + text. */
  static class StatusLine extends JLabel implements Themable {
    Theme.Palette pal = Theme.DARK;
    private boolean ok = true;
    StatusLine(String text) { super(text); setFont(small()); }
    void setOk(boolean ok) { this.ok = ok; repaint(); }
    public void setPalette(Theme.Palette p) { pal = p; setForeground(p.muted); repaint(); }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      g2.setColor(ok ? pal.success : pal.accent);
      int d = 7;
      g2.fillOval(0, (getHeight() - d) / 2, d, d);
      g2.dispose();
      Graphics2D g3 = aa(g);
      g3.translate(14, 0);
      super.paintComponent(g3);
      g3.dispose();
    }
    public Dimension getPreferredSize() {
      Dimension d = super.getPreferredSize();
      return new Dimension(d.width + 14, d.height);
    }
  }

  /** Ruled list row: monogram tile, name, tagline, version. */
  static class AppRow extends JPanel implements Themable, ListCellRenderer<Object> {
    Theme.Palette pal = Theme.DARK;
    private JavaDistroClient.Entry entry;
    private String header;
    private boolean selected;
    private java.util.Set<String> installedIds = java.util.Collections.emptySet();
    private java.util.Map<String, String> updateInfo = java.util.Collections.emptyMap();
    AppRow() { setOpaque(true); }
    void setInstalledIds(java.util.Set<String> ids) {
      installedIds = ids == null ? java.util.Collections.<String>emptySet() : ids;
      repaint();
    }
    /** id -> "installed -> catalogue" for evidenced updates. */
    void setUpdateInfo(java.util.Map<String, String> info) {
      updateInfo = info == null
          ? java.util.Collections.<String, String>emptyMap() : info;
      repaint();
    }
    public void setPalette(Theme.Palette p) { pal = p; repaint(); }
    public Component getListCellRendererComponent(JList<?> list,
        Object value, int index, boolean isSelected, boolean cellHasFocus) {
      if (value instanceof JavaDistroClient.Entry) {
        entry = (JavaDistroClient.Entry) value;
        header = null;
        selected = isSelected;
        setPreferredSize(new Dimension(320, 66));
      } else {
        entry = null;
        header = String.valueOf(value);
        selected = false;
        setPreferredSize(new Dimension(320, 38));
      }
      return this;
    }
    private static String clip(Graphics2D g, String s, int maxW) {
      if (s == null) return "";
      FontMetrics fm = g.getFontMetrics();
      if (fm.stringWidth(s) <= maxW) return s;
      String ell = "…";
      int lo = 0, hi = s.length();
      while (lo < hi) {
        int mid = (lo + hi + 1) / 2;
        if (fm.stringWidth(s.substring(0, mid) + ell) <= maxW) lo = mid; else hi = mid - 1;
      }
      return s.substring(0, lo).trim() + ell;
    }
    protected void paintComponent(Graphics g) {
      Graphics2D g2 = aa(g);
      int w = getWidth(), h = getHeight();
      if (header != null) {
        g2.setColor(pal.sidebar);
        g2.fillRect(0, 0, w, h);
        if (header.equals(JavaDistroClient.NO_UPDATES)) {
          g2.setFont(rowSub());
          g2.setColor(pal.muted);
          g2.drawString(header, 18, h - 14);
          g2.dispose();
          return;
        }
        g2.setColor(pal.accent);
        g2.fillRect(18, h - 9, 14, 2); // brass rule
        g2.setFont(eyebrow());
        g2.setColor(pal.faint);
        g2.drawString(spaced(header.toUpperCase(java.util.Locale.US)), 18, h - 15);
        g2.dispose();
        return;
      }
      g2.setColor(selected ? pal.accentSoft : pal.sidebar);
      g2.fillRect(0, 0, w, h);
      if (selected) {
        g2.setColor(pal.accent);
        g2.fillRect(0, 0, 3, h);
      }
      g2.setColor(pal.hairline);
      g2.fillRect(18, h - 1, w - 18, 1);
      if (entry == null) { g2.dispose(); return; }
      // monogram tile
      int tile = 40, tx = 18, ty = (h - tile) / 2;
      g2.setColor(selected ? pal.raised : pal.accentSoft);
      g2.fillRoundRect(tx, ty, tile, tile, 10, 10);
      g2.setColor(pal.hairline);
      g2.drawRoundRect(tx, ty, tile - 1, tile - 1, 10, 10);
      g2.setColor(pal.accent);
      g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
      FontMetrics fm = g2.getFontMetrics();
      String ini = initials(entry.name);
      g2.drawString(ini, tx + (tile - fm.stringWidth(ini)) / 2,
          ty + (tile - fm.getHeight()) / 2 + fm.getAscent());
      int textX = tx + tile + 14;
      int textW = w - textX - 16;
      g2.setColor(pal.text);
      g2.setFont(rowName());
      g2.drawString(clip(g2, entry.name, textW), textX, ty + 17);
      g2.setColor(pal.muted);
      g2.setFont(rowSub());
      String sub = entry.tagline.isEmpty() ? entry.category : entry.tagline;
      if (updateInfo.containsKey(entry.id))
        sub = "Update " + updateInfo.get(entry.id) + " · " + sub;
      else if (installedIds.contains(entry.id)) sub = "Installed · " + sub;
      g2.drawString(clip(g2, sub, textW), textX, ty + 37);
      g2.dispose();
    }
  }

  /** Slim scrollbar: inset track, faint thumb, no arrows. */
  static class SlimScrollBarUI extends BasicScrollBarUI {
    private final Theme.Palette pal;
    SlimScrollBarUI(Theme.Palette pal) { this.pal = pal; }
    protected javax.swing.JButton createDecreaseButton(int orientation) { return zero(); }
    protected javax.swing.JButton createIncreaseButton(int orientation) { return zero(); }
    private javax.swing.JButton zero() {
      javax.swing.JButton b = new javax.swing.JButton();
      b.setPreferredSize(new Dimension(0, 0));
      b.setMinimumSize(new Dimension(0, 0));
      b.setMaximumSize(new Dimension(0, 0));
      return b;
    }
    protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle r) {
      Graphics2D g2 = aa(g);
      g2.setColor(pal.sidebar);
      g2.fillRect(r.x, r.y, r.width, r.height);
      g2.dispose();
    }
    protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle r) {
      if (r.isEmpty()) return;
      Graphics2D g2 = aa(g);
      g2.setColor(isThumbRollover() ? pal.muted : pal.faint);
      int w = Math.min(6, r.width - 4);
      g2.fillRoundRect(r.x + (r.width - w) / 2, r.y + 2, w, r.height - 4, w, w);
      g2.dispose();
    }
    public Dimension getPreferredSize(JComponent c) {
      return ((JScrollBar) c).getOrientation() == JScrollBar.VERTICAL
          ? new Dimension(12, 48) : new Dimension(48, 12);
    }
  }

  static JLabel label(String text, Font font, Color color) {
    JLabel l = new JLabel(text);
    l.setFont(font);
    l.setForeground(color);
    return l;
  }
}

