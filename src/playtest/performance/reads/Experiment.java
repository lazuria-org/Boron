import dev.boron.SectorInput;
import java.io.*;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Worldline Lab. Alternate packed longs with bulk arrays from synthetic zlib slots. */
public final class Experiment {
    public static void main(String[] args) throws IOException {
        boolean candidate="candidate".equals(args[0]);
        if (!candidate && !"reference".equals(args[0])) throw new IllegalArgumentException(args[0]);
        Random random=new Random(Long.parseLong(args[1]));
        byte[][] encoded=new byte[8][];
        long[][] words=new long[8][2048],actual=new long[8][2048];
        byte[][] arrays=new byte[8][32768],decoded=new byte[8][32768];
        int hash=1;
        for (int i=0;i<encoded.length;i++) {
            ByteArrayOutputStream sink=new ByteArrayOutputStream();
            for (int j=0;j<arrays[i].length;j+=31) arrays[i][j]=(byte)random.nextInt();
            try (DataOutputStream out=new DataOutputStream(new DeflaterOutputStream(sink))) {
                for (int j=0;j<words[i].length;j++) {
                    long word=j%13==0 ? random.nextLong() : j%7;
                    words[i][j]=word;
                    out.writeLong(word);
                }
                out.write(arrays[i]);
            }
            hash=31*hash+Arrays.hashCode(words[i]);
            hash=31*hash+Arrays.hashCode(arrays[i]);
            encoded[i]=sink.toByteArray();
        }
        for (int i=0;i<4096;i++) System.nanoTime();
        for (int sample=-24;sample<101;sample++) {
            long start=System.nanoTime();
            for (int i=0;i<encoded.length;i++) {
                ByteArrayInputStream bytes=new ByteArrayInputStream(encoded[i]);
                try (DataInputStream in=new DataInputStream(candidate ?
                        new SectorInput(bytes) : new InflaterInputStream(bytes))) {
                    for (int j=0;j<actual[i].length;j++) actual[i][j]=in.readLong();
                    in.readFully(decoded[i]);
                    if (in.read()!=-1) throw new IOException("trailing data");
                }
            }
            long elapsed=System.nanoTime()-start;
            if (!Arrays.deepEquals(words,actual) || !Arrays.deepEquals(arrays,decoded))
                throw new AssertionError("decoded bytes at "+sample);
            if (sample>=0) System.out.println(sample+"\t"+elapsed+"\t"+(hash&0xffffffffL));
        }
    }
}
