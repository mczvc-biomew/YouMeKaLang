package io.github.yumika.math;

/**
 * Compiled sequential kernel for the Clifford attractor workload in chaosgame.cpp.
 * Each point depends on the previous (x,y), so it is traversed in one Java loop.
 */
public final class CliffordAttractorKernel {
  private double x;
  private double y;
  private double a;
  private double b;
  private double c;
  private double d;

  public CliffordAttractorKernel(double x, double y, double a, double b, double c, double d) {
    this.x = x;
    this.y = y;
    setParameters(a, b, c, d);
  }

  public static CliffordAttractorKernel defaults() {
    return new CliffordAttractorKernel(0.1, 0.1, -0.976918, 2.870979, 0.718145, 0.642928);
  }

  public CliffordAttractorKernel setParameters(double a, double b, double c, double d) {
    this.a = a;
    this.b = b;
    this.c = c;
    this.d = d;
    return this;
  }

  public CliffordAttractorKernel reset(double startX, double startY) {
    this.x = startX;
    this.y = startY;
    return this;
  }

  /** Generate `count` successive (x,y) pairs into a row-major [count x 2] matrix. */
  public FastMatrix generate(int count) {
    if (count < 0) throw new IllegalArgumentException("count must not be negative");
    FastMatrix points = FastMatrix.zeros(count, 2);
    for (int i = 0; i < count; i++) {
      double u = Math.sin(y * b) + c * Math.sin(x * b);
      double v = Math.sin(x * a) + d * Math.sin(y * a);
      x = u;
      y = v;
      points.put(i, 0, x);
      points.put(i, 1, y);
    }
    return points;
  }

  /** Generate directly into an existing matrix to reuse caller-owned storage. */
  public CliffordAttractorKernel generateInto(FastMatrix output) {
    if (output.columns() != 2) throw new IllegalArgumentException("output matrix must have exactly 2 columns");
    for (int i = 0; i < output.rows(); i++) {
      double u = Math.sin(y * b) + c * Math.sin(x * b);
      double v = Math.sin(x * a) + d * Math.sin(y * a);
      x = u;
      y = v;
      output.put(i, 0, x);
      output.put(i, 1, y);
    }
    return this;
  }

  public double x() { return x; }
  public double y() { return y; }
}
