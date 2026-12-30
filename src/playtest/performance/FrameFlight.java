import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.time.Duration;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import org.objectweb.asm.*;

/** Java 21 Playtest only. Observe the private driver, never transform a game class. */
public final class FrameFlight implements ClassFileTransformer {
    private static final ThreadMXBean CLOCK=ManagementFactory.getThreadMXBean();
    private static final long LIMIT=100_000_000L;
    private static final class Capture {
        static final Recording FLIGHT=record();
    }

    // A mod loader can define its own copy of the hook. Start the recording
    // in the class loader that actually receives the movement callbacks.
    private static Recording record() {
        try {
            Recording flight=new Recording(Configuration.getConfiguration("profile"));
            flight.setMaxAge(Duration.ofSeconds(60));
            flight.setMaxSize(64L<<20);
            flight.start();
            System.out.println("PLAYTEST_STALL recording movement");
            return flight;
        } catch (IOException | java.text.ParseException error) {
            throw new ExceptionInInitializerError(error);
        }
    }
    private static final long[] elapsed=new long[960],cpu=new long[960],utc=new long[960];
    private static long start,charged;
    private static int lap;
    private static boolean save;

    public static void premain(String args,Instrumentation instrumentation) {
        instrumentation.addTransformer(new FrameFlight());
    }

    private static long charge() {
        return CLOCK.isCurrentThreadCpuTimeSupported() && CLOCK.isThreadCpuTimeEnabled()
                ? CLOCK.getCurrentThreadCpuTime() : -1;
    }

    public static void begin() {
        if (Capture.FLIGHT==null) throw new AssertionError("missing recording");
        charged=charge();
        start=System.nanoTime();
    }

    public static void finish(int index,int length) {
        long duration=System.nanoTime()-start;
        if (length!=960) return;
        elapsed[index]=duration;
        long end=charge();
        cpu[index]=charged<0 || end<charged ? -1 : end-charged;
        utc[index]=System.currentTimeMillis();
        save|=duration>=LIMIT;
    }

    /** Snapshot between laps. The fixture can halt the JVM without a shutdown hook. */
    public static void flush() throws IOException {
        int number=++lap;
        if (!save) return;
        Path dir=Files.createTempDirectory(Path.of("."),"slow-lap-"+number+"-");
        Capture.FLIGHT.dump(dir.resolve("flight.jfr"));
        StringBuilder rows=new StringBuilder("frame\tend_utc_ms\tmove_ns\tthread_cpu_ns\n");
        for (int i=0;i<960;i++) {
            rows.append(i).append('\t').append(utc[i]).append('\t').append(elapsed[i])
                    .append('\t').append(cpu[i]).append('\n');
        }
        Files.writeString(dir.resolve("movement.tsv"),rows);
        System.out.println("PLAYTEST_STALL lap="+number+" directory="+dir);
        save=false;
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> type,ProtectionDomain domain,byte[] bytes) {
        if (!"AeroClient".equals(name)) return null;
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        int[] matched={0,0};
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9,writer) {
            @Override public MethodVisitor visitMethod(int access,String method,String desc,String sig,String[] errors) {
                MethodVisitor target=super.visitMethod(access,method,desc,sig,errors);
                boolean move=method.equals("move") && desc.equals("(II)V");
                boolean scene=method.equals("runScene") && desc.equals("(LAeroClient$Machines;II)V");
                if ((!scene && !move) || (access&Opcodes.ACC_STATIC)!=0) return target;
                matched[move ? 0 : 1]++;
                return new MethodVisitor(api,target) {
                    @Override public void visitCode() {
                        super.visitCode();
                        if (move) visitMethodInsn(Opcodes.INVOKESTATIC,"FrameFlight","begin","()V",false);
                    }
                    @Override public void visitInsn(int op) {
                        if (op==Opcodes.RETURN) {
                            if (move) {
                                visitVarInsn(Opcodes.ILOAD,1);
                                visitVarInsn(Opcodes.ILOAD,2);
                                visitMethodInsn(Opcodes.INVOKESTATIC,"FrameFlight","finish","(II)V",false);
                            } else visitMethodInsn(Opcodes.INVOKESTATIC,"FrameFlight","flush","()V",false);
                        }
                        super.visitInsn(op);
                    }
                };
            }
        },0);
        if (matched[0]!=1 || matched[1]!=1) throw new AssertionError("unsupported scene driver");
        System.out.println("PLAYTEST_STALL watching movement");
        return writer.toByteArray();
    }
}
