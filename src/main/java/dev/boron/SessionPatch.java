package dev.boron;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Keep the game's readLong, owner comparison, exception translation and close. */
public final class SessionPatch implements Opcodes {
    private static final String SESSION="dev/boron/Session";
    private static final String STREAM="java/io/FileInputStream";

    private static boolean constructor(AbstractInsnNode op,String owner,String desc) {
        if (op.getOpcode()!=INVOKESPECIAL) return false;
        MethodInsnNode call=(MethodInsnNode)op;
        return owner.equals(call.owner) && "<init>".equals(call.name) && desc.equals(call.desc);
    }

    public byte[] transform(String name,byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        if (!name.equals(node.name)) return null;
        MethodNode target=null;
        AbstractInsnNode[] code=null;
        for (MethodNode m:node.methods) {
            if (!m.desc.equals("()V") || (m.access&(ACC_STATIC|ACC_PUBLIC))!=ACC_PUBLIC) continue;
            List<AbstractInsnNode> list=new ArrayList<>();
            for (AbstractInsnNode op:m.instructions) if (op.getOpcode()>=0) list.add(op);
            if (list.size()<21 || !(list.get(4) instanceof LdcInsnNode) ||
                    !"session.lock".equals(((LdcInsnNode)list.get(4)).cst)) continue;
            if (target!=null) return null;
            target=m;
            code=list.toArray(new AbstractInsnNode[0]);
        }
        if (code==null || !constructor(code[5],"java/io/File","(Ljava/io/File;Ljava/lang/String;)V") ||
                code[6].getOpcode()!=ASTORE || code[7].getOpcode()!=NEW ||
                !"java/io/DataInputStream".equals(((TypeInsnNode)code[7]).desc) ||
                code[8].getOpcode()!=DUP || code[9].getOpcode()!=NEW ||
                !STREAM.equals(((TypeInsnNode)code[9]).desc) || code[10].getOpcode()!=DUP ||
                code[11].getOpcode()!=ALOAD || ((VarInsnNode)code[6]).var!=((VarInsnNode)code[11]).var ||
                !constructor(code[12],STREAM,"(Ljava/io/File;)V") ||
                !constructor(code[13],"java/io/DataInputStream","(Ljava/io/InputStream;)V") ||
                code[16].getOpcode()!=INVOKEVIRTUAL || code[18].getOpcode()!=GETFIELD ||
                code[19].getOpcode()!=LCMP || code[20].getOpcode()!=IFEQ) return null;
        MethodInsnNode read=(MethodInsnNode)code[16];
        if (!read.owner.equals("java/io/DataInputStream") || !read.name.equals("readLong") ||
                !read.desc.equals("()J")) return null;
        target.instructions.remove(code[9]);
        target.instructions.remove(code[10]);
        target.instructions.set(code[12],new MethodInsnNode(INVOKESTATIC,SESSION,"open",
                "(Ljava/io/File;)Ljava/io/InputStream;",false));
        for (MethodNode m:node.methods) if (m.name.equals("<init>") &&
                m.desc.equals("(Ljava/io/File;Ljava/lang/String;Z)V"))
            for (AbstractInsnNode op:m.instructions.toArray()) if (op.getOpcode()==RETURN)
                m.instructions.insertBefore(op,new MethodInsnNode(INVOKESTATIC,SESSION,"prepare","()V",false));
        ClassWriter writer=new ClassWriter(0);
        node.accept(writer);
        System.out.println("BORON_SESSION "+name);
        return writer.toByteArray();
    }

    /** Match the progress messages and the final call on the world's provider.
     * A different provider class cannot opt itself into this scope. */
    public byte[] world(String name,byte[] bytes,String stock) {
        if (stock==null || stock.isEmpty()) return null;
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        if (!name.equals(node.name)) return null;
        MethodNode target=null;
        FieldInsnNode field=null;
        for (MethodNode m:node.methods) {
            if (!m.desc.startsWith("(ZL") || !m.desc.endsWith(";)V") ||
                    Type.getArgumentTypes(m.desc).length!=2 || (m.access&ACC_STATIC)!=0 ||
                    !m.tryCatchBlocks.isEmpty()) continue;
            List<AbstractInsnNode> code=new ArrayList<>();
            int level=0,chunks=0;
            for (AbstractInsnNode op:m.instructions) {
                if (op.getOpcode()>=0) code.add(op);
                if (op instanceof LdcInsnNode) {
                    Object value=((LdcInsnNode)op).cst;
                    if ("Saving level".equals(value)) level++;
                    if ("Saving chunks".equals(value)) chunks++;
                }
            }
            int i=code.size()-7;
            if (level!=1 || chunks!=1 || i<0 || !local(code.get(i),ALOAD,0) ||
                    code.get(i+1).getOpcode()!=GETFIELD || !local(code.get(i+2),ILOAD,1) ||
                    !local(code.get(i+3),ALOAD,2) || code.get(i+4).getOpcode()!=INVOKEINTERFACE ||
                    code.get(i+5).getOpcode()!=POP || code.get(i+6).getOpcode()!=RETURN) continue;
            FieldInsnNode f=(FieldInsnNode)code.get(i+1);
            MethodInsnNode call=(MethodInsnNode)code.get(i+4);
            if (!name.equals(f.owner) || !f.desc.equals("L"+call.owner+";") ||
                    !call.desc.equals(m.desc.substring(0,m.desc.length()-1)+"Z")) continue;
            if (target!=null) return null;
            target=m;
            field=f;
        }
        if (target==null) return null;
        InsnList enter=new InsnList();
        enter.add(new VarInsnNode(ILOAD,1));
        enter.add(new VarInsnNode(ALOAD,2));
        enter.add(new VarInsnNode(ALOAD,0));
        enter.add(new FieldInsnNode(GETFIELD,field.owner,field.name,field.desc));
        enter.add(new LdcInsnNode(stock.replace('/','.')));
        enter.add(new MethodInsnNode(INVOKESTATIC,SESSION,"world",
                "(ZLjava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V",false));
        target.maxStack=Math.max(target.maxStack,4);
        bracket(node,target,enter,RETURN);
        ClassWriter writer=new ClassWriter(0);
        node.accept(writer);
        System.out.println("BORON_SESSION_WORLD "+name);
        return writer.toByteArray();
    }

    private static boolean local(AbstractInsnNode op,int opcode,int slot) {
        return op.getOpcode()==opcode && ((VarInsnNode)op).var==slot;
    }

    /** The provider also supports saves without a recognized outer caller. */
    static void scope(ClassNode node) {
        MethodNode save=null;
        for (MethodNode m:node.methods) {
            if (!m.desc.startsWith("(ZL") || !m.desc.endsWith(";)Z") ||
                    Type.getArgumentTypes(m.desc).length!=2 || (m.access&ACC_STATIC)!=0) continue;
            if (save!=null) return;
            save=m;
        }
        if (save==null || !save.tryCatchBlocks.isEmpty()) return;
        int returns=0,limits=0;
        for (AbstractInsnNode op:save.instructions) {
            if (op.getOpcode()==IRETURN) returns++;
            if (op.getOpcode()==BIPUSH && ((IntInsnNode)op).operand==24) limits++;
        }
        if (limits!=1 || returns!=3) return;
        InsnList enter=new InsnList();
        enter.add(new VarInsnNode(ILOAD,1));
        enter.add(new VarInsnNode(ALOAD,0));
        enter.add(new MethodInsnNode(INVOKESTATIC,SESSION,"provider","(ZLjava/lang/Object;)V",false));
        save.maxStack=Math.max(save.maxStack,2);
        bracket(node,save,enter,IRETURN);
        System.out.println("BORON_SESSION_BATCH "+node.name);
    }

    private static void bracket(ClassNode node,MethodNode save,InsnList enter,int exit) {
        LabelNode start=new LabelNode(),end=new LabelNode();
        enter.add(start);
        save.instructions.insert(enter);
        for (AbstractInsnNode op:save.instructions.toArray()) if (op.getOpcode()==exit)
            save.instructions.insertBefore(op,finish());
        save.instructions.add(end);
        if (node.version>=V1_6) save.instructions.add(new FrameNode(F_FULL,0,null,1,
                new Object[]{"java/lang/Throwable"}));
        save.instructions.add(finish());
        save.instructions.add(new InsnNode(ATHROW));
        save.tryCatchBlocks.add(new TryCatchBlockNode(start,end,end,null));
    }

    private static MethodInsnNode finish() {
        return new MethodInsnNode(INVOKESTATIC,SESSION,"end","()V",false);
    }
}
