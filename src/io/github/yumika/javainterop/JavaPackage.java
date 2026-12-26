package io.github.yumika.javainterop;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/**
 * Resolves Java classes and package paths for YouMeKa Java interoperability.
 *
 * External dependencies can be supplied with:
 *   -Dymk.classpath="lib/*"
 * or the YMK_CLASSPATH environment variable.
 *
 * When no explicit path is supplied, jars inside ./lib and ./libs (and those
 * directories beside the executable jar) are discovered automatically.
 */
public class JavaPackage {
  private final String packageName;
  private final Map<String, Object> cache = new HashMap<>();

  private static volatile MutableUrlClassLoader externalClassLoader;
  private static volatile String classPathDiagnostic = "External classpath has not been initialized.";
  private static final LinkedHashSet<URL> installedUrls = new LinkedHashSet<>();

  private static final class MutableUrlClassLoader extends URLClassLoader {
    MutableUrlClassLoader(URL[] urls, ClassLoader parent) {
      super(urls, parent);
    }

    void add(URL url) {
      super.addURL(url);
    }
  }

  public JavaPackage(String packageName) {
    this.packageName = packageName;
  }

  public synchronized Object get(String name) {
    String fullName = packageName + "." + name;
    Object cached = cache.get(name);

    // Real classes and members are stable. A JavaPackage is only a provisional
    // package result: retry class resolution so jars installed after an initial
    // failed lookup can still be discovered.
    if (cached != null && !(cached instanceof JavaPackage)) {
      return cached;
    }

    try {
      Class<?> cls = loadClass(fullName);
      JavaClassWrapper wrapper = new JavaClassWrapper(cls);
      cache.put(name, wrapper);
      return wrapper;
    } catch (ClassNotFoundException e) {
      if (cached instanceof JavaPackage) return cached;

      JavaPackage subpackage = new JavaPackage(fullName);
      cache.put(name, subpackage);
      return subpackage;
    } catch (LinkageError e) {
      throw new IllegalStateException(
          "Could not link Java class '" + fullName + "'. A required dependency may be missing "
              + "or incompatible. Check the Java and native LWJGL JARs. "
              + classPathDiagnostic(), e);
    }
  }

  /**
   * Installs external jars into a URLClassLoader visible through the thread
   * context classloader. This is needed when YouMeKa is launched with
   * `java -jar`, because a separate `-cp` argument is not used in that mode.
   */
  public static synchronized void installExternalClassPath() {
    LinkedHashSet<URL> urls = new LinkedHashSet<>();
    List<String> sources = new ArrayList<>();

    String property = System.getProperty("ymk.classpath", "").trim();
    String environment = System.getenv().getOrDefault("YMK_CLASSPATH", "").trim();

    if (!property.isEmpty()) {
      addPathSpec(property, urls, sources);
    }
    if (!environment.isEmpty()) {
      addPathSpec(environment, urls, sources);
    }

    // Convenient defaults for executable deployments:
    //   application.jar
    //   lib/lwjgl-*.jar
    addLibraryDirectory(Path.of("lib"), urls, sources);
    addLibraryDirectory(Path.of("libs"), urls, sources);
    addLibraryDirectory(applicationDirectory().resolve("lib"), urls, sources);
    addLibraryDirectory(applicationDirectory().resolve("libs"), urls, sources);

    if (!urls.isEmpty()) {
      if (externalClassLoader == null) {
        ClassLoader parent = Thread.currentThread().getContextClassLoader();
        if (parent == null) parent = JavaPackage.class.getClassLoader();
        externalClassLoader = new MutableUrlClassLoader(new URL[0], parent);
      }

      for (URL url : urls) {
        if (installedUrls.add(url)) externalClassLoader.add(url);
      }
      Thread.currentThread().setContextClassLoader(externalClassLoader);
    }

    classPathDiagnostic = buildDiagnostic(urls, sources);
  }

  private static Path applicationDirectory() {
    try {
      URL location = JavaPackage.class.getProtectionDomain()
          .getCodeSource().getLocation();
      Path path = Path.of(location.toURI());
      return Files.isDirectory(path) ? path : path.getParent();
    } catch (Exception ignored) {
      return Path.of(".").toAbsolutePath().normalize();
    }
  }

  private static void addPathSpec(String spec, LinkedHashSet<URL> urls, List<String> sources) {
    for (String item : spec.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
      String value = item.trim();
      if (value.isEmpty()) continue;

      if (value.endsWith("*")) {
        Path directory = Path.of(value.substring(0, value.length() - 1));
        addLibraryDirectory(directory, urls, sources);
      } else {
        addPath(Path.of(value), urls, sources);
      }
    }
  }

  private static void addLibraryDirectory(Path directory, LinkedHashSet<URL> urls,
                                          List<String> sources) {
    if (directory == null || !Files.isDirectory(directory)) return;

    addUrl(directory, urls, sources);
    try (var entries = Files.list(directory)) {
      entries.filter(path -> Files.isRegularFile(path)
              && path.getFileName().toString().toLowerCase().endsWith(".jar"))
          .sorted()
          .forEach(path -> addUrl(path, urls, sources));
    } catch (IOException e) {
      sources.add("Could not scan " + directory + ": " + e.getMessage());
    }
  }

  private static void addPath(Path path, LinkedHashSet<URL> urls, List<String> sources) {
    if (Files.isDirectory(path)) {
      addLibraryDirectory(path, urls, sources);
    } else if (Files.isRegularFile(path)
        && path.getFileName().toString().toLowerCase().endsWith(".jar")) {
      addUrl(path, urls, sources);
    } else {
      sources.add("Not found or unsupported classpath entry: " + path.toAbsolutePath());
    }
  }

  private static void addUrl(Path path, LinkedHashSet<URL> urls, List<String> sources) {
    try {
      URL url = path.toAbsolutePath().normalize().toUri().toURL();
      if (urls.add(url)) sources.add(url.toString());
    } catch (Exception e) {
      sources.add("Could not add " + path + ": " + e.getMessage());
    }
  }

  private static String buildDiagnostic(LinkedHashSet<URL> urls, List<String> sources) {
    StringBuilder result = new StringBuilder();
    result.append("LWJGL classpath diagnostic: ");
    result.append(urls.size()).append(" external URL(s) loaded");
    if (!sources.isEmpty()) result.append("; entries: ").append(String.join(", ", sources));
    if (sources.isEmpty()) result.append("; no external lib/ or libs/ jars were discovered");
    result.append("; java.class.path=").append(System.getProperty("java.class.path", ""));
    result.append("; TCCL=").append(loaderName(Thread.currentThread().getContextClassLoader()));
    result.append("; YouMeKa loader=").append(loaderName(JavaPackage.class.getClassLoader()));
    return result.toString();
  }

  private static String loaderName(ClassLoader loader) {
    return loader == null ? "<bootstrap>" : loader.getClass().getName() + "@"
        + Integer.toHexString(System.identityHashCode(loader));
  }

  public static String classPathDiagnostic() {
    return classPathDiagnostic;
  }

  private static Class<?> loadClass(String className) throws ClassNotFoundException {
    LinkedHashSet<ClassLoader> loaders = new LinkedHashSet<>();
    ClassLoader context = Thread.currentThread().getContextClassLoader();
    ClassLoader external = externalClassLoader;
    ClassLoader own = JavaPackage.class.getClassLoader();
    ClassLoader system = ClassLoader.getSystemClassLoader();

    if (context != null) loaders.add(context);
    if (external != null) loaders.add(external);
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

  public String getPackageName() {
    return packageName;
  }

  @Override
  public String toString() {
    return "<JavaPackage " + packageName + ">";
  }
}
