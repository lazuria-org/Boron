import dev.boron.Forecast;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;

/** Test-only second agent. Check every result where the real server consumes it. */
public final class FrontierAudit implements ClassFileTransformer {
    private static int sites;
    private static int calls;
    public static void premain(String args,Instrumentation instrumentation) {
        instrumentation.addTransformer(new FrontierAudit());
        Runtime.getRuntime().addShutdownHook(new Thread(() ->
            System.out.println("AUDIT sites="+sites+" calls="+calls)));
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> type,
                                      ProtectionDomain domain,byte[] bytes) {
        if (!"pk".equals(name)) return null;
        ClassWriter writer=new ClassWriter(0);
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9,writer) {
            @Override public MethodVisitor visitMethod(int access,String method,String desc,String sig,String[] ex) {
                return new MethodVisitor(api,super.visitMethod(access,method,desc,sig,ex)) {
                    @Override public void visitMethodInsn(int op,String owner,String id,String descriptor,boolean iface) {
                        if (op==Opcodes.INVOKESTATIC && owner.equals("dev/boron/Forecast") && id.equals("sample")) {
                            sites++;
                            owner="FrontierAudit";
                        }
                        super.visitMethodInsn(op,owner,id,descriptor,iface);
                    }
                };
            }
        },0);
        return writer.toByteArray();
    }

    public static double[] sample(Object noise,double[] out,double x,double y,double z,int w,int h,int d,
                                  double dx,double dy,double dz,int site) throws Throwable {
        double[] expected=((mp)noise).a(null,x,y,z,w,h,d,dx,dy,dz);
        double[] actual=Forecast.sample(noise,out,x,y,z,w,h,d,dx,dy,dz,site);
        if (actual.length!=expected.length || (out!=null && out!=actual))
            throw new AssertionError("changed shape or buffer identity");
        for (int i=0;i<actual.length;i++)
            if (Double.doubleToRawLongBits(expected[i])!=Double.doubleToRawLongBits(actual[i]))
                throw new AssertionError("sample mismatch at "+x+","+z+" site "+site+" index "+i);
        calls++;
        return actual;
    }
}
