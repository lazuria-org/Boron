package dev.boron;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Babric intermediary names. StationAPI retains its block and terrain renderers. */
public final class Station implements IMixinConfigPlugin {
    public void onLoad(String packageName) {
        System.out.println("BORON_READY stationapi");
    }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String target,String mixin) { return true; }
    public void acceptTargets(Set<String> own,Set<String> others) {}
    public List<String> getMixins() { return null; }
    public void preApply(String name,ClassNode type,String mixin,IMixinInfo info) {}

    @Override public void postApply(String name,ClassNode type,String mixin,IMixinInfo info) {
        if (PalettePatch.ARRAY.equals(type.name) || PalettePatch.MANAGER.equals(type.name)) {
            PalettePatch.apply(type);
            return;
        }
        // Work on a snapshot. A rejected shape must leave the Mixin target intact.
        ClassWriter writer=new ClassWriter(0);
        type.accept(writer);
        byte[] source=writer.toByteArray();
        byte[] changed;
        switch (type.name) {
            case "net/minecraft/class_18":
                changed=new SessionPatch().world(type.name,source,"net/minecraft/class_326");
                break;
            case "net/minecraft/class_81":
                changed=new SessionPatch().transform(type.name,source);
                break;
            case "net/minecraft/class_353":
                changed=new RegionPatch("net/minecraft/class_353$class_354").transform(type.name,source);
                break;
            case "net/minecraft/class_326":
            case "net/minecraft/class_79":
                changed=new ProviderPatch().transform(type.name,source);
                break;
            case "net/minecraft/class_84":
                changed=new VisibilityPatch().transform(type.name,source);
                break;
            default: throw new IllegalStateException("Unexpected StationAPI target "+type.name);
        }
        if (changed==null) return;
        ClassNode result=new ClassNode();
        new ClassReader(changed).accept(result,ClassReader.EXPAND_FRAMES);
        type.methods.clear();
        type.methods.addAll(result.methods);
    }
}
