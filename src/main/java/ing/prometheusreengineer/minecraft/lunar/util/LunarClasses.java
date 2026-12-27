package ing.prometheusreengineer.minecraft.lunar.util;

import com.lunarclient.websocket.cosmetic.v2.CosmeticService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static ing.prometheusreengineer.minecraft.lunar.util.ServiceLog.log;

/**
 * Finds Lunar's obfuscated classes by what their class files contain, since their names can change every build. Lunar
 * runs in one of two ways: its own launcher (Genesis) has everything in {@code lunar.jar}, while on a stock Fabric
 * Loader it's a few hundred mods, with the websocket services in a jar of their own.
 */
final class LunarClasses {
    private static final String OWN = "com/moonsworth/lunar/";
    /** Libraries Lunar moved into its package. */
    private static final String LIBRARIES = OWN + "libs/";

    /** In every Fabric mod's jar, and not in {@code lunar.jar}. */
    private static final String MOD = "fabric.mod.json";

    /** In the class file of every mixin, which can't be loaded as a class. */
    private static final byte[] MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;".getBytes(StandardCharsets.UTF_8);

    private LunarClasses() {}

    /**
     * Lunar's classes of at most {@code maxSize} bytes whose class files contain every one of {@code needles}, loaded
     * by {@code classLoader} but not initialized. Ones that can't be loaded are left out.
     */
    static List<Class<?>> find(ClassLoader classLoader, long maxSize, byte[]... needles) throws IOException {
        List<Class<?>> found = new ArrayList<>();
        URL services = classLoader.getResource(CosmeticService.class.getName().replace('.', '/') + ".class");
        if (services == null) {
            throw new IOException("Could not locate Lunar's classes.");
        }
        if (!search(services, classLoader, maxSize, needles, found)) {
            return found;
        }
        String searched = jarOf(services);
        for (URL mod : Collections.list(classLoader.getResources(MOD))) {
            if ("jar".equals(mod.getProtocol()) && !jarOf(mod).equals(searched)) {
                search(mod, classLoader, maxSize, needles, found);
            }
        }
        return found;
    }

    /** Adds the matches in the jar {@code resource} is in to {@code found}; whether that jar is a Fabric mod. */
    private static boolean search(URL resource, ClassLoader classLoader, long maxSize, byte[][] needles,
                                  List<Class<?>> found) throws IOException {
        try (JarFile jar = open(resource)) {
            for (JarEntry entry : Collections.list(jar.entries())) {
                String name = entry.getName();
                if (!name.startsWith(OWN) || name.startsWith(LIBRARIES) || !name.endsWith(".class")) {
                    continue;
                }
                if (entry.getSize() > maxSize) {
                    continue;
                }
                byte[] bytes = read(jar, entry);
                if (!containsAll(bytes, needles) || contains(bytes, MIXIN)) {
                    continue;
                }
                String className = name.substring(0, name.length() - ".class".length()).replace('/', '.');
                try {
                    found.add(Class.forName(className, false, classLoader));
                } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
                    //fabric's class loader throws a RuntimeException when a mixin into the class fails
                    log.debug("classes: skipped %s: %s", className, e.toString());
                }
            }
            return jar.getEntry(MOD) != null;
        }
    }

    private static String jarOf(URL resource) {
        return resource.getPath().substring(0, resource.getPath().lastIndexOf("!/"));
    }

    private static JarFile open(URL resource) throws IOException {
        URLConnection connection = resource.openConnection();
        if (!(connection instanceof JarURLConnection)) {
            throw new IOException("Lunar's classes are not in a jar: " + resource);
        }
        //our own copy, the cached one is shared with the class loader and must not be closed
        connection.setUseCaches(false);
        return ((JarURLConnection) connection).getJarFile();
    }

    private static byte[] read(JarFile jar, JarEntry entry) throws IOException {
        try (InputStream is = jar.getInputStream(entry)) {
            ByteArrayOutputStream os = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = is.read(buffer)) != -1) {
                os.write(buffer, 0, read);
            }
            return os.toByteArray();
        }
    }

    private static boolean containsAll(byte[] bytes, byte[][] needles) {
        for (byte[] needle : needles) {
            if (!contains(bytes, needle)) return false;
        }
        return true;
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return true;
        }
        return false;
    }
}
