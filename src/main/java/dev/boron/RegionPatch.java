package dev.boron;

import lazuria.api.ClassTransform;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Only the nested DataOutputStream / deflater / region sink construction is eligible. */
final class RegionPatch implements ClassTransform, Opcodes {
    private static final String ZLIB = "java/util/zip/DeflaterOutputStream";
    private static final String DATA = "java/io/DataOutputStream";
    private static final String STREAM = "dev/boron/SectorStream";
    private static final String INIT = "(Ljava/io/OutputStream;)V";
    private final String sink;

    RegionPatch(String sink) { this.sink = sink; }

    private static boolean type(AbstractInsnNode p,String name) {
        return p.getOpcode()==NEW && name.equals(((TypeInsnNode)p).desc);
    }

    private static boolean init(AbstractInsnNode p,String owner,String desc) {
        if (p.getOpcode()!=INVOKESPECIAL) return false;
        MethodInsnNode call=(MethodInsnNode)p;
        return owner.equals(call.owner) && call.name.equals("<init>") && desc.equals(call.desc);
    }

    @Override public byte[] transform(String name,byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        if (!name.equals(node.name) || sink==null || sink.isEmpty()) return null;
        MethodNode target=null;
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataOutputStream;")) {
            if (target!=null || (m.access&ACC_STATIC)!=0) return null;
            target=m;
        }
        if (target==null || !target.tryCatchBlocks.isEmpty()) return null;
        AbstractInsnNode[] ops=target.instructions.toArray();
        int i=ops.length-13;
        if (i<0 || !type(ops[i],DATA) || ops[i+1].getOpcode()!=DUP ||
                !type(ops[i+2],ZLIB) || ops[i+3].getOpcode()!=DUP ||
                !type(ops[i+4],sink) || ops[i+5].getOpcode()!=DUP) return null;
        for (int n=0; n<3; n++) {
            AbstractInsnNode p=ops[i+6+n];
            if (p.getOpcode()!=(n==0 ? ALOAD : ILOAD) || ((VarInsnNode)p).var!=n) return null;
        }
        if (!init(ops[i+9],sink,"(L"+name+";II)V") || !init(ops[i+10],ZLIB,INIT) ||
                !init(ops[i+11],DATA,INIT) || ops[i+12].getOpcode()!=ARETURN) return null;
        ((TypeInsnNode)ops[i+2]).desc=STREAM;
        ((MethodInsnNode)ops[i+10]).owner=STREAM;
        ClassWriter writer=new ClassWriter(0);
        node.accept(writer);
        System.out.println("BORON_REGION "+name);
        return writer.toByteArray();
    }
}
