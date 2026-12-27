package dev.boron;

import lazuria.api.ClassTransform;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Only specialize a private Map initialized by a plain no-arg HashMap constructor. */
final class ProviderPatch implements ClassTransform, Opcodes {
    private static final String INDEX = "dev/boron/ChunkIndex";

    public byte[] transform(String name, byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!name.equals(node.name)) return null;
        FieldNode field = null;
        for (FieldNode f : node.fields) {
            if (!f.desc.equals("Ljava/util/Map;")) continue;
            if (field != null || (f.access & (ACC_PRIVATE | ACC_STATIC)) != ACC_PRIVATE) return null;
            field = f;
        }
        if (field == null) return null;
        TypeInsnNode allocation = null;
        MethodInsnNode constructor = null;
        for (MethodNode m : node.methods) {
            for (AbstractInsnNode p : m.instructions) {
                if (p.getOpcode() != PUTFIELD) continue;
                FieldInsnNode write = (FieldInsnNode)p;
                if (!write.owner.equals(name) || !write.name.equals(field.name)) continue;
                if (allocation != null || !m.name.equals("<init>")) return null;
                AbstractInsnNode call = p.getPrevious();
                if (!(call instanceof MethodInsnNode) || call.getOpcode() != INVOKESPECIAL) return null;
                constructor = (MethodInsnNode)call;
                if (!constructor.owner.equals("java/util/HashMap") || !constructor.desc.equals("()V")
                        || !constructor.name.equals("<init>")) return null;
                AbstractInsnNode dup = call.getPrevious();
                if (dup == null || dup.getOpcode() != DUP || !(dup.getPrevious() instanceof TypeInsnNode)) return null;
                allocation = (TypeInsnNode)dup.getPrevious();
                if (allocation.getOpcode() != NEW || !allocation.desc.equals(constructor.owner)) return null;
            }
        }
        if (allocation == null) return null;
        int reads = 0;
        for (MethodNode m : node.methods) {
            for (AbstractInsnNode p : m.instructions.toArray()) {
                if (p.getOpcode() != INVOKEINTERFACE) continue;
                MethodInsnNode read = (MethodInsnNode)p;
                if (!read.owner.equals("java/util/Map")) continue;
                boolean present = read.name.equals("containsKey") && read.desc.equals("(Ljava/lang/Object;)Z");
                if (!present && !(read.name.equals("get") && read.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;"))) continue;
                if (!(p.getPrevious() instanceof MethodInsnNode)) continue;
                MethodInsnNode box = (MethodInsnNode)p.getPrevious();
                if (box.getOpcode() != INVOKESTATIC || !box.owner.equals("java/lang/Integer")
                        || !box.name.equals("valueOf") || !box.desc.equals("(I)Ljava/lang/Integer;")) continue;
                m.instructions.remove(box);
                m.instructions.set(read, new MethodInsnNode(INVOKESTATIC, INDEX, present ? "present" : "read",
                    present ? "(Ljava/util/Map;I)Z" : "(Ljava/util/Map;I)Ljava/lang/Object;", false));
                reads++;
            }
        }
        if (reads == 0) return null;
        allocation.desc = INDEX;
        constructor.owner = INDEX;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        System.out.println("BORON_CHUNKS " + name + " reads=" + reads);
        return writer.toByteArray();
    }
}
