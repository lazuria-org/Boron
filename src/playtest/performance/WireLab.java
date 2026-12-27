import java.io.*;
import java.lang.management.*;
import java.util.*;
import java.net.*;
import java.util.concurrent.*;
import net.minecraft.network.packet.*;

/** Count calls below the serializer using an in-memory sink and an original client decoder. */
final class WireLab {
    static final class Sink extends OutputStream {
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream(1<<17);
        long calls;
        @Override public void write(int b) { bytes.write(b); calls++; }
        @Override public void write(byte[] b,int start,int size) {bytes.write(b,start,size); calls++;}
    }
    static final BlockUpdatePacket[] packets=new BlockUpdatePacket[8192];
    static final ThreadMXBean cpu=ManagementFactory.getThreadMXBean();

    static byte[] run(int pass,int mode) throws Exception {
        Sink sink=new Sink();
        DataOutputStream target=new DataOutputStream(mode==0 ? sink : new BufferedOutputStream(sink,8192));
        long t=cpu.getCurrentThreadCpuTime();
        for(int n=0;n<packets.length;n++) {
            Packet.serialize(packets[n],target);
            if (mode==1 || (n&63)==63) target.flush();
        }
        target.flush();
        long elapsed=cpu.getCurrentThreadCpuTime()-t;
        byte[] bytes=sink.bytes.toByteArray();
        if(pass>=0)System.out.println(pass+" "+mode+" "+bytes.length+" "+sink.calls+" "+elapsed);
        return bytes;
    }
    // Both sockets belong to this process. No game server or player is involved.
    private static void loopback(byte[] expected,int pass,int mode) throws Exception {
        InetAddress host=InetAddress.getLoopbackAddress();
        try (ServerSocket listener=new ServerSocket(0,1,host);
             Socket client=new Socket(host,listener.getLocalPort());
             Socket peer=listener.accept()) {
            peer.setSoTimeout(10000);
            FutureTask<byte[]> read=new FutureTask<>(()->{
                byte[] data=new byte[expected.length];
                DataInputStream receiver=new DataInputStream(peer.getInputStream());
                receiver.readFully(data);
                if(receiver.read()!=-1) throw new AssertionError("trailing bytes");
                return data;
            });
            Thread t=new Thread(read,"Boron local packet receiver");
            t.setDaemon(true);
            t.start();
            OutputStream stream=client.getOutputStream();
            DataOutputStream output=new DataOutputStream(mode==0 ? stream : new BufferedOutputStream(stream));
            long start=System.nanoTime();
            for(int i=0;i<packets.length;i++) {
                Packet.serialize(packets[i],output);
                if(mode==1 || (i&63)==63)output.flush();
            }
            output.flush();
            client.shutdownOutput();
            byte[] received=read.get(15,TimeUnit.SECONDS);
            long end=System.nanoTime();
            if(!Arrays.equals(expected,received))throw new AssertionError("loopback bytes changed");
            if(pass>=0)System.out.println("LOCAL "+pass+" "+mode+" "+(end-start));
        }
    }
    // Observe the actual client's stream to see whether another buffering
    // layer could help. Only this local listener receives generated packets.
    static final class CountSocket extends Socket {
        volatile long writes, flushes;
        CountSocket(InetAddress address,int port) throws IOException { super(address,port); }
        @Override public OutputStream getOutputStream() throws IOException {
            return new FilterOutputStream(super.getOutputStream()) {
                @Override public void write(int b) throws IOException { writes++;out.write(b); }
                @Override public void write(byte[] b,int start,int len) throws IOException {
                    writes++;
                    out.write(b,start,len);
                }
                @Override public void flush() throws IOException { flushes++;out.flush(); }
            };
        }
    }

    static void game(byte[] reference) throws Exception {
        InetAddress host=InetAddress.getLoopbackAddress();
        try (ServerSocket listener=new ServerSocket(0,1,host);
             CountSocket socket=new CountSocket(host,listener.getLocalPort());
             Socket peer=listener.accept()) {
            peer.setSoTimeout(12000);
            net.minecraft.network.Connection connection=new net.minecraft.network.Connection(socket,"Lab",
                    new net.minecraft.network.PacketHandler() {
                        @Override public boolean isServer() {return true;}
                    });
            try {
                for(int i=0;i<1024;i++)connection.send(packets[i]);
                connection.interrupt();
                byte[] expected=Arrays.copyOf(reference,reference.length/8);
                byte[] actual=new byte[expected.length];
                new DataInputStream(peer.getInputStream()).readFully(actual);
                if (!Arrays.equals(expected,actual))throw new AssertionError("game changed bytes");
                System.out.println("CONNECTION packets=1024 writes="+socket.writes+" flushes="+socket.flushes);
            } finally { connection.close("lab complete"); }
        }
    }
    public static void main(String[] args) throws Exception {
        Random rng=new Random(173);
        for(int i=0;i<packets.length;i++) {
            BlockUpdatePacket p=packets[i]=new BlockUpdatePacket();
            p.x=rng.nextInt(4096)-2048;p.z=rng.nextInt(4096)-2048;
            p.y=rng.nextInt(128);p.block=rng.nextInt(95)+1;p.metadata=i&15;
        }
        byte[] control=run(-1,0);
        game(control);
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(control));
        for(BlockUpdatePacket p:packets) {
            BlockUpdatePacket q=(BlockUpdatePacket)Packet.deserialize(in,false);
            if(p.x!=q.x || p.y!=q.y || p.z!=q.z || p.block!=q.block || p.metadata!=q.metadata)
                throw new AssertionError("decoded packet changed");
        }
        if(in.read()!=-1) throw new AssertionError("extra packet data");
        for(int pass=-9;pass<24;pass++)for(int k=0;k<3;k++)
            if(!Arrays.equals(control,run(pass,(k+pass+9)%3)))throw new AssertionError("wire bytes changed");
        for(int pass=-3;pass<9;pass++)for(int k=0;k<3;k++)loopback(control,pass,(k+pass+3)%3);
    }
}
