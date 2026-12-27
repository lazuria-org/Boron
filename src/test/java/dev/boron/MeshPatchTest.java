package dev.boron;

import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.jar.JarFile;
import lazuria.api.Archive;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Exercise the adapter boundary without defining the game class or opening a display. */
public final class MeshPatchTest {
    private static Archive archive(Archive.Origin origin, String entry) {
        return (Archive)Proxy.newProxyInstance(Archive.class.getClassLoader(), new Class<?>[]{Archive.class},
            (self,method,args) -> {
                if ("origin".equals(method.getName())) return origin;
                if ("has".equals(method.getName())) return entry.equals(args[0]);
                throw new AssertionError(method);
            });
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Archive loader = archive(Archive.Origin.HOST, "lazuria/api/Adapter.class");
        Archive boron = archive(Archive.Origin.HOST, "dev/boron/Boron.class");
        Archive unknown = archive(Archive.Origin.HOST, "other/Mod.class");
        require(MeshPatch.stock(Arrays.asList(loader, boron)), "stock installation rejected");
        require(MeshPatch.stock(Arrays.asList(boron, loader)), "order changed eligibility");
        require(!MeshPatch.stock(Collections.singletonList(boron)), "missing loader accepted");
        require(!MeshPatch.stock(Arrays.asList(boron, unknown)), "unknown host accepted");
        require(!MeshPatch.stock(Arrays.asList(loader, boron, unknown)), "third mod accepted");
        require(!MeshPatch.stock(Arrays.asList(loader, archive(Archive.Origin.JARMODS,
                "dev/boron/Boron.class"))), "jar mod accepted");

        try (JarFile jar = new JarFile(args[0]);
             InputStream in = jar.getInputStream(jar.getJarEntry("dk.class"))) {
            for (RenderPatch.Target target : RenderPatch.Target.values()) {
                try (InputStream original = jar.getInputStream(jar.getJarEntry(target.official+".class"))) {
                    RenderPatch render = new RenderPatch(target,true);
                    ClassWriter raw = new ClassWriter(0);
                    new ClassReader(original).accept(raw,0);
                    byte[] first = render.transform(target.official,raw.toByteArray());
                    require(first!=null, "missing graphical hook "+target);
                    require(render.transform(target.official,first)==null, "duplicate graphical hook "+target);
                    if (target==RenderPatch.Target.SECTION) {
                        require(new RenderPatch(target,false).transform(target.official,raw.toByteArray())==null,
                            "unknown pack was treated as reviewed");
                    }
                }
            }
            ClassNode type = new ClassNode();
            new ClassReader(in).accept(type, 0);
            MeshPatch patch = new MeshPatch();
            ClassWriter stock = new ClassWriter(0);
            type.accept(stock);
            byte[] patched = patch.transform("dk", stock.toByteArray());
            require(patched != null, "stock section builder skipped");
            require(patch.transform("dk", patched) == null, "patch applied twice");
            for (MethodNode method : type.methods) {
                if (!"a".equals(method.name) || !"()V".equals(method.desc)) continue;
                method.instructions.insert(new InsnNode(Opcodes.NOP));
                ClassWriter changed = new ClassWriter(0);
                type.accept(changed);
                require(patch.transform("dk", changed.toByteArray()) == null, "modified builder accepted");
                require(new RenderPatch(RenderPatch.Target.SECTION,true).transform("dk",changed.toByteArray())==null,
                    "modified builder reached the graphical patch");
                System.out.println("Terrain adapter checks passed");
                return;
            }
            throw new AssertionError("section builder missing");
        }
    }
}
