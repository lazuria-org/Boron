package dev.boron;

import java.util.Collections;
import lazuria.api.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Compare a one-entry prediction with every actual value. Never substitute the prediction. */
public final class BlastProbe implements ClassTransform, Opcodes {
    private static final String OWNER="dev/boron/BlastProbe";
    private static Thread thread;
    private static int depth, reads, hits, wrong, px, py, pz, value;
    private static Object scope;

    public static void install(AdapterContext context) {
        for (String name : new String[]{"kh","dj"})
            context.transforms().register("trial-"+name,ClassTransform.Phase.PATCH,99,
                ClassTransform.Scope.GAME,Collections.singleton(context.mappings().mapClass("serverOfficial",name)),
                new BlastProbe());
    }
    public static void enter() {
        if (depth++==0) {
            thread=Thread.currentThread();
            reads=hits=wrong=0;
            scope=null;
        }
    }
    public static void leave() {
        if (--depth!=0) return;
        scope=null;
        thread=null;
        System.out.println("BORON_BLAST reads="+reads+" repeats="+hits+" differences="+wrong);
    }
    public static int check(int id,Object object,int x,int y,int z) {
        if (Thread.currentThread()==thread && depth==1) {
            reads++;
            if (scope==object && x==px && y==py && z==pz) {
                hits++;
                if (value!=id) wrong++;
            }
            value=id;
            scope=object;
            px=x;
            py=y;
            pz=z;
        }
        return id;
    }
    @Override public byte[] transform(String name,byte[] data) {
        ClassReader reader=new ClassReader(data);
        ClassNode node=new ClassNode();
        reader.accept(node,0);
        boolean changed=false;
        for(MethodNode m:node.methods) {
            if (m.name.equals("m_81137402") && m.desc.equals("()V")) {
                m.instructions.insert(new MethodInsnNode(INVOKESTATIC,OWNER,"enter","()V",false));
                for (AbstractInsnNode i:m.instructions.toArray()) if(i.getOpcode()==RETURN)
                    m.instructions.insertBefore(i,new MethodInsnNode(INVOKESTATIC,OWNER,"leave","()V",false));
                changed=true;
            }
            if (m.name.equals("m_33234383") && m.desc.equals("(III)I")) {
                for(AbstractInsnNode i:m.instructions.toArray()) if (i.getOpcode()==IRETURN) {
                    InsnList p=new InsnList();
                    p.add(new VarInsnNode(ALOAD,0));
                    for(int slot=1;slot<=3;slot++)p.add(new VarInsnNode(ILOAD,slot));
                    p.add(new MethodInsnNode(INVOKESTATIC,OWNER,"check","(ILjava/lang/Object;III)I",false));
                    m.instructions.insertBefore(i,p);
                }
                changed=true;
            }
        }
        if (!changed) return null;
        ClassWriter output=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        node.accept(output);
        return output.toByteArray();
    }
}
