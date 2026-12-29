package dev.boron;

import java.io.IOException;
import java.io.RandomAccessFile;

/** Synchronous writes at the position selected by the original region writer. */
public final class RegionWrites {
    private static final ThreadLocal<byte[]> BLOCK = ThreadLocal.withInitial(() -> new byte[4096]);

    private RegionWrites() {}

    static void prepare() { BLOCK.get(); }

    private static void putInt(byte[] bytes,int value) {
        bytes[0]=(byte)(value>>>24);
        bytes[1]=(byte)(value>>>16);
        bytes[2]=(byte)(value>>>8);
        bytes[3]=(byte)value;
    }

    // On Java 8 RandomAccessFile.writeInt calls write(int) four times.
    public static void index(RandomAccessFile file,int value) throws IOException {
        if (file.getClass()!=RandomAccessFile.class) {
            file.writeInt(value);
            return;
        }
        byte[] bytes=BLOCK.get();
        putInt(bytes,value);
        file.write(bytes,0,4);
    }

    public static void record(RandomAccessFile file,byte[] data,int size) throws IOException {
        if (file.getClass()!=RandomAccessFile.class || size<0 || size>4090 ||
                data==null || size>data.length) {
            file.writeInt(size+1);
            file.writeByte(2);
            file.write(data,0,size);
            return;
        }
        byte[] bytes=BLOCK.get();
        putInt(bytes,size+1);
        bytes[4]=2;
        System.arraycopy(data,0,bytes,5,size);
        file.write(bytes,0,size+5);
    }
}
