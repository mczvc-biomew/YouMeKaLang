package io.github.yumika;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight Swing table for the YouMeKa Duel Masters-inspired prototype.
 * It only renders state and queues button actions; game rules stay in .ymk.
 */
public final class DuelMastersUI {
  private final ConcurrentLinkedQueue<String> actions = new ConcurrentLinkedQueue<>();
  private final AtomicBoolean open = new AtomicBoolean(true);
  private JFrame frame;
  private JLabel statusLabel;
  private JLabel statsLabel;
  private JPanel handPanel;
  private JPanel playerBattlePanel;
  private JPanel enemyBattlePanel;
  private JTextArea logArea;

  public DuelMastersUI() {
    if (GraphicsEnvironment.isHeadless()) {
      throw new IllegalStateException("Duel Masters UI needs a graphical desktop session.");
    }
    try {
      SwingUtilities.invokeAndWait(this::buildWindow);
    } catch (Exception e) {
      throw new IllegalStateException("Could not create Duel Masters window.", e);
    }
  }

  private void buildWindow() {
    try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
    catch (Exception ignored) { }

    frame = new JFrame("Duel Masters — YouMeKa Arena (Unofficial Prototype)");
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    frame.setMinimumSize(new Dimension(1020, 760));
    frame.setPreferredSize(new Dimension(1220, 850));
    frame.setLayout(new BorderLayout(10, 10));
    frame.getContentPane().setBackground(new Color(21, 26, 36));

    statusLabel = new JLabel("DUEL MASTERS — YMK ARENA", SwingConstants.CENTER);
    statusLabel.setForeground(new Color(245, 220, 146));
    statusLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 23));
    statusLabel.setBorder(BorderFactory.createEmptyBorder(14, 10, 5, 10));
    frame.add(statusLabel, BorderLayout.NORTH);

    JPanel center = new JPanel(new GridLayout(2, 1, 8, 8));
    center.setOpaque(false);
    center.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));

    enemyBattlePanel = cardPanel("OPPONENT BATTLE ZONE", new Color(52, 65, 81));
    playerBattlePanel = cardPanel("YOUR BATTLE ZONE", new Color(39, 74, 64));
    center.add(wrapPanel(enemyBattlePanel));
    center.add(wrapPanel(playerBattlePanel));
    frame.add(center, BorderLayout.CENTER);

    JPanel right = new JPanel(new BorderLayout(6, 6));
    right.setPreferredSize(new Dimension(325, 10));
    right.setOpaque(false);
    statsLabel = new JLabel(" ");
    statsLabel.setForeground(Color.WHITE);
    statsLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
    statsLabel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
    right.add(statsLabel, BorderLayout.NORTH);

    logArea = new JTextArea();
    logArea.setEditable(false);
    logArea.setLineWrap(true);
    logArea.setWrapStyleWord(true);
    logArea.setBackground(new Color(14, 18, 26));
    logArea.setForeground(new Color(220, 228, 238));
    logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
    right.add(new JScrollPane(logArea), BorderLayout.CENTER);
    frame.add(right, BorderLayout.EAST);

    JPanel south = new JPanel(new BorderLayout(6, 8));
    south.setOpaque(false);
    south.setBorder(BorderFactory.createEmptyBorder(4, 12, 12, 12));
    JLabel handTitle = new JLabel("YOUR HAND — select a card, then choose an action");
    handTitle.setForeground(new Color(245, 220, 146));
    handTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
    south.add(handTitle, BorderLayout.NORTH);

    handPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 5));
    handPanel.setBackground(new Color(27, 35, 47));
    south.add(new JScrollPane(handPanel), BorderLayout.CENTER);

    JPanel actionsPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 5));
    actionsPanel.setOpaque(false);
    addActionButton(actionsPanel, "Charge selected to Mana", "MANA");
    addActionButton(actionsPanel, "Play / Cast selected", "PLAY");
    addActionButton(actionsPanel, "Attack opponent", "ATTACK_PLAYER");
    addActionButton(actionsPanel, "Attack selected creature", "ATTACK_CREATURE");
    addActionButton(actionsPanel, "End turn", "END");
    addActionButton(actionsPanel, "New duel", "RESTART");
    south.add(actionsPanel, BorderLayout.SOUTH);
    frame.add(south, BorderLayout.SOUTH);

    frame.addWindowListener(new WindowAdapter() {
      @Override public void windowClosed(WindowEvent e) { open.set(false); }
    });
    frame.pack();
    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
  }

  private JPanel cardPanel(String title, Color color) {
    JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
    panel.setBackground(color);
    panel.setBorder(BorderFactory.createTitledBorder(
        BorderFactory.createLineBorder(new Color(105, 119, 138)), title));
    panel.setPreferredSize(new Dimension(600, 180));
    return panel;
  }

  private JPanel wrapPanel(JPanel inner) {
    JPanel wrapper = new JPanel(new BorderLayout());
    wrapper.setOpaque(false);
    wrapper.add(inner, BorderLayout.CENTER);
    return wrapper;
  }

  private void addActionButton(JPanel panel, String label, String action) {
    JButton button = new JButton(label);
    button.setFocusPainted(false);
    button.setMargin(new Insets(7, 12, 7, 12));
    button.addActionListener(e -> actions.offer(action));
    panel.add(button);
  }

  private String[] lines(String value) {
    if (value == null || value.isBlank()) return new String[0];
    return value.split("\\R");
  }

  /** Update all visible zones. Lists are newline-separated display strings. */
  public void setState(String status, String stats, String enemyBattle,
                       String playerBattle, String hand, String log) {
    SwingUtilities.invokeLater(() -> {
      if (!open.get() || frame == null) return;
      statusLabel.setText(status == null ? "DUEL MASTERS — YMK ARENA" : status);
      statsLabel.setText("<html>" + html(stats).replace("\n", "<br>") + "</html>");
      logArea.setText(log == null ? "" : log);
      logArea.setCaretPosition(logArea.getDocument().getLength());
      rebuildCardButtons(enemyBattlePanel, enemyBattle, "ENEMY:", new Color(73, 90, 112));
      rebuildCardButtons(playerBattlePanel, playerBattle, "OWN:", new Color(50, 106, 82));
      rebuildCardButtons(handPanel, hand, "HAND:", new Color(68, 78, 102));
      frame.revalidate();
      frame.repaint();
    });
  }

  private void rebuildCardButtons(JPanel panel, String data, String prefix, Color background) {
    panel.removeAll();
    String[] values = lines(data);
    for (int i = 0; i < values.length; i++) {
      final int index = i;
      JButton button = new JButton("<html><center>" + html(values[i]).replace(" | ", "<br>") + "</center></html>");
      button.setPreferredSize(new Dimension(150, 112));
      button.setBackground(cardColor(values[i], background));
      button.setForeground(Color.WHITE);
      button.setToolTipText(html(values[i]));
      button.setFocusPainted(false);
      button.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
      button.addActionListener(e -> actions.offer(prefix + index));
      panel.add(button);
    }
    if (values.length == 0) {
      JLabel empty = new JLabel("  (empty)");
      empty.setForeground(new Color(210, 215, 224));
      panel.add(empty);
    }
  }

  private Color cardColor(String label, Color fallback) {
    if (label.contains(" | Light | ")) return new Color(148, 126, 62);
    if (label.contains(" | Water | ")) return new Color(42, 94, 145);
    if (label.contains(" | Darkness | ")) return new Color(84, 65, 105);
    if (label.contains(" | Fire | ")) return new Color(155, 69, 48);
    if (label.contains(" | Nature | ")) return new Color(53, 115, 70);
    return fallback;
  }

  private String html(String text) {
    if (text == null) return "";
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }

  /** Returns the next queued button action, or an empty string when idle. */
  public String pollAction() {
    String action = actions.poll();
    return action == null ? "" : action;
  }

  public boolean isOpen() { return open.get(); }

  public void close() {
    open.set(false);
    SwingUtilities.invokeLater(() -> { if (frame != null) frame.dispose(); });
  }
}
