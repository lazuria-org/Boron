import dev.boron.RegionReads;
import dev.boron.SectorInput;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;

/** Open 167 one-sector zlib records from a shuffled, pre-existing region. */
public final class Experiment {
    private static final int SLOTS=167;

    private static DataInputStream previous(RandomAccessFile file) throws IOException {
        int n=file.readInt();
        if (n<2 || n>4092 || file.readByte()!=2) throw new IOException("record header");
        byte[] data=new byte[n-1];
        if (file.read(data)!=data.length) throw new EOFException();
        return new DataInputStream(new SectorInput(new ByteArrayInputStream(data)));
    }

    private static void run(RandomAccessFile file,boolean candidate,Random random) throws IOException {
        byte[][] raw=new byte[SLOTS][];
        List<Integer> order=new ArrayList<>();
        file.setLength((SLOTS+2)*4096L);
        for (int i=0;i<SLOTS;i++) {
            order.add(i);
            raw[i]=new byte[1024+random.nextInt(3000)];
            random.nextBytes(raw[i]);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try (DeflaterOutputStream zip=new DeflaterOutputStream(bytes)) {
                zip.write(raw[i]);
            }
            if (bytes.size()>4091) throw new IOException("oversized fixture");
            file.seek((i+2)*4096L);
            file.writeInt(bytes.size()+1);
            file.writeByte(2);
            file.write(bytes.toByteArray());
        }
        DataInputStream[] streams=new DataInputStream[SLOTS];
        byte[] buffer=new byte[4096];
        for (int i=0;i<4096;i++) System.nanoTime();
        for (int sample=-24;sample<101;sample++) {
            Collections.shuffle(order,random);
            long start=System.nanoTime();
            for (int k=0;k<SLOTS;k++) {
                int i=order.get(k);
                file.seek((i+2)*4096L);
                streams[i]=candidate ? RegionReads.single(file,i+2,1) : previous(file);
            }
            long elapsed=System.nanoTime()-start;
            int hash=1;
            for (int i=0;i<SLOTS;i++) {
                try (DataInputStream in=streams[i]) {
                    if (in==null) throw new AssertionError("unexpected fallback");
                    in.readFully(buffer,0,raw[i].length);
                    if (in.read()!=-1) throw new AssertionError("long record");
                    for (int j=0;j<raw[i].length;j++) {
                        if (buffer[j]!=raw[i][j]) throw new AssertionError("wrong data");
                        hash=31*hash+buffer[j];
                    }
                }
            }
            if (sample>=0) System.out.println(sample+"\t"+elapsed+"\t"+(hash&0xffffffffL));
        }
    }

    public static void main(String[] args) throws IOException {
        boolean candidate="candidate".equals(args[0]);
        if (!candidate && !"reference".equals(args[0])) throw new IllegalArgumentException(args[0]);
        Path path=Files.createTempFile("boron-sectors-",".tmp");
        try (RandomAccessFile file=new RandomAccessFile(path.toFile(),"rw")) {
            run(file,candidate,new Random(Long.parseLong(args[1])));
        } finally {
            Files.deleteIfExists(path);
        }
    }
}
