package io.github.yumika.javainterop;

import io.github.yumika.Interpreter;

import java.lang.reflect.Method;
import java.util.List;

public class JavaInstanceMethod {
  private final Object instance;
  private final List<Method> overloads;


  public JavaInstanceMethod(Object instance, List<Method> overloads) {
    this.instance = instance;
    this.overloads = List.copyOf(overloads);
//    this.methodName = methodName;
  }

  public Object call(Interpreter interpreter, List<Object> args) {
    Method method = JavaInterop.selectMethod(overloads, args, interpreter);
    if (method == null) {
      throw new RuntimeException("No suitable Java instance method for " + instance.getClass().getName()
          + " with " + args.size() + " argument(s).");
    }
    return JavaInterop.invoke(method, instance, args, interpreter);
  }

}
