package academy.javadistro.client;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.text.JTextComponent;

/**
 * Appearance for JavaDistro: Auto (follow macOS, polled), Light, Dark.
 * Override persists in java.util.prefs.
 *
 * Palettes are designed, not inverted: dark is warm charcoal with
 * layered elevation; light is warm paper with ink text. One brass
 * accent carries selection, the primary action, and the mark.
 * No GUI code hard-codes colors outside this class.
 */
final class Theme {
  enum Mode { AUTO, LIGHT, DARK }

  static final class Palette {
    final boolean dark;
    // surfaces, back to front
    final Color window, sidebar, panel, surface, raised, inset, field;
    // ink
    final Color text, muted, faint, disabledText;
    // lines + accent
    final Color border, hairline, accent, accentText, accentSoft;
    final Color selection, selectionText, button, buttonText;
    final Color progress, progressTrack, caret, success;

    Palette(boolean dark) {
      this.dark = dark;
      if (dark) {
        window   = new Color(0x161513);
        sidebar  = new Color(0x1B1916);
        panel    = new Color(0x201D19);
        surface  = new Color(0x201D19);
        raised   = new Color(0x2A2620);
        inset    = new Color(0x121110);
        field    = new Color(0x24211C);
        text     = new Color(0xF3EFE6);
        muted    = new Color(0xA79D8D);
        faint    = new Color(0x71685A);
        disabledText = new Color(0x5C554B);
        border   = new Color(0x35302A);
        hairline = new Color(0x2C2822);
        accent   = new Color(0xC9A25E);
        accentText = new Color(0x1D170C);
        accentSoft = new Color(0x3B3222);
        selection = accentSoft;
        selectionText = text;
        button   = new Color(0x2A2620);
        buttonText = text;
        progress = accent;
        progressTrack = new Color(0x2E2A24);
        caret    = accent;
        success  = new Color(0x8FB573);
      } else {
        window   = new Color(0xF4F1EA);
        sidebar  = new Color(0xECE7DB);
        panel    = new Color(0xFBF9F4);
        surface  = new Color(0xFBF9F4);
        raised   = new Color(0xFFFFFF);
        inset    = new Color(0xEFEADF);
        field    = new Color(0xFFFFFF);
        text     = new Color(0x221D15);
        muted    = new Color(0x6E6455);
        faint    = new Color(0xA29885);
        disabledText = new Color(0xB4AB99);
        border   = new Color(0xDCD3BF);
        hairline = new Color(0xE4DCC9);
        accent   = new Color(0x96702C);
        accentText = new Color(0xFFF9EC);
        accentSoft = new Color(0xEFE2C4);
        selection = accentSoft;
        selectionText = text;
        button   = new Color(0xFFFFFF);
        buttonText = text;
        progress = accent;
        progressTrack = new Color(0xE3DAC6);
        caret    = accent;
        success  = new Color(0x5C7A3E);
      }
    }
  }

  static final Palette LIGHT = new Palette(false);
  static final Palette DARK = new Palette(true);
  private static final String PREF_KEY = "appearance";

  private Theme() { }

  static boolean parseAppleInterfaceStyle(String value) {
    return value != null && value.trim().equalsIgnoreCase("Dark");
  }

  static boolean systemDark() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.US);
    if (!os.contains("mac")) return false;
    try {
      Process p = new ProcessBuilder("defaults", "read", "-g", "AppleInterfaceStyle")
          .redirectErrorStream(true).start();
      StringBuilder out = new StringBuilder();
      try (BufferedReader r = new BufferedReader(
          new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
        String line;
        while ((line = r.readLine()) != null) out.append(line).append('\n');
      }
      if (!p.waitFor(3, TimeUnit.SECONDS)) { p.destroyForcibly(); return false; }
      return p.exitValue() == 0 && parseAppleInterfaceStyle(out.toString());
    } catch (Exception e) {
      return false;
    }
  }

  static Palette resolve(Mode mode, boolean systemDark) {
    if (mode == Mode.DARK) return DARK;
    if (mode == Mode.LIGHT) return LIGHT;
    return systemDark ? DARK : LIGHT;
  }

  static Mode loadMode(Preferences prefs) {
    try {
      return Mode.valueOf(prefs.get(PREF_KEY, Mode.AUTO.name()));
    } catch (Exception e) {
      return Mode.AUTO;
    }
  }

  static void saveMode(Preferences prefs, Mode mode) {
    try {
      prefs.put(PREF_KEY, mode.name());
      prefs.flush();
    } catch (Exception ignored) { }
  }

  static Preferences prefs() {
    return Preferences.userNodeForPackage(Theme.class);
  }

  static void applyDefaults(Palette p) {
    Object[][] kv = {
      {"Panel.background", p.window}, {"Panel.foreground", p.text},
      {"Label.background", p.window}, {"Label.foreground", p.text},
      {"Label.disabledForeground", p.disabledText},
      {"Button.background", p.button}, {"Button.foreground", p.buttonText},
      {"Button.disabledText", p.disabledText}, {"Button.select", p.accentSoft},
      {"ToggleButton.background", p.button}, {"ToggleButton.foreground", p.buttonText},
      {"TextField.background", p.field}, {"TextField.foreground", p.text},
      {"TextField.caretForeground", p.caret},
      {"TextField.selectionBackground", p.accentSoft},
      {"TextField.selectionForeground", p.text},
      {"TextField.inactiveBackground", p.panel},
      {"TextField.inactiveForeground", p.muted},
      {"TextArea.background", p.panel}, {"TextArea.foreground", p.text},
      {"TextArea.caretForeground", p.caret},
      {"TextArea.selectionBackground", p.accentSoft},
      {"TextArea.selectionForeground", p.text},
      {"TextArea.inactiveBackground", p.panel},
      {"TextArea.inactiveForeground", p.muted},
      {"List.background", p.sidebar}, {"List.foreground", p.text},
      {"List.selectionBackground", p.selection},
      {"List.selectionForeground", p.selectionText},
      {"ComboBox.background", p.button}, {"ComboBox.foreground", p.buttonText},
      {"ComboBox.selectionBackground", p.accentSoft},
      {"ComboBox.selectionForeground", p.text},
      {"ComboBox.disabledBackground", p.panel},
      {"ComboBox.disabledForeground", p.disabledText},
      {"ScrollPane.background", p.panel}, {"ScrollPane.foreground", p.text},
      {"Viewport.background", p.panel},
      {"ScrollBar.background", p.panel}, {"ScrollBar.foreground", p.muted},
      {"ScrollBar.thumb", p.faint}, {"ScrollBar.thumbDarkShadow", p.border},
      {"ScrollBar.thumbHighlight", p.border}, {"ScrollBar.thumbShadow", p.border},
      {"ScrollBar.track", p.panel}, {"ScrollBar.trackHighlight", p.border},
      {"ProgressBar.background", p.progressTrack},
      {"ProgressBar.foreground", p.progress},
      {"ProgressBar.selectionBackground", p.progress},
      {"ProgressBar.selectionForeground", p.accentText},
      {"OptionPane.background", p.window}, {"OptionPane.foreground", p.text},
      {"OptionPane.messageForeground", p.text},
      {"Dialog.background", p.window}, {"Dialog.foreground", p.text},
      {"Menu.background", p.panel}, {"Menu.foreground", p.text},
      {"MenuItem.background", p.panel}, {"MenuItem.foreground", p.text},
      {"MenuItem.selectionBackground", p.accentSoft},
      {"MenuItem.selectionForeground", p.text},
      {"PopupMenu.background", p.panel}, {"PopupMenu.foreground", p.text},
      {"ToolTip.background", p.raised}, {"ToolTip.foreground", p.text},
      {"TitledBorder.titleColor", p.text},
      {"control", p.window}, {"controlText", p.text},
      {"window", p.window}, {"windowText", p.text},
      {"text", p.field}, {"textText", p.text},
      {"textHighlight", p.accentSoft}, {"textHighlightText", p.text},
      {"textInactiveText", p.muted},
    };
    for (Object[] e : kv)
      UIManager.put(e[0], new ColorUIResource((Color) e[1]));
  }

  /** Recursively theme a component tree. Designed components theme themselves. */
  static void apply(Component c, Palette p) {
    if (c instanceof Design.Themable) {
      ((Design.Themable) c).setPalette(p);
    } else {
      Border line = BorderFactory.createLineBorder(p.border);
      if (c instanceof JPanel) {
        if (((JPanel) c).isOpaque()) c.setBackground(p.window);
        c.setForeground(p.text);
      } else if (c instanceof JLabel) {
        c.setForeground(p.text);
      } else if (c instanceof AbstractButton) {
        AbstractButton b = (AbstractButton) c;
        b.setBackground(p.button); b.setForeground(p.buttonText);
        b.setOpaque(true);
      } else if (c instanceof JTextComponent) {
        JTextComponent t = (JTextComponent) c;
        t.setBackground(p.field); t.setForeground(p.text);
        t.setCaretColor(p.caret);
        t.setSelectionColor(p.accentSoft);
        t.setSelectedTextColor(p.text);
        t.setDisabledTextColor(p.disabledText);
      } else if (c instanceof JList) {
        JList<?> l = (JList<?>) c;
        l.setBackground(p.sidebar); l.setForeground(p.text);
        l.setSelectionBackground(p.selection);
        l.setSelectionForeground(p.selectionText);
      } else if (c instanceof JComboBox) {
        JComboBox<?> cb = (JComboBox<?>) c;
        cb.setBackground(p.button); cb.setForeground(p.buttonText);
      } else if (c instanceof JProgressBar) {
        c.setBackground(p.progressTrack); c.setForeground(p.progress);
      } else if (c instanceof JScrollPane) {
        JScrollPane sp = (JScrollPane) c;
        sp.setBackground(p.panel); sp.setForeground(p.text);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(p.panel);
        apply(sp.getVerticalScrollBar(), p);
        apply(sp.getHorizontalScrollBar(), p);
        if (sp.getViewport().getView() != null) apply(sp.getViewport().getView(), p);
        return;
      } else if (c instanceof JScrollBar) {
        c.setBackground(p.sidebar); c.setForeground(p.muted);
        ((JScrollBar) c).setUI(new Design.SlimScrollBarUI(p));
      } else if (c instanceof JComponent) {
        c.setBackground(p.window); c.setForeground(p.text);
      }
    }
    if (c instanceof Container) {
      for (Component child : ((Container) c).getComponents()) apply(child, p);
    }
  }

  static double luminance(Color c) {
    return (0.2126 * c.getRed() + 0.7152 * c.getGreen() + 0.0722 * c.getBlue()) / 255.0;
  }
}
