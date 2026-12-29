package dev.boron;

import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** One complete zlib member per region slot. Only replace the stock encoder
 * if the result fits in the smallest allocation the region writer can make. */
public final class SectorStream extends OutputStream {
    // Beta charges a sector even for an exact multiple, including the five-byte header.
    private static final int LIMIT = 4096 - 5 - 1;
    private static final AtomicReference<Buffer> SPARE = new AtomicReference<>();

    private static final class Buffer {
        final byte[] raw = new byte[128 * 1024];
        final byte[] compressed = new byte[LIMIT];
        final Deflater fast = new Deflater(3);
    }

    private final OutputStream sink;
    private Buffer buffer;
    private DeflaterOutputStream standard;
    private int count;
    private boolean closed;

    // Initialize the single spare before the first autosave. A concurrent
    // writer retains exclusive ownership of any buffer it checked out.
    static void prepare() {
        if (SPARE.get()!=null) return;
        Buffer next=new Buffer();
        if (!SPARE.compareAndSet(null,next)) next.fast.end();
    }

    public SectorStream(OutputStream sink) {
        this.sink = sink;
        buffer = SPARE.getAndSet(null);
        if (buffer == null) buffer = new Buffer();
    }

    private void release() {
        Buffer owned = buffer;
        buffer = null;
        owned.fast.reset();
        if (!SPARE.compareAndSet(null,owned)) owned.fast.end();
    }

    // Sample adjacent bytes at a stride coprime to the voxel column height.
    // Short paletted chunks often fit despite more transitions than raw arrays.
    // Zero goes straight to stock. A prediction never authorizes a write.
    private int level() {
        boolean compact = count <= 64 * 1024;
        int limit = compact ? LIMIT/3 : 900;
        int changes = 0;
        for (int i=1; i<count; i+=5) {
            if (buffer.raw[i]!=buffer.raw[i-1] && ++changes>limit) return 0;
        }
        if (!compact) return 3;
        return changes <= 1152 ? Deflater.BEST_SPEED : 4;
    }

    private int encode(int level) {
        if (level == 0) return 0;
        Deflater z = buffer.fast;
        z.setLevel(level);
        z.setInput(buffer.raw,0,count);
        z.finish();
        int size = z.deflate(buffer.compressed);
        // A reused deflater may spend the first call changing parameters.
        if (!z.finished() && size < LIMIT)
            size += z.deflate(buffer.compressed,size,LIMIT-size);
        return z.finished() ? size : 0;
    }

    private void spill() throws IOException {
        standard = new DeflaterOutputStream(sink);
        standard.write(buffer.raw,0,count);
        release();
    }

    private void checkOpen() throws IOException {
        if (closed) throw new IOException("Closed region stream");
    }

    @Override public void write(int value) throws IOException {
        checkOpen();
        if (buffer != null && count == buffer.raw.length) spill();
        if (buffer != null) buffer.raw[count++] = (byte)value;
        else standard.write(value);
    }

    @Override public void write(byte[] data,int offset,int length) throws IOException {
        checkOpen();
        if ((offset | length) < 0 || length > data.length - offset)
            throw new IndexOutOfBoundsException();
        if (buffer != null && length > buffer.raw.length - count) spill();
        if (buffer == null) standard.write(data,offset,length);
        else {
            System.arraycopy(data,offset,buffer.raw,count,length);
            count += length;
        }
    }

    @Override public void flush() throws IOException {
        // The reviewed chunk sink is an in-memory buffer. Only close publishes a slot.
        sink.flush();
    }

    @Override public void close() throws IOException {
        if (closed) return;
        closed = true;
        if (buffer != null) {
            try {
                int length = encode(level());
                if (length != 0) {
                    sink.write(buffer.compressed,0,length);
                    sink.close();
                    return;
                }
                // Nothing from the attempt has reached the sink.
                spill();
            } finally {
                if (buffer != null) release();
            }
        }
        standard.close();
    }
}
