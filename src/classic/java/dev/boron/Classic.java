package dev.boron;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;

/** Startup-only adapter for the original Beta class names on a classic JVM class path. */
public final class Classic implements ClassFileTransformer {
    private interface Patch { byte[] apply(String name, byte[] bytes); }
    private final Map<String,Patch> patches = new HashMap<>();

    Classic(boolean client, boolean modded, boolean graphics) {
        if (!modded) {
            SessionPatch session=new SessionPatch();
            patches.put(client ? "fm" : "dq",session::transform);
            patches.put(client ? "fd" : "dj",(name,bytes) -> {
                byte[] indexed = client ? null : ScheduledPatch.membership(name,bytes);
                byte[] scoped = session.world(name,indexed == null ? bytes : indexed,client ? "ok" : "he");
                return scoped == null ? indexed : scoped;
            });
        }
        patches.put(client ? "qj" : "jx",new RegionPatch(client ? "hz" : "fh")::transform);
        patches.put(client ? "ok" : "he",new ProviderPatch()::transform);
        if (!client) {
            patches.put("jb",new ProviderPatch()::transform);
            if (!modded) {
                patches.put("pk",new ForecastPatch()::transform);
                patches.put("ki",new ScheduledPatch()::transform);
            }
            return;
        }
        patches.put("dr",new VisibilityPatch()::transform);
        if (!graphics) {
            if (!modded) patches.put("dk",new MeshPatch()::transform);
        } else {
            for (RenderPatch.Target t : RenderPatch.Target.values()) {
                if (modded && t==RenderPatch.Target.CLIENT) continue;
                patches.put(t.official,new RenderPatch(t,!modded)::transform);
            }
        }
    }

    private static boolean beta(ClassLoader loader,boolean client) throws IOException {
        String path = client ? "net/minecraft/client/Minecraft.class" : "net/minecraft/server/MinecraftServer.class";
        try (InputStream in = loader.getResourceAsStream(path)) {
            return beta(in);
        }
    }

    static boolean beta(InputStream in) throws IOException {
        if (in==null) return false;
        ClassNode owner = new ClassNode();
        new ClassReader(in).accept(owner,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        for (MethodNode m : owner.methods) for (AbstractInsnNode op : m.instructions)
            if (op instanceof LdcInsnNode && ((LdcInsnNode)op).cst instanceof String &&
                ((String)((LdcInsnNode)op).cst).endsWith("Beta 1.7.3")) return true;
        return false;
    }

    public static void premain(String side,Instrumentation vm) {
        ClassLoader game=ClassLoader.getSystemClassLoader();
        boolean client="client".equals(side);
        if (!client && !"server".equals(side)) {
            System.err.println("Boron classic requires =client or =server");
            return;
        }
        try {
            if (game.getResource("META-INF/boron.local")!=null || game.getResource("lazuria/api/Adapter.class")!=null ||
                    game.getResource("net/fabricmc/loader/api/FabricLoader.class")!=null ||
                    !beta(game,client)) {
                System.err.println("Boron classic inactive. Expected the original Beta 1.7.3 "+side+" class path.");
                return;
            }
            boolean modded=game.getResource("ModLoader.class")!=null || game.getResource("forge/MinecraftForge.class")!=null;
            vm.addTransformer(new Classic(client,modded,!java.awt.GraphicsEnvironment.isHeadless()));
            System.out.println("BORON_READY classic "+side+" "+(modded?"modded":"stock"));
        } catch (IOException | RuntimeException failure) {
            System.err.println("Boron classic inactive. "+failure);
        }
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> old,
            ProtectionDomain source,byte[] bytes) {
        if (old!=null || loader!=ClassLoader.getSystemClassLoader()) return null;
        return apply(name,bytes);
    }

    java.util.Set<String> targets() { return patches.keySet(); }

    byte[] apply(String name,byte[] bytes) {
        Patch patch=patches.get(name);
        return patch==null ? null : patch.apply(name,bytes);
    }
}
