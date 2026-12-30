package dev.boron;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/** Read ahead only in the current zlib slot. No data is shared across opens. */
public final class SectorInput extends InflaterInputStream {
    private final byte[] block=new byte[2048];
    private int next,limit;

    public SectorInput(InputStream source) {
        super(source);
    }

    // A private, already-read sector has an exact zlib extent. Hand that range directly
    // to the JDK inflater. The empty source makes a truncated member fail at the boundary.
    SectorInput(byte[] sector,int compressedLength) {
        this(new java.io.ByteArrayInputStream(sector,0,0));
        inf.setInput(sector,5,compressedLength);
    }

    private boolean fillBlock() throws IOException {
        int n=super.read(block,0,block.length);
        if (n<0) return false;
        next=0;
        limit=n;
        return true;
    }

    @Override public int read() throws IOException {
        if (next==limit && !fillBlock()) return -1;
        return block[next++]&255;
    }

    @Override public int read(byte[] dst,int off,int count) throws IOException {
        if (next==limit && (count>=block.length || count==0))
            return super.read(dst,off,count);
        if ((off|count)<0 || off>dst.length-count) throw new IndexOutOfBoundsException();
        if (count==0) return 0;
        if (next==limit && !fillBlock()) return -1;
        int n=Math.min(count,limit-next);
        System.arraycopy(block,next,dst,off,n);
        next+=n;
        return n;
    }

    @Override public int available() throws IOException {
        return next<limit ? 1 : super.available();
    }

    @Override public void close() throws IOException {
        next=limit=0;
        super.close();
    }
}
