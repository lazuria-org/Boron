package dev.boron;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Keep the stock queue and equality. Spread the four identity fields across all buckets. */
final class ScheduledPatch implements Opcodes {
    private static final String ORIGINAL = "2849404f2e9ad066fd444445388aeafc9442b6d4f86b415c96c02cc79b48bf8d";

    byte[] transform(String name, byte[] bytes) {
        if (!"ki".equals(name) || !ForecastPatch.known(bytes, ORIGINAL)) return null;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (!method.name.equals("hashCode") || !method.desc.equals("()I")) continue;
            InsnList body = new InsnList();
            for (String field : new String[]{"a", "c", "b", "d"}) {
                if (body.size() > 0) {
                    body.add(new LdcInsnNode(0x9e3779b1));
                    body.add(new InsnNode(IMUL));
                }
                body.add(new VarInsnNode(ALOAD, 0));
                body.add(new FieldInsnNode(GETFIELD, name, field, "I"));
                if (!field.equals("a")) body.add(new InsnNode(IADD));
            }
            body.add(new InsnNode(IRETURN));
            method.instructions = body;
            method.localVariables = null;
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            System.out.println("BORON_SCHEDULE " + name);
            return writer.toByteArray();
        }
        return null;
    }

    static byte[] membership(String name, byte[] bytes) {
        if (!"dj".equals(name) || !ForecastPatch.known(bytes,
                "8ca0e21e9e27eaf903faf4a08c3d15728e0caccc002c9b3691acfe41bcc92599")) return null;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode m : node.methods) {
            if (!m.name.equals("<init>")) continue;
            for (AbstractInsnNode p : m.instructions) {
                if (p.getOpcode() != PUTFIELD) continue;
                FieldInsnNode f = (FieldInsnNode)p;
                if (!f.owner.equals(name) || !f.name.equals("F") || !f.desc.equals("Ljava/util/Set;")) continue;
                if (!(p.getPrevious() instanceof MethodInsnNode)) return null;
                MethodInsnNode ctor = (MethodInsnNode)p.getPrevious();
                if (!ctor.owner.equals("java/util/HashSet") || !ctor.name.equals("<init>") ||
                    !ctor.desc.equals("()V") || ctor.getPrevious().getOpcode() != DUP) return null;
                AbstractInsnNode op = ctor.getPrevious().getPrevious();
                if (op.getOpcode() != NEW || !((TypeInsnNode)op).desc.equals(ctor.owner)) return null;
                ctor.owner = "dev/boron/ScheduledSet";
                ((TypeInsnNode)op).desc = ctor.owner;
                ClassWriter writer = new ClassWriter(0);
                node.accept(writer);
                System.out.println("BORON_MEMBERSHIP " + name);
                return writer.toByteArray();
            }
        }
        return null;
    }
}
