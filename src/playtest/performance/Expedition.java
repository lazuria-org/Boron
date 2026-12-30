import java.io.*;
import java.lang.reflect.Method;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.server.MinecraftServer;

/** Scripted loopback travellers. All generation, network handling and ticks belong to the Beta server. */
public final class Expedition {
    static final int PORT=29821;
    static final long PERIOD=50_000_000L;
    private static final int HEIGHT=119;
    private static final int[] X={1,-1,0,0},Z={0,0,1,-1};
    private static final int START=640;
    private static final MinecraftServer server=new MinecraftServer();
    private static final Method tick=method("h");
    private static final ThreadMXBean thread=ManagementFactory.getThreadMXBean();
    private static final GarbageCollectorMXBean[] collectors=
            ManagementFactory.getGarbageCollectorMXBeans().toArray(new GarbageCollectorMXBean[0]);
    private static boolean shared;
    private static long deadline;

    private static long gcMillis() {
        long total=0;
        for(GarbageCollectorMXBean gc:collectors) {
            long millis=gc.getCollectionTime();
            if(millis<0) throw new IllegalStateException("GC timing unavailable");
            total+=millis;
        }
        return total;
    }
    private static long cpu() {
        return thread.getCurrentThreadCpuTime();
    }
    private static long delivery;

    private static Method method(String name) {
        try {
            Method m=MinecraftServer.class.getDeclaredMethod(name);
            m.setAccessible(true);
            return m;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static long step() throws Exception {
        long now=System.nanoTime();
        long gate=Math.max(delivery,deadline);
        if (gate>now) LockSupport.parkNanos(gate-now);
        long start=System.nanoTime();
        deadline=Math.max(deadline,start-PERIOD*3)+PERIOD;
        tick.invoke(server);
        return System.nanoTime()-start;
    }

    private static final class Guest extends Thread {
        final String name;
        final int direction;
        final Socket socket;
        final DataOutputStream out;
        volatile int corrections,packets;
        volatile Throwable error;

        Guest(int i) throws IOException {
            name="Scout"+i;
            direction=i;
            socket=new Socket("127.0.0.1",PORT);
            socket.setTcpNoDelay(true);
            out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(),256));
            setDaemon(true);
            start();
        }

        private void namePacket(int kind) throws IOException {
            out.writeByte(kind);
            if (kind==1) out.writeInt(14);
            out.writeShort(name.length());
            out.writeChars(name);
            if (kind==1) {
                out.writeLong(0L);
                out.writeByte(0);
            }
            out.flush();
        }

        synchronized void keepAlive() throws IOException {
            out.writeByte(0);
            out.flush();
        }

        synchronized void move(double x,double feet,double eye,double z) throws IOException {
            out.writeByte(13);
            out.writeDouble(x);
            out.writeDouble(feet);
            out.writeDouble(eye);
            out.writeDouble(z);
            out.writeFloat(0);
            out.writeFloat(0);
            out.writeBoolean(false);
            out.flush();
        }

        @Override public void run() {
            try {
                DataInputStream input=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                namePacket(2);
                while (!socket.isClosed()) {
                    gt packet=gt.a(input,false);
                    if (packet==null) throw new EOFException(name);
                    int kind=packet.b();
                    if (kind==2) namePacket(1);
                    if (kind==51) packets++;
                    if (kind==13 || kind==255) {
                        ByteArrayOutputStream buf=new ByteArrayOutputStream();
                        packet.a(new DataOutputStream(buf));
                        DataInputStream data=new DataInputStream(new ByteArrayInputStream(buf.toByteArray()));
                        if (kind==255) throw new IOException(gt.a(data,256));
                        double px=data.readDouble(),eye=data.readDouble();
                        data.readDouble();
                        double pz=data.readDouble();
                        move(px,eye-1.62F,eye,pz);
                        corrections++;
                    }
                }
            } catch (Throwable failure) {
                error=failure;
            }
        }

        // The group stays in one chunk column. Each guest has a separate air lane.
        double height() {
            if(shared) return 112+(direction/10)*2.5;
            // One of the distant strips intersects solid terrain at Y 119.
            return direction>=8 ? 130 : HEIGHT;
        }
        double x(int distance) {
            if(shared) return START+.5+distance;
            if(direction>=8) return START+.5+distance+direction%16;
            return .5+X[direction%4]*(START+distance)+(direction>=6 ? 320 : 0);
        }
        double z(int distance) {
            if(shared) return .5+(direction%10)*1.5;
            // Distant parallel lanes begin beyond all eight cardinal paths.
            if(direction>=8) return .5+1280+(direction-8)*320;
            return .5+Z[direction%4]*(START+distance)+(direction==4 || direction==5 ? 320 : 0);
        }
        dl player() {
            if(error!=null) throw new IllegalStateException(name,error);
            return server.f.i(name);
        }
        boolean reached(int distance) {
            dl p=player();
            return p!=null && Math.abs(p.aP-x(distance))<.01 && Math.abs(p.aR-z(distance))<.01
                    && Math.abs(p.aQ-height())<.01;
        }
        void forward(int distance) throws IOException {
            move(x(distance),height(),height()+1.62F,z(distance));
        }
    }

    private static void trial(int n,int length,long argsSeed) throws Exception {
        if(server.e[0].l()!=argsSeed) throw new AssertionError("unexpected seed "+server.e[0].l());
        Guest[] party=new Guest[n];
        deadline=System.nanoTime();
        for(int i=0;i<n;i++) {
            party[i]=new Guest(i);
            if(i%5==4) step();
        }
        for(int age=0;;age++) {
            if(age==300) throw new AssertionError("missing guests");
            step();
            boolean joined=true;
            for(Guest g:party) if(g.player()==null || g.corrections==0) joined=false;
            if(joined) break;
        }
        // Let the original provider drain each initial view. Only travel is concurrent.
        int staged=0;
        for(Guest g:party) {
            // Loading fifty separate starting views can outlast the socket read timeout.
            if(n>=50) for(Guest peer:party) peer.keepAlive();
            g.player().a.a(g.x(0),g.height(),g.z(0),0,0);
            for(int k=0;k<(n>=50 ? 6 : 12);k++) {
                step();
                if(g.corrections>=2) g.forward(0);
                while(server.e[0].f()) { /* drain setup lighting */ }
            }
            if(++staged%5==0) System.out.println("EXPEDITION staged "+staged);
        }
        for(int age=0;age<80;age++) {
            step();
            for(Guest g:party) {
                if(g.corrections>=2) g.forward(0);
                if(age>40 && (g.corrections<2 || !g.reached(0))) throw new AssertionError("start "+g.name+" "+g.player().aQ);
            }
        }
        int[] before=new int[n],adjust=new int[n];
        for(int i=0;i<n;i++) {
            before[i]=party[i].packets;
            adjust[i]=party[i].corrections;
        }
        long[] costs=new long[length];
        int[] loads=new int[length];
        long[] gc=new long[length],cpuNs=new long[length],heap=new long[length],ends=new long[length];
        if(!thread.isCurrentThreadCpuTimeSupported() || !thread.isThreadCpuTimeEnabled())
            throw new IllegalStateException("thread timing unavailable");
        System.out.println("OBSERVE lanes="+(shared ? 1 : n)+" gc="+collectors[0].getName()+
                " processors="+Runtime.getRuntime().availableProcessors());
        int misses=0;
        System.out.println("EXPEDITION ready "+n+" "+length+" seed="+argsSeed);
        ExpeditionMeter.active=true;
        deadline=System.nanoTime()+PERIOD;
        long start=System.nanoTime();
        for(int i=0;i<length;i++) {
            for(Guest g:party) g.forward(i+1);
            // Reserve a short handoff even on a catch-up tick. The reader is a real socket thread.
            delivery=System.nanoTime()+5_000_000L;
            int last=ExpeditionMeter.chunks;
            long oldGc=gcMillis(),oldCpu=cpu();
            costs[i]=step();
            cpuNs[i]=cpu()-oldCpu;
            gc[i]=gcMillis()-oldGc;
            heap[i]=Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();
            ends[i]=System.currentTimeMillis();
            loads[i]=ExpeditionMeter.chunks-last;
            if(costs[i]>=PERIOD) misses++;
            for(Guest g:party) if(!g.reached(i+1))
                throw new AssertionError("route "+g.name+" tick "+i+" position "+g.player().aP+"/"+g.player().aQ+"/"+g.player().aR);
        }
        long elapsed=System.nanoTime()-start;
        ExpeditionMeter.active=false;
        for(int i=0;i<n;i++) {
            Guest g=party[i];
            System.out.println("GUEST "+g.name+" packets="+(g.packets-before[i])+" corrections="+(g.corrections-adjust[i]));
            if(!g.reached(length) || g.packets<=before[i] || g.corrections!=adjust[i])
                throw new AssertionError("incomplete trip "+g.name);
        }
        for(int i=0;i<length;i++) System.out.println("STEP "+i+" "+costs[i]+" "+loads[i]);
        for(int i=0;i<length;i++)
            System.out.println("SAMPLE "+i+" "+gc[i]+" "+cpuNs[i]+" "+heap[i]+" "+ends[i]);
        Arrays.sort(costs);
        Arrays.sort(ExpeditionMeter.positions,0,ExpeditionMeter.chunks);
        for(int i=0;i<ExpeditionMeter.chunks;i++) {
            if(i>0 && ExpeditionMeter.positions[i]==ExpeditionMeter.positions[i-1])
                throw new AssertionError("duplicate terrain");
            System.out.println("CHUNK "+Long.toHexString(ExpeditionMeter.positions[i]));
        }
        System.out.println("ROUTE "+n+" "+length+" "+ExpeditionMeter.chunks);
        System.out.println("TIME elapsed="+elapsed+" p50="+costs[length/2-1]+" p95="+costs[(length*95-1)/100]+
                " p99="+costs[(length*99-1)/100]+" max="+costs[length-1]+" over="+misses+" hits="+ExpeditionMeter.hits);
        if(ExpeditionMeter.chunks!=(shared ? 1 : n)*13*(length/16)) throw new AssertionError("unexpected terrain count");
        // Save with the guests still connected. The private JVM owns the sockets.
    }

    public static void main(String[] args) {
        try {
            shared=args.length>3 && args[3].equals("shared");
            if(!Boolean.TRUE.equals(method("c").invoke(server))) throw new AssertionError("server startup");
            trial(Integer.parseInt(args[0]),Integer.parseInt(args[1]),Long.parseLong(args[2]));
            method("g").invoke(server);
            System.out.println("EXPEDITION saved");
            System.exit(0);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }
}
