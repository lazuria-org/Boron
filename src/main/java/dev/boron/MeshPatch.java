package dev.boron;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import lazuria.api.Archive;
import lazuria.api.ClassTransform;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Bind our surface test to the single block lookup in a reviewed stock section builder. */
final class MeshPatch implements ClassTransform, Opcodes {
    private static final String INTERMEDIARY = "3e7522f83ac7704ef346955d6ba123ec1a03968a388c9bb080b10d714cbc9cfd";
    private static final String OFFICIAL = "600932d23514d714bd48b0eb8140a022672199874027fe16ce5e808140c5316c";
    private static final String HELPER = "boron$meshBlock";

    static boolean stock(List<Archive> archives) {
        if (archives.size() != 2) return false;
        boolean loader = false, boron = false;
        for (Archive file : archives) {
            if (file.origin() != Archive.Origin.HOST) return false;
            if (file.has("dev/boron/Boron.class")) boron = true;
            else if (file.has("lazuria/api/Adapter.class")) loader = true;
            else return false;
        }
        return loader && boron;
    }

    @Override public byte[] transform(String name, byte[] data) {
        ClassReader reader = new ClassReader(data);
        if (!name.equals(reader.getClassName())) return null;
        ClassNode type = new ClassNode();
        reader.accept(type, ClassReader.SKIP_DEBUG);
        String build = null;
        for (MethodNode m : type.methods) {
            if (HELPER.equals(m.name)) return null;
            if (!"()V".equals(m.desc)) continue;
            if (("m_09308913".equals(m.name) && INTERMEDIARY.equals(shape(m)))
                    || ("a".equals(m.name) && OFFICIAL.equals(shape(m)))) build = m.name;
        }
        if (build == null) return null;
        // Keep debug metadata in the actual output.
        type = new ClassNode();
        reader.accept(type, 0);
        MethodInsnNode lookup = null;
        MethodNode target = null;
        for (MethodNode m : type.methods) {
            if (!m.name.equals(build) || !"()V".equals(m.desc)) continue;
            target = m;
            for (AbstractInsnNode op : m.instructions) {
                if (op.getOpcode() != INVOKEINTERFACE) continue;
                MethodInsnNode call = (MethodInsnNode)op;
                if (!"(III)I".equals(call.desc)) continue;
                if (lookup != null) return null;
                lookup = call;
            }
        }
        if (lookup == null) return null;
        MethodNode helper = bind(lookup, type.version);
        if (helper == null) return null;
        type.methods.add(helper);
        target.instructions.set(lookup, new MethodInsnNode(INVOKESTATIC, name, HELPER, helper.desc, false));
        ClassWriter writer = new ClassWriter(reader, 0);
        type.accept(writer);
        byte[] result = writer.toByteArray();
        System.out.println("BORON_TERRAIN " + name);
        return result;
    }

    private static MethodNode bind(MethodInsnNode lookup, int version) {
        String light;
        if ("xp".equals(lookup.owner)) light = "c";
        else if ("net/minecraft/unmapped/C_46108969".equals(lookup.owner)) light = "m_80119644";
        else return null;
        try (InputStream in = Terrain.class.getResourceAsStream("Terrain.class")) {
            if (in == null) return null;
            ClassNode source = new ClassNode();
            // The original version 49 class predates compressed StackMapTable frames.
            int flags = ClassReader.SKIP_DEBUG;
            if ((version & 0xffff) < V1_6) flags |= ClassReader.SKIP_FRAMES;
            new ClassReader(in).accept(source, flags);
            for (MethodNode method : source.methods) {
                if (!"sample".equals(method.name)) continue;
                method.name = HELPER;
                method.access = ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC;
                method.desc = "(L" + lookup.owner + ";III)I";
                int reads = 0, lights = 0;
                for (AbstractInsnNode op : method.instructions.toArray()) {
                    if (op.getOpcode() != INVOKEINTERFACE) continue;
                    MethodInsnNode call = (MethodInsnNode)op;
                    if (!"dev/boron/Terrain$Blocks".equals(call.owner)) return null;
                    if ("at".equals(call.name) && lookup.desc.equals(call.desc)) {
                        method.instructions.set(call, lookup.clone(null));
                        reads++;
                    } else if ("brightness".equals(call.name) && "(III)F".equals(call.desc)) {
                        call.owner = lookup.owner;
                        call.name = light;
                        lights++;
                    } else return null;
                }
                return reads == 7 && lights == 1 ? method : null;
            }
        } catch (IOException unavailable) { return null; }
        return null;
    }

    private static String shape(MethodNode m) {
        ClassWriter w = new ClassWriter(0);
        w.visit(V1_6, ACC_PUBLIC, "Body", null, "java/lang/Object", null);
        m.accept(w);
        try {
            StringBuilder value = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(w.toByteArray())) {
                value.append(Character.forDigit((b >>> 4) & 15, 16));
                value.append(Character.forDigit(b & 15, 16));
            }
            return value.toString();
        } catch (NoSuchAlgorithmException unavailable) { return ""; }
    }
}
