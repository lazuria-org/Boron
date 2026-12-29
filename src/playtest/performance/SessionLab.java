import dev.boron.Session;
import java.io.*;
import java.lang.management.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.Arrays;

/** Local file latency experiment. The original game is unnecessary. */
public final class SessionLab {
    private static final int RUNS=101;
    private static final ThreadMXBean THREAD=ManagementFactory.getThreadMXBean();

    private static long cpu() {
        return THREAD.isCurrentThreadCpuTimeSupported() && THREAD.isThreadCpuTimeEnabled()
                ? THREAD.getCurrentThreadCpuTime() : -1;
    }

    private static int batch(File lock,long owner,int side) throws IOException {
        int hits=0;
        boolean entered=false;
        if (side==2) Session.world(false,null,lock,"java.io.File");
        try {
            for (int i=0;i<49;i++) {
                if (side!=0 && i==1) {
                    Session.provider(false,lock);
                    entered=true;
                }
                try (InputStream stream=side!=0 ? Session.open(lock) : new FileInputStream(lock);
                     DataInputStream input=new DataInputStream(stream)) {
                    if (stream instanceof ByteArrayInputStream) hits++;
                    if (input.readLong()!=owner) throw new AssertionError("stale owner");
                }
            }
        } finally {
            if (entered) Session.end();
            if (side==2) Session.end();
        }
        return hits;
    }

    public static void main(String[] args) throws IOException {
        if (args.length!=1) throw new IllegalArgumentException("Supply a private test directory");
        Path dir=Files.createTempDirectory(Paths.get(args[0]),"boron-batch-");
        Path path=dir.resolve("session.lock");
        long[][] elapsed=new long[3][RUNS];
        int[] nativeReads=new int[3];
        try {
            Session.prepare();
            for (int round=-8;round<RUNS;round++) {
                long owner=173L+round;
                Files.write(path,ByteBuffer.allocate(8).putLong(owner).array());
                for (int k=0;k<3;k++) {
                    int side=Math.floorMod(round+k,3);
                    long before=cpu(),start=System.nanoTime();
                    int hits=batch(path.toFile(),owner,side);
                    long ns=System.nanoTime()-start,cost=before<0 ? -1 : cpu()-before;
                    if (round>=0) {
                        elapsed[side][round]=ns;
                        nativeReads[side]+=hits;
                        System.out.println("BATCH "+round+" "+side+" "+ns+" "+cost+" "+hits);
                    }
                }
            }
        } finally {
            Files.deleteIfExists(path);
            Files.delete(dir);
        }
        for (int i=0;i<3;i++) {
            long[] t=elapsed[i];
            Arrays.sort(t);
            System.out.println("TIME_NS "+i+" median="+t[50]+" p99="+t[99]+" max="+t[100]);
        }
        System.out.println("NATIVE "+Arrays.toString(nativeReads));
        if (!Arrays.equals(nativeReads,new int[]{0,48*RUNS,49*RUNS}))
            throw new AssertionError("native path incomplete");
    }
}
