package dev.boron;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Only the three independent 3D samples in the original dedicated overworld. */
final class ForecastPatch implements Opcodes {
    private static final String SAMPLE="([DDDDIIIDDD)[D";

    static boolean known(byte[] bytes,String hex) {
        if (bytes==null) return false;
        try {
            return Forecast.matches(java.security.MessageDigest.getInstance("SHA-256").digest(bytes),hex);
        } catch (java.security.NoSuchAlgorithmException unavailable) { return false; }
    }

    byte[] transform(String name,byte[] bytes) {
        boolean mapped="net/minecraft/unmapped/C_49004282".equals(name);
        if (!mapped && !"pk".equals(name)) return null;
        if (!known(bytes,mapped ? "041be480fb956c58b4cb6ae9e539138b337e92807cfda51e9bab6b096c348e5d"
                               : "5ac1fdc985c0d8ef82ae72e57dabfc3cb9e0578988d1eb2c52dbb38745b65213")) return null;
        String owner=mapped ? "net/minecraft/unmapped/C_43697299" : "mp";
        String sample=mapped ? "m_85988903" : "a";
        ClassNode type=new ClassNode();
        new ClassReader(bytes).accept(type,0);
        if (!name.equals(type.name)) return null;
        int calls=0;
        for (MethodNode method:type.methods) {
            if (!method.desc.equals("([DIIIIII)[D") || (method.access&ACC_PRIVATE)==0) continue;
            for (AbstractInsnNode op:method.instructions.toArray()) {
                if (op.getOpcode()!=INVOKEVIRTUAL) continue;
                MethodInsnNode call=(MethodInsnNode)op;
                if (!call.owner.equals(owner) || !call.name.equals(sample) || !call.desc.equals(SAMPLE)) continue;
                method.instructions.insertBefore(call,new InsnNode(ICONST_0+calls++));
                method.instructions.set(call,new MethodInsnNode(INVOKESTATIC,"dev/boron/Forecast","sample",
                        "(Ljava/lang/Object;[DDDDIIIDDDI)[D",false));
            }
        }
        if (calls!=3) return null;
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        System.out.println("BORON_FORECAST "+name+" calls="+calls);
        return writer.toByteArray();
    }
}
