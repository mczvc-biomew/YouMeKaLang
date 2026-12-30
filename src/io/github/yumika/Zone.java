package io.github.yumika;

import java.util.ArrayList;

/** Mutable list adapter with a YMK-friendly replacement method (set is a language keyword). */
public final class Zone extends ArrayList<Object> {
  public Zone() { super(); }
  public Object putAt(int index, Object value) { return super.set(index, value); }
  public Object takeAt(int index) { return super.remove(index); }
}
