package ing.prometheusreengineer.minecraft.lunar.util;

import com.lunarclient.websocket.cosmetic.v2.CosmeticService;
import ing.prometheusreengineer.minecraft.log.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Lunar only makes staff mods (ex: Xray) available when a server sends Apollo's EnableStaffModsMessage, and takes them
 * away again on disconnect. The flag lives on an obfuscated class whose names change every build, so we find the class
 * by its structure at runtime and keep the flag set.
 */
public class StaffMods {
    private static final Log log = Log.get("lunar", "staff");

    //staff mod classes are tiny, this skips reading most of the others
    private static final int MAX_CLASS_SIZE = 4096;
    //its name, its constructor and its setter: the Xray mod's own classes have the name too, and mustn't be loaded early
    private static final byte[][] SHAPE = {
            "Xray".getBytes(StandardCharsets.UTF_8),
            "(Ljava/lang/String;I)V".getBytes(StandardCharsets.UTF_8),
            "(Z)V".getBytes(StandardCharsets.UTF_8)
    };

    //package-private: tests set it so their logins don't search lunar's classes
    static boolean started;
    //the staff mods being kept unlocked, once found: the in-game checks lock them to see them come back
    public static volatile List<StaffMod> found;

    public static synchronized void unlock() {
        if (started) {
            return;
        }
        started = true;
        start(() -> find(CosmeticService.class.getClassLoader()));
    }

    /** Finds the staff mods on a daemon thread with {@code finder}, then keeps them available. */
    static ScheduledExecutorService start(Supplier<List<StaffMod>> finder) {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Prometheus - Staff Mods");
            thread.setDaemon(true);
            return thread;
        });

        executor.execute(() -> {
            List<StaffMod> staffMods = finder.get();
            if (staffMods.isEmpty()) {
                log.warn("staff mods: none found among lunar's classes, they stay locked");
                executor.shutdown();
                return;
            }

            log.info("staff mods: unlocked %d, re-applied every second", staffMods.size());
            found = staffMods;

            //lunar locks them again on every disconnect, so keep re-applying
            executor.scheduleWithFixedDelay(() -> {
                for (StaffMod staffMod : staffMods) {
                    staffMod.makeAvailable();
                }
            }, 0, 1, TimeUnit.SECONDS);
        });
        return executor;
    }

    /** The staff mods among the classes of Lunar's {@code classLoader} has; none when they can't be searched. */
    static List<StaffMod> find(ClassLoader classLoader) {
        List<StaffMod> staffMods = new ArrayList<>();

        try {
            for (Class<?> candidate : LunarClasses.find(classLoader, MAX_CLASS_SIZE, SHAPE)) {
                try {
                    staffMods.addAll(fromClass(candidate));
                } catch (LinkageError e) {
                    // another class that matches can name classes this class path doesn't have
                    log.debug("staff mods: skipped %s: %s", candidate.getName(), e.toString());
                }
            }
        } catch (Throwable e) {
            log.error("staff mods: search failed, most likely because lunar changed; they stay locked", e);
        }

        return staffMods;
    }

    /**
     * The staff mod class looks like: {@code public static final StaffMod XRAY = new StaffMod("Xray", 1);} with one
     * getter each for its name, its ordinal and whether it's available, and a setter for the last. Lunar obfuscates all
     * four names in some builds, so they're told apart by type.
     */
    static List<StaffMod> fromClass(Class<?> clazz) throws ReflectiveOperationException {
        List<StaffMod> staffMods = new ArrayList<>();

        int names = 0;
        int ordinals = 0;
        Method getter = null;
        Method setter = null;
        for (Method method : clazz.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers())) {
                continue;
            }

            Class<?> type = method.getReturnType();
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 0 && type == String.class) {
                names++;
            } else if (parameters.length == 0 && type == int.class) {
                ordinals++;
            } else if (parameters.length == 0 && type == boolean.class) {
                if (getter != null) return staffMods;
                getter = method;
            } else if (type == void.class && parameters.length == 1 && parameters[0] == boolean.class) {
                if (setter != null) return staffMods;
                setter = method;
            }
        }
        if (names != 1 || ordinals != 1 || getter == null || setter == null) {
            return staffMods;
        }
        getter.setAccessible(true);
        setter.setAccessible(true);

        for (Field field : clazz.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() == clazz && Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers)) {
                field.setAccessible(true);
                staffMods.add(new StaffMod(field.get(null), getter, setter));
            }
        }

        return staffMods;
    }

    public static class StaffMod {
        public final Object instance;
        public final Method getter;
        public final Method setter;
        private boolean failed;

        StaffMod(Object instance, Method getter, Method setter) {
            this.instance = instance;
            this.getter = getter;
            this.setter = setter;
        }

        void makeAvailable() {
            if (failed) {
                return;
            }

            try {
                if (!(boolean) getter.invoke(instance)) {
                    setter.invoke(instance, true);
                }
            } catch (Throwable e) {
                //this runs every second, so only report it once
                failed = true;
                log.error("staff mods: could not keep one unlocked, most likely because lunar changed", e);
            }
        }
    }
}
