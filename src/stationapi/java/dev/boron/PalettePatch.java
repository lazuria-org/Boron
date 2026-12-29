package dev.boron;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.Map;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** StationAPI alpha 6.5. Insert a bulk step at the back edge of compact.
 * The original loop owns validation, first encounters and palette callbacks. */
final class PalettePatch implements Opcodes {
    static final String ARRAY="net/modificationstation/stationapi/api/util/collection/PackedIntegerArray";
    static final String MANAGER="net/modificationstation/stationapi/impl/world/FlattenedWorldManager";
    private static final String STATE="net/modificationstation/stationapi/api/block/BlockState";
    private static final String CODEC="Lcom/mojang/serialization/Codec;";
    private static final String INIT="5773f07e5000fc5dc6ff83ae84aa705b58d2201411adcfcb296064036f773eda";
    private static final String PALETTE="net/modificationstation/stationapi/impl/world/chunk/Palette";

    static boolean apply(ClassNode node) {
        if (MANAGER.equals(node.name)) {
            for (MethodNode m:node.methods) {
                if (!m.name.equals("<clinit>") || !m.tryCatchBlocks.isEmpty() || !INIT.equals(shape(m))) continue;
                for (AbstractInsnNode op:m.instructions) {
                    if (!(op instanceof FieldInsnNode field) || field.getOpcode()!=GETSTATIC ||
                            !STATE.equals(field.owner) || !"CODEC".equals(field.name) || !CODEC.equals(field.desc)) continue;
                    InsnList wrap=new InsnList();
                    wrap.add(new LdcInsnNode(Type.getObjectType(STATE)));
                    wrap.add(new MethodInsnNode(INVOKESTATIC,"dev/boron/StateWriter","wrap",
                            "("+CODEC+"Ljava/lang/Class;)"+CODEC,false));
                    m.instructions.insert(field,wrap);
                    m.maxStack=Math.max(m.maxStack,3);
                    return true;
                }
            }
            return false;
        }
        if (!ARRAY.equals(node.name)) return false;
        for (MethodNode m:node.methods) {
            if (!m.name.equals("compact") || !m.desc.equals("(L"+PALETTE+";L"+PALETTE+";[S)V") ||
                    (m.access&ACC_STATIC)!=0 || !m.tryCatchBlocks.isEmpty()) continue;
            if (!SHAPE.equals(shape(m))) return false;
            AbstractInsnNode edge=m.instructions.getLast();
            while (edge!=null && !(edge instanceof IincInsnNode)) edge=edge.getPrevious();
            if (!(edge instanceof IincInsnNode word) || word.var!=8 || word.incr!=1) return false;
            // Both counters now refer to the next word. Preserve the original
            // loop test even when the bulk step reaches the end of the section.
            InsnList fast=new InsnList();
            fast.add(new VarInsnNode(ALOAD,6));
            fast.add(new VarInsnNode(ILOAD,8));
            fast.add(new VarInsnNode(ALOAD,4));
            fast.add(new VarInsnNode(ALOAD,3));
            fast.add(new MethodInsnNode(INVOKESTATIC,"dev/boron/PaletteRuns","expand","([JI[S[S)I",false));
            fast.add(new InsnNode(DUP));
            fast.add(new VarInsnNode(ILOAD,8));
            fast.add(new InsnNode(IADD));
            fast.add(new VarInsnNode(ISTORE,8));
            fast.add(new InsnNode(ICONST_4));
            fast.add(new InsnNode(ISHL));
            fast.add(new VarInsnNode(ILOAD,5));
            fast.add(new InsnNode(IADD));
            fast.add(new VarInsnNode(ISTORE,5));
            m.instructions.insert(edge,fast);
            m.maxStack=Math.max(m.maxStack,4);
            System.out.println("BORON_PALETTE "+node.name);
            return true;
        }
        return false;
    }

    private static final String SHAPE="9bc6d74f465fcdc0bc31f6ccf13c8cadde48b04259f07173031181873656787f";

    // Fingerprint the complete instructions including branch targets, local
    // slots, constants and call descriptors. Exclude debug info and frames,
    // which the loader rewrites. A different method stays with StationAPI.
    static String shape(MethodNode m) {
        ClassWriter out=new ClassWriter(0);
        out.visit(V17,ACC_PUBLIC,ARRAY,null,"java/lang/Object",null);
        MethodVisitor v=out.visitMethod(ACC_PUBLIC,m.name,m.desc,null,null);
        v.visitCode();
        Map<LabelNode,LabelNode> labels=new IdentityHashMap<>();
        for (AbstractInsnNode op:m.instructions)
            if (op instanceof LabelNode label) labels.put(label,new LabelNode());
        for (AbstractInsnNode op:m.instructions)
            if (op.getOpcode()>=0 || op instanceof LabelNode) op.clone(labels).accept(v);
        v.visitMaxs(0,0);
        v.visitEnd();
        out.visitEnd();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray()));
        } catch (NoSuchAlgorithmException missing) {
            return "";
        }
    }
}
