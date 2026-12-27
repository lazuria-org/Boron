package dev.boron;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import lazuria.api.ClassTransform;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Apply only to the measured pure helper. Keep a foreign renderer intact. */
final class VisibilityPatch implements ClassTransform, Opcodes {
    private static final String BOX = "(DDDDDD)Z";
    private static final String SHAPE = "24f4bb377621a81f4f020d42e370b2267d87e7df0d14daf41e40a11464c69c46";

    public byte[] transform(String name, byte[] data) {
        ClassNode owner = new ClassNode();
        new ClassReader(data).accept(owner, 0);
        if (!name.equals(owner.name)) return null;
        for (MethodNode method : owner.methods) {
            if (!BOX.equals(method.desc) || (method.access & ACC_STATIC) != 0) continue;
            String planes = original(method, owner.name);
            if (planes == null) return null;
            method.instructions.clear();
            if (method.localVariables != null) method.localVariables.clear();
            method.visibleLocalVariableAnnotations = method.invisibleLocalVariableAnnotations = null;
            method.visitVarInsn(ALOAD, 0);
            method.visitFieldInsn(GETFIELD, name, planes, "[[F");
            for (int i = 1; i < 13; i += 2) method.visitVarInsn(DLOAD, i);
            method.visitMethodInsn(INVOKESTATIC, "dev/boron/Visibility", "visible", "([[FDDDDDD)Z", false);
            method.visitInsn(IRETURN);
            method.visitMaxs(13, 13);
            ClassWriter writer = new ClassWriter(0);
            owner.accept(writer);
            System.out.println("BORON_VISIBILITY " + name);
            return writer.toByteArray();
        }
        return null;
    }

    private static String original(MethodNode m, String owner) {
        if (!m.tryCatchBlocks.isEmpty()) return null;
        MessageDigest hash;
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException missing) { return null; }
        String name = null;
        for (AbstractInsnNode op : m.instructions) {
            if (op.getOpcode() < 0) continue;
            if (op instanceof FieldInsnNode) {
                FieldInsnNode f = (FieldInsnNode)op;
                if (!f.owner.equals(owner) || !"[[F".equals(f.desc) ||
                        (name != null && !name.equals(f.name))) return null;
                name = f.name;
            }
            hash.update((byte)op.getOpcode());
            if (op instanceof VarInsnNode) {
                int v = ((VarInsnNode)op).var;
                if (v > 255) return null;
                hash.update((byte)v);
            } else if (op instanceof IntInsnNode) {
                hash.update((byte)((IntInsnNode)op).operand);
            } else if (op instanceof IincInsnNode) {
                IincInsnNode i = (IincInsnNode)op;
                if (i.var > 255 || i.incr < -128 || i.incr > 127) return null;
                hash.update((byte)i.var);
                hash.update((byte)i.incr);
            } else if (op instanceof JumpInsnNode) {
                int n = 0;
                for (AbstractInsnNode to = ((JumpInsnNode)op).label; to != null; to = to.getNext())
                    if (to.getOpcode() >= 0) n++;
                hash.update((byte)(n >>> 8));
                hash.update((byte)n);
            } else if (!(op instanceof FieldInsnNode || op instanceof InsnNode)) return null;
        }
        StringBuilder result = new StringBuilder();
        for (byte b : hash.digest()) {
            result.append(Character.forDigit((b >>> 4) & 15, 16));
            result.append(Character.forDigit(b & 15, 16));
        }
        return SHAPE.contentEquals(result) ? name : null;
    }
}
