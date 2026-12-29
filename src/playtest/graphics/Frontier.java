import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Test-only census of calls into the original overworld generator in the Lazuria replay. */
public final class Frontier implements ClassFileTransformer, Opcodes {
    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new Frontier());
    }

    private static final String GENERATOR="net/minecraft/unmapped/C_49004282";
    private static final String PROVIDER="Lnet/minecraft/unmapped/C_44627882;";
    private static final String CLIENT="net/minecraft/client/Minecraft";
    private static final int[] x=new int[4096], z=new int[4096], phase=new int[4096];
    private static int total, start, tick;
    private static volatile Thread owner;
    private static final StringBuilder log=new StringBuilder();

    public static void observe(int a,int b,int type) {
        if (owner!=Thread.currentThread()) return;
        if (total==x.length) throw new AssertionError("Unbounded generation");
        x[total]=a;
        z[total]=b;
        phase[total++]=type;
    }

    public static void begin() {
        if (owner!=null) throw new AssertionError("Nested route tick");
        owner=Thread.currentThread();
        start=total;
    }

    public static void end() {
        if (owner!=Thread.currentThread()) throw new AssertionError("Unexpected tick owner");
        owner=null;
        if (start!=total) {
            log.append("FRONTIER_TICK ").append(tick);
            for (int i=start;i<total;i++)
                log.append(phase[i]==0?" G":" P").append(x[i]).append('/').append(z[i]);
            log.append('\n');
        }
        tick++;
    }

    public static void finish() {
        if (tick!=60 || owner!=null) throw new AssertionError("Incomplete trip");
        // Knot loads its own Frontier. Check for the marker on its actual generator class.
        try {
            Class.forName(GENERATOR.replace('/','.'),false,Frontier.class.getClassLoader())
                    .getDeclaredMethod("boron$frontier");
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError("Generator was not instrumented",missing);
        }
        System.out.print(log);
        System.out.println("FRONTIER_COMPLETE ticks="+tick+" calls="+total);
    }

    private static MethodInsnNode call(String name,String desc) {
        return new MethodInsnNode(INVOKESTATIC,"Frontier",name,desc,false);
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> type,
            ProtectionDomain domain,byte[] source) {
        boolean generator=GENERATOR.equals(name);
        if (!generator && !"StreamTrial".equals(name)) return null;
        ClassNode cls=new ClassNode();
        new ClassReader(source).accept(cls,0);
        int hooks=0;
        for (MethodNode m:cls.methods) {
            if (generator) {
                boolean terrain=m.name.equals("m_63148559") &&
                        m.desc.equals("(II)Lnet/minecraft/unmapped/C_14917579;");
                boolean decoration=m.name.equals("m_31974134") && m.desc.equals("("+PROVIDER+"II)V");
                if (!terrain && !decoration) continue;
                int slot=terrain?1:2;
                InsnList in=new InsnList();
                in.add(new VarInsnNode(ILOAD,slot));
                in.add(new VarInsnNode(ILOAD,slot+1));
                in.add(new InsnNode(terrain?ICONST_0:ICONST_1));
                in.add(call("observe","(III)V"));
                m.instructions.insert(in);
                m.maxStack+=3;
                hooks++;
            } else if ("run".equals(m.name) && "()V".equals(m.desc)) {
                for (AbstractInsnNode n:m.instructions.toArray()) {
                    if (n.getOpcode()==RETURN) {
                        m.instructions.insertBefore(n,call("finish","()V"));
                        hooks++;
                    } else if (n instanceof MethodInsnNode) {
                        MethodInsnNode fn=(MethodInsnNode)n;
                        if ((fn.owner.equals("RouteClient") || fn.owner.equals(CLIENT)) &&
                                fn.desc.equals("()V") && fn.name.equals("m_67975642")) {
                            m.instructions.insertBefore(n,call("begin","()V"));
                            m.instructions.insert(n,call("end","()V"));
                            hooks++;
                        }
                    }
                }
            }
        }
        if (hooks!=2) {
            System.err.println("Missing frontier hook on "+name+" count="+hooks);
            return null;
        }
        if (generator) {
            MethodNode marker=new MethodNode(ACC_STATIC|ACC_PRIVATE|ACC_SYNTHETIC,"boron$frontier","()V",null,null);
            marker.instructions.add(new InsnNode(RETURN));
            cls.methods.add(marker);
        }
        ClassWriter writer=new ClassWriter(0);
        cls.accept(writer);
        System.out.println("FRONTIER_TARGET "+name);
        return writer.toByteArray();
    }
}
