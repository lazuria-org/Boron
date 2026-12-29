package dev.boron;

import java.io.*;
import java.util.*;
import java.util.zip.*;

import static dev.boron.SectorTest.require;

/** Exercise the public stream contract independently of the region adapter. */
public final class SectorInputTest {
    private static byte[] encode(byte[] raw) throws IOException {
        ByteArrayOutputStream sink=new ByteArrayOutputStream();
        try (DeflaterOutputStream out=new DeflaterOutputStream(sink)) {
            out.write(raw);
        }
        return sink.toByteArray();
    }

    private static SectorInput open(byte[] data) {
        return new SectorInput(new ByteArrayInputStream(data));
    }

    private static void mixed(byte[] raw) throws IOException {
        byte[] encoded=encode(raw);
        try (SectorInput in=open(encoded); SectorInput other=open(encoded)) {
            byte[] buf=new byte[8194];
            require(!in.markSupported(),"mark");
            require(in.read(buf,1,0)==0,"empty read");
            int pos=0;
            Random random=new Random(raw.length);
            while (pos<raw.length) {
                require(in.available()==1,"early end");
                int left=raw.length-pos;
                if (pos==0 || random.nextBoolean()) {
                    require(in.read()==(raw[pos++]&255),"byte");
                } else if (random.nextBoolean()) {
                    int count=Math.min(left,1+random.nextInt(257));
                    require(in.skip(count)==count,"skip");
                    pos+=count;
                } else {
                    int count=Math.min(left,1+random.nextInt(buf.length-2));
                    int n=in.read(buf,1,count);
                    require(n>0 && n<=count,"bulk length");
                    for (int i=0;i<n;i++) require(buf[i+1]==raw[pos++],"bulk bytes");
                }
            }
            require(in.read()==-1 && in.read(buf)==-1 && in.available()==0,"end");
            require(in.read(buf,0,0)==0,"zero at EOF");
            for (byte b:raw) require(other.read()==(b&255),"independent stream");
            require(other.read()==-1,"second EOF");
        }
    }

    private static Class<?> failure(InputStream input) throws IOException {
        try (InputStream in=input) {
            byte[] buf=new byte[8];
            while (in.read(buf)!=-1) { /* drain through the checksum */ }
            throw new AssertionError("invalid stream accepted");
        } catch (EOFException | ZipException expected) {
            return expected.getClass();
        }
    }

    private static void reject(byte[] invalid) throws IOException {
        require(failure(new InflaterInputStream(new ByteArrayInputStream(invalid)))==
                failure(open(invalid)),"different error");
    }

    public static void main(String[] args) throws Exception {
        Random rng=new Random(173);
        for (int n:new int[]{0,1,7,8,511,512,2047,2048,2049,4096,8193,84000,145000}) {
            byte[] bytes=new byte[n];
            mixed(bytes);
            rng.nextBytes(bytes);
            mixed(bytes);
        }
        byte[] raw=new byte[32769];
        rng.nextBytes(raw);
        byte[] encoded=encode(raw);
        SectorInput in=open(encoded);
        require(in.read()==(raw[0]&255),"initial read");
        for (int off:new int[]{-1,1,Integer.MAX_VALUE}) {
            try {
                in.read(new byte[4],off,4);
                throw new AssertionError("bad offset");
            } catch (IndexOutOfBoundsException expected) { }
        }
        require(in.read()==(raw[1]&255),"bad range consumed input");
        in.close();
        in.close();
        try {
            in.read();
            throw new AssertionError("buffer visible after close");
        } catch (IOException expected) { }
        for (int n:new int[]{0,1,2,511,512,2048,encoded.length-4,encoded.length-1})
            reject(Arrays.copyOf(encoded,n));
        encoded[encoded.length-1]^=1;
        reject(encoded);
        System.out.println("Sector input, independent opens, truncation and checksum checks passed");
    }
}
