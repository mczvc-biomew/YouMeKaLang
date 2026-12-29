package io.github.yumika.javainterop;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * A lazily resolved Java package. In addition to the normal JVM classloaders,
 * this class supports external JARs configured with -Dymk.classpath=...
 *
 * The property accepts one or more path-separated entries. Each entry may be
 * a JAR file or a directory. Directories are added as class roots and all JAR
 * files below them (up to five levels deep) are added to one shared loader.
 */
public class JavaPackage {
  private static final String CLASSPATH_PROPERTY = "ymk.classpath";
  private static volatile ClassLoader externalClassLoader;
  private static volatile String externalClassPathSnapshot;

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
      // It may still be a subpackage. If it is ultimately invoked as a method,
      // the interpreter will show its usual unresolved-package diagnostic.
      JavaPackage subpackage = new JavaPackage(fullName);
      cache.put(name, subpackage);
      return subpackage;
    } catch (LinkageError e) {
      throw new IllegalStateException(
          "Could not link Java class '" + fullName + "'. Check that all required JARs "
              + "and matching LWJGL native dependencies are available. Configured -D"
              + CLASSPATH_PROPERTY + "=" + System.getProperty(CLASSPATH_PROPERTY, "<not set>"), e);
    }
  }

  private static Class<?> loadClass(String className) throws ClassNotFoundException {
    LinkedHashSet<ClassLoader> loaders = new LinkedHashSet<>();

    // Load the user-configured external JARs first. This is the important path
    // for `java -Dymk.classpath=/path/to/lwjgl-jars/ -jar YMK.jar ...`.
    ClassLoader external = getExternalClassLoader();
    if (external != null) loaders.add(external);

    ClassLoader context = Thread.currentThread().getContextClassLoader();
    ClassLoader own = JavaPackage.class.getClassLoader();
    ClassLoader system = ClassLoader.getSystemClassLoader();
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

  /**
   * Builds/rebuilds the external loader when the property value changes.
   * Classloaders are cached so classes share one consistent LWJGL type space.
   */
  private static ClassLoader getExternalClassLoader() {
    String configured = System.getProperty(CLASSPATH_PROPERTY, "").trim();
    if (configured.isEmpty()) return null;

    ClassLoader current = externalClassLoader;
    if (current != null && configured.equals(externalClassPathSnapshot)) return current;

    synchronized (JavaPackage.class) {
      current = externalClassLoader;
      if (current != null && configured.equals(externalClassPathSnapshot)) return current;

      List<URL> urls = new ArrayList<>();
      LinkedHashSet<Path> entries = new LinkedHashSet<>();
      String[] configuredEntries = configured.split(java.util.regex.Pattern.quote(File.pathSeparator));

      for (String rawEntry : configuredEntries) {
        if (rawEntry == null || rawEntry.isBlank()) continue;
        String normalized = rawEntry.trim();
        // Accept a classpath wildcard-style directory entry as well.
        if (normalized.endsWith(File.separator + "*")) {
          normalized = normalized.substring(0, normalized.length() - 2);
        }
        Path path = Path.of(normalized).toAbsolutePath().normalize();
        if (!Files.exists(path)) {
          System.err.println("[YouMeKa JavaInterop] classpath entry does not exist: " + path);
          continue;
        }

        if (Files.isDirectory(path)) {
          entries.add(path); // Also allows loose .class files in this folder.
          try (var stream = Files.walk(path, 5)) {
            stream.filter(Files::isRegularFile)
                .filter(file -> file.getFileName().toString().toLowerCase().endsWith(".jar"))
                .sorted(Comparator.comparing(Path::toString))
                .forEach(entries::add);
          } catch (IOException e) {
            throw new IllegalStateException("Cannot scan -D" + CLASSPATH_PROPERTY + " directory " + path, e);
          }
        } else if (path.toString().toLowerCase().endsWith(".jar")) {
          entries.add(path);
        } else {
          System.err.println("[YouMeKa JavaInterop] ignoring non-JAR classpath entry: " + path);
        }
      }

      for (Path entry : entries) {
        try {
          urls.add(entry.toUri().toURL());
        } catch (MalformedURLException e) {
          throw new IllegalStateException("Invalid Java classpath entry: " + entry, e);
        }
      }

      if (urls.isEmpty()) {
        System.err.println("[YouMeKa JavaInterop] -D" + CLASSPATH_PROPERTY
            + " was set but no JARs or class directories were found: " + configured);
        externalClassPathSnapshot = configured;
        externalClassLoader = null;
        return null;
      }

      ClassLoader parent = Thread.currentThread().getContextClassLoader();
      if (parent == null) parent = JavaPackage.class.getClassLoader();
      URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), parent);
      externalClassPathSnapshot = configured;
      externalClassLoader = loader;
      System.err.println("[YouMeKa JavaInterop] loaded " + urls.size()
          + " external classpath entries from -D" + CLASSPATH_PROPERTY + "=" + configured);
      return loader;
    }
  }

  public String getPackageName() {
    return packageName;
  }

  @Override
  public String toString() {
    return "<JavaPackage " + packageName + ">";
  }
}
