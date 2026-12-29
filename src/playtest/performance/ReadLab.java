import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.channels.*;
import java.util.*;

final class ReadLab {
    private static final int CHECKS=49;

    // Keep the timer probes separate from the four uninstrumented comparisons.
    // A save can spend most of its time opening the file before reading any bytes.
    private static void session(Path path) throws IOException {
        File lock=path.toFile();
        long[] batches=new long[101];
        for(int sample=-8;sample<batches.length;sample++) {
            long expected=0x197351076a1b51d4L+sample;
            Files.write(path,ByteBuffer.allocate(8).putLong(expected).array());
            long opening=0,reading=0,closing=0,slowest=0;
            for(int i=0;i<CHECKS;i++) {
                long start=System.nanoTime(),opened,read,owner;
                try(DataInputStream in=new DataInputStream(new FileInputStream(lock))) {
                    opened=System.nanoTime();
                    owner=in.readLong();
                    read=System.nanoTime();
                }
                long end=System.nanoTime();
                if(owner!=expected)throw new AssertionError("different generation");
                opening+=opened-start;
                reading+=read-opened;
                closing+=end-read;
                slowest=Math.max(slowest,end-start);
            }
            if(sample>=0) {
                batches[sample]=opening+reading+closing;
                System.out.println("SESSION "+sample+" "+opening+" "+reading+" "+closing+" "+slowest);
            }
        }
        Arrays.sort(batches);
        System.out.println("SESSION_NS median="+batches[50]+" p99="+batches[99]+" max="+batches[100]);
    }

    static long read(Path p,int which) throws IOException {
        if(which==2)try(RandomAccessFile file=new RandomAccessFile(p.toFile(),"r")){
            return file.readLong();
        }
        if(which==3)try(FileChannel file=FileChannel.open(p,StandardOpenOption.READ)) {
            ByteBuffer buffer=ByteBuffer.allocate(8);
            while(buffer.hasRemaining()) if(file.read(buffer)<0)throw new EOFException();
            return buffer.getLong(0);
        }
        try (DataInputStream in=new DataInputStream(which==0?new FileInputStream(p.toFile()):Files.newInputStream(p))) {
            return in.readLong();
        }
    }

    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("boron-session"), p=root.resolve("session.lock");
        long[] totals=new long[4];
        try {
            for(int i=-3;i<12;i++) {
                long expect=0x197351076a1b51d4L+i;
                Path fresh=Files.createTempFile(root,"incoming",".tmp");
                Files.write(fresh,ByteBuffer.allocate(8).putLong(expect).array());
                Files.move(fresh,p,StandardCopyOption.REPLACE_EXISTING);
                for(int j=0;j<4;j++) {
                    int mode=(i+j+4)&3;
                    long t=System.nanoTime();
                    for(int n=0;n<CHECKS;n++) if(read(p,mode)!=expect)throw new AssertionError("different generation");
                    long cost=System.nanoTime()-t;
                    if(i>=0) {
                        System.out.println("READ "+i+" "+mode+" "+cost);
                        totals[mode]+=cost;
                    }
                }
            }
            for(int bytes=0;bytes<8;bytes++){
                Files.write(p,new byte[bytes]);
                for(int mode=0;mode<4;mode++) {
                    try {read(p,mode);throw new AssertionError("accepted short input");}
                    catch(EOFException expected) { }
                }
            }
            Files.delete(p);
            for(int mode=0;mode<4;mode++) {
                try {read(p,mode);throw new AssertionError("accepted missing file");}
                catch(IOException expected) { }
            }
            session(p);
            System.out.println("TOTAL "+Arrays.toString(totals));
        } finally {Files.deleteIfExists(p);Files.delete(root);}
    }
}
