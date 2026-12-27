package ing.prometheusreengineer.minecraft.lunar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RuntimePluginTest {
    private static final String MIXIN = "mixin.com.lunarclient.websocket.badge.v1.MixinBadgeService$Stub";
    private static final String TARGET = "com.lunarclient.websocket.badge.v1.BadgeService$Stub";

    private static void onlyApplies(RuntimePlugin plugin, String applied, String other) {
        assertTrue(plugin.shouldApplyMixin(TARGET, applied + MIXIN));
        assertFalse(plugin.shouldApplyMixin(TARGET, other + MIXIN));
    }

    @Test
    void lunarsOwnLauncherGetsTheMixinsAsCompiled() {
        onlyApplies(new RuntimePlugin(), "ing.prometheusreengineer.minecraft.lunar.", RuntimePlugin.STANDALONE);
    }

    @Test
    void aRelocatedProtobufGetsTheStandaloneCopies(@TempDir Path dir) throws IOException {
        Path callback = dir.resolve("com/moonsworth/lunar/libs/protobuf/RpcCallback.class");
        Files.createDirectories(callback.getParent());
        Files.createFile(callback);
        try (URLClassLoader lunar = new URLClassLoader(new URL[]{dir.toUri().toURL()}, null)) {
            onlyApplies(new RuntimePlugin(lunar), RuntimePlugin.STANDALONE, "ing.prometheusreengineer.minecraft.lunar.");
        }
    }

    @Test
    void itLeavesTheRestToMixin() {
        RuntimePlugin plugin = new RuntimePlugin();
        plugin.onLoad("");
        plugin.acceptTargets(null, null);
        plugin.preApply(TARGET, null, MIXIN, null);
        plugin.postApply(TARGET, null, MIXIN, null);
        assertNull(plugin.getMixins());
        assertNull(plugin.getRefMapperConfig());
    }
}
