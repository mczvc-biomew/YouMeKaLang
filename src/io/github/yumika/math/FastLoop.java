package io.github.yumika.math;

import java.util.Locale;
import java.util.Objects;

/**
 * Bulk traversal facade for YouMeKa. Operation selection occurs once before the
 * loop, and the entire traversal runs in compiled Java without YMK callbacks.
 */
public final class FastLoop {
  private FastLoop() {}

  public static FastArray range(double start, double stop, double step) {
    return FastArray.arange(start, stop, step);
  }

  public static FastArray unary(FastArray input, String operation) {
    Objects.requireNonNull(input, "input");
    String op = normalize(operation);
    double[] source = input.raw();
    double[] result = new double[source.length];
    switch (op) {
      case "sin" -> { for (int i = 0; i < source.length; i++) result[i] = Math.sin(source[i]); }
      case "cos" -> { for (int i = 0; i < source.length; i++) result[i] = Math.cos(source[i]); }
      case "tan" -> { for (int i = 0; i < source.length; i++) result[i] = Math.tan(source[i]); }
      case "sqrt" -> { for (int i = 0; i < source.length; i++) result[i] = Math.sqrt(source[i]); }
      case "exp" -> { for (int i = 0; i < source.length; i++) result[i] = Math.exp(source[i]); }
      case "log" -> { for (int i = 0; i < source.length; i++) result[i] = Math.log(source[i]); }
      case "abs" -> { for (int i = 0; i < source.length; i++) result[i] = Math.abs(source[i]); }
      case "square" -> { for (int i = 0; i < source.length; i++) result[i] = source[i] * source[i]; }
      case "negate" -> { for (int i = 0; i < source.length; i++) result[i] = -source[i]; }
      default -> throw new IllegalArgumentException("Unknown unary operation: " + operation);
    }
    return FastArray.owned(result);
  }

  public static FastArray binary(FastArray left, FastArray right, String operation) {
    Objects.requireNonNull(left, "left");
    Objects.requireNonNull(right, "right");
    double[] a = left.raw();
    double[] b = right.raw();
    if (a.length != b.length) throw new IllegalArgumentException("Vector lengths differ: " + a.length + " vs " + b.length);
    double[] out = new double[a.length];
    String op = normalize(operation);
    switch (op) {
      case "add", "+" -> { for (int i = 0; i < out.length; i++) out[i] = a[i] + b[i]; }
      case "sub", "subtract", "-" -> { for (int i = 0; i < out.length; i++) out[i] = a[i] - b[i]; }
      case "mul", "multiply", "*" -> { for (int i = 0; i < out.length; i++) out[i] = a[i] * b[i]; }
      case "div", "divide", "/" -> { for (int i = 0; i < out.length; i++) out[i] = a[i] / b[i]; }
      case "pow" -> { for (int i = 0; i < out.length; i++) out[i] = Math.pow(a[i], b[i]); }
      case "min" -> { for (int i = 0; i < out.length; i++) out[i] = Math.min(a[i], b[i]); }
      case "max" -> { for (int i = 0; i < out.length; i++) out[i] = Math.max(a[i], b[i]); }
      default -> throw new IllegalArgumentException("Unknown binary operation: " + operation);
    }
    return FastArray.owned(out);
  }

  public static FastArray scalar(FastArray input, String operation, double scalar) {
    Objects.requireNonNull(input, "input");
    double[] source = input.raw();
    double[] result = new double[source.length];
    String op = normalize(operation);
    switch (op) {
      case "add", "+" -> { for (int i = 0; i < source.length; i++) result[i] = source[i] + scalar; }
      case "sub", "subtract", "-" -> { for (int i = 0; i < source.length; i++) result[i] = source[i] - scalar; }
      case "mul", "multiply", "*" -> { for (int i = 0; i < source.length; i++) result[i] = source[i] * scalar; }
      case "div", "divide", "/" -> { for (int i = 0; i < source.length; i++) result[i] = source[i] / scalar; }
      case "pow" -> { for (int i = 0; i < source.length; i++) result[i] = Math.pow(source[i], scalar); }
      case "min" -> { for (int i = 0; i < source.length; i++) result[i] = Math.min(source[i], scalar); }
      case "max" -> { for (int i = 0; i < source.length; i++) result[i] = Math.max(source[i], scalar); }
      default -> throw new IllegalArgumentException("Unknown scalar operation: " + operation);
    }
    return FastArray.owned(result);
  }

  /** Fused affine traversal: output[i] = input[i] * scale + bias. */
  public static FastArray affine(FastArray input, double scale, double bias) {
    double[] source = input.raw();
    double[] output = new double[source.length];
    for (int i = 0; i < source.length; i++) output[i] = source[i] * scale + bias;
    return FastArray.owned(output);
  }

  /** Fused SAXPY traversal: output[i] = alpha * x[i] + y[i]. */
  public static FastArray saxpy(double alpha, FastArray x, FastArray y) {
    double[] a = x.raw();
    double[] b = y.raw();
    if (a.length != b.length) throw new IllegalArgumentException("Vector lengths differ: " + a.length + " vs " + b.length);
    double[] out = new double[a.length];
    for (int i = 0; i < out.length; i++) out[i] = alpha * a[i] + b[i];
    return FastArray.owned(out);
  }

  /** Fused sum-of-squares reduction without allocating an intermediate vector. */
  public static double sumSquares(FastArray input) {
    double sum = 0.0;
    for (double value : input.raw()) sum += value * value;
    return sum;
  }

  public static double reduce(FastArray input, String operation) {
    Objects.requireNonNull(input, "input");
    String op = normalize(operation);
    double[] values = input.raw();
    switch (op) {
      case "sum" -> {
        double sum = 0.0;
        for (double value : values) sum += value;
        return sum;
      }
      case "mean" -> {
        if (values.length == 0) return Double.NaN;
        double sum = 0.0;
        for (double value : values) sum += value;
        return sum / values.length;
      }
      case "min" -> {
        if (values.length == 0) return Double.POSITIVE_INFINITY;
        double min = values[0];
        for (int i = 1; i < values.length; i++) if (values[i] < min) min = values[i];
        return min;
      }
      case "max" -> {
        if (values.length == 0) return Double.NEGATIVE_INFINITY;
        double max = values[0];
        for (int i = 1; i < values.length; i++) if (values[i] > max) max = values[i];
        return max;
      }
      case "sum_squares", "sumsquares" -> {
        double sum = 0.0;
        for (double value : values) sum += value * value;
        return sum;
      }
      default -> throw new IllegalArgumentException("Unknown reduction: " + operation);
    }
  }

  private static String normalize(String operation) {
    if (operation == null) throw new IllegalArgumentException("operation must not be null");
    return operation.toLowerCase(Locale.ROOT).trim();
  }
}
