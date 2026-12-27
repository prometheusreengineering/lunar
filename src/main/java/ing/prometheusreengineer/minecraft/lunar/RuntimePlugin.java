package ing.prometheusreengineer.minecraft.lunar;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Picks the mixins for the way Lunar is running. On a stock Fabric Loader (its standalone runtime) Lunar moves protobuf
 * into its own package, which every method we overwrite names, so the jar has a second copy of the patch's classes
 * with that package, made by the build (pom.xml), in {@code ing.prometheusreengineer.minecraft.lunar.standalone}. Both
 * mixin configs are always registered, and this lets only one of them apply.
 */
public class RuntimePlugin implements IMixinConfigPlugin {
    private static final String RELOCATED = "com/moonsworth/lunar/libs/protobuf/RpcCallback.class";
    static final String STANDALONE = "ing.prometheusreengineer.minecraft.lunar.standalone.";

    private final boolean standalone;

    public RuntimePlugin() {
        this(RuntimePlugin.class.getClassLoader());
    }

    /** Only looks for the class file: loading any of Lunar's classes this early would make our mixins miss it. */
    RuntimePlugin(ClassLoader classLoader) {
        standalone = classLoader.getResource(RELOCATED) != null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return mixinClassName.startsWith(STANDALONE) == standalone;
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
