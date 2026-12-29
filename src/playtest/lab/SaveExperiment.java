import dev.boron.SectorStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

/** Twenty-four independent region payloads. No block objects or disk in the timing. */
final class SaveExperiment {
    private static final int SLOTS = 24;

    private static byte[][] payloads(long seed) {
        Random random = new Random(seed);
        byte[][] data = new byte[SLOTS][];
        for (int i=0;i<SLOTS;i++) {
            // Short sections with repeated palettes, raw arrays and a dense outlier.
            byte[] row = new byte[i<18 ? 43008+random.nextInt(10240) : 82000];
            byte[] palette = new byte[64];
            random.nextBytes(palette);
            for (int offset=0;offset<row.length;offset+=512) {
                int width = Math.min(row.length-offset, 24 + random.nextInt(48));
                for (int j=0;j<width;j++) row[offset+j]=palette[j%palette.length];
            }
            int edits=i==SLOTS-1 ? 5000 : 180+i*10;
            for (int j=0;j<edits;j++) row[random.nextInt(row.length)]=(byte)random.nextInt();
            data[i]=row;
        }
        return data;
    }

    private static boolean matches(Inflater inflater,byte[] encoded,byte[] raw,byte[] decoded)
            throws java.util.zip.DataFormatException {
        inflater.reset();
        inflater.setInput(encoded);
        int n=inflater.inflate(decoded);
        return n==raw.length && inflater.finished() && inflater.getRemaining()==0
                && Arrays.equals(raw,Arrays.copyOf(decoded,n));
    }

    static void chamber(long seed) throws Exception {
        Random random=new Random(seed);
        int[] lengths={0,1,4089,4090,4091,43008,51200,65535,65536,65537,82000,131071,131072,131073};
        Inflater inflater=new Inflater();
        byte[] decoded=new byte[131074];
        try {
            for (int trial=0;trial<128;trial++) {
                int differences=0,detected=0;
                for (int length:lengths) {
                    byte[] raw=new byte[length];
                    int noise=random.nextInt(length+1);
                    for (int i=0;i<noise;i++) raw[i]=(byte)random.nextInt();
                    if ((trial&1)==0) {
                        for (int i=0;i<length;i++) raw[i]=(byte)((i/31+trial)%7);
                    }
                    ByteArrayOutputStream sink=new ByteArrayOutputStream();
                    try (SectorStream stream=new SectorStream(sink)) {
                        int split=random.nextInt(length+1);
                        stream.write(raw,0,split);
                        stream.flush();
                        stream.write(raw,split,length-split);
                    }
                    byte[] frame=sink.toByteArray();
                    if (!matches(inflater,frame,raw,decoded)) differences++;
                    // An otherwise valid member followed by a stale byte must fail.
                    if (!matches(inflater,Arrays.copyOf(frame,frame.length+1),raw,decoded)) detected++;
                }
                System.out.println(trial+"\t0\t"+differences+"\t"+detected);
            }
        } finally { inflater.end(); }
    }

    static void bench(long seed,boolean candidate) throws Exception {
        byte[][] data=payloads(seed);
        ByteArrayOutputStream[] encoded=new ByteArrayOutputStream[SLOTS];
        for (int i=0;i<SLOTS;i++) encoded[i]=new ByteArrayOutputStream(16384);
        Inflater inflater=new Inflater();
        byte[] decoded=new byte[82001];
        try {
            for (int sample=-24;sample<101;sample++) {
                for (byte[] row:data) row[0]=(byte)sample;
                long start=System.nanoTime();
                for (int i=0;i<SLOTS;i++) {
                    encoded[i].reset();
                    try (OutputStream out=candidate ? new SectorStream(encoded[i])
                            : new DeflaterOutputStream(encoded[i])) {
                        out.write(data[i]);
                    }
                }
                long elapsed=System.nanoTime()-start;
                // Both arms must independently recover every byte in slot order.
                long sum=0;
                for (int i=0;i<SLOTS;i++) {
                    if (!matches(inflater,encoded[i].toByteArray(),data[i],decoded))
                        throw new AssertionError("payload "+i+" in batch "+sample);
                    sum+=Arrays.hashCode(data[i])&0xffffffffL;
                }
                if (sample>=0) System.out.println(sample+"\t"+elapsed+"\t"+sum);
            }
        } finally { inflater.end(); }
    }
}
