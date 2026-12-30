package io.github.yumika.graphics;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Path2D;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Animated, multi-pass luminous line art for YouMeKa Lang.
 *
 * The UI is intentionally a small desktop adapter. YMK configures the pattern;
 * Java2D batches each full line design into a Path2D and paints several stroke
 * layers to produce the glow. No LWJGL or native graphics dependencies needed.
 */
public final class GlowLines implements AutoCloseable {
  public static final int WOVEN = 0;
  public static final int SPIROGRAPH = 1;
  public static final int LISSAJOUS = 2;
  public static final int DOUBLE_WEAVE = 3;
  public static final int TRIPLE_WEAVE = 4;
  public static final int RADIAL_BLOOM = 5;
  public static final int PATTERN_COUNT = 6;
  public static final int MAX_LINE_COUNT = 8000;

  private final AtomicBoolean open = new AtomicBoolean(true);
  private final int initialWidth;
  private final int initialHeight;
  private final String title;
  private final Canvas canvas = new Canvas();
  private JFrame frame;
  private Timer timer;

  private volatile int pattern = WOVEN;
  private volatile int lineCount = 900;
  private volatile int twist = 13;
  private volatile double speed = 0.42;
  private volatile double glow = 1.0;
  private volatile double red = 1.0;
  private volatile double green = 0.80;
  private volatile double blue = 0.22;
  private volatile boolean autoHue;
  private volatile boolean paused;
  private volatile boolean showHelp = true;
  private volatile double phase;
  private volatile double lastFpsTime;
  private volatile int frameCounter;
  private volatile double fps;

  public GlowLines(int width, int height) {
    this(width, height, "YouMeKa GlowLines");
  }

  public GlowLines(int width, int height, String title) {
    if (width < 320 || height < 240) throw new IllegalArgumentException("Window must be at least 320x240");
    if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("GlowLines requires a graphical desktop session.");
    this.initialWidth = width;
    this.initialHeight = height;
    this.title = title == null || title.isBlank() ? "YouMeKa GlowLines" : title;
    runOnEdtAndWait(this::createWindow);
  }

  private void createWindow() {
    frame = new JFrame(title);
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    frame.setMinimumSize(new Dimension(480, 360));
    frame.setContentPane(canvas);
    frame.setSize(initialWidth, initialHeight);
    frame.setLocationRelativeTo(null);
    frame.addWindowListener(new WindowAdapter() {
      @Override public void windowClosed(WindowEvent event) {
        open.set(false);
        if (timer != null) timer.stop();
      }
    });

    canvas.setFocusable(true);
    canvas.setBackground(Color.BLACK);
    installKeyBindings();

    timer = new Timer(16, event -> tick());
    timer.setCoalesce(true);
    frame.setVisible(true);
    canvas.requestFocusInWindow();
    lastFpsTime = nowSeconds();
    timer.start();
  }

  /**
   * Use Swing key bindings at WHEN_IN_FOCUSED_WINDOW rather than a KeyListener
   * attached to the canvas. This keeps shortcuts working after clicking the
   * frame, and handles the ordinary keyboard '+' (Shift + '=') reliably.
   */
  private void installKeyBindings() {
    InputMap input = frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
    ActionMap actions = frame.getRootPane().getActionMap();

    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "pause", () -> paused = !paused);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "next-pattern", this::nextPattern);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "previous-pattern", this::previousPattern);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "faster", () -> setSpeed(Math.min(3.0, speed + 0.08)));
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "slower", () -> setSpeed(Math.max(0.0, speed - 0.08)));

    // Main keyboard: '+' is Shift+'=' on the usual US layout.
    Runnable more = () -> increaseLineCount(160);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, InputEvent.SHIFT_DOWN_MASK), "more-lines-shift-equals", more);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, 0), "more-lines-plus", more);
    // Numpad '+' is VK_ADD. Some keyboard layouts also report Shift+VK_PLUS.
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_ADD, 0), "more-lines-numpad", more);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, InputEvent.SHIFT_DOWN_MASK), "more-lines-shift-plus", more);

    Runnable fewer = () -> increaseLineCount(-160);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, 0), "fewer-lines-minus", fewer);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, 0), "fewer-lines-numpad", fewer);

    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_C, 0), "cycle-color", this::cycleColor);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_H, 0), "toggle-help", () -> setShowHelp(!showHelp));
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close-escape", this::close);
    bind(input, actions, KeyStroke.getKeyStroke(KeyEvent.VK_Q, 0), "close-q", this::close);
  }

  private void bind(InputMap input, ActionMap actions, KeyStroke key,
                    String name, Runnable operation) {
    input.put(key, name);
    actions.put(name, new AbstractAction() {
      @Override public void actionPerformed(ActionEvent event) { operation.run(); }
    });
  }

  public void increaseLineCount(int amount) {
    setLineCount(lineCount + amount);
  }

  private void cycleColor() {
    if (red > 0.8 && green > 0.55) setColor(0.20, 0.88, 1.0);
    else if (blue > 0.7) setColor(1.0, 0.25, 0.48);
    else if (red > 0.7 && blue > 0.2) setColor(0.58, 1.0, 0.32);
    else setColor(1.0, 0.80, 0.22);
  }

  private void tick() {
    if (!open.get()) return;
    if (!paused) phase += speed * 0.016;
    frameCounter++;
    double now = nowSeconds();
    if (now - lastFpsTime >= 1.0) {
      fps = frameCounter / (now - lastFpsTime);
      frameCounter = 0;
      lastFpsTime = now;
    }
    canvas.repaint();
  }

  public boolean isOpen() { return open.get(); }
  public boolean isPaused() { return paused; }
  public double fps() { return fps; }
  public double phase() { return phase; }
  public int pattern() { return pattern; }
  public int lineCount() { return lineCount; }
  public double speed() { return speed; }
  public double glow() { return glow; }

  public void setPattern(int value) {
    if (value < WOVEN || value >= PATTERN_COUNT) throw new IllegalArgumentException("pattern must be 0.." + (PATTERN_COUNT - 1));
    pattern = value;
    repaintOnEdt();
  }

  public void nextPattern() { setPattern((pattern + 1) % PATTERN_COUNT); }
  public void previousPattern() { setPattern((pattern + PATTERN_COUNT - 1) % PATTERN_COUNT); }

  public void setLineCount(int value) {
    lineCount = Math.max(40, Math.min(MAX_LINE_COUNT, value));
    repaintOnEdt();
  }

  public void setTwist(int value) {
    twist = Math.max(2, Math.min(37, value));
    repaintOnEdt();
  }

  public void setSpeed(double value) { speed = Math.max(0.0, Math.min(3.0, value)); }
  public void setGlow(double value) { glow = Math.max(0.1, Math.min(2.5, value)); repaintOnEdt(); }

  public void setColor(double r, double g, double b) {
    red = clamp01(r); green = clamp01(g); blue = clamp01(b);
    repaintOnEdt();
  }

  public void setAutoHue(boolean enabled) { autoHue = enabled; }
  public void setPaused(boolean value) { paused = value; }
  public void setShowHelp(boolean value) { showHelp = value; repaintOnEdt(); }

  public void close() {
    if (!open.getAndSet(false)) return;
    runOnEdt(() -> {
      if (timer != null) timer.stop();
      if (frame != null) frame.dispose();
    });
  }

  private void repaintOnEdt() { runOnEdt(canvas::repaint); }
  private static void runOnEdt(Runnable task) {
    if (SwingUtilities.isEventDispatchThread()) task.run();
    else SwingUtilities.invokeLater(task);
  }

  private static void runOnEdtAndWait(Runnable task) {
    try {
      if (SwingUtilities.isEventDispatchThread()) task.run();
      else SwingUtilities.invokeAndWait(task);
    } catch (Exception e) {
      throw new IllegalStateException("Could not initialize GlowLines window", e);
    }
  }

  private static double clamp01(double value) { return Math.max(0.0, Math.min(1.0, value)); }
  private static double nowSeconds() { return System.nanoTime() * 1.0e-9; }

  private Color currentColor() {
    if (!autoHue) return new Color((float) red, (float) green, (float) blue);
    float hue = (float) ((phase * 0.035) % 1.0);
    return Color.getHSBColor(hue, 0.72f, 1.0f);
  }

  private final class Canvas extends JPanel {
    private final Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO, 12000);
    private final BasicStroke[] strokes = {
        new BasicStroke(24.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND),
        new BasicStroke(13.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND),
        new BasicStroke(5.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND),
        new BasicStroke(1.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    };
    private final float[] glowAlpha = {0.035f, 0.075f, 0.19f, 0.95f};

    Canvas() {
      setOpaque(true);
      setBackground(Color.BLACK);
    }

    @Override protected void paintComponent(Graphics graphics) {
      super.paintComponent(graphics);
      Graphics2D g = (Graphics2D) graphics.create();
      try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double cx = getWidth() * 0.5;
        double cy = getHeight() * 0.49;
        double radius = Math.min(getWidth(), getHeight()) * 0.37;
        buildPattern(cx, cy, radius, phase);
        Color color = currentColor();
        for (int i = 0; i < strokes.length; i++) {
          g.setStroke(strokes[i]);
          g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(),
              Math.max(1, Math.min(255, Math.round(glowAlpha[i] * (float) glow * 255.0f)))));
          g.draw(path);
        }
        if (showHelp) drawOverlay(g);
      } finally {
        g.dispose();
      }
    }

    private void buildPattern(double cx, double cy, double radius, double time) {
      path.reset();
      if (pattern == WOVEN) buildWoven(cx, cy, radius, time, false);
      else if (pattern == SPIROGRAPH) buildSpirograph(cx, cy, radius, time);
      else if (pattern == LISSAJOUS) buildLissajous(cx, cy, radius, time);
      else if (pattern == DOUBLE_WEAVE) buildWoven(cx, cy, radius, time, true);
      else if (pattern == TRIPLE_WEAVE) buildTripleWeave(cx, cy, radius, time);
      else buildRadialBloom(cx, cy, radius, time);
    }

    /** Interlaced chords with moving inner anchors. */
    private void buildWoven(double cx, double cy, double radius, double time, boolean doubleWeave) {
      int count = lineCount;
      int multiplier = twist;
      double inner = doubleWeave ? 0.69 : 0.63;
      for (int i = 0; i < count; i++) {
        double t = i * Math.PI * 2.0 / count;
        double t2 = t * multiplier + time * (doubleWeave ? -0.31 : 0.23);
        double x1 = cx + radius * 0.99 * Math.cos(t);
        double y1 = cy + radius * 0.66 * Math.sin(t);
        double x2 = cx + radius * inner * Math.cos(t2);
        double y2 = cy + radius * inner * 0.66 * Math.sin(t2);
        path.moveTo(x1, y1);
        if (doubleWeave) {
          double mx = cx + radius * 0.22 * Math.cos((t + t2) * 0.5 + time);
          double my = cy + radius * 0.22 * Math.sin((t + t2) * 0.5 + time);
          path.quadTo(mx, my, x2, y2);
          double x3 = cx + radius * 0.98 * Math.cos(t + Math.PI);
          double y3 = cy + radius * 0.66 * Math.sin(t + Math.PI);
          path.moveTo(x3, y3);
          path.quadTo(cx - (mx - cx), cy - (my - cy), x2, y2);
        } else {
          path.lineTo(x2, y2);
        }
      }
      // Add a fine spirograph contour around the chord lattice.
      appendHypotrochoid(cx, cy, radius * 0.48, 9, 4, 3.0, time * 0.35, 900);
    }

    /** Three interlaced chord families for a denser luminous lattice. */
    private void buildTripleWeave(double cx, double cy, double radius, double time) {
      int count = lineCount;
      for (int i = 0; i < count; i++) {
        double t = i * Math.PI * 2.0 / count;
        double angleA = t;
        double angleB = t * twist + time * 0.25;
        double angleC = -t * (twist - 2.0) - time * 0.19;
        double xA = cx + radius * Math.cos(angleA);
        double yA = cy + radius * 0.66 * Math.sin(angleA);
        double xB = cx + radius * 0.72 * Math.cos(angleB);
        double yB = cy + radius * 0.48 * Math.sin(angleB);
        double xC = cx + radius * 0.43 * Math.cos(angleC);
        double yC = cy + radius * 0.29 * Math.sin(angleC);
        path.moveTo(xA, yA);
        path.lineTo(xB, yB);
        path.lineTo(xC, yC);
        path.moveTo(cx - (xA - cx), cy - (yA - cy));
        path.lineTo(xB, yB);
        path.lineTo(cx - (xC - cx), cy - (yC - cy));
      }
      appendHypotrochoid(cx, cy, radius * 0.45, 13, 5, 4.0, time * 0.18, Math.max(1400, count * 2));
    }

    /** Dense radial bloom: outer rays, crossing inner chords, and a flower contour. */
    private void buildRadialBloom(double cx, double cy, double radius, double time) {
      int count = lineCount;
      for (int i = 0; i < count; i++) {
        double t = i * Math.PI * 2.0 / count;
        double outerX = cx + radius * Math.cos(t);
        double outerY = cy + radius * 0.68 * Math.sin(t);
        double innerAngle = -t * (twist + 1.0) + time * 0.32;
        double innerX = cx + radius * 0.78 * Math.cos(innerAngle);
        double innerY = cy + radius * 0.53 * Math.sin(innerAngle);
        double coreAngle = t * (twist - 1.0) - time * 0.21;
        double coreX = cx + radius * 0.28 * Math.cos(coreAngle);
        double coreY = cy + radius * 0.19 * Math.sin(coreAngle);
        path.moveTo(outerX, outerY);
        path.lineTo(innerX, innerY);
        path.lineTo(coreX, coreY);
        path.moveTo(cx - (outerX - cx), cy - (outerY - cy));
        path.lineTo(innerX, innerY);
      }
      appendHypotrochoid(cx, cy, radius * 0.56, 17, 6, 5.8, -time * 0.13, Math.max(1800, count * 2));
      appendHypotrochoid(cx, cy, radius * 0.23, 11, 3, 2.8, time * 0.23, Math.max(1200, count));
    }

    private void buildSpirograph(double cx, double cy, double radius, double time) {
      appendHypotrochoid(cx, cy, radius * 0.060, 11, 4, 6.1, time * 0.35, 2400);
      appendHypotrochoid(cx, cy, radius * 0.060, 11, 4, 5.4, -time * 0.28 + 0.8, 2400);
      appendHypotrochoid(cx, cy, radius * 0.085, 7, 3, 3.7, time * 0.22 + 1.4, 1800);
    }

    private void buildLissajous(double cx, double cy, double radius, double time) {
      int curves = 9;
      int samples = Math.max(900, lineCount * 4);
      for (int curve = 0; curve < curves; curve++) {
        double phaseOffset = curve * Math.PI * 2.0 / curves;
        for (int i = 0; i <= samples; i++) {
          double t = i * Math.PI * 2.0 / samples;
          double x = cx + radius * (0.70 * Math.sin(3.0 * t + phaseOffset + time * 0.2)
              + 0.18 * Math.sin(11.0 * t - phaseOffset));
          double y = cy + radius * (0.53 * Math.sin(2.0 * t + phaseOffset * 0.7)
              + 0.20 * Math.sin(13.0 * t + time * 0.16));
          if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
      }
    }

    private void appendHypotrochoid(double cx, double cy, double scale, int outer,
                                    int inner, double distance, double rotation, int samples) {
      double ratio = (outer - inner) / (double) inner;
      for (int i = 0; i <= samples; i++) {
        double t = i * Math.PI * 2.0 / samples;
        double x = (outer - inner) * Math.cos(t) + distance * Math.cos(ratio * t);
        double y = (outer - inner) * Math.sin(t) - distance * Math.sin(ratio * t);
        double rx = x * Math.cos(rotation) - y * Math.sin(rotation);
        double ry = x * Math.sin(rotation) + y * Math.cos(rotation);
        double px = cx + rx * scale;
        double py = cy + ry * scale;
        if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
      }
    }

    private void drawOverlay(Graphics2D g) {
      g.setComposite(AlphaComposite.SrcOver);
      g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
      g.setColor(new Color(225, 235, 245, 205));
      String mode = switch (pattern) {
        case WOVEN -> "WOVEN";
        case SPIROGRAPH -> "SPIROGRAPH";
        case LISSAJOUS -> "LISSAJOUS";
        case DOUBLE_WEAVE -> "DOUBLE WEAVE";
        case TRIPLE_WEAVE -> "TRIPLE WEAVE";
        default -> "RADIAL BLOOM";
      };
      g.drawString("YOUMEKA GLOWLINES  /  " + mode, 18, 24);
      g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
      g.setColor(new Color(210, 220, 230, 155));
      g.drawString("SPACE pause   LEFT/RIGHT pattern   UP/DOWN speed   SHIFT+= / NUM+ more   - less   C color   H help   ESC quit", 18, getHeight() - 18);
      g.drawString(String.format(java.util.Locale.ROOT, "%.0f FPS   lines %d   speed %.2f", fps, lineCount, speed),
          18, 44);
      if (paused) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
        g.setColor(new Color(255, 255, 255, 220));
        String text = "PAUSED";
        int w = g.getFontMetrics().stringWidth(text);
        g.drawString(text, (getWidth() - w) / 2, getHeight() - 48);
      }
    }
  }
}
