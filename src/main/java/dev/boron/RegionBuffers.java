package dev.boron;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;

/** Render-thread storage. A region owns reusable pages rather than an append-only world buffer. */
final class RegionBuffers {
    private int stride = SectionMesh.Layer.WORDS*4;
    long faces, reserved;
    private static final int PAGE = 65536;
    private static final int MAX_PAGES = 192;
    private final Map<Long,ArrayList<Page>> regions = new HashMap<>();
    private final IntBuffer scratch = BufferUtils.createIntBuffer(PAGE * SectionMesh.Layer.WORDS);
    private int index, pages;
    private boolean exhausted;
    long reused, uploads, frees, live, peak;

    // The two-argument method changed names between the stock client and pack runtimes.
    private static int size(int target) {
        IntBuffer out = BufferUtils.createIntBuffer(4);
        glGetBufferParameter(target,GL_BUFFER_SIZE,out);
        return out.get(0);
    }

    private static final int SLOTS = 32;
    static final int SLABS = (MAX_PAGES + SLOTS - 1) / SLOTS;
    private final ArrayList<Slab> slabs = new ArrayList<>();
    private final class Slab {
        final int id = glGenBuffers();
        final int texture;
        int taken;
        void delete() {
            if (texture!=0) glDeleteTextures(texture);
            glDeleteBuffers(id);
        }
        final boolean available;
        Slab() {
            glBindBuffer(GL_ARRAY_BUFFER,id);
            glBufferData(GL_ARRAY_BUFFER,(long)PAGE*SLOTS*stride,GL_STATIC_DRAW);
            boolean allocated = size(GL_ARRAY_BUFFER)==PAGE*SLOTS*stride;
            texture = allocated && batch.linked() ? batch.texture(id) : 0;
            available = allocated && (!batch.linked() || texture!=0);
        }
    }

    private Slab reserve() {
        for (Slab slab : slabs) if (slab.taken!=-1) return slab;
        Slab slab=new Slab();
        if (!slab.available) {
            slab.delete();
            exhausted = true;
            return null;
        }
        slabs.add(slab);
        return slab;
    }

    private static final class Page {
        final long region;
        final Slab slab;
        final int offset;
        final Ranges space = new Ranges(PAGE);
        boolean allocated;
        Page(long region,Slab slab) {
            this.region = region;
            this.slab = slab;
            offset = Integer.numberOfTrailingZeros(~slab.taken);
            slab.taken |= 1<<offset;
        }
    }

    static final class Slice {
        final Page page;
        final int first;
        final SectionMesh.Layer layer;
        Slice(Page page, int first, SectionMesh.Layer layer) {
            this.page = page;
            this.first = first;
            this.layer = layer;
        }

        void read(IntBuffer into,int staging) {
            int previous=glGetInteger(GL_ARRAY_BUFFER_BINDING);
            int other=glGetInteger(GL31.GL_COPY_READ_BUFFER);
            try {
                glBindBuffer(GL31.GL_COPY_READ_BUFFER,page.slab.id);
                glBindBuffer(GL_ARRAY_BUFFER,staging);
                into.clear();
                into.limit(layer.records*4);
                GL31.glCopyBufferSubData(GL31.GL_COPY_READ_BUFFER,GL_ARRAY_BUFFER,
                        (long)(page.offset*PAGE+first)*16,0,(long)layer.records*16);
                glGetBufferSubData(GL_ARRAY_BUFFER,0,into);
            } finally {
                glBindBuffer(GL31.GL_COPY_READ_BUFFER,other);
                glBindBuffer(GL_ARRAY_BUFFER,previous);
            }
        }
    }

    final TerrainBatch batch = new TerrainBatch();
    private boolean multi;

    void start(boolean stock) {
        if (stock) batch.open();
        if (batch.linked()) {
            stride=16;
            return;
        }
        IntBuffer indices = BufferUtils.createIntBuffer(PAGE/4*6);
        for (int v=0; v<PAGE; v+=4)
            indices.put(v).put(v+1).put(v+2).put(v).put(v+2).put(v+3);
        indices.flip();
        index = glGenBuffers();
        int previous = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,index);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER,indices,GL_STATIC_DRAW);
        if (size(GL_ELEMENT_ARRAY_BUFFER)!=indices.remaining()*4)
            exhausted = true;
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,previous);
    }

    Slice upload(SectionMesh mesh, SectionMesh.Layer layer) {
        int n = layer.space();
        if (batch.linked() && !layer.standardTransform()) return null;
        long key = Portals.key(mesh.x>>3,mesh.y>>3,mesh.z>>3);
        ArrayList<Page> group = regions.get(key);
        int first = -1;
        Page page = null;
        if (group!=null) {
            for (Page candidate : group) {
                first = candidate.space.take(n);
                if (first>=0) {
                    page = candidate;
                    if (candidate.allocated) reused++;
                    break;
                }
            }
        }
        if (page==null) {
            if (exhausted || pages>=MAX_PAGES) return null;
            Slab slab = reserve();
            if (slab==null) return null;
            page = new Page(key,slab);
            pages++;
            if (group==null) {
                group = new ArrayList<>();
                regions.put(key,group);
            }
            group.add(page);
            first = page.space.take(n);
        }
        scratch.clear();
        scratch.put(layer.words,0,n*(stride/4));
        scratch.flip();
        glBindBuffer(GL_ARRAY_BUFFER,page.slab.id);
        glBufferSubData(GL_ARRAY_BUFFER,(long)(page.offset*PAGE+first)*stride,scratch);
        uploads++;
        faces += layer.faces;
        reserved += (long)n*stride;
        live += layer.vertices();
        peak = Math.max(peak,live);
        layer.release();
        return new Slice(page,first,layer);
    }

    void release(Slice slice) {
        if (slice==null) return;
        Page page = slice.page;
        int n = slice.layer.space();
        live -= slice.layer.vertices();
        reserved -= (long)n*stride;
        frees++;
        page.space.give(slice.first,n);
        page.allocated = true;
        if (page.space.used==0) {
            ArrayList<Page> group = regions.get(page.region);
            group.remove(page);
            if (group.isEmpty()) regions.remove(page.region);
            Slab slab=page.slab;
            slab.taken &= ~(1<<page.offset);
            if (slab.taken==0) {
                slab.delete();
                slabs.remove(slab);
            }
            pages--;
        }
    }

    int pageCount() { return pages; }

    void close() {
        batch.close();
        for (Slab slab : slabs) slab.delete();
        slabs.clear();
        if (index!=0) glDeleteBuffers(index);
        regions.clear();
        pages = index = 0;
        live = reserved = 0;
    }

    boolean eligible() {
        multi = batch.available();
        return multi || !batch.linked();
    }

    void begin() {
        if (multi) return;
        glPushClientAttrib(GL_CLIENT_VERTEX_ARRAY_BIT);
        glEnableClientState(GL_VERTEX_ARRAY);
        glEnableClientState(GL_TEXTURE_COORD_ARRAY);
        glEnableClientState(GL_COLOR_ARRAY);
        glDisableClientState(GL_NORMAL_ARRAY);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,index);
        bound = null;
    }

    void end() {
        batch.end();
        if (!multi) glPopClientAttrib();
        bound = null;
    }

    private Slab bound;
    void draw(Slice slice) {
        if (slice.page.slab!=bound) {
            bound = slice.page.slab;
            if (multi) batch.bind(bound.texture);
            else {
                glBindBuffer(GL_ARRAY_BUFFER,bound.id);
                glVertexPointer(3,GL_FLOAT,stride,0L);
                glTexCoordPointer(2,GL_FLOAT,stride,12L);
                glColorPointer(4,GL_FLOAT,stride,20L);
            }
        }
        int base = slice.page.offset*PAGE+slice.first;
        if (multi) {
            batch.add(base, slice.layer);
            return;
        }
        glPushMatrix();
        float[] t = slice.layer.transform;
        for (int i=0; i<slice.layer.operations; i+=4) {
            if (t[i]==0) glTranslatef(t[i+1],t[i+2],t[i+3]);
            else glScalef(t[i+1],t[i+2],t[i+3]);
        }
        GL32.glDrawElementsBaseVertex(GL_TRIANGLES,slice.layer.count,GL_UNSIGNED_INT,0L,base);
        glPopMatrix();
    }
}
