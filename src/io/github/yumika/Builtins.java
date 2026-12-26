package io.github.yumika;

import io.github.yumika.javainterop.JavaInstanceWrapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Builtins {

  static YmkInstance loadBuiltins(Interpreter interpreter) {
    Map<String, YmkFunction> methods = new HashMap<>();
    YmkInstance builtins = new YmkInstance(new YmkClass("__builtins__", null, methods, false)) {
      @Override
      public String toString() {
        return "__builtins__";
      }
    };
    builtins.set("print", new YmkNativeFunction("print", 1, (_interpreter, args) -> {
      System.out.println(CUtils.stringify(args.get(0), 0));
      return null;
    }), interpreter);
    builtins.set("puts", new YmkNativeFunction("puts", 1, (_interpreter, args) -> {
      System.out.print(CUtils.stringify(args.get(0), 0));
      return null;
    }), interpreter);
    builtins.set("str", new YmkNativeFunction("str", 1, (_interpreter, args) -> {
      return CUtils.stringify(args.get(0), 0);
    }), interpreter);
    builtins.set("env", new YmkCallable() {
      @Override
      public int arity() {
        return 0;
      }
      @Override
      public Object call(Interpreter interpreter,
                         List<Object> arguments,
                         Map<String, Object> kwargs) {
        return interpreter.getEnvironment();
      }

      @Override
      public String toString() { return "<native fn environment>"; }
    }, interpreter);
    builtins.set("typeof", new YmkCallable() {
      @Override
      public int arity() {
        return 1;
      }

      @Override
      public Object call(Interpreter interpreter, List<Object> arguments, Map<String, Object> kwargs) {
        Object value = arguments.get(0);

        return interpreter.getTypeName(value);
      }

      @Override
      public String toString() {
        return "<native fn typeof>";
      }
    }, interpreter);
    builtins.set("isNumber", interpreter.isTypeOf(Double.class), interpreter);
    builtins.set("isString", interpreter.isTypeOf(String.class), interpreter);
    builtins.set("isBoolean", interpreter.isTypeOf(Boolean.class), interpreter);
    builtins.set("isArray", new YmkCallable() {
      @Override
      public int arity() { return 1; }

      @Override
      public Object call(Interpreter interpreter, List<Object> arguments, Map<String, Object> kwargs) {
        Object value = arguments.get(0);
        return value instanceof List<?> || (value instanceof JavaInstanceWrapper wrapper && wrapper.isArray());
      }

      @Override
      public String toString() { return "<native fn isArray>"; }
    }, interpreter);

    // Primitive float[] is used by the renderer for indexed writes and a
    // single bulk FloatBuffer.put(float[]) call each frame.
    builtins.set("floatArray", new YmkCallable() {
      @Override
      public int arity() { return 1; }

      @Override
      public Object call(Interpreter interpreter, List<Object> arguments, Map<String, Object> kwargs) {
        Object argument = arguments.get(0);
        if (!(argument instanceof Number number)) {
          throw new RuntimeError(null, "floatArray(size) expects a numeric size.");
        }
        int size = number.intValue();
        if (size < 0 || size > 20_000_000) {
          throw new RuntimeError(null, "floatArray(size) size must be between 0 and 20000000.");
        }
        return new JavaInstanceWrapper(new float[size]);
      }

      @Override
      public String toString() { return "<native fn floatArray>"; }
    }, interpreter);
    builtins.set("isFunction", interpreter.isTypeOfFunction(), interpreter);
    builtins.set("isObject", interpreter.isTypeOf(YmkInstance.class), interpreter);
    builtins.set("str", new YmkCallable() {
      @Override
      public int arity() {
        return -2;
      }

      @Override
      public Object call(Interpreter interpreter, List<Object> arguments, Map<String, Object> kwargs) {
        StringBuilder strBuilder = new StringBuilder();
        boolean isEmpty = true;
        for (Object argument : arguments) {
          strBuilder.append(argument.toString()).append(" ");
          if (isEmpty) {
            isEmpty = false;
          }
        }
        if (!isEmpty) {
          strBuilder.deleteCharAt(strBuilder.length() - 1);
        }
        return strBuilder.toString();
      }

      @Override
      public String toString() { return "<native fn to-string>"; }
    }, interpreter);
    builtins.set("length", new YmkCallable() {
      @Override
      public int arity() {
        return 1;
      }

      @Override
      public Object call(Interpreter interpreter, List<Object> arguments, Map<String, Object> kwargs) {
        if (arguments.get(0) instanceof List<?> list) {
          return (double) list.size();
        } else if (arguments.get(0) instanceof String string) {
          return (double) string.length();
        } else if (arguments.get(0) instanceof Map<?, ?> map) {
          return (double) map.size();
        } else if (arguments.get(0) instanceof JavaInstanceWrapper wrapper && wrapper.isArray()) {
          return (double) wrapper.arrayLength();
        } else {
          throw new RuntimeError(null, "Argument doesn't have a length.");
        }
      }

      @Override
      public String toString() { return "<native fn length>"; }
    }, interpreter);
    builtins.set("clock", new YmkCallable() {
      @Override
      public int arity() { return 0; }

      @Override
      public Object call(Interpreter interpreter,
                         List<Object> arguments,
                         Map<String, Object> kwargs) {
        return (double)System.currentTimeMillis() / 1000.0;
      }

      @Override
      public String toString() { return "<native fn>"; }
    }, interpreter);
    builtins.set("setTimeout",
        new YmkNativeFunction("setTimeout", 2,
            (_interpreter, args) -> {

              Object fn = args.get(0);
              double delay = (double) args.get(1);

              if (!(fn instanceof YmkCallable)) {
                throw new RuntimeError(null,
                    "First argument to setTimeout must be callable.");
              }
              return _interpreter.setTimeout((YmkCallable) fn, delay);

            }
        ), interpreter);
    builtins.set("setInterval",
        new YmkNativeFunction("setInterval", 2,
            (_interpreter, args) -> {

              Object fn = args.get(0);
              double delay = (double) args.get(1);

              if (!(fn instanceof YmkCallable)) {
                throw new RuntimeError(null,
                    "First argument to setInterval must be callable.");
              }
              return _interpreter.setInterval((YmkCallable) fn, delay);
            }
        ), interpreter);
    builtins.set("clearTimeout",
        new YmkNativeFunction("clearTimeout", 1,
            (_interpreter, args) -> {
              int id = (Integer) args.get(0);
              _interpreter.clearTimer(id);
              return null;
            }
        ), interpreter);
    builtins.set("clearInterval",
        new YmkNativeFunction("clearInterval", 1,
            (_interpreter, args) -> {
              int id = (Integer) args.get(0);
              _interpreter.clearTimer(id);
              return null;
            }
        ), interpreter);

    builtins.set("exit", new YmkCallable() {
      @Override
      public int arity() { return 0;}

      @Override
      public Void call(Interpreter interpreter,
                       List<Object> arguments,
                       Map<String, Object> kwargs) {
        System.exit(0);
        return null;
      }

      @Override
      public String toString() { return "<native fn exit>"; }
    }, interpreter);

    return builtins;
  }
}
