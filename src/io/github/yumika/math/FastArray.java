package io.github.yumika.math;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A compact, contiguous, primitive-double vector for YouMeKa.
 *
 * Operations are executed in Java loops over a double[]; YMK crosses the
 * reflection boundary once per operation, not once per element.
 */
public final class FastArray {
  private final double[] values;

  /** Creates a zero-filled vector of the requested length. */
  public FastArray(int length) {
    if (length < 0) throw new IllegalArgumentException("length must not be negative");
    this.values = new double[length];
  }

  private FastArray(double[] values, boolean copy) {
    this.values = copy ? values.clone() : values;
  }

  public static FastArray zeros(int length) { return new FastArray(length); }

  public static FastArray ones(int length) {
    double[] result = new double[checkedLength(length)];
    java.util.Arrays.fill(result, 1.0);
    return new FastArray(result, false);
  }

  public static FastArray full(int length, double value) {
    double[] result = new double[checkedLength(length)];
    java.util.Arrays.fill(result, value);
    return new FastArray(result, false);
  }

  public static FastArray of(double... values) {
    Objects.requireNonNull(values, "values");
    return new FastArray(values, true);
  }

  static FastArray owned(double[] values) {
    return new FastArray(values, false);
  }

  public static FastArray fromList(List<?> source) {
    Objects.requireNonNull(source, "source");
    double[] result = new double[source.size()];
    for (int i = 0; i < result.length; i++) {
      Object value = source.get(i);
      if (!(value instanceof Number number)) {
        throw new IllegalArgumentException("FastArray.fromList expects numeric values; index " + i + " is " + value);
      }
      result[i] = number.doubleValue();
    }
    return new FastArray(result, false);
  }

  /** Half-open range [start, stop), using a non-zero signed step. */
  public static FastArray arange(double start, double stop, double step) {
    if (!Double.isFinite(start) || !Double.isFinite(stop) || !Double.isFinite(step) || step == 0.0) {
      throw new IllegalArgumentException("arange requires finite start/stop and a non-zero finite step");
    }
    double span = (stop - start) / step;
    int length = span <= 0.0 ? 0 : checkedLength((int) Math.ceil(span - 1e-12));
    double[] result = new double[length];
    for (int i = 0; i < length; i++) result[i] = start + i * step;
    return new FastArray(result, false);
  }

  /** Evenly spaced values, including both endpoints (unless count is one). */
  public static FastArray linspace(double start, double stop, int count) {
    int n = checkedLength(count);
    double[] result = new double[n];
    if (n == 1) {
      result[0] = start;
    } else if (n > 1) {
      double step = (stop - start) / (n - 1);
      for (int i = 0; i < n; i++) result[i] = (i == n - 1) ? stop : start + i * step;
    }
    return new FastArray(result, false);
  }

  public int length() { return values.length; }
  public int size() { return values.length; }
  public boolean isEmpty() { return values.length == 0; }

  public double get(int index) { return values[checkedIndex(index)]; }

  /** YMK-friendly setter name: `set` is a language keyword in this build. */
  public FastArray put(int index, double value) {
    values[checkedIndex(index)] = value;
    return this;
  }

  public FastArray copy() { return new FastArray(values, true); }

  public List<Double> toList() {
    ArrayList<Double> list = new ArrayList<>(values.length);
    for (double value : values) list.add(value);
    return list;
  }

  /** A fresh direct native-order FloatBuffer, suitable for LWJGL buffer upload. */
  public FloatBuffer toDirectFloatBuffer() {
    FloatBuffer buffer = ByteBuffer.allocateDirect(values.length * Float.BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer();
    for (double value : values) buffer.put((float) value);
    buffer.flip();
    return buffer;
  }

  public double[] toDoubleArray() { return values.clone(); }

  // ----- Elementwise vector operations. Each method is one compiled Java loop. -----

  public FastArray add(FastArray other) { return binary(other, Op.ADD); }
  public FastArray subtract(FastArray other) { return binary(other, Op.SUB); }
  public FastArray multiply(FastArray other) { return binary(other, Op.MUL); }
  public FastArray divide(FastArray other) { return binary(other, Op.DIV); }
  public FastArray power(FastArray other) { return binary(other, Op.POW); }
  public FastArray minimum(FastArray other) { return binary(other, Op.MIN); }
  public FastArray maximum(FastArray other) { return binary(other, Op.MAX); }

  public FastArray addScalar(double scalar) { return scalar(scalar, Op.ADD); }
  public FastArray subtractScalar(double scalar) { return scalar(scalar, Op.SUB); }
  public FastArray multiplyScalar(double scalar) { return scalar(scalar, Op.MUL); }
  public FastArray divideScalar(double scalar) { return scalar(scalar, Op.DIV); }
  public FastArray powerScalar(double scalar) { return scalar(scalar, Op.POW); }
  public FastArray minimumScalar(double scalar) { return scalar(scalar, Op.MIN); }
  public FastArray maximumScalar(double scalar) { return scalar(scalar, Op.MAX); }

  public FastArray sin() { return unary(Op.SIN); }
  public FastArray cos() { return unary(Op.COS); }
  public FastArray tan() { return unary(Op.TAN); }
  public FastArray sqrt() { return unary(Op.SQRT); }
  public FastArray exp() { return unary(Op.EXP); }
  public FastArray log() { return unary(Op.LOG); }
  public FastArray abs() { return unary(Op.ABS); }
  public FastArray negate() { return unary(Op.NEG); }
  public FastArray square() { return unary(Op.SQUARE); }

  public FastArray clamp(double low, double high) {
    if (low > high) throw new IllegalArgumentException("clamp lower bound exceeds upper bound");
    double[] out = new double[values.length];
    for (int i = 0; i < out.length; i++) out[i] = Math.max(low, Math.min(high, values[i]));
    return new FastArray(out, false);
  }

  // In-place operations avoid allocating a result vector.
  public FastArray addInPlace(FastArray other) { return binaryInPlace(other, Op.ADD); }
  public FastArray subtractInPlace(FastArray other) { return binaryInPlace(other, Op.SUB); }
  public FastArray multiplyInPlace(FastArray other) { return binaryInPlace(other, Op.MUL); }
  public FastArray divideInPlace(FastArray other) { return binaryInPlace(other, Op.DIV); }
  public FastArray addScalarInPlace(double scalar) { return scalarInPlace(scalar, Op.ADD); }
  public FastArray multiplyScalarInPlace(double scalar) { return scalarInPlace(scalar, Op.MUL); }

  // Comparisons produce 0.0/1.0 masks, which can be passed to select().
  public FastArray greaterThan(double value) { return compare(value, Op.GT); }
  public FastArray greaterOrEqual(double value) { return compare(value, Op.GE); }
  public FastArray lessThan(double value) { return compare(value, Op.LT); }
  public FastArray lessOrEqual(double value) { return compare(value, Op.LE); }
  public FastArray equalTo(double value) { return compare(value, Op.EQ); }

  public FastArray select(FastArray mask) {
    requireSameLength(mask);
    int count = 0;
    for (double bit : mask.values) if (bit != 0.0) count++;
    double[] out = new double[count];
    int at = 0;
    for (int i = 0; i < values.length; i++) if (mask.values[i] != 0.0) out[at++] = values[i];
    return new FastArray(out, false);
  }

  public FastArray cumulativeSum() {
    double[] out = new double[values.length];
    double total = 0.0;
    for (int i = 0; i < values.length; i++) out[i] = total += values[i];
    return new FastArray(out, false);
  }

  public FastArray difference() {
    if (values.length < 2) return new FastArray(0);
    double[] out = new double[values.length - 1];
    for (int i = 1; i < values.length; i++) out[i - 1] = values[i] - values[i - 1];
    return new FastArray(out, false);
  }

  // ----- Reductions -----

  public double sum() {
    double result = 0.0;
    for (double value : values) result += value;
    return result;
  }

  public double mean() { return values.length == 0 ? Double.NaN : sum() / values.length; }

  public double min() {
    if (values.length == 0) return Double.POSITIVE_INFINITY;
    double result = values[0];
    for (int i = 1; i < values.length; i++) if (values[i] < result) result = values[i];
    return result;
  }

  public double max() {
    if (values.length == 0) return Double.NEGATIVE_INFINITY;
    double result = values[0];
    for (int i = 1; i < values.length; i++) if (values[i] > result) result = values[i];
    return result;
  }

  public int argMin() {
    if (values.length == 0) return -1;
    int best = 0;
    for (int i = 1; i < values.length; i++) if (values[i] < values[best]) best = i;
    return best;
  }

  public int argMax() {
    if (values.length == 0) return -1;
    int best = 0;
    for (int i = 1; i < values.length; i++) if (values[i] > values[best]) best = i;
    return best;
  }

  public int countNonZero() {
    int count = 0;
    for (double value : values) if (value != 0.0) count++;
    return count;
  }

  public double dot(FastArray other) {
    requireSameLength(other);
    double result = 0.0;
    for (int i = 0; i < values.length; i++) result += values[i] * other.values[i];
    return result;
  }

  public double norm() {
    double scale = 0.0;
    double ssq = 1.0;
    for (double value : values) {
      double a = Math.abs(value);
      if (a != 0.0) {
        if (scale < a) {
          double r = scale / a;
          ssq = 1.0 + ssq * r * r;
          scale = a;
        } else {
          double r = a / scale;
          ssq += r * r;
        }
      }
    }
    return scale == 0.0 ? 0.0 : scale * Math.sqrt(ssq);
  }

  // Package-private data access for FastLoop's fused kernels.
  double[] raw() { return values; }

  private FastArray binary(FastArray other, Op op) {
    requireSameLength(other);
    double[] out = new double[values.length];
    for (int i = 0; i < out.length; i++) out[i] = apply(values[i], other.values[i], op);
    return new FastArray(out, false);
  }

  private FastArray binaryInPlace(FastArray other, Op op) {
    requireSameLength(other);
    for (int i = 0; i < values.length; i++) values[i] = apply(values[i], other.values[i], op);
    return this;
  }

  private FastArray scalar(double scalar, Op op) {
    double[] out = new double[values.length];
    for (int i = 0; i < out.length; i++) out[i] = apply(values[i], scalar, op);
    return new FastArray(out, false);
  }

  private FastArray scalarInPlace(double scalar, Op op) {
    for (int i = 0; i < values.length; i++) values[i] = apply(values[i], scalar, op);
    return this;
  }

  private FastArray unary(Op op) {
    double[] out = new double[values.length];
    for (int i = 0; i < out.length; i++) {
      double v = values[i];
      out[i] = switch (op) {
        case SIN -> Math.sin(v);
        case COS -> Math.cos(v);
        case TAN -> Math.tan(v);
        case SQRT -> Math.sqrt(v);
        case EXP -> Math.exp(v);
        case LOG -> Math.log(v);
        case ABS -> Math.abs(v);
        case NEG -> -v;
        case SQUARE -> v * v;
        default -> throw new IllegalArgumentException("Not a unary operation: " + op);
      };
    }
    return new FastArray(out, false);
  }

  private FastArray compare(double scalar, Op op) {
    double[] out = new double[values.length];
    for (int i = 0; i < out.length; i++) {
      double v = values[i];
      boolean match = switch (op) {
        case GT -> v > scalar;
        case GE -> v >= scalar;
        case LT -> v < scalar;
        case LE -> v <= scalar;
        case EQ -> v == scalar;
        default -> false;
      };
      out[i] = match ? 1.0 : 0.0;
    }
    return new FastArray(out, false);
  }

  private void requireSameLength(FastArray other) {
    Objects.requireNonNull(other, "other");
    if (values.length != other.values.length) {
      throw new IllegalArgumentException("Vector lengths differ: " + values.length + " vs " + other.values.length);
    }
  }

  private int checkedIndex(int index) {
    if (index < 0 || index >= values.length) throw new IndexOutOfBoundsException("index " + index + ", length " + values.length);
    return index;
  }

  private static int checkedLength(int length) {
    if (length < 0) throw new IllegalArgumentException("length must not be negative");
    return length;
  }

  private enum Op { ADD, SUB, MUL, DIV, POW, MIN, MAX, GT, GE, LT, LE, EQ, SIN, COS, TAN, SQRT, EXP, LOG, ABS, NEG, SQUARE }

  private static double apply(double a, double b, Op op) {
    return switch (op) {
      case ADD -> a + b;
      case SUB -> a - b;
      case MUL -> a * b;
      case DIV -> a / b;
      case POW -> Math.pow(a, b);
      case MIN -> Math.min(a, b);
      case MAX -> Math.max(a, b);
      default -> throw new IllegalArgumentException("Not a binary operation: " + op);
    };
  }

  @Override public String toString() {
    int shown = Math.min(values.length, 8);
    StringBuilder builder = new StringBuilder("FastArray([ ");
    for (int i = 0; i < shown; i++) {
      if (i > 0) builder.append(", ");
      builder.append(values[i]);
    }
    if (shown < values.length) builder.append(", … ").append(values.length - shown).append(" more");
    return builder.append(" ])").toString();
  }
}
