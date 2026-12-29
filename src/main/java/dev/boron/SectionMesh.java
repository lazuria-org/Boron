package dev.boron;

import java.util.Arrays;

/** Detached render input. The worker only sees owned arrays and immutable metadata. */
final class SectionMesh {
    final int id, x, y, z;
    final long[] solid = new long[64];
    final Layer[] layers = new Layer[2];
    int filled;
    boolean foreign, rejected, compact;
    boolean distant;
    int[] surface;
    long paths = -1L;
    volatile boolean retired;

    SectionMesh(int id, int x, int y, int z) {
        this.id = id;
        this.x = x >> 4;
        this.y = y >> 4;
        this.z = z >> 4;
    }

    void observe(int block, int a, int b, int c) {
        if (block < 0 || block > 96) foreign = true;
        if (!Terrain.opaque(block)) return;
        int p = (a & 15) | (b & 15) << 4 | (c & 15) << 8;
        long bit = 1L << p;
        if ((solid[p >> 6] & bit) == 0) {
            solid[p >> 6] |= bit;
            filled++;
        }
    }

    int bytes() {
        int amount=0;
        for (Layer layer:layers) if (layer!=null && layer.words!=null) amount+=4*(layer.words.length+(layer.source==null ? 0 : layer.source.length));
        return amount;
    }

    boolean build(int[] queue) {
        if (distant && !retired) surface=HorizonMap.sample(this);
        for (Layer layer : layers) {
            if (retired || layer != null && !(compact ? SurfaceMesh.build(layer,solid) : layer.index())) return false;
        }
        paths = connectivity(queue);
        return !retired;
    }

    // Flood every boundary air pocket. Each row describes reachable exit faces.
    long connectivity(int[] queue) {
        if (filled < 256) return -1L;
        if (filled == 4096) return 0;
        long paths = 0;
        for (int p = 0; p < 4096; p++) {
            if ((solid[p >> 6] & 1L << p) != 0) continue;
            int end = visit(p, queue, 0), faces = 0;
            for (int start = 0; start < end; start++) {
                int pos = queue[start];
                if ((pos & 15) == 0) faces |= 1; else end = visit(pos-1, queue, end);
                if ((pos & 15) == 15) faces |= 2; else end = visit(pos+1, queue, end);
                if ((pos & 240) == 0) faces |= 4; else end = visit(pos-16, queue, end);
                if ((pos & 240) == 240) faces |= 8; else end = visit(pos+16, queue, end);
                if (pos < 256) faces |= 16; else end = visit(pos-256, queue, end);
                if (pos >= 3840) faces |= 32; else end = visit(pos+256, queue, end);
            }
            if (faces == 63) return -1L;
            for (int f=0; f<6; f++) if ((faces & (1<<f)) != 0) paths |= (long)faces << (6*f);
        }
        return paths;
    }

    private int visit(int p, int[] queue, int end) {
        int i = p >> 6;
        long bit = 1L << p;
        if ((solid[i] & bit) == 0) {
            solid[i] |= bit;
            queue[end++] = p;
        }
        return end;
    }

    static final class Layer {
        static final int WORDS = 9;
        final float[] transform = new float[16];
        int operations, count, mode, records, faces;
        int space() { return records==0 ? vertices() : records; }
        private final Streams streams;
        Layer() { this(null); }
        Layer(Streams streams) { this.streams=streams; }
        int[] words, source;
        int list;
        boolean complete;
        RegionBuffers.Slice location;

        void detach() {
            source=words;
            int n=Math.min(65536,vertices()*2)*4;
            streams.scratch+=4L*n;
            words=streams.take(n);
        }

        void op(float type, float x, float y, float z) {
            transform[operations++] = type;
            transform[operations++] = x;
            transform[operations++] = y;
            transform[operations++] = z;
        }

        boolean standardTransform() {
            if (operations != 16 || transform[0] != 0 || transform[4] != 0
                    || transform[8] != 1 || transform[12] != 0) return false;
            for (int i=1; i<4; i++) {
                if (!Float.isFinite(transform[i]) || transform[4+i] != -8
                        || transform[8+i] != 1.000001f || transform[12+i] != 8) return false;
            }
            return true;
        }

        boolean capture(int[] data, int used, int vertices, int primitive) {
            if (words != null || vertices <= 0 || vertices > 98304 || used != vertices*8
                    || primitive != 7 || data.length < used) return false;
            words = streams==null ? Arrays.copyOf(data, used) : streams.copy(data,used);
            // A capacity-triggered flush can have another draw before glEndList.
            complete=data.length-used>=64;
            count = vertices;
            return true;
        }

        // Compact the game's two triangles per quad in place. Reject other topologies.
        boolean index() {
            if (words == null || mode != 4 || count%6 != 0) return false;
            int dst = 0;
            int[] quad = new int[48];
            for (int base=0; base<count*8; base+=48) {
                for (int k=0; k<6; k++) {
                    if (words[base+k] != words[base+24+k] || words[base+16+k] != words[base+32+k]) return false;
                }
                System.arraycopy(words, base, quad, 0, 48);
                for (int corner=0; corner<4; corner++) {
                    int src = corner == 3 ? 40 : 8*corner;
                    int color = quad[src+5];
                    System.arraycopy(quad, src, words, dst, 5);
                    dst += 5;
                    for (int shift=0; shift<32; shift+=8) {
                        words[dst++] = Float.floatToRawIntBits(((color >>> shift) & 255) * (1.0f/255.0f));
                    }
                }
            }
            return true;
        }

        int vertices() { return count/6*4; }
        void release() {
            if (source!=null) {
                streams.recycle(source);
                streams.recycle(words);
                source=null;
            } else if (streams!=null) streams.recycle(words);
            words=null;
        }
    }
}
