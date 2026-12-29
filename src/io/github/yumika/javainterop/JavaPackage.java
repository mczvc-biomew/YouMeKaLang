package io.github.yumika.javainterop;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Java package lookup with an optional external JAR directory from -Dymk.classpath. */
public class JavaPackage {
  private static final Object LOADER_LOCK = new Object();
  private static volatile String configuredClasspath;
  private static volatile ClassLoader externalLoader;

  private final String packageName;
  private final Map<String, Object> cache = new HashMap<>();

  public JavaPackage(String packageName) {
    this.packageName = packageName;
  }

  public Object get(String name) {
    if (cache.containsKey(name)) return cache.get(name);

    String fullName = packageName + "." + name;
    try {
      Class<?> cls = loadClass(fullName);
      JavaClassWrapper wrapper = new JavaClassWrapper(cls);
      cache.put(name, wrapper);
      return wrapper;
    } catch (ClassNotFoundException e) {
      JavaPackage subpackage = new JavaPackage(fullName);
      cache.put(name, subpackage);
      return subpackage;
    } catch (LinkageError e) {
      throw new IllegalStateException(
          "Could not link Java class '" + fullName + "'. Check that all required JARs "
              + "and matching native JARs are in -Dymk.classpath.", e);
    }
  }

  private static Class<?> loadClass(String className) throws ClassNotFoundException {
    LinkedHashSet<ClassLoader> loaders = new LinkedHashSet<>();
    ClassLoader external = getExternalLoader();
    ClassLoader context = Thread.currentThread().getContextClassLoader();
    ClassLoader own = JavaPackage.class.getClassLoader();
    ClassLoader system = ClassLoader.getSystemClassLoader();
    if (external != null) loaders.add(external);
    if (context != null) loaders.add(context);
    if (own != null) loaders.add(own);
    if (system != null) loaders.add(system);

    ClassNotFoundException failure = null;
    for (ClassLoader loader : loaders) {
      try {
        return Class.forName(className, false, loader);
      } catch (ClassNotFoundException e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
    }

    try {
      return Class.forName(className, false, null);
    } catch (ClassNotFoundException e) {
      if (failure != null) e.addSuppressed(failure);
      throw e;
    }
  }

  private static ClassLoader getExternalLoader() {
    String classpath = System.getProperty("ymk.classpath", "").trim();
    if (classpath.isEmpty()) return null;
    if (classpath.equals(configuredClasspath) && externalLoader != null) return externalLoader;

    synchronized (LOADER_LOCK) {
      if (classpath.equals(configuredClasspath) && externalLoader != null) return externalLoader;
      List<URL> urls = new ArrayList<>();
      String[] entries = classpath.split(java.util.regex.Pattern.quote(System.getProperty("path.separator")));
      for (String entry : entries) {
        if (entry == null || entry.isBlank()) continue;
        Path path = Path.of(entry).toAbsolutePath().normalize();
        if (Files.isDirectory(path)) {
          try {
            urls.add(path.toUri().toURL());
            try (var stream = Files.walk(path, 5)) {
              stream.filter(Files::isRegularFile)
                  .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".jar"))
                  .forEach(p -> {
                    try { urls.add(p.toUri().toURL()); }
                    catch (Exception e) { throw new IllegalStateException("Invalid JAR path: " + p, e); }
                  });
            }
          } catch (IOException e) {
            throw new IllegalArgumentException("Cannot scan ymk.classpath directory: " + path, e);
          }
        } else if (Files.isRegularFile(path) && path.toString().toLowerCase().endsWith(".jar")) {
          try { urls.add(path.toUri().toURL()); }
          catch (Exception e) { throw new IllegalArgumentException("Invalid JAR path: " + path, e); }
        }
      }

      if (urls.isEmpty()) {
        throw new IllegalArgumentException("No JAR files or class directories found in -Dymk.classpath=" + classpath);
      }
      externalLoader = new URLClassLoader(urls.toArray(URL[]::new), JavaPackage.class.getClassLoader());
      configuredClasspath = classpath;
      return externalLoader;
    }
  }

  public String getPackageName() { return packageName; }

  @Override
  public String toString() { return "<JavaPackage " + packageName + ">"; }
}
