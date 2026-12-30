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
 * Java package lookup with external dependency support through -Dymk.classpath.
 * Entries may be JAR files or directories containing loose classes and nested JARs.
 */
public class JavaPackage {
  private static final String PROPERTY = "ymk.classpath";
  private static volatile String lastPath = "";
  private static volatile ClassLoader externalLoader;
  private static final Object LOCK = new Object();

  private final String packageName;
  private final Map<String, Object> cache = new HashMap<>();

  public JavaPackage(String packageName) {
    this.packageName = packageName;
  }

  public Object get(String name) {
    if (cache.containsKey(name)) return cache.get(name);
    String fullName = packageName + "." + name;
    try {
      Class<?> type = loadClass(fullName);
      JavaClassWrapper wrapper = new JavaClassWrapper(type);
      cache.put(name, wrapper);
      return wrapper;
    } catch (ClassNotFoundException e) {
      JavaPackage subpackage = new JavaPackage(fullName);
      cache.put(name, subpackage);
      return subpackage;
    } catch (LinkageError e) {
      throw new IllegalStateException("Could not link Java class '" + fullName
          + "'. Check -D" + PROPERTY + " and its dependent JARs.", e);
    }
  }

  private static Class<?> loadClass(String className) throws ClassNotFoundException {
    LinkedHashSet<ClassLoader> loaders = new LinkedHashSet<>();
    ClassLoader external = externalLoader();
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

  private static ClassLoader externalLoader() {
    String configured = System.getProperty(PROPERTY, "").trim();
    if (configured.isEmpty()) return null;
    ClassLoader current = externalLoader;
    if (current != null && configured.equals(lastPath)) return current;

    synchronized (LOCK) {
      current = externalLoader;
      if (current != null && configured.equals(lastPath)) return current;
      LinkedHashSet<Path> entries = new LinkedHashSet<>();
      String[] roots = configured.split(java.util.regex.Pattern.quote(File.pathSeparator));
      for (String root : roots) {
        if (root == null || root.isBlank()) continue;
        String value = root.trim();
        if (value.endsWith(File.separator + "*")) value = value.substring(0, value.length() - 2);
        Path path = Path.of(value).toAbsolutePath().normalize();
        if (!Files.exists(path)) {
          System.err.println("[YouMeKa JavaInterop] missing classpath entry: " + path);
          continue;
        }
        if (Files.isDirectory(path)) {
          entries.add(path);
          try (var walk = Files.walk(path, 6)) {
            walk.filter(Files::isRegularFile)
                .filter(file -> file.getFileName().toString().toLowerCase().endsWith(".jar"))
                .sorted(Comparator.comparing(Path::toString))
                .forEach(entries::add);
          } catch (IOException e) {
            throw new IllegalStateException("Cannot scan -D" + PROPERTY + " directory " + path, e);
          }
        } else if (path.toString().toLowerCase().endsWith(".jar")) {
          entries.add(path);
        }
      }

      List<URL> urls = new ArrayList<>();

      // Include the running YouMeKa application itself. Game/helper classes
      // must be defined by the same loader that owns the external libraries,
      // otherwise their symbolic references (for example GLFWErrorCallback)
      // are resolved by the parent loader and fail with NoClassDefFoundError.
      try {
        URL applicationLocation = JavaPackage.class.getProtectionDomain()
            .getCodeSource().getLocation();
        if (applicationLocation != null) urls.add(applicationLocation);
      } catch (SecurityException ignored) {
        // The application location may be unavailable in restricted runtimes.
      }

      for (Path entry : entries) {
        try {
          urls.add(entry.toUri().toURL());
        } catch (MalformedURLException e) {
          throw new IllegalStateException("Invalid external classpath entry: " + entry, e);
        }
      }
      if (urls.isEmpty()) {
        throw new IllegalArgumentException("No classes or JARs found in -D" + PROPERTY + "=" + configured);
      }

      ClassLoader parent = Thread.currentThread().getContextClassLoader();
      if (parent == null) parent = JavaPackage.class.getClassLoader();
      URLClassLoader loader = new DependencyAwareClassLoader(
          urls.toArray(URL[]::new), parent);
      externalLoader = loader;
      lastPath = configured;
      Thread.currentThread().setContextClassLoader(loader);
      System.err.println("[YouMeKa JavaInterop] loaded " + urls.size()
          + " external classpath entries from -D" + PROPERTY + "=" + configured);
      return loader;
    }
  }


  /**
   * Loads MinecraftGame (and its nested classes) from the combined application
   * + dependency URLs before asking the parent. This is deliberately narrow:
   * the YouMeKa interpreter and JavaInterop classes remain parent-loaded, so
   * interpreter object identity is never duplicated.
   */
  private static final class DependencyAwareClassLoader extends URLClassLoader {
    private static final String GAME_PREFIX = "io.github.yumika.MinecraftGame";

    DependencyAwareClassLoader(URL[] urls, ClassLoader parent) {
      super(urls, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve)
        throws ClassNotFoundException {
      if (name.equals(GAME_PREFIX) || name.startsWith(GAME_PREFIX + "$")) {
        synchronized (getClassLoadingLock(name)) {
          Class<?> loaded = findLoadedClass(name);
          if (loaded == null) {
            try {
              loaded = findClass(name);
            } catch (ClassNotFoundException ignored) {
              loaded = super.loadClass(name, false);
            }
          }
          if (resolve) resolveClass(loaded);
          return loaded;
        }
      }
      return super.loadClass(name, resolve);
    }
  }

  public String getPackageName() { return packageName; }

  @Override
  public String toString() { return "<JavaPackage " + packageName + ">"; }
}
