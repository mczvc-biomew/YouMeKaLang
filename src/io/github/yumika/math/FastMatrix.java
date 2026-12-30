package io.github.yumika.math;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Row-major dense matrix with compiled Java traversal and multiplication. */
public final class FastMatrix {
  private final int rows;
  private final int columns;
  private final double[] values;

  public FastMatrix(int rows, int columns) {
    if (rows < 0 || columns < 0) throw new IllegalArgumentException("matrix dimensions must not be negative");
    this.rows = rows;
    this.columns = columns;
    this.values = new double[Math.multiplyExact(rows, columns)];
  }

  private FastMatrix(int rows, int columns, double[] values) {
    this.rows = rows;
    this.columns = columns;
    this.values = values;
  }

  public static FastMatrix zeros(int rows, int columns) { return new FastMatrix(rows, columns); }

  public static FastMatrix identity(int size) {
    FastMatrix matrix = new FastMatrix(size, size);
    for (int i = 0; i < size; i++) matrix.values[i * size + i] = 1.0;
    return matrix;
  }

  public int rows() { return rows; }
  public int columns() { return columns; }
  public int size() { return values.length; }

  public double get(int row, int column) { return values[index(row, column)]; }

  public FastMatrix put(int row, int column, double value) {
    values[index(row, column)] = value;
    return this;
  }

  public FastArray row(int row) {
    if (row < 0 || row >= rows) throw new IndexOutOfBoundsException("row " + row);
    double[] output = new double[columns];
    System.arraycopy(values, row * columns, output, 0, columns);
    return FastArray.owned(output);
  }

  public FastMatrix transpose() {
    FastMatrix output = new FastMatrix(columns, rows);
    for (int r = 0; r < rows; r++) {
      for (int c = 0; c < columns; c++) output.values[c * rows + r] = values[r * columns + c];
    }
    return output;
  }

  public FastMatrix add(FastMatrix other) {
    requireSameShape(other);
    FastMatrix output = new FastMatrix(rows, columns);
    for (int i = 0; i < values.length; i++) output.values[i] = values[i] + other.values[i];
    return output;
  }

  public FastMatrix scale(double scalar) {
    FastMatrix output = new FastMatrix(rows, columns);
    for (int i = 0; i < values.length; i++) output.values[i] = values[i] * scalar;
    return output;
  }

  /** Cache-friendly i-k-j matrix product. */
  public FastMatrix matmul(FastMatrix other) {
    Objects.requireNonNull(other, "other");
    if (columns != other.rows) {
      throw new IllegalArgumentException("Cannot multiply shapes " + rows + "x" + columns
          + " and " + other.rows + "x" + other.columns);
    }
    FastMatrix output = new FastMatrix(rows, other.columns);
    for (int i = 0; i < rows; i++) {
      int outRow = i * other.columns;
      int leftRow = i * columns;
      for (int k = 0; k < columns; k++) {
        double a = values[leftRow + k];
        int rightRow = k * other.columns;
        for (int j = 0; j < other.columns; j++) {
          output.values[outRow + j] += a * other.values[rightRow + j];
        }
      }
    }
    return output;
  }

  public FastArray multiply(FastArray vector) {
    if (columns != vector.length()) {
      throw new IllegalArgumentException("Matrix columns must equal vector length");
    }
    double[] input = vector.raw();
    double[] output = new double[rows];
    for (int r = 0; r < rows; r++) {
      double sum = 0.0;
      int offset = r * columns;
      for (int c = 0; c < columns; c++) sum += values[offset + c] * input[c];
      output[r] = sum;
    }
    return FastArray.owned(output);
  }

  public double sum() {
    double result = 0.0;
    for (double value : values) result += value;
    return result;
  }

  public List<List<Double>> toNestedList() {
    ArrayList<List<Double>> result = new ArrayList<>(rows);
    for (int r = 0; r < rows; r++) result.add(row(r).toList());
    return result;
  }

  private int index(int row, int column) {
    if (row < 0 || row >= rows || column < 0 || column >= columns) {
      throw new IndexOutOfBoundsException("index (" + row + ", " + column + ") outside " + rows + "x" + columns);
    }
    return row * columns + column;
  }

  private void requireSameShape(FastMatrix other) {
    if (other == null || rows != other.rows || columns != other.columns) {
      throw new IllegalArgumentException("Matrix shapes must match");
    }
  }

  @Override public String toString() { return "FastMatrix(" + rows + "x" + columns + ")"; }
}
