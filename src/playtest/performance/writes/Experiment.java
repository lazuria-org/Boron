import dev.boron.RegionWrites;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

/** Worldline Lab. Isolate the native writes for 24 existing one-sector slots. */
public final class Experiment {
    public static void main(String[] args) throws Exception {
        boolean bulk="candidate".equals(args[0]);
        if (!bulk && !"reference".equals(args[0])) throw new IllegalArgumentException(args[0]);
        // Compile the timer before either arm. On Java 8 two extra clock
        // reads shifted a multi-millisecond outlier one whole batch earlier.
        for (int i=0;i<4096;i++) System.nanoTime();
        Random random=new Random(Long.parseLong(args[1]));
        byte[] image=new byte[26*4096];
        random.nextBytes(image);
        ByteBuffer expected=ByteBuffer.wrap(image);
        byte[] actual=new byte[image.length];
        byte[][] data=new byte[24][];
        for (int i=0;i<data.length;i++) {
            data[i]=new byte[1536+random.nextInt(2555)];
            random.nextBytes(data[i]);
        }
        Path path=Files.createTempFile("boron-writes",".tmp");
        try (RandomAccessFile file=new RandomAccessFile(path.toFile(),"rw")) {
            file.write(image);
            for (int sample=-24;sample<101;sample++) {
                for (int i=0;i<data.length;i++) {
                    byte[] row=data[i];
                    row[0]=(byte)sample;
                    expected.position((i+2)*4096);
                    expected.putInt(row.length+1).put((byte)2).put(row);
                    expected.putInt(4096+i*4,sample);
                }
                long start=System.nanoTime();
                for (int i=0;i<data.length;i++) {
                    byte[] row=data[i];
                    file.seek((i+2)*4096);
                    if (bulk) RegionWrites.record(file,row,row.length);
                    else {
                        file.writeInt(row.length+1);
                        file.writeByte(2);
                        file.write(row,0,row.length);
                    }
                    file.seek(4096+i*4);
                    if (bulk) RegionWrites.index(file,sample);
                    else file.writeInt(sample);
                }
                long elapsed=System.nanoTime()-start;
                file.seek(0);
                file.readFully(actual);
                if (file.read()!=-1 || !Arrays.equals(actual,image))
                    throw new AssertionError("file mismatch at "+sample);
                if (sample>=0) System.out.println(sample+"\t"+elapsed+"\t"+(Arrays.hashCode(actual)&0xffffffffL));
            }
        } finally {
            Files.delete(path);
        }
    }
}
