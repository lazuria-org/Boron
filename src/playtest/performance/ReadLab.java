import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.channels.*;
import java.util.*;

final class ReadLab {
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
                    for(int n=0;n<49;n++) if(read(p,mode)!=expect)throw new AssertionError("different generation");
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
            System.out.println("TOTAL "+Arrays.toString(totals));
        } finally {Files.deleteIfExists(p);Files.delete(root);}
    }
}
