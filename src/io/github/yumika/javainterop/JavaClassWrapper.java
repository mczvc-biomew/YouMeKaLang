package io.github.yumika.javainterop;

import io.github.yumika.Interpreter;

import java.lang.reflect.*;
import java.util.*;

public class JavaClassWrapper {
  private final Class<?> javaClass;

  public JavaClassWrapper(Class<?> cls) {
    this.javaClass = cls;
  }

  public Object call(Interpreter interpreter, List<Object> args) {
    List<Constructor<?>> constructors = Arrays.asList(javaClass.getConstructors());
    Constructor<?> constructor = JavaInterop.selectConstructor(constructors, args, interpreter);
    if (constructor == null) {
      throw new RuntimeException("No suitable constructor for " + javaClass.getName()
          + " with " + args.size() + " argument(s).");
    }
    return JavaInterop.construct(constructor, args, interpreter);
  }

  public Object get(String name) {
    List<Method> methods = new ArrayList<>();
    for (Method method : javaClass.getMethods()) {
      if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers())) {
        methods.add(method);
      }
    }
    if (!methods.isEmpty()) return new JavaStaticMethod(javaClass, name, methods);

    try {
      Field field = javaClass.getField(name);
      if (!Modifier.isStatic(field.getModifiers())) {
        throw new RuntimeException("Member is not static: " + javaClass.getName() + "." + name);
      }
      return JavaInterop.wrap(field.get(null));
    } catch (NoSuchFieldException e) {
      throw new RuntimeException("No such static member: " + javaClass.getName() + "." + name);
    } catch (IllegalAccessException e) {
      throw new RuntimeException("Cannot access static member: " + javaClass.getName() + "." + name, e);
    }
  }

  @Override
  public String toString() {
    return "<JavaClass " + javaClass.getName() + ">";
  }
}
