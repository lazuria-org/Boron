import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;

/** Playtest observer for the private dedicated-server JVM. Both arms have the same counters. */
public final class ExpeditionMeter implements ClassFileTransformer {
    static int chunks,hits;
    static final long[] positions=new long[16384];
    static boolean active;

    public static void premain(String args,Instrumentation instrumentation) {
        instrumentation.addTransformer(new ExpeditionMeter());
    }

    public static void generated(int x,int z) {
        if (!active) return;
        positions[chunks++]=((long)x<<32)^(z&0xffffffffL);
    }

    public static void ready(double[] values) {
        if (active && values!=null) hits++;
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> type,ProtectionDomain domain,byte[] input) {
        boolean game="pk".equals(name);
        if (!game && !"dev/boron/Forecast$Job".equals(name)) return null;
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9,writer) {
            @Override public MethodVisitor visitMethod(int access,String id,String desc,String sig,String[] errors) {
                MethodVisitor target=super.visitMethod(access,id,desc,sig,errors);
                boolean matches=game ? id.equals("b") && desc.equals("(II)Lhi;")
                                     : id.equals("ready") && desc.equals("(DDDDDD)[D");
                if (!matches) return target;
                return new MethodVisitor(api,target) {
                    @Override public void visitInsn(int opcode) {
                        if (opcode==Opcodes.ARETURN) {
                            if (game) {
                                visitVarInsn(Opcodes.ILOAD,1);
                                visitVarInsn(Opcodes.ILOAD,2);
                                visitMethodInsn(Opcodes.INVOKESTATIC,"ExpeditionMeter","generated","(II)V",false);
                            } else {
                                visitInsn(Opcodes.DUP);
                                visitMethodInsn(Opcodes.INVOKESTATIC,"ExpeditionMeter","ready","([D)V",false);
                            }
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        },0);
        System.out.println("EXPEDITION meter "+name);
        return writer.toByteArray();
    }
}
