package dev.boron;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Bind to display-list and vertex-stream boundaries, leaving all game and mod callbacks in place. */
final class RenderPatch implements Opcodes {
    enum Target {
        SECTION("dk","68333747"), STREAM("nw","96603444"),
        GROUP("tg","15682602"), WORLD("n","24384787"), CLIENT("net/minecraft/client/Minecraft",null);
        final String official, intermediary;
        Target(String name,String mapped) {
            official=name;
            intermediary=mapped==null ? name : "net/minecraft/unmapped/C_"+mapped;
        }
    }

    // Pin each foreign section builder to its reviewed body.
    private static final String MANGO = "4e910a58bf35dc5be55e52af8beb4a5649a104dc67ae0628723a37cc8b7096c1";
    private static final String SILVER = "4fd0925bc35a855229c6ca62b882715afdee76cab7d217b804c5f34ba4fd9fca";
    private static final String FORGE_106 = "9895cf775b8ac16fbf20ed9647586b9766a84d8efd404668177e102b89ca9f46";
    private static final String RENDERER="dev/boron/Renderer";
    private static final String GL="org/lwjgl/opengl/GL11";
    private static final String OBSERVE="boron$observe";
    private final Target target;
    private final boolean stock;

    RenderPatch(Target target,boolean stock) {
        this.target=target;
        this.stock=stock;
    }

    public byte[] transform(String name,byte[] data) {
        boolean named=name.equals(target.intermediary);
        if (!named && !name.equals(target.official)) return null;
        byte[] terrain=null;
        if (target==Target.SECTION && stock) terrain=new MeshPatch().transform(name,data);
        if (target==Target.SECTION && stock && terrain==null) return null;
        ClassReader reader=new ClassReader(terrain==null ? data : terrain);
        if (!name.equals(reader.getClassName())) return null;
        ClassNode type=new ClassNode();
        reader.accept(type,0);
        for (MethodNode m : type.methods) {
            if (OBSERVE.equals(m.name)) return null;
            for (AbstractInsnNode op : m.instructions) if (op instanceof MethodInsnNode &&
                    RENDERER.equals(((MethodInsnNode)op).owner)) return null;
        }
        boolean valid;
        switch (target) {
            case SECTION: valid=section(type,named,terrain!=null); break;
            case STREAM: valid=stream(type,named); break;
            case GROUP: valid=group(type,named); break;
            case WORLD: valid=world(type,named); break;
            case CLIENT: valid=stock && client(type); break;
            default: throw new AssertionError();
        }
        if (!valid) return terrain;
        ClassWriter w=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        type.accept(w);
        System.out.println((target==Target.CLIENT?"BORON_SCENE ":"BORON_RENDER ")+target+" "+name);
        return w.toByteArray();
    }

    private static MethodNode method(ClassNode c,String name,String desc) {
        for (MethodNode m : c.methods) if (m.name.equals(name) && m.desc.equals(desc) && (m.access&ACC_STATIC)==0) return m;
        return null;
    }

    private static MethodInsnNode call(String name,String desc) {
        return new MethodInsnNode(INVOKESTATIC,RENDERER,name,desc,false);
    }

    private static boolean field(ClassNode c,InsnList out,String name,String type) {
        for (FieldNode f : c.fields) if (name.equals(f.name) && type.equals(f.desc) && (f.access&ACC_STATIC)==0) {
            out.add(new VarInsnNode(ALOAD,0));
            out.add(new FieldInsnNode(GETFIELD,c.name,name,type));
            return true;
        }
        return false;
    }

    private static int redirect(ClassNode c,String gl,String desc,String own) {
        int hits=0;
        for (MethodNode m : c.methods) for (AbstractInsnNode op : m.instructions.toArray()) {
            if (op.getOpcode()!=INVOKESTATIC) continue;
            MethodInsnNode invoke=(MethodInsnNode)op;
            if (GL.equals(invoke.owner) && gl.equals(invoke.name) && desc.equals(invoke.desc)) {
                m.instructions.set(op,call(own,desc));
                hits++;
            }
        }
        return hits;
    }

    private static boolean stream(ClassNode c,boolean n) {
        MethodNode end=method(c,n?"m_70070273":"a","()V");
        if (end==null) return false;
        String[] names=n?new String[]{"f_96386002","f_42570949","f_15150430","f_03390100","f_73575362","f_63381300","f_72895455"}
                :new String[]{"g","o","h","r","l","m","n"};
        InsnList prefix=new InsnList();
        for (int i=0; i<names.length; i++) if (!field(c,prefix,names[i],i==0?"[I":i<4?"I":"Z")) return false;
        prefix.add(call("record","([IIIIZZZ)V"));
        end.instructions.insert(prefix);
        return redirect(c,"glDrawArrays","(III)V","arrays")>0;
    }

    private static boolean section(ClassNode c,boolean n,boolean skip) {
        MethodNode build=method(c,n?"m_09308913":"a","()V");
        MethodNode reset=method(c,n?"m_54542284":"b","()V");
        MethodNode delete=method(c,n?"m_92790213":"c","()V");
        if (build==null || reset==null || delete==null) return false;
        if (!skip) {
            String body = MeshPatch.shape(build);
            if (!MANGO.equals(body) && !SILVER.equals(body) && (n || !FORGE_106.equals(body))) return false;
        }
        MethodNode sample=build;
        if (skip) for (MethodNode m : c.methods) if (m.name.equals("boron$meshBlock")) sample=m;
        MethodInsnNode read=null;
        for (AbstractInsnNode insn : sample.instructions) {
            if (insn.getOpcode()!=INVOKEINTERFACE && insn.getOpcode()!=INVOKEVIRTUAL) continue;
            MethodInsnNode op=(MethodInsnNode)insn;
            if (!op.desc.equals("(III)I") || !op.name.equals(n?"m_33234383":"a") ||
                    !(op.owner.equals(n?"net/minecraft/unmapped/C_46108969":"xp") || !n && "ew".equals(op.owner))) continue;
            if (read!=null) return false;
            read=op;
            if (skip) break;
        }
        if (read==null) return false;
        String base=n?"f_02330620":"C";
        InsnList enter=new InsnList();
        for (String f : new String[]{base,n?"f_15776200":"c",n?"f_87776890":"d",n?"f_10751561":"e"})
            if (!field(c,enter,f,"I")) return false;
        if (!field(c,enter,n?"f_51933456":"u","Z")) return false;
        enter.add(new InsnNode(skip ? ICONST_1 : ICONST_0));
        enter.add(call("begin","(IIIIZZ)V"));
        build.instructions.insert(enter);
        for (AbstractInsnNode op : build.instructions.toArray())
            if (op.getOpcode()==RETURN) build.instructions.insertBefore(op,call("finish","()V"));
        for (MethodNode m : new MethodNode[]{reset,delete}) {
            InsnList drop=new InsnList();
            field(c,drop,base,"I");
            drop.add(call("invalidate","(I)V"));
            m.instructions.insert(drop);
        }
        String desc="(L"+read.owner+";III)I";
        MethodNode observe=new MethodNode(ACC_PRIVATE|ACC_STATIC|ACC_SYNTHETIC,OBSERVE,desc,null,null);
        observe.visitVarInsn(ALOAD,0);
        for (int i=1;i<=3;i++) observe.visitVarInsn(ILOAD,i);
        observe.instructions.add(read.clone(null));
        for (int i=1;i<=3;i++) observe.visitVarInsn(ILOAD,i);
        observe.instructions.add(call("cell","(IIII)I"));
        observe.visitInsn(IRETURN);
        c.methods.add(observe);
        sample.instructions.set(read,new MethodInsnNode(INVOKESTATIC,c.name,OBSERVE,desc,false));
        return redirect(c,"glNewList","(II)V","list")>0 && redirect(c,"glEndList","()V","endList")>0
            && redirect(c,"glTranslatef","(FFF)V","shift")>0 && redirect(c,"glScalef","(FFF)V","scale")>0;
    }

    private static boolean group(ClassNode c,boolean n) {
        MethodNode init=method(c,n?"m_17367750":"a","(IIIDDD)V");
        if (init==null) return false;
        InsnList read=new InsnList();
        for (int i=4; i<=8; i+=2) read.add(new VarInsnNode(DLOAD,i));
        read.add(call("eye","(DDD)V"));
        init.instructions.insert(read);
        return redirect(c,"glCallLists","(Ljava/nio/IntBuffer;)V","submit")==1;
    }

    private static boolean client(ClassNode c) {
        // On disconnect the client can unbind its world without ever entering
        // WorldRenderer.setWorld. The display context still belongs to this thread.
        MethodNode set=method(c,"m_04848709","(Lnet/minecraft/unmapped/C_64041439;Ljava/lang/String;Lnet/minecraft/unmapped/C_40996800;)V");
        if (set==null) set=method(c,"a","(Lfd;Ljava/lang/String;Lgs;)V");
        if (set==null) return false;
        InsnList enter=new InsnList();
        enter.add(new VarInsnNode(ALOAD,1));
        enter.add(call("world","(Ljava/lang/Object;)V"));
        set.instructions.insert(enter);
        return true;
    }

    private boolean world(ClassNode c,boolean n) {
        MethodNode reload=method(c,n?"m_12518137":"a","()V");
        MethodNode release=method(c,n?"m_68163336":"f","()V");
        if (reload==null || release==null) return false;
        reload.instructions.insert(call("reset","()V"));
        release.instructions.insert(call("reset","()V"));
        if (stock) {
            String mob=n?"net/minecraft/unmapped/C_74425583":"ls";
            MethodNode draw=method(c,n?"m_72725110":"a","(L"+mob+";ID)I");
            MethodNode bind=method(c,n?"m_96356728":"a",n?"(Lnet/minecraft/unmapped/C_64041439;)V":"(Lfd;)V");
            if (draw==null || bind==null) return false;
            bind.instructions.insert(call("reset","()V"));
            InsnList start=new InsnList();
            start.add(new VarInsnNode(ILOAD,2));
            start.add(new VarInsnNode(DLOAD,3));
            for (String f:n ? new String[]{"f_09368719","f_93723721","f_84066837","f_78826675","f_31030949","f_97691941"}
                            : new String[]{"bl","bm","bn","aM","aN","aO"}) {
                start.add(new VarInsnNode(ALOAD,1));
                start.add(new FieldInsnNode(GETFIELD,mob,f,"D"));
            }
            start.add(call("horizon","(IDDDDDDD)V"));
            draw.instructions.insert(start);
        }
        return true;
    }
}
