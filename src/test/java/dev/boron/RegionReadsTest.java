package dev.boron;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;

import static dev.boron.SectorTest.require;

/** Single-sector reads have to preserve both the bytes and the position of the file. */
public final class RegionReadsTest {
    private static final int SLOT=2, START=8192;

    private static byte[] encode(byte[] raw) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try (DeflaterOutputStream zip=new DeflaterOutputStream(out)) {
            zip.write(raw);
        }
        return out.toByteArray();
    }

    private static DataInputStream open(RandomAccessFile file,int count) throws IOException {
        file.seek(START);
        DataInputStream in=RegionReads.single(file,SLOT,count);
        if (in==null) require(file.getFilePointer()==START,"fallback consumed bytes");
        return in;
    }

    private static DataInputStream put(RandomAccessFile file,byte[] expected) throws IOException {
        byte[] compressed=encode(expected);
        require(compressed.length<=4091,"fixture size");
        file.seek(START);
        RegionWrites.record(file,compressed,compressed.length);
        long end=file.getFilePointer();
        DataInputStream in=open(file,1);
        require(in!=null && file.getFilePointer()==end,"wrong end of record");
        return in;
    }

    private static void verify(DataInputStream in,byte[] expected) throws IOException {
        byte[] decoded=new byte[expected.length];
        in.readFully(decoded);
        require(in.read()==-1 && Arrays.equals(expected,decoded),"wrong snapshot");
    }

    public static void main(String[] args) throws IOException {
        Path path=Files.createTempFile("boron-sector-",".mcr");
        try {
            try (RandomAccessFile file=new RandomAccessFile(path.toFile(),"rw")) {
                file.setLength(START+4096L);
                // The rest of the sector still contains a valid checksum. The reader must
                // honor the declared compressed length even when all 4096 bytes are in memory.
                byte[] payload=new byte[3367];
                new Random(173).nextBytes(payload);
                byte[] compressed=encode(payload);
                file.seek(START);
                RegionWrites.record(file,compressed,compressed.length);
                file.seek(START);
                file.writeInt(compressed.length);
                try (DataInputStream cut=open(file,1)) {
                    boolean rejected=false;
                    try { while (cut.read()!=-1) { /* force checksum */ } }
                    catch (EOFException expected) { rejected=true; }
                    require(rejected,"read beyond declared member");
                }
                byte[] first=new byte[2048],second=new byte[84127];
                new Random(173).nextBytes(first);
                // Replacing the same slot cannot overwrite an already returned stream.
                try (DataInputStream a=put(file,first); DataInputStream b=put(file,second)) {
                    verify(b,second);
                    verify(a,first);
                }
                byte[] before=Files.readAllBytes(path);
                require(open(file,0)==null && open(file,2)==null,"non-single slot");
                require(Arrays.equals(before,Files.readAllBytes(path)),"reader changed file");
                for (int size:new int[]{-1,0,1,4093,4096,Integer.MAX_VALUE}) {
                    file.seek(START);
                    file.writeInt(size);
                    require(open(file,1)==null,"invalid size "+size);
                }
                for (int tag:new int[]{0,1,3,255}) {
                    file.seek(START);
                    file.writeInt(12);
                    file.writeByte(tag);
                    require(open(file,1)==null,"foreign codec "+tag);
                }
                file.seek(START);
                file.writeInt(4092);
                file.writeByte(2);
                try (DataInputStream in=open(file,1)) {
                    require(in!=null && file.getFilePointer()==START+4096L,"exact end");
                }
                for (int n:new int[]{4095,12,5,4,1,0}) {
                    file.setLength(START+n);
                    require(open(file,1)==null,"truncated sector "+n);
                }
            }
            try (RandomAccessFile foreign=new RandomAccessFile(path.toFile(),"r") {
                @Override public int read(byte[] bytes) { throw new AssertionError("foreign file read"); }
            }) {
                require(open(foreign,1)==null,"foreign reader");
            }
        } finally {
            Files.delete(path);
        }
        System.out.println("Sector cursor, replacement, codec and boundary checks passed");
    }
}
