package io.github.yumika;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * A standalone output console that can be constructed and controlled from
 * YouMeKa through Java interop.
 *
 * Example:
 *   var console = io.github.yumika.Console("My program");
 *   console.redirectSystemStreams();
 *   print("Hello from YouMeKa");
 *   console.println("Direct Console output");
 *   console.restoreSystemStreams();
 *   console.close();
 */
public class Console implements AutoCloseable {
  private static final int MAX_DOCUMENT_CHARS = 1_000_000;

  private final JFrame frame;
  private final JTextArea textArea;
  private final ConsoleOutputStream outputStream;
  private final PrintStream printStream;
  private volatile boolean open = true;

  private PrintStream previousOut;
  private PrintStream previousErr;
  private boolean streamsRedirected;

  public Console() {
    this("YouMeKa Console");
  }

  public Console(String title) {
    UiParts ui = createUi(title == null || title.isBlank() ? "YouMeKa Console" : title);
    this.frame = ui.frame;
    this.textArea = ui.textArea;
    this.outputStream = new ConsoleOutputStream(this);
    this.printStream = new PrintStream(outputStream, true, StandardCharsets.UTF_8);
  }

  private UiParts createUi(String title) {
    FutureTask<UiParts> task = new FutureTask<>(() -> {
      try {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
      } catch (Exception ignored) {
        // Use Swing's default look and feel.
      }

      JFrame window = new JFrame(title);
      window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
      window.addWindowListener(new WindowAdapter() {
        @Override public void windowClosed(WindowEvent event) {
          handleWindowClosed();
        }
      });
      window.setLayout(new BorderLayout());
      window.getContentPane().setBackground(new Color(24, 28, 35));
      window.setPreferredSize(new Dimension(820, 440));

      JTextArea output = new JTextArea();
      output.setEditable(false);
      output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
      output.setBackground(Color.BLACK);
      output.setForeground(new Color(226, 235, 226));
      output.setCaretColor(new Color(255, 220, 110));
      output.setLineWrap(false);
      output.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

      JScrollPane scroll = new JScrollPane(output,
          JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
          JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
      window.add(scroll, BorderLayout.CENTER);
      window.pack();
      window.setLocationByPlatform(true);
      window.setVisible(true);
      return new UiParts(window, output);
    });

    if (SwingUtilities.isEventDispatchThread()) {
      task.run();
    } else {
      SwingUtilities.invokeLater(task);
    }
    try {
      return task.get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while creating Console window", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("Could not create Console window", e.getCause());
    }
  }

  /** Appends text on the Swing event-dispatch thread. Used by ConsoleOutputStream. */
  void appendOutput(String text) {
    if (text == null || text.isEmpty() || !open) return;
    Runnable append = () -> {
      if (!open) return;
      textArea.append(text);
      int excess = textArea.getDocument().getLength() - MAX_DOCUMENT_CHARS;
      if (excess > 0) {
        try {
          textArea.getDocument().remove(0, excess);
        } catch (javax.swing.text.BadLocationException ignored) {
          // The document may have changed between length calculation and removal.
        }
      }
      textArea.setCaretPosition(textArea.getDocument().getLength());
    };
    if (SwingUtilities.isEventDispatchThread()) append.run();
    else SwingUtilities.invokeLater(append);
  }

  /** Writes a value without adding a line break. */
  public void print(Object value) {
    ensureOpen();
    printStream.print(String.valueOf(value));
    printStream.flush();
  }

  /** YMK-safe alias for print(); `print` is a reserved language keyword. */
  public void write(Object value) {
    ensureOpen();
    printStream.print(String.valueOf(value));
    printStream.flush();
  }

  /** YMK-safe alias for println(Object). */
  public void writeLine(Object value) {
    ensureOpen();
    printStream.println(String.valueOf(value));
    printStream.flush();
  }

  /** Writes a value followed by the platform line separator. */
  public void println(Object value) {
    ensureOpen();
    printStream.println(String.valueOf(value));
    printStream.flush();
  }

  /** Writes a blank line. */
  public void println() {
    ensureOpen();
    printStream.println();
    printStream.flush();
  }

  /** Formatted output using java.util.Formatter syntax. */
  public void printf(String format, Object... arguments) {
    ensureOpen();
    printStream.printf(Locale.ROOT, format, arguments);
    printStream.flush();
  }

  /** Clears the visible text. */
  public void clear() {
    runOnEdtAndWait(() -> textArea.setText(""));
  }

  /** Returns a snapshot of the current console text. */
  public String getText() {
    final String[] result = new String[1];
    runOnEdtAndWait(() -> result[0] = textArea.getText());
    return result[0];
  }

  /** Returns this console's byte output stream. */
  public ConsoleOutputStream getOutputStream() {
    return outputStream;
  }

  /** Returns a UTF-8 PrintStream connected to this console. */
  public PrintStream getPrintStream() {
    return printStream;
  }

  /**
   * Redirects System.out and System.err in the current JVM to this window.
   * This also redirects the built-in YouMeKa print() and puts() functions.
   */
  public synchronized Console redirectSystemStreams() {
    ensureOpen();
    if (!streamsRedirected) {
      previousOut = System.out;
      previousErr = System.err;
      System.setOut(printStream);
      System.setErr(printStream);
      streamsRedirected = true;
    }
    return this;
  }

  /** Restores System.out and System.err if they still point to this console. */
  public synchronized Console restoreSystemStreams() {
    if (streamsRedirected) {
      if (System.out == printStream && previousOut != null) System.setOut(previousOut);
      if (System.err == printStream && previousErr != null) System.setErr(previousErr);
      previousOut = null;
      previousErr = null;
      streamsRedirected = false;
    }
    return this;
  }

  public void setTitle(String title) {
    runOnEdt(() -> frame.setTitle(Objects.requireNonNullElse(title, "YouMeKa Console")));
  }

  public void setVisible(boolean visible) {
    if (visible && !open) throw new IllegalStateException("Console is closed");
    runOnEdt(() -> frame.setVisible(visible));
  }

  public boolean isOpen() {
    return open;
  }

  public void bringToFront() {
    if (!open) return;
    runOnEdt(() -> {
      frame.setVisible(true);
      frame.setExtendedState(JFrame.NORMAL);
      frame.toFront();
      frame.requestFocus();
    });
  }

  @Override
  public void close() {
    if (!open) return;
    restoreSystemStreams();
    try {
      printStream.flush();
      outputStream.close();
    } catch (IOException ignored) {
      // Closing the UI should not fail because of a final stream flush.
    }
    // Drain any queued Swing appends before marking the console closed. This
    // prevents a fast `println(); close();` sequence from dropping its output.
    runOnEdtAndWait(() -> {
      if (!open) return;
      open = false;
      frame.dispose();
    });
  }

  private void handleWindowClosed() {
    if (!open) return;
    restoreSystemStreams();
    try {
      outputStream.close();
    } catch (IOException ignored) {
      // The window has already closed.
    }
    open = false;
  }

  private void ensureOpen() {
    if (!open) throw new IllegalStateException("Console is closed");
  }

  private static void runOnEdt(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) action.run();
    else SwingUtilities.invokeLater(action);
  }

  private static void runOnEdtAndWait(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) {
      action.run();
      return;
    }
    try {
      SwingUtilities.invokeAndWait(action);
    } catch (Exception e) {
      throw new IllegalStateException("Could not update Console window", e);
    }
  }

  private record UiParts(JFrame frame, JTextArea textArea) { }
}
