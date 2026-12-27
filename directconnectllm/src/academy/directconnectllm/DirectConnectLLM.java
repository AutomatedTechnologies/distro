package academy.directconnectllm;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * DirectConnectLLM 0.2.0 — all 46 models selectable in one app:
 * 40 pinned downloadable entries + 6 gated families (inspection
 * only). Direct download (resume + pin verification) into the
 * shared JavaDistro models directory, then the bundled
 * llama.cpp runtime (llama-server b13728, macOS 10.15 x86_64)
 * runs the downloaded GGUF itself — no Ollama required, which
 * is the point on Catalina, where current Ollama does not run.
 * Ollama and a user-entered OpenAI-compatible endpoint remain
 * options. Local only: no telemetry, no cloud endpoints beyond
 * vendor download URLs, the Academy catalogue, and the entered
 * local endpoint. No simulated state: a missing/broken bundled
 * binary is stated with its exact error.
 */
public final class DirectConnectLLM {
  static final String VERSION = "0.2.0";
  static final String NAME = "DirectConnectLLM";

  // ---------- theme ----------

  static final class Palette {
    final Color bg, surface, surfaceMuted, text, muted, border, accent,
        onAccent, warn, warnBg, ok;
    Palette(boolean dark) {
      if (dark) {
        bg = new Color(0x14, 0x18, 0x20); surface = new Color(0x1D, 0x24, 0x30);
        surfaceMuted = new Color(0x25, 0x2E, 0x3B); text = new Color(0xED, 0xF2, 0xF7);
        muted = new Color(0xA8, 0xB4, 0xC4); border = new Color(0x38, 0x45, 0x57);
        accent = new Color(0x5E, 0xB8, 0xF5); onAccent = new Color(0x08, 0x14, 0x22);
        warn = new Color(0xFB, 0xC0, 0x6B); warnBg = new Color(0x3A, 0x2C, 0x14);
        ok = new Color(0x5E, 0xD6, 0xA5);
      } else {
        bg = new Color(0xF4, 0xF6, 0xF9); surface = Color.WHITE;
        surfaceMuted = new Color(0xE8, 0xED, 0xF3); text = new Color(0x16, 0x20, 0x2E);
        muted = new Color(0x53, 0x63, 0x78); border = new Color(0xC9, 0xD4, 0xE2);
        accent = new Color(0x0B, 0x5F, 0xB8); onAccent = Color.WHITE;
        warn = new Color(0x8A, 0x4B, 0x00); warnBg = new Color(0xFD, 0xF0, 0xD5);
        ok = new Color(0x0E, 0x6B, 0x3E);
      }
    }
  }

  // ---------- main panel ----------

  static final class AppPanel extends JPanel {
    final Catalogue catalogue;
    final Path modelsDir;
    final Palette pal;
    final boolean dark;
    final DefaultListModel<Model> listModel = new DefaultListModel<Model>();
    final JList<Model> list = new JList<Model>(listModel);
    final JTextField search = new JTextField();
    final JComboBox<String> roleBox, licenseBox, sizeBox, stateBox, sortBox;
    final JLabel countLabel = new JLabel();
    final JLabel headerCounts = new JLabel();
    final JLabel headerStatus = new JLabel();
    final JTextArea detail = new JTextArea();
    final JLabel detailStatus = new JLabel(" ");
    final JProgressBar progress = new JProgressBar(0, 1000);
    final JButton downloadBtn = new JButton("Download");
    final JButton cancelBtn = new JButton("Cancel");
    final JButton revealBtn = new JButton("Reveal in Finder");
    final JButton deleteBtn = new JButton("Delete downloaded file");
    final JButton verifyBtn = new JButton("Verify SHA-256");
    final JButton pullBtn = new JButton("Pull via Ollama");
    final JPanel cards = new JPanel(new java.awt.CardLayout());
    final JButton detailTabBtn = new JButton("Model detail");
    final JButton chatTabBtn = new JButton("Connect & chat");
    // chat
    final JTextArea runtimeStatus = new JTextArea(3, 40);
    final JRadioButton bundledRadio =
        new JRadioButton("Bundled llama.cpp", true);
    final JRadioButton ollamaRadio =
        new JRadioButton("Ollama (localhost:11434)");
    final JRadioButton customRadio = new JRadioButton("Custom endpoint");
    final BundledRuntime bundled = new BundledRuntime();
    volatile RuntimeClient.ChatHandle activeHandle;
    final JTextField customUrl = new JTextField("http://localhost:1234/v1");
    final JPasswordField apiKey = new JPasswordField();
    final JTextField runtimeModel = new JTextField();
    final JTextArea chatNote = new JTextArea(4, 40);
    final JTextArea transcript = new JTextArea();
    final JTextField chatInput = new JTextField();
    final JButton sendBtn = new JButton("Send");
    final JButton stopBtn = new JButton("Stop");
    JPanel leftPanel;
    final List<RuntimeClient.Message> history =
        new ArrayList<RuntimeClient.Message>();
    Downloader activeDownload;
    Model selected;

    AppPanel(Catalogue catalogue, Path modelsDir, boolean dark) {
      super(new BorderLayout(10, 10));
      this.catalogue = catalogue;
      this.modelsDir = modelsDir;
      this.dark = dark;
      this.pal = new Palette(dark);
      setBackground(pal.bg);
      setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

      roleBox = combo(new String[]{"All roles", "Chat", "Code", "Vision",
          "Embedding", "Medical", "Gated"});
      TreeSet<String> licences = new TreeSet<String>();
      for (Model m : catalogue.all()) licences.add(m.license);
      List<String> lic = new ArrayList<String>();
      lic.add("All licences"); lic.addAll(licences);
      licenseBox = combo(lic.toArray(new String[0]));
      sizeBox = combo(new String[]{"All sizes", "Under 2 GB", "2–8 GB",
          "8–20 GB", "Over 20 GB"});
      stateBox = combo(new String[]{"All states", "Downloaded",
          "Not downloaded", "Downloadable", "Cluster-class", "Gated"});
      sortBox = combo(new String[]{"Name", "Size (smallest first)",
          "Size (largest first)"});

      add(header(), BorderLayout.NORTH);
      add(leftColumn(), BorderLayout.WEST);
      JPanel right = new JPanel(new BorderLayout(0, 0));
      right.setBackground(pal.bg);
      JPanel tabBar = new JPanel(new java.awt.FlowLayout(
          java.awt.FlowLayout.LEFT, 4, 0));
      tabBar.setBackground(pal.bg);
      for (JButton b : new JButton[]{detailTabBtn, chatTabBtn}) {
        b.setFont(new Font("SansSerif", Font.BOLD, 12));
        b.setFocusPainted(false);
        tabBar.add(b);
      }
      detailTabBtn.addActionListener(e -> selectTab(0));
      chatTabBtn.addActionListener(e -> selectTab(1));
      right.add(tabBar, BorderLayout.NORTH);
      cards.setBackground(pal.surface);
      cards.setBorder(BorderFactory.createLineBorder(pal.border));
      cards.add(detailTab(), "detail");
      cards.add(chatTab(), "chat");
      right.add(cards, BorderLayout.CENTER);
      add(right, BorderLayout.CENTER);
      selectTab(0);

      wire();
      refreshList();
      if (!listModel.isEmpty()) list.setSelectedIndex(0);
      setRuntimeInfo("Bundled llama.cpp " + BundledRuntime.LLAMA_TAG
          + " included: download a model, then Send runs the GGUF "
          + "on this Mac — no Ollama needed (current Ollama does "
          + "not run on Catalina). Context cap "
          + BundledRuntime.CHAT_CTX + " tokens. Ollama and a "
          + "custom endpoint remain options below.");
    }

    private JComboBox<String> combo(String[] items) {
      JComboBox<String> c = new JComboBox<String>(items);
      c.setBackground(pal.surface);
      c.setForeground(pal.text);
      c.setFont(new Font("SansSerif", Font.PLAIN, 12));
      return c;
    }

    private JLabel label(String s, int size, boolean bold, Color fg) {
      JLabel l = new JLabel(s);
      l.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, size));
      l.setForeground(fg);
      return l;
    }

    private JPanel header() {
      JPanel h = new JPanel(new BorderLayout(10, 2));
      h.setBackground(pal.bg);
      JPanel titles = new JPanel();
      titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
      titles.setBackground(pal.bg);
      titles.add(label(NAME + "  " + VERSION, 22, true, pal.text));
      headerCounts.setFont(new Font("SansSerif", Font.PLAIN, 12));
      headerCounts.setForeground(pal.muted);
      updateHeaderCounts();
      titles.add(headerCounts);
      headerStatus.setFont(new Font("SansSerif", Font.PLAIN, 12));
      headerStatus.setForeground(pal.muted);
      headerStatus.setText("Catalogue: " + catalogue.source);
      titles.add(headerStatus);
      h.add(titles, BorderLayout.CENTER);
      JButton refresh = new JButton("Refresh catalogue");
      styleButton(refresh);
      refresh.addActionListener(e -> refreshCatalogue());
      JPanel east = new JPanel(new java.awt.FlowLayout(
          java.awt.FlowLayout.RIGHT, 0, 0));
      east.setBackground(pal.bg);
      east.add(refresh);
      h.add(east, BorderLayout.EAST);
      return h;
    }

    /** Header model counts, recomputed from the catalogue every
     *  time the list refreshes — a count-changing catalogue
     *  refresh must not leave stale numbers in the header. */
    void updateHeaderCounts() {
      headerCounts.setText(catalogue.all().size() + " selectable models · "
          + catalogue.pinned.size() + " pinned downloads · "
          + catalogue.gated.size() + " gated families · local only, "
          + "no telemetry");
    }

    private void styleButton(JButton b) {
      b.setBackground(pal.surfaceMuted);
      b.setForeground(pal.text);
      b.setFont(new Font("SansSerif", Font.PLAIN, 12));
      b.setFocusPainted(false);
    }

    /** Narrow-window layout: the model list yields width so the
     *  detail/chat pane stays usable (phone-width captures and
     *  small windows). Desktop width keeps the 452px list. */
    void adjustLayoutForWidth(int w) {
      int leftW = Math.min(452, Math.max(210, (int) (w * 0.42)));
      if (leftPanel != null)
        leftPanel.setPreferredSize(new Dimension(leftW, 100));
      list.setFixedCellWidth(Math.max(180, leftW - 24));
      chatNote.setRows(w < 700 ? 12 : 4);
      runtimeStatus.setRows(w < 700 ? 5 : 3);
      if (w < 700)
        headerCounts.setText(catalogue.all().size()
            + " selectable · " + catalogue.pinned.size()
            + " pinned · " + catalogue.gated.size() + " gated");
      else
        updateHeaderCounts();
    }

    private JPanel leftColumn() {
      JPanel left = new JPanel(new BorderLayout(6, 6));
      leftPanel = left;
      left.setBackground(pal.bg);
      left.setPreferredSize(new Dimension(452, 100));
      JPanel filters = new JPanel(new GridLayout(0, 2, 6, 6));
      filters.setBackground(pal.bg);
      search.setBackground(pal.surface);
      search.setForeground(pal.text);
      search.setCaretColor(pal.text);
      search.setBorder(BorderFactory.createCompoundBorder(
          BorderFactory.createLineBorder(pal.border),
          BorderFactory.createEmptyBorder(5, 8, 5, 8)));
      search.setToolTipText("Search name, variant, tag, licence");
      JPanel top = new JPanel(new BorderLayout(4, 4));
      top.setBackground(pal.bg);
      top.add(label("Search", 11, true, pal.muted), BorderLayout.NORTH);
      top.add(search, BorderLayout.CENTER);
      filters.add(roleBox); filters.add(stateBox);
      filters.add(licenseBox); filters.add(sizeBox);
      filters.add(sortBox);
      countLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
      countLabel.setForeground(pal.muted);
      filters.add(countLabel);
      JPanel north = new JPanel(new BorderLayout(6, 6));
      north.setBackground(pal.bg);
      north.add(top, BorderLayout.NORTH);
      north.add(filters, BorderLayout.CENTER);
      left.add(north, BorderLayout.NORTH);
      list.setBackground(pal.surface);
      list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
      list.setFixedCellHeight(46);
      list.setFixedCellWidth(428);
      list.setCellRenderer(new ModelRenderer());
      JScrollPane sp = new JScrollPane(list);
      sp.setBorder(BorderFactory.createLineBorder(pal.border));
      left.add(sp, BorderLayout.CENTER);
      return left;
    }

    final class ModelRenderer extends JPanel implements ListCellRenderer<Model> {
      final JLabel title = new JLabel();
      final JLabel sub = new JLabel();
      ModelRenderer() {
        setLayout(new BorderLayout(0, 1));
        setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        title.setFont(new Font("SansSerif", Font.BOLD, 13));
        sub.setFont(new Font("SansSerif", Font.PLAIN, 11));
        add(title, BorderLayout.NORTH);
        add(sub, BorderLayout.CENTER);
      }
      public Component getListCellRendererComponent(JList<? extends Model> l,
          Model m, int idx, boolean sel, boolean focus) {
        title.setText(rowTitle(m));
        Catalogue.InstallState st = Catalogue.installState(m, modelsDir);
        if (m.gated) {
          sub.setText("Gated family · not downloadable");
        } else {
          String prov = Catalogue.shaProvenance(m, modelsDir);
          String state = st == Catalogue.InstallState.SHA_MISMATCH
              ? "SHA-256 mismatch"
              : st == Catalogue.InstallState.DOWNLOADED
                  ? (prov != null ? "downloaded · SHA verified"
                                  : "downloaded · size-match")
              : st == Catalogue.InstallState.PARTIAL ? "partial"
              : st == Catalogue.InstallState.PRESENT_UNVERIFIED
                  ? "unverified file" : "not downloaded";
          sub.setText(m.role() + " · " + Model.human(m.sizeBytes)
              + (m.cluster ? " · cluster" : "") + " · " + state);
        }
        setBackground(sel ? pal.accent : pal.surface);
        title.setForeground(sel ? pal.onAccent : pal.text);
        sub.setForeground(sel ? pal.onAccent : pal.muted);
        setOpaque(true);
        setSize(Math.max(428, l.getWidth()), 46);
        doLayout();
        return this;
      }
    }

    /** Row title without repeating the family name inside the
     *  variant (e.g. Codestral / "Codestral 22.2B Q4_0"). */
    static String rowTitle(Model m) {
      if (m.gated) return m.name;
      String v = m.version.trim();
      String first = m.name.split("[ /]")[0];
      if (v.toLowerCase(java.util.Locale.US)
              .startsWith(first.toLowerCase(java.util.Locale.US))
          && v.length() > m.name.length())
        return v;
      return m.name + " · " + v;
    }

    private JPanel detailTab() {
      JPanel p = new JPanel(new BorderLayout(8, 8));
      p.setBackground(pal.surface);
      p.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
      detail.setEditable(false);
      detail.setLineWrap(true);
      detail.setWrapStyleWord(true);
      detail.setBackground(pal.surface);
      detail.setForeground(pal.text);
      detail.setFont(new Font("SansSerif", Font.PLAIN, 13));
      JScrollPane sp = new JScrollPane(detail);
      sp.setBorder(BorderFactory.createEmptyBorder());
      p.add(sp, BorderLayout.CENTER);
      JPanel south = new JPanel(new BorderLayout(6, 6));
      south.setBackground(pal.surface);
      progress.setStringPainted(true);
      progress.setVisible(false);
      south.add(progress, BorderLayout.NORTH);
      JPanel btns = new JPanel(new GridLayout(0, 2, 6, 6));
      btns.setBackground(pal.surface);
      for (JButton b : new JButton[]{downloadBtn, cancelBtn, pullBtn,
          revealBtn, verifyBtn, deleteBtn}) {
        styleButton(b);
        btns.add(b);
      }
      south.add(btns, BorderLayout.CENTER);
      detailStatus.setFont(new Font("SansSerif", Font.PLAIN, 12));
      detailStatus.setForeground(pal.muted);
      south.add(detailStatus, BorderLayout.SOUTH);
      p.add(south, BorderLayout.SOUTH);
      return p;
    }

    private JPanel chatTab() {
      JPanel p = new JPanel(new BorderLayout(8, 8));
      p.setBackground(pal.surface);
      p.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
      JPanel north = new JPanel();
      north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
      north.setBackground(pal.surface);
      runtimeStatus.setFont(new Font("SansSerif", Font.BOLD, 12));
      runtimeStatus.setForeground(pal.warn);
      runtimeStatus.setBackground(pal.surface);
      runtimeStatus.setEditable(false);
      runtimeStatus.setLineWrap(true);
      runtimeStatus.setWrapStyleWord(true);
      north.add(runtimeStatus);
      north.add(Box.createVerticalStrut(6));
      JPanel radios = new JPanel(new GridLayout(0, 2, 6, 2));
      radios.setBackground(pal.surface);
      ButtonGroup g = new ButtonGroup();
      g.add(bundledRadio); g.add(ollamaRadio); g.add(customRadio);
      for (JRadioButton r : new JRadioButton[]{bundledRadio,
          ollamaRadio, customRadio}) {
        r.setBackground(pal.surface);
        r.setForeground(pal.text);
        r.setFont(new Font("SansSerif", Font.PLAIN, 12));
        radios.add(r);
      }
      JButton check = new JButton("Check runtime");
      styleButton(check);
      check.addActionListener(e -> checkRuntime());
      radios.add(check);
      north.add(radios);
      JPanel fields = new JPanel(new GridLayout(0, 2, 6, 4));
      fields.setBackground(pal.surface);
      fields.add(label("Custom base URL (local/LAN)", 11, true, pal.muted));
      fields.add(label("API key (memory only)", 11, true, pal.muted));
      for (JTextField f : new JTextField[]{customUrl, apiKey, runtimeModel}) {
        f.setBackground(pal.surface);
        f.setForeground(pal.text);
        f.setCaretColor(pal.text);
        f.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(pal.border),
            BorderFactory.createEmptyBorder(4, 7, 4, 7)));
      }
      fields.add(customUrl); fields.add(apiKey);
      fields.add(label("Runtime model (Ollama/custom only)", 11, true, pal.muted));
      fields.add(label("", 11, false, pal.muted));
      fields.add(runtimeModel);
      fields.add(label("", 11, false, pal.muted));
      north.add(fields);
      chatNote.setText("Bundled: the included llama.cpp runs the "
          + "downloaded GGUF on this Mac (127.0.0.1 only, context "
          + "cap " + BundledRuntime.CHAT_CTX + " tokens, mmap, "
          + "model stays resident; Stop halts generation). "
          + "Embedding models run with --embedding and return a "
          + "vector, never chat. Custom: LM Studio / llama.cpp "
          + "URL; API key never saved or logged. Conversations "
          + "go only to the endpoint you entered (this device or "
          + "your LAN), nowhere else.");
      chatNote.setFont(new Font("SansSerif", Font.PLAIN, 11));
      chatNote.setForeground(pal.muted);
      chatNote.setBackground(pal.surface);
      chatNote.setEditable(false);
      chatNote.setLineWrap(true);
      chatNote.setWrapStyleWord(true);
      north.add(chatNote);
      p.add(north, BorderLayout.NORTH);
      transcript.setEditable(false);
      transcript.setLineWrap(true);
      transcript.setWrapStyleWord(true);
      transcript.setBackground(pal.surfaceMuted);
      transcript.setForeground(pal.text);
      transcript.setFont(new Font("SansSerif", Font.PLAIN, 13));
      JScrollPane sp = new JScrollPane(transcript);
      sp.setBorder(BorderFactory.createLineBorder(pal.border));
      p.add(sp, BorderLayout.CENTER);
      JPanel south = new JPanel(new BorderLayout(6, 0));
      south.setBackground(pal.surface);
      chatInput.setBackground(pal.surface);
      chatInput.setForeground(pal.text);
      chatInput.setCaretColor(pal.text);
      chatInput.setBorder(BorderFactory.createCompoundBorder(
          BorderFactory.createLineBorder(pal.border),
          BorderFactory.createEmptyBorder(6, 8, 6, 8)));
      styleButton(sendBtn);
      styleButton(stopBtn);
      stopBtn.setEnabled(false);
      JPanel sendStop = new JPanel(new GridLayout(1, 2, 6, 0));
      sendStop.setBackground(pal.surface);
      sendStop.add(stopBtn);
      sendStop.add(sendBtn);
      south.add(chatInput, BorderLayout.CENTER);
      south.add(sendStop, BorderLayout.EAST);
      p.add(south, BorderLayout.SOUTH);
      return p;
    }

    // ---------- behaviour ----------

    private void wire() {
      DocumentListener dl = new DocumentListener() {
        public void insertUpdate(DocumentEvent e) { refreshList(); }
        public void removeUpdate(DocumentEvent e) { refreshList(); }
        public void changedUpdate(DocumentEvent e) { refreshList(); }
      };
      search.getDocument().addDocumentListener(dl);
      for (JComboBox<String> c : new JComboBox[]{roleBox, licenseBox,
          sizeBox, stateBox, sortBox})
        c.addActionListener(e -> refreshList());
      list.addListSelectionListener(e -> {
        if (!e.getValueIsAdjusting()) select(list.getSelectedValue());
      });
      downloadBtn.addActionListener(e -> startDownload());
      cancelBtn.addActionListener(e -> {
        if (activeDownload != null) activeDownload.cancel();
      });
      pullBtn.addActionListener(e -> startPull());
      revealBtn.addActionListener(e -> reveal());
      deleteBtn.addActionListener(e -> deleteDownloaded());
      verifyBtn.addActionListener(e -> verifySha());
      sendBtn.addActionListener(e -> sendChat());
      chatInput.addActionListener(e -> sendChat());
      stopBtn.addActionListener(e -> {
        RuntimeClient.ChatHandle h = activeHandle;
        if (h != null) h.cancel();
      });
    }

    void refreshList() {
      updateHeaderCounts();
      Model keep = selected;
      Catalogue.Filter f = new Catalogue.Filter();
      f.query = search.getText();
      f.role = String.valueOf(roleBox.getSelectedItem());
      f.license = String.valueOf(licenseBox.getSelectedItem());
      f.size = String.valueOf(sizeBox.getSelectedItem());
      f.state = String.valueOf(stateBox.getSelectedItem());
      f.sort = String.valueOf(sortBox.getSelectedItem());
      List<Model> shown = Catalogue.apply(catalogue.all(), f, modelsDir);
      listModel.clear();
      for (Model m : shown) listModel.addElement(m);
      countLabel.setText(shown.size() + " of " + catalogue.all().size()
          + " models");
      if (keep != null && shown.contains(keep))
        list.setSelectedValue(keep, true);
      else if (!shown.isEmpty() && list.getSelectedIndex() < 0)
        list.setSelectedIndex(0);
    }

    void select(Model m) {
      selected = m;
      if (m == null) {
        detail.setText("");
        runtimeModel.setText("");
        setChatEnabled(false);
        refreshButtons();
        return;
      }
      detail.setText(detailText(m));
      detail.setCaretPosition(0);
      if (m.gated) {
        // No chat under a gated selection: clear the previous
        // runtime model and disable Send, so a send can never go
        // to a previously selected model while a gated family is
        // selected. Re-enabled by choosing a pinned model.
        runtimeModel.setText("");
        setChatEnabled(false);
      } else {
        runtimeModel.setText(!m.ollamaTag.isEmpty() ? m.ollamaTag : m.id);
        setChatEnabled(true);
      }
      sendBtn.setText(m.isEmbedding() ? "Embed" : "Send");
      refreshButtons();
    }

    private void setChatEnabled(boolean on) {
      sendBtn.setEnabled(on);
      chatInput.setEnabled(on);
      runtimeModel.setEnabled(on);
    }

    String detailText(Model m) {
      StringBuilder b = new StringBuilder();
      b.append(m.name).append("\n");
      b.append(m.gated ? "Gated family — selectable, not downloadable"
          : "Variant: " + m.version).append("\n\n");
      if (!m.tagline.isEmpty()) b.append(m.tagline).append("\n\n");
      if (m.gated) {
        b.append("Maker: ").append(m.maker).append("\n");
        b.append("Licence: ").append(m.license).append("\n\n");
        b.append("Why gated: ").append(m.gateReason).append("\n\n");
        b.append("No size, SHA-256 pin, or download URL exists for "
            + "this family, so Download and Pull stay disabled. "
            + "Nothing here is presented as installable.\n");
        return b.toString();
      }
      Catalogue.InstallState st = Catalogue.installState(m, modelsDir);
      b.append("Role: ").append(m.role())
       .append(m.isEmbedding()
           ? " (embedding only, never chat: bundled runtime "
             + "starts with --embedding and returns a vector)"
           : "")
       .append("\n");
      b.append("Runs with: bundled llama.cpp ")
       .append(BundledRuntime.LLAMA_TAG)
       .append(" once downloaded (no Ollama needed); Ollama / "
           + "custom endpoint optional. Bundled context cap ")
       .append(m.isEmbedding() ? BundledRuntime.EMBED_CTX
                               : BundledRuntime.CHAT_CTX)
       .append(" tokens, mmap, threads by core count.\n");
      b.append("Size: ").append(Model.human(m.sizeBytes)).append(" (")
       .append(m.sizeBytes).append(" bytes)\n");
      b.append("Licence: ").append(m.license).append("\n");
      String flag = m.licenseFlag();
      if (!flag.isEmpty()) b.append("⚠ ").append(flag).append("\n");
      if (m.cluster)
        b.append("⚠ Cluster-class: this pin is ")
         .append(Model.human(m.sizeBytes))
         .append("; a single workstation will swap or refuse it. "
             + "Download only with the RAM/VRAM to run it.\n");
      b.append("macOS: ").append(m.minMacOS.isEmpty() ? "—" : m.minMacOS + "+")
       .append("   Status: ").append(m.status).append("\n");
      b.append("Ollama tag: ")
       .append(m.ollamaTag.isEmpty() ? "none (direct GGUF only)" : m.ollamaTag)
       .append("\n");
      b.append("Model file: ").append(m.modelFileName()).append("\n");
      b.append("Installs to: ").append(m.installedPath(modelsDir)).append("\n");
      b.append("State: ").append(stateText(m, st)).append("\n");
      b.append("SHA-256 pin: ").append(m.sha256).append("\n");
      b.append("Download: ").append(m.downloadURL).append("\n");
      if (!m.sourceURL.isEmpty())
        b.append("Source: ").append(m.sourceURL).append("\n");
      if (!m.description.isEmpty())
        b.append("\n").append(m.description).append("\n");
      return b.toString();
    }

    /** Install-state copy states provenance honestly: size-match
     *  alone never claims this app verified the SHA-256. */
    String stateText(Model m, Catalogue.InstallState st) {
      switch (st) {
        case DOWNLOADED: {
          String prov = Catalogue.shaProvenance(m, modelsDir);
          if ("download".equals(prov))
            return "downloaded — file size matches the pin and "
                + "SHA-256 was verified by this app at download";
          if ("verify".equals(prov))
            return "downloaded — file size matches the pin and "
                + "SHA-256 was verified by this app on Verify";
          return "downloaded (size-match only) — file size matches "
              + "the pin; SHA-256 has not yet been verified by this "
              + "app for this pre-existing file. Run Verify SHA-256 "
              + "to check it";
        }
        case SHA_MISMATCH:
          return "SHA-256 MISMATCH — a file is present but Verify "
              + "found it does not match the pin; not presented as "
              + "installed. Delete it or download again";
        case PARTIAL:
          return "partial download present (.part) — not installed; "
              + "Download resumes it";
        case PRESENT_UNVERIFIED:
          return "a file is present but its size does not match the "
              + "pin — not presented as installed";
        default:
          return "not downloaded";
      }
    }

    void refreshButtons() {
      Model m = selected;
      boolean busy = activeDownload != null;
      if (m == null) {
        for (JButton b : new JButton[]{downloadBtn, cancelBtn, revealBtn,
            deleteBtn, verifyBtn, pullBtn}) b.setEnabled(false);
        return;
      }
      Catalogue.InstallState st = Catalogue.installState(m, modelsDir);
      downloadBtn.setEnabled(m.downloadable() && !busy
          && st != Catalogue.InstallState.DOWNLOADED);
      downloadBtn.setText(st == Catalogue.InstallState.PARTIAL
          ? "Resume download"
          : st == Catalogue.InstallState.SHA_MISMATCH
              ? "Re-download" : "Download");
      cancelBtn.setEnabled(busy);
      pullBtn.setEnabled(!m.gated && !m.ollamaTag.isEmpty() && !busy);
      boolean present = st == Catalogue.InstallState.DOWNLOADED
          || st == Catalogue.InstallState.PRESENT_UNVERIFIED
          || st == Catalogue.InstallState.SHA_MISMATCH;
      revealBtn.setEnabled(present);
      verifyBtn.setEnabled(present);
      deleteBtn.setEnabled(present);
      if (m.gated)
        detailStatus.setText("Gated family: download disabled by design.");
    }

    void selectTab(int i) {
      ((java.awt.CardLayout) cards.getLayout()).show(cards,
          i == 0 ? "detail" : "chat");
      detailTabBtn.setBackground(i == 0 ? pal.accent : pal.surfaceMuted);
      detailTabBtn.setForeground(i == 0 ? pal.onAccent : pal.text);
      chatTabBtn.setBackground(i == 1 ? pal.accent : pal.surfaceMuted);
      chatTabBtn.setForeground(i == 1 ? pal.onAccent : pal.text);
    }

    private void setStatus(String s) { detailStatus.setText(s); }

    void setRuntimeAbsent(String s) {
      runtimeStatus.setText("No local runtime connected. " + s);
      runtimeStatus.setForeground(pal.warn);
    }

    void setRuntimeOk(String s) {
      runtimeStatus.setText("Runtime connected. " + s);
      runtimeStatus.setForeground(pal.ok);
    }

    void setRuntimeInfo(String s) {
      runtimeStatus.setText(s);
      runtimeStatus.setForeground(pal.text);
    }

    void setRuntimeError(String s) {
      runtimeStatus.setText(s);
      runtimeStatus.setForeground(pal.warn);
    }

    private void refreshCatalogue() {
      setStatus("Refreshing catalogue from " + Catalogue.CATALOGUE_URL + " …");
      new SwingWorker<Catalogue.RefreshResult, Void>() {
        protected Catalogue.RefreshResult doInBackground() {
          return catalogue.refresh(Catalogue.CATALOGUE_URL);
        }
        protected void done() {
          try {
            onCatalogueRefreshed(get());
          } catch (Exception e) {
            setStatus("Catalogue refresh failed (" + e.getMessage()
                + "). Embedded list kept.");
          }
        }
      }.execute();
    }

    /** Apply a finished catalogue refresh to the UI: header
     *  source, header counts, list, and selection all recomputed
     *  from the (possibly count-changed) catalogue. */
    void onCatalogueRefreshed(Catalogue.RefreshResult r) {
      headerStatus.setText("Catalogue: " + catalogue.source);
      updateHeaderCounts();
      setStatus(r.message);
      refreshList();
      if (selected != null && catalogue.all().contains(selected))
        select(selected);
      else
        select(list.getSelectedValue());  // may be null: clears chat
    }

    private void startDownload() {
      final Model m = selected;
      if (m == null || !m.downloadable()) return;
      activeDownload = new Downloader();
      progress.setVisible(true);
      progress.setValue(0);
      progress.setString("Starting…");
      setStatus("Downloading " + m.name + " from the vendor URL …");
      refreshButtons();
      final Downloader dl = activeDownload;
      new SwingWorker<Path, long[]>() {
        protected Path doInBackground() throws Exception {
          return dl.download(m, modelsDir, null,
              (done, total) -> publish(new long[]{done, total}));
        }
        protected void process(List<long[]> chunks) {
          long[] last = chunks.get(chunks.size() - 1);
          progress.setValue((int) (1000 * last[0] / Math.max(1, last[1])));
          progress.setString(Model.human(last[0]) + " of "
              + Model.human(last[1]));
        }
        protected void done() {
          activeDownload = null;
          progress.setVisible(false);
          try {
            Path p = get();
            setStatus("Installed and pin-verified: " + p);
          } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            setStatus("Download did not install: " + c.getMessage());
          }
          refreshList();
          select(m);
        }
      }.execute();
    }

    private void startPull() {
      final Model m = selected;
      if (m == null || m.ollamaTag.isEmpty()) return;
      progress.setVisible(true);
      progress.setValue(0);
      setStatus("Pulling " + m.ollamaTag + " via Ollama …");
      new SwingWorker<Void, String>() {
        protected Void doInBackground() throws Exception {
          RuntimeClient.ollamaPull(RuntimeClient.OLLAMA_BASE, m.ollamaTag,
              (status, completed, total) -> publish(status + "|"
                  + completed + "|" + total));
          return null;
        }
        protected void process(List<String> chunks) {
          String[] parts = chunks.get(chunks.size() - 1).split("\\|");
          long completed = Long.parseLong(parts[1]);
          long total = Long.parseLong(parts[2]);
          if (total > 0)
            progress.setValue((int) (1000 * completed / total));
          progress.setString(parts[0]
              + (total > 0 ? " — " + Model.human(completed) + " of "
                  + Model.human(total) : ""));
          setStatus("Ollama pull: " + parts[0]);
        }
        protected void done() {
          progress.setVisible(false);
          try {
            get();
            setStatus("Ollama pull complete: " + m.ollamaTag
                + " (managed by Ollama, not a pin-verified file here).");
            setRuntimeOk("Ollama pull complete: " + m.ollamaTag
                + ". Select the Ollama route to chat with it, or "
                + "stay on the bundled route for downloaded files.");
          } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            setStatus("Ollama pull failed: " + c.getMessage()
                + " Direct download remains available.");
          }
        }
      }.execute();
    }

    private void reveal() {
      Model m = selected;
      if (m == null) return;
      Path p = m.installedPath(modelsDir);
      try {
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
          new ProcessBuilder("/usr/bin/open", "-R", p.toString()).start();
          setStatus("Revealed in Finder: " + p);
        } else if (Desktop.isDesktopSupported()) {
          Desktop.getDesktop().open(p.getParent().toFile());
          setStatus("Opened models folder: " + p.getParent());
        } else {
          setStatus("Model file: " + p);
        }
      } catch (Exception e) {
        setStatus("Reveal failed (" + e.getMessage() + "). Path: " + p);
      }
    }

    private void deleteDownloaded() {
      Model m = selected;
      if (m == null) return;
      Path p = m.installedPath(modelsDir);
      int ok = JOptionPane.showConfirmDialog(this,
          "Delete the downloaded model file?\n" + p
              + "\nOnly this file is deleted. A .part partial, if "
              + "any, is kept.",
          "Delete downloaded file", JOptionPane.OK_CANCEL_OPTION);
      if (ok != JOptionPane.OK_OPTION) return;
      try {
        Files.deleteIfExists(p);
        setStatus("Deleted " + p);
      } catch (Exception e) {
        setStatus("Delete failed: " + e.getMessage());
      }
      refreshList();
      select(m);
    }

    private void verifySha() {
      final Model m = selected;
      if (m == null) return;
      setStatus("Hashing " + m.modelFileName() + " …");
      new SwingWorker<String, Void>() {
        protected String doInBackground() throws Exception {
          return Downloader.sha256(m.installedPath(modelsDir));
        }
        protected void done() {
          try {
            String sha = get();
            boolean ok = sha.equals(m.sha256);
            // Record the outcome so the row and detail stop
            // reading "downloaded" after a failed Verify, and
            // read "SHA verified" after a passed one.
            Catalogue.recordShaProvenance(m, modelsDir,
                ok ? "verify" : "mismatch");
            refreshList();
            select(m);
            setStatus(ok
                ? "SHA-256 verified: file matches the pin."
                : "SHA-256 MISMATCH: file is " + sha
                    + ", pin is " + m.sha256
                    + ". Row now reads SHA-256 mismatch; not "
                    + "presented as installed.");
          } catch (Exception e) {
            setStatus("Verify failed: " + e.getMessage());
          }
        }
      }.execute();
    }

    /** Check the selected route and state the result plainly.
     *  Bundled: binary resolves and answers --version, plus the
     *  selected model's download state. Never simulated. */
    void checkRuntime() {
      if (bundledRadio.isSelected()) {
        setRuntimeInfo("Checking bundled llama.cpp "
            + BundledRuntime.LLAMA_TAG + " …");
        final Model m = selected;
        new SwingWorker<String, Void>() {
          protected String doInBackground() {
            return BundledRuntime.describe();
          }
          protected void done() {
            try {
              String d = get();
              if (d.startsWith("Bundled runtime unavailable")) {
                setRuntimeError(d);
                return;
              }
              String extra = "";
              if (m != null && !m.gated) {
                Catalogue.InstallState st =
                    Catalogue.installState(m, modelsDir);
                extra = st == Catalogue.InstallState.DOWNLOADED
                    ? " " + m.name + " is downloaded; Send runs "
                      + m.modelFileName() + "."
                    : " " + m.name + " is not downloaded yet; "
                      + "download it, then Send runs it.";
              }
              setRuntimeOk(d + extra);
            } catch (Exception e) {
              setRuntimeError("Bundled runtime check failed: "
                  + e.getMessage());
            }
          }
        }.execute();
        return;
      }
      if (customRadio.isSelected()) {
        final String base = customUrl.getText().trim();
        final String key = new String(apiKey.getPassword());
        setRuntimeInfo("Checking custom endpoint " + base + " …");
        new SwingWorker<java.util.List<String>, Void>() {
          protected java.util.List<String> doInBackground()
              throws Exception {
            return RuntimeClient.openAiModels(base, key);
          }
          protected void done() {
            try {
              java.util.List<String> ids = get();
              setRuntimeOk("Custom endpoint " + base + " lists "
                  + ids.size() + " model(s)"
                  + (ids.isEmpty() ? "." : ": " + String.join(", ", ids)));
            } catch (Exception e) {
              Throwable c = e.getCause() != null ? e.getCause() : e;
              setRuntimeAbsent("Custom endpoint " + base
                  + " did not answer (" + c.getMessage()
                  + "). The bundled llama.cpp route needs no "
                  + "endpoint. No chat is simulated.");
            }
          }
        }.execute();
        return;
      }
      setRuntimeInfo("Checking Ollama at "
          + RuntimeClient.OLLAMA_BASE + " …");
      new SwingWorker<java.util.List<String>, Void>() {
        protected java.util.List<String> doInBackground()
            throws Exception {
          return RuntimeClient.ollamaTags(RuntimeClient.OLLAMA_BASE);
        }
        protected void done() {
          try {
            java.util.List<String> tags = get();
            setRuntimeOk("Ollama at " + RuntimeClient.OLLAMA_BASE
                + " lists " + tags.size() + " model(s)"
                + (tags.isEmpty() ? "." : ": " + String.join(", ", tags)));
          } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            setRuntimeAbsent("Ollama did not answer at "
                + RuntimeClient.OLLAMA_BASE + " (" + c.getMessage()
                + "). Current Ollama does not run on macOS "
                + "Catalina; the bundled llama.cpp route runs "
                + "downloaded models without it. No chat is "
                + "simulated.");
          }
        }
      }.execute();
    }

    void sendChat() {
      final String text = chatInput.getText().trim();
      if (text.isEmpty()) return;
      final Model m = selected;
      if (m == null || m.gated) {
        // Belt to the disabled Send button: no send may go out
        // under a gated (or empty) selection, whatever the
        // runtime-model field contains.
        transcript.append("[Nothing sent: "
            + (m == null ? "no model is selected"
                         : m.name + " is a gated family")
            + ". Choose a pinned model to chat.]\n");
        return;
      }
      final boolean useBundled = bundledRadio.isSelected();
      final boolean useOllama = ollamaRadio.isSelected();
      final boolean embed = m.isEmbedding();
      final Path modelFile = m.installedPath(modelsDir);
      if (useBundled) {
        Catalogue.InstallState st = Catalogue.installState(m, modelsDir);
        if (st != Catalogue.InstallState.DOWNLOADED) {
          // Exact refusal, input kept: the bundled runtime runs
          // the downloaded file, and there is no such file yet.
          transcript.append("[Nothing sent: " + m.name
              + " is not downloaded (state: "
              + stateText(m, st) + "). Download it first; the "
              + "bundled llama.cpp runtime then runs "
              + modelFile + " on this Mac. No reply was "
              + "simulated.]\n");
          selectTab(1);
          return;
        }
      }
      final String base = useOllama ? RuntimeClient.OLLAMA_BASE
          : customUrl.getText().trim();
      final String key = new String(apiKey.getPassword());
      final String runtime = useBundled ? BundledRuntime.ALIAS
          : runtimeModel.getText().trim();
      if (!useBundled && runtime.isEmpty()) {
        transcript.append("Set a runtime model name first.\n");
        return;
      }
      chatInput.setText("");
      transcript.append((embed ? "Embed input: " : "You: ") + text + "\n");
      if (!embed)
        transcript.append((useBundled ? m.name : runtime) + ": ");
      sendBtn.setEnabled(false);
      stopBtn.setEnabled(!embed);
      final RuntimeClient.ChatHandle handle =
          new RuntimeClient.ChatHandle();
      activeHandle = handle;
      final StringBuilder partial = new StringBuilder();
      final java.util.List<RuntimeClient.Message> hist = useBundled
          ? BundledRuntime.trimHistory(history, BundledRuntime.CHAT_CTX)
          : new ArrayList<RuntimeClient.Message>(history);
      new SwingWorker<String, String>() {
        protected String doInBackground() throws Exception {
          String routeBase = base;
          if (useBundled) {
            SwingUtilities.invokeLater(() -> setRuntimeInfo(
                "Loading " + m.modelFileName()
                + " with bundled llama.cpp "
                + BundledRuntime.LLAMA_TAG + " ("
                + BundledRuntime.preferredVariant()
                + ") … first load can take a minute on Catalina; "
                + "the model then stays resident. Context cap "
                + BundledRuntime.ctxFor(embed) + " tokens, mmap."));
            routeBase = bundled.ensure(modelFile, embed);
            final String rb = routeBase;
            SwingUtilities.invokeLater(() -> setRuntimeOk(
                "Bundled llama.cpp " + BundledRuntime.LLAMA_TAG
                + " (" + bundled.variantUsed() + ") running "
                + m.modelFileName() + " at " + rb
                + ", context cap " + BundledRuntime.ctxFor(embed)
                + " tokens. No Ollama involved."));
          }
          return RuntimeClient.send(m, useOllama, routeBase,
              useBundled ? "" : key, runtime, hist, text,
              tok -> publish(tok), handle,
              useBundled && !embed ? 768 : 0);
        }
        protected void process(java.util.List<String> chunks) {
          for (String t : chunks) {
            transcript.append(t);
            partial.append(t);
          }
          transcript.setCaretPosition(transcript.getDocument().getLength());
        }
        protected void done() {
          activeHandle = null;
          stopBtn.setEnabled(false);
          // Re-enable only if the current selection is still
          // chat-capable (it may have changed to gated mid-send).
          sendBtn.setEnabled(selected != null && !selected.gated);
          try {
            String reply = get();
            if (embed) transcript.append(reply + "\n\n");
            else {
              transcript.append("\n\n");
              history.add(new RuntimeClient.Message("user", text));
              history.add(new RuntimeClient.Message("assistant", reply));
            }
          } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            if (c instanceof RuntimeClient.Cancelled) {
              transcript.append("\n[Stopped. Partial reply kept "
                  + "above; generation halted on the runtime.]\n\n");
              if (!embed && partial.length() > 0) {
                history.add(new RuntimeClient.Message("user", text));
                history.add(new RuntimeClient.Message("assistant",
                    partial.toString()));
              }
            } else {
              transcript.append("\n[No reply — runtime error: "
                  + c.getMessage() + ". Nothing was simulated.]\n\n");
              if (useBundled)
                setRuntimeError("Bundled runtime error: "
                    + c.getMessage());
              else if (useOllama)
                setRuntimeAbsent("Ollama did not answer at "
                    + RuntimeClient.OLLAMA_BASE + " ("
                    + c.getMessage() + "). The bundled llama.cpp "
                    + "route does not need Ollama.");
            }
          }
          transcript.setCaretPosition(transcript.getDocument().getLength());
        }
      }.execute();
    }
  }

  // ---------- entry points ----------

  public static void main(String[] args) throws Exception {
    Catalogue catalogue = Catalogue.embedded();
    Path modelsDir = Model.defaultModelsDir();
    if (args.length > 0 && args[0].equals("--version")) {
      System.out.println(NAME + " " + VERSION);
      return;
    }
    if (args.length > 0 && args[0].equals("--list")) {
      for (Model m : catalogue.all())
        System.out.println((m.gated ? "GATED  " : "PINNED ") + m.id
            + "  " + m.name + "  " + m.version + "  "
            + (m.gated ? "not downloadable"
               : Model.human(m.sizeBytes) + "  " + m.modelFileName()));
      System.out.println(catalogue.pinned.size() + " pinned + "
          + catalogue.gated.size() + " gated = "
          + catalogue.all().size() + " selectable");
      return;
    }
    if (args.length > 1 && args[0].equals("--show")) {
      for (Model m : catalogue.all())
        if (m.id.equals(args[1])) {
          AppPanel p = new AppPanel(catalogue, modelsDir, false);
          System.out.println(p.detailText(m));
          return;
        }
      System.err.println("no such model: " + args[1]);
      System.exit(2);
    }
    if (args.length > 0 && args[0].equals("--runtime-info")) {
      String d = BundledRuntime.describe();
      System.out.println(d);
      if (d.startsWith("Bundled runtime unavailable"))
        System.exit(1);
      return;
    }
    if (args.length > 2 && (args[0].equals("--bundled-chat")
        || args[0].equals("--bundled-embed"))) {
      // Headless end-to-end: shipped jar + bundled llama-server
      // + a GGUF file. Used by macOS CI inference smoke and rig
      // diagnosis. Streams tokens to stdout; exit 1 on error.
      boolean embed = args[0].equals("--bundled-embed");
      Path modelFile = Paths.get(args[1]);
      StringBuilder prompt = new StringBuilder();
      for (int i = 2; i < args.length; i++) {
        if (i > 2) prompt.append(' ');
        prompt.append(args[i]);
      }
      BundledRuntime runtime = new BundledRuntime();
      try {
        String base = runtime.ensure(modelFile, embed);
        System.err.println("bundled llama.cpp "
            + BundledRuntime.LLAMA_TAG + " (" + runtime.variantUsed()
            + ") at " + base + " running " + modelFile);
        if (embed) {
          java.util.List<Double> v = RuntimeClient.openAiEmbed(
              base, "", BundledRuntime.ALIAS, prompt.toString());
          System.out.println(RuntimeClient.embedSummary(
              modelFile.getFileName().toString(), v));
        } else {
          String reply = RuntimeClient.openAiChat(base, "",
              BundledRuntime.ALIAS,
              java.util.Collections.singletonList(
                  new RuntimeClient.Message("user", prompt.toString())),
              tok -> { System.out.print(tok); System.out.flush(); },
              null, 256);
          System.out.println();
          if (reply.trim().isEmpty()) {
            System.err.println("bundled chat returned an empty reply");
            System.exit(1);
          }
        }
      } catch (Exception e) {
        System.err.println("bundled runtime error: " + e.getMessage());
        System.exit(1);
      } finally {
        runtime.stop();
      }
      return;
    }
    if (args.length > 1 && args[0].equals("--render")) {
      render(catalogue, modelsDir, Paths.get(args[1]));
      return;
    }
    SwingUtilities.invokeLater(() -> {
      boolean dark = "dark".equalsIgnoreCase(
          System.getProperty("directconnectllm.theme", ""));
      JFrame frame = new JFrame(NAME);
      frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
      AppPanel panel = new AppPanel(catalogue, modelsDir, dark);
      frame.setContentPane(panel);
      frame.setSize(1180, 760);
      frame.setMinimumSize(new Dimension(760, 560));
      panel.addComponentListener(
          new java.awt.event.ComponentAdapter() {
            public void componentResized(
                java.awt.event.ComponentEvent e) {
              panel.adjustLayoutForWidth(panel.getWidth());
            }
          });
      Runtime.getRuntime().addShutdownHook(
          new Thread(() -> panel.bundled.stop()));
      try {
        java.net.URL icon = DirectConnectLLM.class.getResource("/icon-512.png");
        if (icon != null)
          frame.setIconImage(ImageIO.read(icon));
      } catch (Exception ignored) { }
      installAbout();
      frame.setLocationRelativeTo(null);
      frame.setVisible(true);
      panel.checkRuntime();
    });
  }

  /** About panel identity: DirectConnectLLM + 0.2.0, never the
   *  bundled runtime's (AGENTS.md §13 app identity gate). The
   *  bundled llama.cpp is named as a component, not identity. */
  private static void installAbout() {
    try {
      if (Desktop.isDesktopSupported()) {
        Desktop d = Desktop.getDesktop();
        if (d.isSupported(Desktop.Action.APP_ABOUT)) {
          d.setAboutHandler(e -> JOptionPane.showMessageDialog(null,
              NAME + " " + VERSION + "\n"
                  + "All local LLMs selectable in one app: direct "
                  + "download, bundled llama.cpp "
                  + BundledRuntime.LLAMA_TAG
                  + " runs the GGUF.\n"
                  + "Detroit Automation Academy. Local only; "
                  + "no telemetry.",
              "About " + NAME, JOptionPane.INFORMATION_MESSAGE));
        }
      }
    } catch (Exception ignored) { }
  }

  /** Headless render captures: desktop 1180x760 light+dark
   *  (list/detail, gated, chat bundled-ready, chat
   *  runtime-absent) and phone-width 480x800 light
   *  (list/detail, chat). Used by the gate suite; read back
   *  visually before any publish. Transcript text in captures
   *  is instruction copy, never a simulated conversation. */
  static void render(Catalogue catalogue, Path modelsDir, Path outDir)
      throws Exception {
    Files.createDirectories(outDir);
    Model flagged = null;
    for (Model m : catalogue.pinned)
      if (m.id.equals("llm-codestral")) flagged = m;
    for (boolean dark : new boolean[]{false, true}) {
      String theme = dark ? "dark" : "light";
      AppPanel p = new AppPanel(catalogue, modelsDir, dark);
      if (flagged != null) {
        p.list.setSelectedValue(flagged, true);
        p.select(flagged);
      }
      p.selectTab(0);
      capture(p, 1180, 760, outDir.resolve("directconnectllm-" + theme
          + "-list-detail-1180x760.png"));
      Model gated = catalogue.gated.get(0);
      p.list.setSelectedValue(gated, true);
      p.select(gated);
      capture(p, 1180, 760, outDir.resolve("directconnectllm-" + theme
          + "-gated-1180x760.png"));
      // chat: bundled route ready (the Catalina default state)
      if (flagged != null) { p.list.setSelectedValue(flagged, true); p.select(flagged); }
      p.bundledRadio.setSelected(true);
      p.setRuntimeOk("Bundled llama.cpp " + BundledRuntime.LLAMA_TAG
          + " included. Download a model, then Send runs its GGUF "
          + "on this Mac — no Ollama needed. Context cap "
          + BundledRuntime.CHAT_CTX + " tokens.");
      p.transcript.setText("Bundled route: download a model, then "
          + "type a message and Send. The included llama.cpp runs "
          + "the GGUF on this Mac; Stop halts generation.\n");
      p.selectTab(1);
      capture(p, 1180, 760, outDir.resolve("directconnectllm-" + theme
          + "-chat-bundled-1180x760.png"));
      // chat: bundled binary missing/broken — exact-error state,
      // the only runtime-absent state the bundled route has
      p.setRuntimeError("Bundled runtime unavailable: bundled "
          + "llama-server (avx2) not found; searched "
          + "[DirectConnectLLM.app/Contents/Resources/llama/"
          + "llama-server-avx2]. The app bundle is incomplete — "
          + "reinstall DirectConnectLLM. Ollama/custom endpoint "
          + "remain available.");
      p.transcript.setText("No bundled runtime, so there is no "
          + "conversation to show. Reinstall the app, or use "
          + "Ollama / a custom local endpoint.\n");
      capture(p, 1180, 760, outDir.resolve("directconnectllm-" + theme
          + "-chat-runtime-absent-1180x760.png"));
    }
    // phone-width captures (light): narrow-window layout
    AppPanel phone = new AppPanel(catalogue, modelsDir, false);
    if (flagged != null) {
      phone.list.setSelectedValue(flagged, true);
      phone.select(flagged);
    }
    phone.selectTab(0);
    capture(phone, 480, 800, outDir.resolve(
        "directconnectllm-light-list-detail-480x800.png"));
    phone.bundledRadio.setSelected(true);
    phone.setRuntimeOk("Bundled llama.cpp " + BundledRuntime.LLAMA_TAG
        + " included. Download a model, then Send runs its GGUF "
        + "on this Mac — no Ollama needed.");
    phone.transcript.setText("Bundled route: download a model, "
        + "then type a message and Send.\n");
    phone.selectTab(1);
    capture(phone, 480, 800, outDir.resolve(
        "directconnectllm-light-chat-bundled-480x800.png"));
    System.out.println("renders written to " + outDir);
  }

  private static void capture(AppPanel p, int w, int h, Path file)
      throws Exception {
    p.adjustLayoutForWidth(w);
    p.setSize(w, h);
    layoutAll(p);
    BufferedImage img = new BufferedImage(w, h,
        BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    p.paint(g);
    g.dispose();
    ImageIO.write(img, "png", file.toFile());
    System.out.println(file + " (" + Files.size(file) + " bytes)");
  }

  private static void layoutAll(Component c) {
    if (c instanceof javax.swing.JComponent)
      ((javax.swing.JComponent) c).doLayout();
    if (c instanceof java.awt.Container)
      for (Component child : ((java.awt.Container) c).getComponents())
        layoutAll(child);
  }
}
