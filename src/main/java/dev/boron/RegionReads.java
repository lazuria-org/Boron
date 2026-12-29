package dev.boron;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Called after the game's seek. A miss must leave the original reader at that same position. */
public final class RegionReads {
    private static final int SIZE=4096;

    private RegionReads() {}

    public static DataInputStream single(RandomAccessFile file,int sector,int count) throws IOException {
        if (count!=1 || file.getClass()!=RandomAccessFile.class || sector<2 || sector>Integer.MAX_VALUE/SIZE)
            return null;

        // Each returned stream owns the exact bytes it saw, even across a later rewrite.
        long offset=(long)sector*SIZE;
        byte[] block=new byte[SIZE];
        int n=file.read(block);
        int length=(block[0]<<24)|((block[1]&255)<<16)|((block[2]&255)<<8)|(block[3]&255);
        if (n!=SIZE || length<2 || length>SIZE-4 || block[4]!=2) {
            file.seek(offset);
            return null;
        }
        if (length!=SIZE-4) file.seek(offset+4+length);
        return new DataInputStream(new SectorInput(new ByteArrayInputStream(block,5,length-1)));
    }
}
