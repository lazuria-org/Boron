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

    // Estimate byte runs at a stride coprime to the voxel column height.
    // Dense chunks rarely fit. Skip the speculative encode when the sample
    // predicts more runs than available bytes. Only the real size authorizes a write.
    private boolean worthTrying() {
        int changes = 0;
        for (int i=1; i<count; i+=5) {
            if (buffer.raw[i]!=buffer.raw[i-1] && ++changes>LIMIT/5) return false;
        }
        return true;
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
        if (buffer != null && !worthTrying()) spill();
        if (buffer != null) {
            try {
                Deflater z = buffer.fast;
                z.setInput(buffer.raw,0,count);
                z.finish();
                int length = z.deflate(buffer.compressed);
                if (z.finished()) {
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
