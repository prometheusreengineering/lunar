package ing.prometheusreengineer.minecraft.lunar.util;

import com.lunarclient.websocket.cosmetic.v2.CosmeticService;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Class loaders of a Lunar that changed under the patch, for the searches through its jar. */
final class ChangedLunar {
    private static final String SERVICE = CosmeticService.class.getName().replace('.', '/') + ".class";

    private static final String MIXIN = "com.moonsworth.lunar.mixin.";

    private ChangedLunar() {}

    /** Without the classes the patch knows. */
    static ClassLoader gone() {
        return new URLClassLoader(new URL[0], null);
    }

    /** Its classes in a folder, not a jar. */
    static URLClassLoader unpacked(Path dir) throws IOException {
        Path service = dir.resolve(SERVICE);
        Files.createDirectories(service.getParent());
        Files.createFile(service);
        return new URLClassLoader(new URL[] {dir.toUri().toURL()}, null);
    }

    /** In a jar that has nothing the patch searches for. */
    static URLClassLoader withoutHelpers(Path dir) throws IOException {
        Path jar = dir.resolve("lunar.jar");
        try (OutputStream out = Files.newOutputStream(jar); JarOutputStream entries = new JarOutputStream(out)) {
            entries.putNextEntry(new JarEntry(SERVICE));
        }
        return new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
    }

    /**
     * Split into mods, as on a stock Fabric Loader: the services in one jar, {@code classes} in another, next to a mod
     * in a folder. The classes themselves come from the tests' class path.
     */
    static URLClassLoader split(Path dir, Class<?>... classes) throws IOException {
        Path services = dir.resolve("services.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(services))) {
            out.putNextEntry(new JarEntry(SERVICE));
            //every one of Lunar's mods has a class of its own in Lunar's package
            out.putNextEntry(new JarEntry("com/moonsworth/lunar/init/Services.class"));
            out.putNextEntry(new JarEntry("fabric.mod.json"));
        }
        Path own = dir.resolve("own.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(own))) {
            out.putNextEntry(new JarEntry("fabric.mod.json"));
            for (Class<?> type : classes) {
                String name = type.getName().replace('.', '/') + ".class";
                out.putNextEntry(new JarEntry(name));
                try (InputStream in = type.getClassLoader().getResourceAsStream(name)) {
                    byte[] buffer = new byte[4096];
                    for (int read; (read = in.read(buffer)) != -1; ) out.write(buffer, 0, read);
                }
            }
            //in the jar, but its class can't be loaded: a copy of one under a name that isn't its own
            for (Class<?> type : classes) {
                out.putNextEntry(new JarEntry("com/moonsworth/lunar/gone/" + type.getSimpleName() + ".class"));
                try (InputStream in = type.getClassLoader().getResourceAsStream(type.getName().replace('.', '/') + ".class")) {
                    byte[] buffer = new byte[4096];
                    for (int read; (read = in.read(buffer)) != -1; ) out.write(buffer, 0, read);
                }
            }
            //a mixin that matches: fabric refuses to load one, so it must never be asked to
            for (Class<?> type : classes) {
                out.putNextEntry(new JarEntry(MIXIN.replace('.', '/') + type.getSimpleName() + ".class"));
                try (InputStream in = type.getClassLoader().getResourceAsStream(type.getName().replace('.', '/') + ".class")) {
                    byte[] buffer = new byte[4096];
                    for (int read; (read = in.read(buffer)) != -1; ) out.write(buffer, 0, read);
                }
                out.write("Lorg/spongepowered/asm/mixin/Mixin;".getBytes(StandardCharsets.UTF_8));
            }
        }
        Path folder = Files.createDirectories(dir.resolve("folder"));
        Files.createFile(folder.resolve("fabric.mod.json"));
        URL[] urls = {services.toUri().toURL(), own.toUri().toURL(), folder.toUri().toURL()};
        return new URLClassLoader(urls, ChangedLunar.class.getClassLoader()) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.startsWith(MIXIN)) throw new AssertionError("loaded a mixin: " + name);
                //as fabric's does when a mixin into the class fails
                if (name.startsWith("com.moonsworth.lunar.gone.")) throw new RuntimeException("Mixin transformation failed");
                return super.loadClass(name);
            }

            @Override
            public URL getResource(String name) {
                return findResource(name);
            }

            @Override
            public Enumeration<URL> getResources(String name) throws IOException {
                return findResources(name);
            }
        };
    }
}
