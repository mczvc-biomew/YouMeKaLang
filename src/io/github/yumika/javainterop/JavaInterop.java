package io.github.yumika.javainterop;

import io.github.yumika.Interpreter;
import io.github.yumika.YmkCallable;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Shared conversion and invocation support for reflective Java interop. */
final class JavaInterop {
  private static final Object NO_MATCH = new Object();

  private JavaInterop() {}

  static Object noMatch() { return NO_MATCH; }

  static Object convertFieldValue(Object value, Class<?> targetType) {
    return convert(value, targetType, null);
  }

  static Object wrap(Object value) {
    if (value == null || value instanceof JavaPackage || value instanceof JavaClassWrapper
        || value instanceof JavaInstanceWrapper || value instanceof JavaStaticMethod
        || value instanceof JavaInstanceMethod) {
      return value;
    }
    Class<?> type = value.getClass();
    if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Float) {
      return ((Number) value).doubleValue();
    }
    if (type.isPrimitive() || value instanceof String || value instanceof Long || value instanceof Double
        || value instanceof Boolean || value instanceof Character) {
      return value;
    }
    return new JavaInstanceWrapper(value);
  }

  static Object unwrap(Object value) {
    return value instanceof JavaInstanceWrapper wrapper ? wrapper.getInstance() : value;
  }

  static Object invoke(Method method, Object receiver, List<Object> args, Interpreter interpreter) {
    Object[] converted = convertArguments(method.getParameterTypes(), method.isVarArgs(), args, interpreter);
    if (converted == null) throw new IllegalArgumentException("Arguments do not match " + method);
    try {
      Method invocable = findPublicMethod(method, receiver);
      return wrap(invocable.invoke(receiver, converted));
    } catch (InvocationTargetException e) {
      throw propagate("Java method failed: " + method.getDeclaringClass().getName() + "." + method.getName(), e.getCause());
    } catch (ReflectiveOperationException | IllegalArgumentException e) {
      throw new RuntimeException("Cannot invoke Java method " + method, e);
    }
  }

  /**
   * Methods returned by getMethods() on direct NIO buffers can be declared
   * by package-private JDK implementation classes (for example
   * java.nio.DirectFloatBufferU). Invoking those Method objects fails with
   * IllegalAccessException on modular JDKs even though the corresponding
   * Buffer/FloatBuffer API is public. Resolve the same signature on a public
   * superclass or interface before invoking it.
   */
  private static Method findPublicMethod(Method original, Object receiver)
      throws NoSuchMethodException {
    if (Modifier.isPublic(original.getDeclaringClass().getModifiers())) return original;

    Class<?> type = receiver == null ? original.getDeclaringClass() : receiver.getClass();
    while (type != null) {
      if (Modifier.isPublic(type.getModifiers())) {
        try {
          Method candidate = type.getDeclaredMethod(original.getName(), original.getParameterTypes());
          if (Modifier.isPublic(candidate.getModifiers())
              && Modifier.isPublic(candidate.getDeclaringClass().getModifiers())) {
            return candidate;
          }
        } catch (NoSuchMethodException ignored) {
          // Continue through public interfaces and superclasses.
        }
      }

      for (Class<?> iface : type.getInterfaces()) {
        Method candidate = findPublicInterfaceMethod(iface, original);
        if (candidate != null) return candidate;
      }
      type = type.getSuperclass();
    }

    // Preserve the original diagnostic when no public declaration exists.
    throw new NoSuchMethodException("No accessible public declaration for " + original);
  }

  private static Method findPublicInterfaceMethod(Class<?> iface, Method original) {
    if (Modifier.isPublic(iface.getModifiers())) {
      try {
        Method candidate = iface.getMethod(original.getName(), original.getParameterTypes());
        if (Modifier.isPublic(candidate.getDeclaringClass().getModifiers())) return candidate;
      } catch (NoSuchMethodException ignored) {
        // Search parent interfaces below.
      }
    }
    for (Class<?> parent : iface.getInterfaces()) {
      Method candidate = findPublicInterfaceMethod(parent, original);
      if (candidate != null) return candidate;
    }
    return null;
  }

  static Object construct(Constructor<?> constructor, List<Object> args, Interpreter interpreter) {
    Object[] converted = convertArguments(constructor.getParameterTypes(), constructor.isVarArgs(), args, interpreter);
    if (converted == null) throw new IllegalArgumentException("Arguments do not match " + constructor);
    try {
      return wrap(constructor.newInstance(converted));
    } catch (InvocationTargetException e) {
      throw propagate("Java constructor failed: " + constructor.getDeclaringClass().getName(), e.getCause());
    } catch (ReflectiveOperationException | IllegalArgumentException e) {
      throw new RuntimeException("Cannot construct Java class " + constructor.getDeclaringClass().getName(), e);
    }
  }

  static Method selectMethod(List<Method> methods, List<Object> args, Interpreter interpreter) {
    Method best = null;
    int bestScore = Integer.MAX_VALUE;
    for (Method method : methods) {
      int score = scoreArguments(method.getParameterTypes(), method.isVarArgs(), args, interpreter);
      if (score >= 0 && score < bestScore) {
        best = method;
        bestScore = score;
      }
    }
    return best;
  }

  static Constructor<?> selectConstructor(List<Constructor<?>> constructors, List<Object> args,
                                          Interpreter interpreter) {
    Constructor<?> best = null;
    int bestScore = Integer.MAX_VALUE;
    for (Constructor<?> constructor : constructors) {
      int score = scoreArguments(constructor.getParameterTypes(), constructor.isVarArgs(), args, interpreter);
      if (score >= 0 && score < bestScore) {
        best = constructor;
        bestScore = score;
      }
    }
    return best;
  }

  private static int scoreArguments(Class<?>[] parameterTypes, boolean varArgs,
                                    List<Object> args, Interpreter interpreter) {
    if (!varArgs && parameterTypes.length != args.size()) return -1;
    if (varArgs && args.size() < parameterTypes.length - 1) return -1;

    int score = 0;
    for (int i = 0; i < args.size(); i++) {
      Class<?> target = varArgs && i >= parameterTypes.length - 1
          ? parameterTypes[parameterTypes.length - 1].getComponentType()
          : parameterTypes[i];
      Object converted = convert(args.get(i), target, interpreter);
      if (converted == NO_MATCH) return -1;
      score += conversionCost(args.get(i), target);
    }
    return score;
  }

  private static Object[] convertArguments(Class<?>[] parameterTypes, boolean varArgs,
                                           List<Object> args, Interpreter interpreter) {
    if (!varArgs && parameterTypes.length != args.size()) return null;
    if (varArgs && args.size() < parameterTypes.length - 1) return null;

    int fixedCount = varArgs ? parameterTypes.length - 1 : parameterTypes.length;
    Object[] result = new Object[parameterTypes.length];
    for (int i = 0; i < fixedCount; i++) {
      Object converted = convert(args.get(i), parameterTypes[i], interpreter);
      if (converted == NO_MATCH) return null;
      result[i] = converted;
    }
    if (varArgs) {
      Class<?> component = parameterTypes[parameterTypes.length - 1].getComponentType();
      int count = args.size() - fixedCount;
      Object packed = Array.newInstance(component, count);
      for (int i = 0; i < count; i++) {
        Object converted = convert(args.get(fixedCount + i), component, interpreter);
        if (converted == NO_MATCH) return null;
        Array.set(packed, i, converted);
      }
      result[result.length - 1] = packed;
    }
    return result;
  }

  private static int conversionCost(Object original, Class<?> target) {
    if (original == null) return 3;
    Object value = unwrap(original);
    if (value != null && target.isInstance(value)) return 0;
    if (value instanceof Number number) {
      Class<?> boxedTarget = target.isPrimitive() ? boxed(target) : target;
      if (boxedTarget == Double.class && value instanceof Double) return 0;
      if (boxedTarget == Float.class && value instanceof Float) return 0;
      if (boxedTarget == Long.class && value instanceof Long) return 0;
      if (boxedTarget == Integer.class && value instanceof Integer) return 0;
      if (Number.class.isAssignableFrom(boxedTarget)) return 2;
    }
    if (target.isPrimitive()) return 3;
    if (original instanceof YmkCallable && target.isInterface()) return 8;
    if (target == Object.class) return 12;
    return 4;
  }

  private static Class<?> boxed(Class<?> type) {
    if (type == int.class) return Integer.class;
    if (type == long.class) return Long.class;
    if (type == float.class) return Float.class;
    if (type == double.class) return Double.class;
    if (type == short.class) return Short.class;
    if (type == byte.class) return Byte.class;
    if (type == boolean.class) return Boolean.class;
    if (type == char.class) return Character.class;
    return type;
  }

  private static Object convert(Object original, Class<?> target, Interpreter interpreter) {
    if (original == null) return target.isPrimitive() ? NO_MATCH : null;

    Object value = unwrap(original);
    if (value == null) return target.isPrimitive() ? NO_MATCH : null;
    if (target.isInstance(value)) return value;

    if (value instanceof Number number) {
      if (target == byte.class || target == Byte.class) return number.byteValue();
      if (target == short.class || target == Short.class) return number.shortValue();
      if (target == int.class || target == Integer.class) return number.intValue();
      if (target == long.class || target == Long.class) return number.longValue();
      if (target == float.class || target == Float.class) return number.floatValue();
      if (target == double.class || target == Double.class) return number.doubleValue();
    }

    if ((target == boolean.class || target == Boolean.class) && value instanceof Boolean) return value;
    if ((target == char.class || target == Character.class) && value instanceof Character) return value;
    if ((target == char.class || target == Character.class) && value instanceof String text && text.length() == 1) {
      return text.charAt(0);
    }
    if (target == String.class && value instanceof Character character) return character.toString();

    if (target.isArray() && value instanceof List<?> list) {
      Class<?> component = target.getComponentType();
      Object array = Array.newInstance(component, list.size());
      for (int i = 0; i < list.size(); i++) {
        Object element = convert(list.get(i), component, interpreter);
        if (element == NO_MATCH) return NO_MATCH;
        Array.set(array, i, element);
      }
      return array;
    }

    if (target.isEnum() && value instanceof String text) {
      try {
        @SuppressWarnings({"rawtypes", "unchecked"})
        Object enumValue = Enum.valueOf((Class<? extends Enum>) target, text);
        return enumValue;
      } catch (IllegalArgumentException ignored) {
        return NO_MATCH;
      }
    }

    if (value instanceof YmkCallable callable && target.isInterface() && interpreter != null
        && hasSingleAbstractMethod(target)) {
      return Proxy.newProxyInstance(target.getClassLoader(), new Class<?>[]{target},
          callbackHandler(callable, interpreter));
    }

    if (target == Object.class) return value;
    return NO_MATCH;
  }

  private static boolean hasSingleAbstractMethod(Class<?> type) {
    long count = Arrays.stream(type.getMethods())
        .filter(method -> Modifier.isAbstract(method.getModifiers()))
        .filter(method -> method.getDeclaringClass() != Object.class)
        .count();
    return count == 1;
  }

  private static InvocationHandler callbackHandler(YmkCallable callable, Interpreter interpreter) {
    return (proxy, method, args) -> {
      if (method.getDeclaringClass() == Object.class) {
        return switch (method.getName()) {
          case "toString" -> "<YouMeKa callback>";
          case "hashCode" -> System.identityHashCode(proxy);
          case "equals" -> proxy == args[0];
          default -> null;
        };
      }
      if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);

      List<Object> scriptArgs = new ArrayList<>();
      if (args != null) {
        for (Object arg : args) scriptArgs.add(fromJava(arg));
      }
      Object result = callable.call(interpreter, scriptArgs, Map.of());
      if (method.getReturnType() == void.class) return null;
      Object converted = convert(result, method.getReturnType(), interpreter);
      if (converted == NO_MATCH) {
        throw new IllegalStateException("YouMeKa callback returned a value incompatible with " + method);
      }
      return converted;
    };
  }

  private static Object fromJava(Object value) {
    if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
        || value instanceof Float || value instanceof Double) {
      return ((Number) value).doubleValue();
    }
    return wrap(value);
  }

  private static RuntimeException propagate(String message, Throwable cause) {
    if (cause instanceof RuntimeException runtime) return runtime;
    if (cause instanceof Error error) throw error;
    return new RuntimeException(message + ": " + cause, cause);
  }
}