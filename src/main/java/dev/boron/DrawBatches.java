package dev.boron;

import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;

/** Keep exact submission order across both indexed terrain passes and mod lists. */
final class DrawBatches {
    private final IntBuffer lists = BufferUtils.createIntBuffer(4096);
    private boolean indexed;
    long spans, calls, commands;

    void add(RegionBuffers buffers, int id, RegionBuffers.Slice slice) {
        if (slice==null) {
            if (indexed || !lists.hasRemaining()) flush(buffers);
            lists.put(id);
        } else {
            if (!indexed) {
                flush(buffers);
                buffers.begin();
                spans++;
                indexed = true;
            }
            buffers.draw(slice);
        }
    }

    void flush(RegionBuffers buffers) {
        if (indexed) {
            buffers.end();
            indexed = false;
        }
        if (lists.position()!=0) {
            calls++;
            commands += lists.position();
            lists.flip();
            glCallLists(lists);
            lists.clear();
        }
    }
}
