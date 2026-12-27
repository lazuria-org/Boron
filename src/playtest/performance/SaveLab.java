import java.io.*;
import java.lang.management.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Exercise only private disposable copies. The installed mod has no native dependency. */
final class SaveLab {
    private static final int LIMIT=255*4096-5;
    private static native int encode(byte[] raw,byte[] out,int level);
    private static final ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
    private static final byte[] out=new byte[LIMIT];

    static final class Region {
        final Path path;
        final byte[][] expected=new byte[1024][];
        final iq[] tags=new iq[1024];
        Region(Path source) throws IOException {
            path=source;
            Path copy=Files.createTempFile("boron-source",".mcr");
            Files.copy(source,copy,StandardCopyOption.REPLACE_EXISTING);
            jx region=new jx(copy.toFile());
            try {
                for(int n=0;n<1024;n++) if(region.c(n%32,n/32)) {
                    try(DataInputStream in=region.a(n%32,n/32)) {
                        tags[n]=ag.a((DataInput)in);
                        if(tags[n]==null || in.read()!=-1) throw new IOException("invalid source");
                    }
                    expected[n]=raw(tags[n]);
                }
            } finally { region.b(); Files.delete(copy); }
        }
        static byte[] raw(iq tag) throws IOException {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream(92000);
            ag.a(tag,(DataOutput)new DataOutputStream(bytes));
            return bytes.toByteArray();
        }
        void verify(Path copy) throws IOException {
            jx region=new jx(copy.toFile());
            try {
                for(int n=0;n<1024;n++) {
                    if(region.c(n%32,n/32)!=(expected[n]!=null)) throw new IOException("slot changed");
                    if(expected[n]==null) continue;
                    try(DataInputStream in=region.a(n%32,n/32)) {
                        byte[] decoded=new byte[expected[n].length];
                        in.readFully(decoded);
                        if(in.read()!=-1 || !Arrays.equals(decoded,expected[n]))
                            throw new IOException("mismatched payload");
                    }
                    try(DataInputStream in=region.a(n%32,n/32)) {
                        if(ag.a((DataInput)in)==null || in.read()!=-1) throw new IOException("invalid NBT");
                    }
                }
            } finally { region.b(); }
        }
    }

    private static int compress(byte[] input,int mode) {
        if(mode<1 || mode>5) return encode(input,out,mode);
        Deflater fast=new Deflater(mode);
        try {
            fast.setInput(input);
            fast.finish();
            int bytes=fast.deflate(out);
            return fast.finished() ? bytes : -1;
        } finally { fast.end(); }
    }

    static boolean write(jx target,int slot,byte[] input,int mode) throws IOException {
        int length=compress(input,mode);
        if(length<=0) return false;
        target.a(slot%32,slot/32,out,length);
        return true;
    }

    // Exercise the same guard as the timed writer on a disposable copy.
    // A rejection before I/O says nothing about a torn file write.
    private static void rejectedWrite(Region r,byte[] overflow) throws IOException {
        Path copy=Files.createTempFile("boron-reject",".mcr");
        try {
            Files.copy(r.path,copy,StandardCopyOption.REPLACE_EXISTING);
            byte[] before=Files.readAllBytes(copy);
            jx target=new jx(copy.toFile());
            try {
                if(write(target,0,overflow,6)) throw new AssertionError("oversized stream accepted");
            } finally { target.b(); }
            if(!Arrays.equals(before,Files.readAllBytes(copy))) throw new AssertionError("region mutated");
            r.verify(copy);
        } finally { Files.delete(copy); }
    }

    private static void run(List<Region> regions,int trial,int mode) throws IOException {
        long cpu=0, size=0, count=0;
        for(Region r:regions) {
            Path copy=Files.createTempFile("boron-write",".mcr");
            Files.copy(r.path,copy,StandardCopyOption.REPLACE_EXISTING);
            try {
                jx target=new jx(copy.toFile());
                try {
                    long start=CPU.getCurrentThreadCpuTime();
                    for(int n=0;n<1024;n++) if(r.tags[n]!=null) {
                        if(mode==0) {
                            try(DataOutputStream stream=target.b(n%32,n/32)) {
                                ag.a(r.tags[n],(DataOutput)stream);
                            }
                        } else {
                            if(!write(target,n,Region.raw(r.tags[n]),mode))
                                throw new IOException("cannot commit a partial stream");
                        }
                        count++;
                    }
                    cpu+=CPU.getCurrentThreadCpuTime()-start;
                } finally { target.b(); }
                r.verify(copy);
                size+=Files.size(copy);
            } finally { Files.delete(copy); }
        }
        if(cpu<=0 || count==0) throw new AssertionError("no samples");
        System.out.printf(Locale.ROOT,"%d %d %d %.4f %d%n",trial,mode,count,24e-6*cpu/count,size);
    }

    public static void main(String[] args) throws Exception {
        System.loadLibrary("boronsave");
        if(!CPU.isCurrentThreadCpuTimeSupported()) throw new AssertionError("need thread CPU clock");
        byte[] marker=new byte[]{91};
        byte[] noise=new byte[2<<20];
        new Random(173).nextBytes(noise);
        if(encode(noise,marker,6)!=-1 || marker[0]!=91 || encode(noise,out,6)!=-1 ||
                encode(new byte[noise.length+1],out,6)!=-1 || encode(new byte[0],out,6)!=-1 ||
                encode(noise,out,0)!=-1) throw new AssertionError("rejection failed");
        List<Region> regions=new ArrayList<>();
        for(String arg:args) regions.add(new Region(Paths.get(arg)));
        for(Region region:regions) rejectedWrite(region,noise);
        RecoveryLab.check(regions);
        int[] modes={0,1,2,3,4,5,6,7};
        for(int trial=-8;trial<16;trial++) for(int k=0;k<modes.length;k++)
            run(regions,trial,modes[(k+trial+modes.length)%modes.length]);
    }
}
