package dev.boron;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Speculate on one adjacent height field. The game owns generation, population and publication. */
public final class Forecast {
    private Forecast() {}

    // A provider from an extension can retain mutable state. Never send it to a worker.
    private static boolean original(Class<?> type,String file,String expected) {
        try (InputStream in=type.getResourceAsStream(file)) {
            if (in==null) return false;
            MessageDigest sum=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[4096];
            for (int n;(n=in.read(buffer))!=-1;) sum.update(buffer,0,n);
            return matches(sum.digest(),expected);
        } catch (IOException | NoSuchAlgorithmException | SecurityException unavailable) {
            return false;
        }
    }

    static boolean matches(byte[] digest,String hex) {
        if (digest.length*2!=hex.length()) return false;
        for (int i=0;i<digest.length;i++) {
            int b=digest[i]&255;
            if (Character.digit(hex.charAt(i*2),16)!=(b>>4) ||
                Character.digit(hex.charAt(i*2+1),16)!=(b&15)) return false;
        }
        return true;
    }

    private static final ThreadLocal<Lane[]> LANES=ThreadLocal.withInitial(
            () -> new Lane[]{new Lane(),new Lane(),new Lane()});
    private static final ThreadPoolExecutor WORKERS=pool();

    private static ThreadPoolExecutor pool() {
        int threads=Math.min(3,Runtime.getRuntime().availableProcessors()-2);
        if (threads<1) return null;
        ThreadPoolExecutor pool=new ThreadPoolExecutor(threads,threads,5,TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(3), task -> {
                    Thread worker=new Thread(task,"Boron terrain forecast");
                    worker.setDaemon(true);
                    worker.setPriority(Thread.NORM_PRIORITY-1);
                    return worker;
                },new ThreadPoolExecutor.DiscardPolicy());
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    // Each lane belongs to a call site on the requesting thread. No world, provider,
    // player, game output buffer or mutable random source crosses the boundary.
    private static final class Lane {
        Object source;
        boolean trusted;
        MethodHandle call;
        double x,z;
        Job next;
        boolean reported;

        void bind(Object noise) throws ReflectiveOperationException {
            MethodType signature=MethodType.methodType(double[].class,double[].class,
                    double.class,double.class,double.class,int.class,int.class,int.class,
                    double.class,double.class,double.class);
            Class<?> type=noise.getClass();
            boolean mapped=type.getName().equals("net.minecraft.unmapped.C_43697299");
            call=MethodHandles.publicLookup().findVirtual(type,mapped ? "m_85988903" : "a",signature).bindTo(noise);
            // Lazuria verifies both noise resources before registering its patch.
            trusted=mapped || type.getName().equals("mp") &&
                    original(type,"/mp.class","8a9e7994f762b3162e498ad2d6187007930e0a2db415c8c7287bde3e33098d29") &&
                    original(type,"/ab.class","3d55bba5f79e01af5f0ffe35ad0eda49e7b535c01e7026ee1e1d848934924f87");
            source=noise;
            next=null;
        }
    }

    private static final class Job implements Runnable {
        final MethodHandle call;
        final double x,y,z,dx,dy,dz;
        private final double[] scratch;
        volatile double[] result;
        volatile boolean obsolete;

        Job(MethodHandle call,double[] scratch,double x,double y,double z,double dx,double dy,double dz) {
            this.call=call;
            this.scratch=scratch;
            this.x=x; this.y=y; this.z=z;
            this.dx=dx; this.dy=dy; this.dz=dz;
        }

        @Override public void run() {
            if (obsolete) return;
            try {
                result=(double[])call.invokeExact(scratch,x,y,z,5,17,5,dx,dy,dz);
            } catch (Throwable failure) {
                if (failure instanceof Error) throw (Error)failure;
                // Discard speculation. A demanded call propagates its own exception.
            }
        }

        double[] ready(double x,double y,double z,double dx,double dy,double dz) {
            obsolete=true;
            if (this.x!=x || this.y!=y || this.z!=z || this.dx!=dx || this.dy!=dy || this.dz!=dz) return null;
            return result;
        }
    }

    public static double[] sample(Object source,double[] out,double x,double y,double z,
                                  int w,int h,int d,double dx,double dy,double dz,int site) throws Throwable {
        Lane lane=LANES.get()[site];
        boolean same=lane.source==source;
        if (!same) lane.bind(source);
        boolean normal=w==5 && h==17 && d==5 && (out==null || out.length==425);
        double[] ready=lane.next==null ? null : lane.next.ready(x,y,z,dx,dy,dz);
        lane.next=null;
        double sx=x-lane.x,sz=z-lane.z;
        lane.x=x;
        lane.z=z;
        boolean hit=normal && ready!=null && ready.length==425;
        if (hit && site==0 && !lane.reported) {
            lane.reported=true;
            System.out.println("BORON_FORECAST_HIT "+source.getClass().getName());
        }
        if (hit && out!=null) System.arraycopy(ready,0,out,0,425);
        if (normal && same && WORKERS!=null && lane.trusted &&
                ((Math.abs(sx)==4 && sz==0) || (Math.abs(sz)==4 && sx==0))) {
            Job job=new Job(lane.call,hit && out!=null ? ready : null,x+sx,y,z+sz,dx,dy,dz);
            lane.next=job;
            WORKERS.execute(job);
        }
        if (hit) return out==null ? ready : out;
        return (double[])lane.call.invokeExact(out,x,y,z,w,h,d,dx,dy,dz);
    }
}
