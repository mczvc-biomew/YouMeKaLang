package io.github.yumika.javainterop;

import java.lang.reflect.*;
import java.util.*;

public class JavaInstanceWrapper {
  private final Object instance;

  public JavaInstanceWrapper(Object instance) {
    this.instance = instance;
  }

  public Object getInstance() {
    return instance;
  }

  public Object get(String name) {
    List<Method> matching = new ArrayList<>();
    for (Method method : instance.getClass().getMethods()) {
      if (method.getName().equals(name)) matching.add(method);
    }
    if (!matching.isEmpty()) return new JavaInstanceMethod(instance, matching);

    try {
      Field field = instance.getClass().getField(name);
      return JavaInterop.wrap(field.get(instance));
    } catch (NoSuchFieldException e) {
      throw new RuntimeException("No such Java member: " + instance.getClass().getName() + "." + name);
    } catch (IllegalAccessException e) {
      throw new RuntimeException("Cannot access Java member: " + name, e);
    }
  }

  public void set(String name, Object value) {
    try {
      Field field = instance.getClass().getField(name);
      Object converted = JavaInterop.convertFieldValue(value, field.getType());
      if (converted == JavaInterop.noMatch()) {
        throw new IllegalArgumentException("Value is incompatible with field type " + field.getType().getName());
      }
      field.set(instance, converted);
    } catch (NoSuchFieldException e) {
      throw new RuntimeException("No such Java field: " + instance.getClass().getName() + "." + name);
    } catch (IllegalAccessException e) {
      throw new RuntimeException("Cannot set Java field: " + name, e);
    }
  }

  @Override
  public String toString() {
    return "<JavaObject " + instance.toString() + ">";
  }
}
