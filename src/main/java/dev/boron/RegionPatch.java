package dev.boron;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Match the nested stream construction first. Check the disk writer independently. */
final class RegionPatch implements Opcodes {
    private static final String ZLIB = "java/util/zip/DeflaterOutputStream";
    private static final String DATA = "java/io/DataOutputStream";
    private static final String STREAM = "dev/boron/SectorStream";
    private static final String INIT = "(Ljava/io/OutputStream;)V";
    private static final String FILE = "java/io/RandomAccessFile";
    private static final String WRITES = "dev/boron/RegionWrites";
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

    private static boolean local(AbstractInsnNode p,int opcode,int slot) {
        return p.getOpcode()==opcode && ((VarInsnNode)p).var==slot;
    }

    private static boolean file(AbstractInsnNode[] a,int i,String owner,String name) {
        if (!local(a[i],ALOAD,0) || a[i+1].getOpcode()!=GETFIELD) return false;
        FieldInsnNode f=(FieldInsnNode)a[i+1];
        return f.owner.equals(owner) && f.name.equals(name) && f.desc.equals("L"+FILE+";");
    }

    private static boolean call(AbstractInsnNode p,String name,String desc) {
        if (p.getOpcode()!=INVOKEVIRTUAL) return false;
        MethodInsnNode m=(MethodInsnNode)p;
        return FILE.equals(m.owner) && name.equals(m.name) && desc.equals(m.desc);
    }

    // Only replace consecutive writes to the same file. Keep allocation, seeks,
    // slot ownership, timestamps and the order of metadata publication intact.
    private static boolean bulk(ClassNode node) {
        String field=null;
        for (FieldNode f:node.fields) if (f.desc.equals("L"+FILE+";")) {
            if (field!=null || (f.access&(ACC_STATIC|ACC_PRIVATE))!=ACC_PRIVATE) return false;
            field=f.name;
        }
        if (field==null) return false;
        MethodNode record=null;
        List<MethodNode> indexes=new ArrayList<>();
        List<AbstractInsnNode> calls=new ArrayList<>();
        AbstractInsnNode[] body=null;
        for (MethodNode m:node.methods) {
            boolean payload=m.desc.equals("(I[BI)V");
            if (!payload && !m.desc.equals("(III)V")) continue;
            if ((m.access&(ACC_PRIVATE|ACC_STATIC))!=ACC_PRIVATE || !m.tryCatchBlocks.isEmpty()) return false;
            List<AbstractInsnNode> code=new ArrayList<>();
            for (AbstractInsnNode p:m.instructions) {
                if (p instanceof LineNumberNode || p instanceof LabelNode) continue;
                if (p instanceof JumpInsnNode || p instanceof FrameNode ||
                        p instanceof TableSwitchInsnNode || p instanceof LookupSwitchInsnNode) return false;
                code.add(p);
            }
            AbstractInsnNode[] a=code.toArray(new AbstractInsnNode[0]);
            int i=a.length-(payload?17:5);
            if (i<1 || !call(a[i-1],"seek","(J)V") || !file(a,i,node.name,field) ||
                    !local(a[i+2],ILOAD,3) || a[a.length-1].getOpcode()!=RETURN) return false;
            if (!payload) {
                if (!call(a[i+3],"writeInt","(I)V")) return false;
                indexes.add(m);
                calls.add(a[i+3]);
                continue;
            }
            if (record!=null || a[i+3].getOpcode()!=ICONST_1 || a[i+4].getOpcode()!=IADD ||
                    !call(a[i+5],"writeInt","(I)V") || !file(a,i+6,node.name,field) ||
                    a[i+8].getOpcode()!=ICONST_2 || !call(a[i+9],"writeByte","(I)V") ||
                    !file(a,i+10,node.name,field) || !local(a[i+12],ALOAD,2) ||
                    a[i+13].getOpcode()!=ICONST_0 || !local(a[i+14],ILOAD,3) ||
                    !call(a[i+15],"write","([BII)V")) return false;
            record=m;
            body=a;
        }
        if (record==null || indexes.size()!=2) return false;
        for (int n=0;n<2;n++) indexes.get(n).instructions.set(calls.get(n),
                new MethodInsnNode(INVOKESTATIC,WRITES,"index","(L"+FILE+";I)V",false));
        InsnList ops=record.instructions;
        int i=body.length-17;
        for (int n=2;n<12;n++) ops.remove(body[i+n]);
        ops.remove(body[i+13]);
        ops.set(body[i+15],new MethodInsnNode(INVOKESTATIC,WRITES,"record","(L"+FILE+";[BI)V",false));
        return true;
    }

    private static boolean jumpsTo(AbstractInsnNode branch,AbstractInsnNode target) {
        AbstractInsnNode p=((JumpInsnNode)branch).label;
        while (p!=null && p.getOpcode()<0) p=p.getNext();
        return p==target;
    }

    // Check both codec dispatch and the complete zlib arm before introducing
    // an early return. A mixin that intercepts the stream must still see it.
    private static boolean stockTail(AbstractInsnNode[] a,int i,String owner) {
        if (i+85>=a.length || !jumpsTo(a[i+9],a[i+29])) return false;
        String field=((FieldInsnNode)a[i+2]).name;
        if (!file(a,i+29,owner,field) || !call(a[i+31],"readByte","()B") ||
                !local(a[i+32],ISTORE,7) || !local(a[i+33],ILOAD,7) || a[i+34].getOpcode()!=ICONST_1 ||
                a[i+35].getOpcode()!=IF_ICMPNE || !jumpsTo(a[i+35],a[i+59])) return false;
        int z=i+59;
        return local(a[z],ILOAD,7) && a[z+1].getOpcode()==ICONST_2 &&
                a[z+2].getOpcode()==IF_ICMPNE && jumpsTo(a[z+2],a[z+26]) &&
                local(a[z+3],ILOAD,6) && a[z+4].getOpcode()==ICONST_1 &&
                a[z+5].getOpcode()==ISUB && a[z+6].getOpcode()==NEWARRAY &&
                ((IntInsnNode)a[z+6]).operand==T_BYTE && local(a[z+7],ASTORE,8) &&
                file(a,z+8,owner,field) && local(a[z+10],ALOAD,8) &&
                call(a[z+11],"read","([B)I") && a[z+12].getOpcode()==POP &&
                type(a[z+13],"java/io/DataInputStream") && type(a[z+15],"dev/boron/SectorInput") &&
                local(a[z+19],ALOAD,8) && local(a[z+23],ASTORE,9) &&
                local(a[z+24],ALOAD,9) && a[z+25].getOpcode()==ARETURN;
    }

    // Match the reviewed reader after stripping debug metadata. A patch to a
    // different branch or a second consumer of the file must disable this path.
    private static boolean single(ClassNode node,MethodNode method) {
        List<AbstractInsnNode> code=new ArrayList<>();
        for (AbstractInsnNode op:method.instructions) if (op.getOpcode()>=0) code.add(op);
        AbstractInsnNode[] a=code.toArray(new AbstractInsnNode[0]);
        int i=-1;
        for (int j=0;j<a.length;j++) if (call(a[j],"seek","(J)V")) {
            if (i>=0) return false;
            i=j;
        }
        if (i<6 || i+9>=a.length || !local(a[i-6],ALOAD,0) || a[i-5].getOpcode()!=GETFIELD ||
                !local(a[i-4],ILOAD,4) || a[i-3].getOpcode()!=SIPUSH ||
                ((IntInsnNode)a[i-3]).operand!=4096 || a[i-2].getOpcode()!=IMUL ||
                a[i-1].getOpcode()!=I2L || !file(a,i+1,node.name,((FieldInsnNode)a[i-5]).name) ||
                !call(a[i+3],"readInt","()I") || !local(a[i+4],ISTORE,6) ||
                !local(a[i+5],ILOAD,6) || a[i+6].getOpcode()!=SIPUSH ||
                ((IntInsnNode)a[i+6]).operand!=4096 || !local(a[i+7],ILOAD,5) ||
                a[i+8].getOpcode()!=IMUL || a[i+9].getOpcode()!=IF_ICMPLE) return false;
        FieldInsnNode source=(FieldInsnNode)a[i-5];
        if (!file(a,i-6,node.name,source.name) || !stockTail(a,i,node.name)) return false;
        // This frame describes the original locals immediately after the seek.
        // The slot number and sector count must both have been set by the game.
        int nextLocal=3;
        for (int j=0;j<i;j++) if (a[j] instanceof VarInsnNode) {
            VarInsnNode op=(VarInsnNode)a[j];
            if (op.getOpcode()==ISTORE && op.var==nextLocal) nextLocal++;
            else if (op.var>=3 && op.getOpcode()!=ILOAD) return false;
        }
        if (nextLocal!=6) return false;
        LabelNode miss=new LabelNode();
        InsnList test=new InsnList();
        test.add(new VarInsnNode(ALOAD,0));
        test.add(a[i+2].clone(null));
        test.add(new VarInsnNode(ILOAD,4));
        test.add(new VarInsnNode(ILOAD,5));
        test.add(new MethodInsnNode(INVOKESTATIC,"dev/boron/RegionReads","single",
                "(L"+FILE+";II)Ljava/io/DataInputStream;",false));
        test.add(new InsnNode(DUP));
        test.add(new JumpInsnNode(IFNULL,miss));
        test.add(new InsnNode(ARETURN));
        test.add(miss);
        if (node.version>=V1_6) test.add(new FrameNode(F_NEW,6,
                new Object[]{node.name,INTEGER,INTEGER,INTEGER,INTEGER,INTEGER},
                1,new Object[]{"java/io/DataInputStream"}));
        test.add(new InsnNode(POP));
        method.instructions.insert(a[i],test);
        return true;
    }

    // Require the stock, contiguous zlib construction over an in-memory slot.
    // A different reader, gzip, and all validation before the constructor stay intact.
    private static boolean reader(ClassNode node) {
        MethodNode target=null;
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataInputStream;")) {
            if (target!=null || (m.access&(ACC_STATIC|ACC_SYNCHRONIZED))!=ACC_SYNCHRONIZED) return false;
            target=m;
        }
        if (target==null) return false;
        String data="java/io/DataInputStream",zlib="java/util/zip/InflaterInputStream";
        String bytes="java/io/ByteArrayInputStream",source="(Ljava/io/InputStream;)V";
        AbstractInsnNode[] ops=target.instructions.toArray();
        int at=-1;
        for (int i=0;i<ops.length;i++) if (type(ops[i],zlib)) {
            if (at!=-1 || i<2 || i+7>=ops.length || !type(ops[i-2],data) ||
                    ops[i-1].getOpcode()!=DUP || ops[i+1].getOpcode()!=DUP ||
                    !type(ops[i+2],bytes) || ops[i+3].getOpcode()!=DUP ||
                    ops[i+4].getOpcode()!=ALOAD || !init(ops[i+5],bytes,"([B)V") ||
                    !init(ops[i+6],zlib,source) || !init(ops[i+7],data,source)) return false;
            at=i;
        }
        if (at<0) return false;
        ((TypeInsnNode)ops[at]).desc="dev/boron/SectorInput";
        ((MethodInsnNode)ops[at+6]).owner="dev/boron/SectorInput";
        if (single(node,target)) System.out.println("BORON_SECTOR "+node.name);
        return true;
    }

    public byte[] transform(String name,byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,ClassReader.EXPAND_FRAMES);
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
        if (bulk(node)) System.out.println("BORON_REGION_IO "+name);
        if (reader(node)) System.out.println("BORON_REGION_READ "+name);
        ClassWriter writer=new ClassWriter(0);
        node.accept(writer);
        System.out.println("BORON_REGION "+name);
        return writer.toByteArray();
    }
}
