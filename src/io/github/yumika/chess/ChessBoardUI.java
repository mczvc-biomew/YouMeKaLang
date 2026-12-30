package io.github.yumika.chess;

import javax.swing.BorderFactory;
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
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Swing-only chessboard view. All chess rules and state remain in YouMeKa. */
public final class ChessBoardUI {
  private static final String[] PIECES = {
      "", "♔", "♕", "♖", "♗", "♘", "♙", "",
      "", "♚", "♛", "♜", "♝", "♞", "♟", ""
  };
  private static final Color LIGHT = new Color(238, 218, 181);
  private static final Color DARK = new Color(116, 148, 105);
  private static final Color SELECTED = new Color(238, 190, 72);
  private static final Color LEGAL_LIGHT = new Color(190, 218, 139);
  private static final Color LEGAL_DARK = new Color(92, 143, 83);

  private final ConcurrentLinkedQueue<String> actions = new ConcurrentLinkedQueue<>();
  private final AtomicBoolean open = new AtomicBoolean(true);
  private JFrame frame;
  private final JButton[] squares = new JButton[64];
  private JLabel statusLabel;
  private JTextArea historyArea;
  private JLabel footerLabel;
  private volatile String latestBoard = ".................................................................";
  private volatile String latestStatus = "White to move";
  private volatile String latestHistory = "New game";
  private volatile String latestLegal = ",";
  private volatile int selected = -1;
  private volatile boolean flipped;

  public ChessBoardUI() {
    if (GraphicsEnvironment.isHeadless()) {
      throw new IllegalStateException("ChessBoardUI requires a graphical desktop session.");
    }
    try {
      SwingUtilities.invokeAndWait(this::buildWindow);
    } catch (Exception e) {
      throw new IllegalStateException("Could not create chessboard window.", e);
    }
  }

  private void buildWindow() {
    try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
    catch (Exception ignored) { }

    frame = new JFrame("YouMeKa Chess");
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    frame.setLayout(new BorderLayout(10, 10));
    frame.getContentPane().setBackground(new Color(28, 34, 43));

    statusLabel = new JLabel("YOU ME KA CHESS", SwingConstants.CENTER);
    statusLabel.setOpaque(true);
    statusLabel.setBackground(new Color(35, 44, 56));
    statusLabel.setForeground(new Color(246, 226, 177));
    statusLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
    statusLabel.setBorder(BorderFactory.createEmptyBorder(13, 8, 13, 8));
    frame.add(statusLabel, BorderLayout.NORTH);

    JPanel board = new JPanel(new GridLayout(8, 8, 0, 0));
    board.setBorder(BorderFactory.createLineBorder(new Color(34, 37, 43), 5));
    board.setPreferredSize(new Dimension(640, 640));
    for (int i = 0; i < 64; i++) {
      final int displayIndex = i;
      JButton square = new JButton();
      square.setMargin(new Insets(0, 0, 0, 0));
      square.setFocusPainted(false);
      square.setBorderPainted(false);
      square.setFont(new Font("DejaVu Sans", Font.PLAIN, 52));
      square.addActionListener(e -> {
        int row = displayIndex / 8;
        int col = displayIndex % 8;
        int actual = flipped ? (7 - row) * 8 + (7 - col) : row * 8 + col;
        actions.offer("SQUARE:" + actual);
      });
      squares[i] = square;
      board.add(square);
    }
    JPanel boardWrap = new JPanel(new BorderLayout());
    boardWrap.setOpaque(false);
    boardWrap.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 8));
    boardWrap.add(board, BorderLayout.CENTER);
    frame.add(boardWrap, BorderLayout.CENTER);

    JPanel side = new JPanel(new BorderLayout(8, 8));
    side.setPreferredSize(new Dimension(300, 10));
    side.setBackground(new Color(28, 34, 43));
    side.setBorder(BorderFactory.createEmptyBorder(12, 8, 12, 14));

    footerLabel = new JLabel("Click a piece, then a highlighted square.");
    footerLabel.setForeground(new Color(220, 226, 235));
    footerLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
    side.add(footerLabel, BorderLayout.NORTH);

    historyArea = new JTextArea();
    historyArea.setEditable(false);
    historyArea.setLineWrap(true);
    historyArea.setWrapStyleWord(true);
    historyArea.setBackground(new Color(17, 22, 30));
    historyArea.setForeground(new Color(218, 226, 237));
    historyArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
    historyArea.setBorder(BorderFactory.createEmptyBorder(9, 9, 9, 9));
    side.add(new JScrollPane(historyArea), BorderLayout.CENTER);

    JPanel controls = new JPanel(new GridLayout(0, 1, 5, 5));
    controls.setOpaque(false);
    addButton(controls, "New game", "NEW");
    addButton(controls, "Flip board", "FLIP");
    addButton(controls, "Clear selection", "CLEAR");
    side.add(controls, BorderLayout.SOUTH);
    frame.add(side, BorderLayout.EAST);

    frame.addWindowListener(new WindowAdapter() {
      @Override public void windowClosed(WindowEvent e) { open.set(false); }
    });

    updateBoard();
    frame.pack();
    frame.setMinimumSize(new Dimension(990, 760));
    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
  }

  private void addButton(JPanel panel, String label, String action) {
    JButton button = new JButton(label);
    button.setFocusPainted(false);
    button.addActionListener(e -> actions.offer(action));
    panel.add(button);
  }

  /** board is a 64-character string in a8..h1 order, using KQRBNP / kqrbnp / . */
  public void setPosition(String board, String status, String history,
                          int selectedSquare, String legalSquares, boolean isFlipped) {
    latestBoard = board;
    latestStatus = status;
    latestHistory = history;
    selected = selectedSquare;
    latestLegal = legalSquares == null ? "," : legalSquares;
    flipped = isFlipped;
    SwingUtilities.invokeLater(this::updateBoard);
  }

  private void updateBoard() {
    if (frame == null || !open.get()) return;
    statusLabel.setText(latestStatus);
    historyArea.setText(latestHistory);
    historyArea.setCaretPosition(historyArea.getDocument().getLength());
    footerLabel.setText("Click a piece, then a highlighted square.  •  New game / Flip board");

    for (int display = 0; display < 64; display++) {
      int row = display / 8;
      int col = display % 8;
      int actual = flipped ? (7 - row) * 8 + (7 - col) : row * 8 + col;
      char piece = actual < latestBoard.length() ? latestBoard.charAt(actual) : '.';
      JButton button = squares[display];
      button.setText(glyph(piece));
      button.setForeground(Character.isUpperCase(piece) ? new Color(39, 58, 72) : new Color(15, 19, 24));
      boolean light = ((row + col) & 1) == 0;
      Color base = light ? LIGHT : DARK;
      if (latestLegal.contains("," + actual + ",")) base = light ? LEGAL_LIGHT : LEGAL_DARK;
      if (actual == selected) base = SELECTED;
      button.setBackground(base);
      button.setOpaque(true);
      button.setToolTipText(squareName(actual));
    }
  }

  private String glyph(char piece) {
    return switch (piece) {
      case 'K' -> "♔"; case 'Q' -> "♕"; case 'R' -> "♖";
      case 'B' -> "♗"; case 'N' -> "♘"; case 'P' -> "♙";
      case 'k' -> "♚"; case 'q' -> "♛"; case 'r' -> "♜";
      case 'b' -> "♝"; case 'n' -> "♞"; case 'p' -> "♟";
      default -> "";
    };
  }

  private String squareName(int index) {
    return "abcdefgh".substring(index % 8, index % 8 + 1) + (8 - index / 8);
  }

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
