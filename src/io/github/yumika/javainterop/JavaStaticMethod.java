package io.github.yumika.javainterop;

import io.github.yumika.Interpreter;

import java.lang.reflect.Method;
import java.util.List;

public class JavaStaticMethod {
  private final Class<?> cls;
  private final String methodName;
  private final List<Method> overloads;

  public JavaStaticMethod(Class<?> cls, String methodName, List<Method> overloads) {
    this.cls = cls;
    this.methodName = methodName;
    this.overloads = List.copyOf(overloads);
  }

  public Object call(Interpreter interpreter, List<Object> args) {
    Method method = JavaInterop.selectMethod(overloads, args, interpreter);
    if (method == null) {
      throw new RuntimeException("No suitable static overload: " + cls.getName() + "." + methodName
          + " with " + args.size() + " argument(s).");
    }
    return JavaInterop.invoke(method, null, args, interpreter);
  }
}

