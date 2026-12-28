package dev.boron;

/** Worker-local surface builder. Unit faces use an origin and a four-corner winding.
 * Other vertices retain their original positions in the tail of the same allocation. */
final class SurfaceMesh {
    private SurfaceMesh() {}

    // A surface tag encodes xyz in three 5-bit fields above four 3-bit corners.
    // Bit 30 marks exact grid positions instead. Negative tags address the tail.
    private static final int[] FACE = new int[49];
    private static final int[] CORNERS = {0, 8, 16, 40};
    private static final int[] STEP = {-1,1,-16,16,-256,256};
    private static final int[] EDGE = {15,15,240,240,3840,3840};

    static {
        // One canonical winding per outward normal, in -X, +X, -Y, +Y, -Z, +Z order.
        face(0,6,2,0,4);
        face(1,5,1,3,7);
        face(2,4,0,1,5);
        face(3,7,3,2,6);
        face(4,2,3,1,0);
        face(5,6,4,5,7);
    }

    private static int axis(int corner) { return (corner&1) + (corner&2) + 3*(corner>>2); }
    private static void face(int normal,int a,int b,int c,int d) {
        int u = axis(b) - axis(a), v = axis(c) - axis(b);
        FACE[24+u*7+v] = (normal+1)<<12 | a | b<<3 | c<<6 | d<<9;
    }

    private static int component(int corner) {
        return (corner&1) | (corner&2)<<4 | (corner&4)<<8;
    }

    private static int pos(int[] input,int i) {
        float x = Float.intBitsToFloat(input[i]);
        float y = Float.intBitsToFloat(input[i+1]);
        float z = Float.intBitsToFloat(input[i+2]);
        if (x!=(int)x || y!=(int)y || z!=(int)z || x<0 || y<0 || z<0 || x>16 || y>16 || z>16)
            return -1;
        return (int)x | (int)y<<5 | (int)z<<10;
    }

    private static int dir(int diff) {
        switch (diff) {
            case 1: case -1: return diff;
            case 32: case -32: return diff/16;
            case 1024: case -1024: return diff>0 ? 3 : -3;
            default: return 0;
        }
    }

    private static boolean solid(long[] cells,int p) {
        return (cells[p>>6] & (1L<<p)) != 0;
    }

    private static int surface(long[] cells, int[] in, int i) {
        int a=pos(in,i), b=pos(in,i+8), c=pos(in,i+16), d=pos(in,i+40);
        if ((a|b|c|d)<0) return -1;
        int face=FACE[24+dir(b-a)*7+dir(c-b)];
        if (face==0) return -1;
        int start=a-component(face);
        // Each component of the cell origin must be in [0,15].
        if ((start & ~0x3def)!=0 || b!=start+component(face>>3)
                || c!=start+component(face>>6) || d!=start+component(face>>9)) return -1;
        int p=(start&15) | ((start>>1)&240) | ((start>>2)&3840);
        if (!solid(cells,p)) return -1;
        int side=(face>>12)-1;
        boolean rim=(p&EDGE[side])==((side&1)==0 ? 0 : EDGE[side]);
        if (!rim && solid(cells,p+STEP[side])) return -1;
        return start<<12 | face&4095;
    }

    // Only exact 1/32 coordinates can be stored directly. No snapping near a boundary.
    private static int grid(int[] in,int i) {
        float x=Float.intBitsToFloat(in[i])*32;
        float y=Float.intBitsToFloat(in[i+1])*32;
        float z=Float.intBitsToFloat(in[i+2])*32;
        if (x!=(int)x || y!=(int)y || z!=(int)z || x<0 || x>512 || y<0 || y>512 || z<0 || z>512) return -1;
        return (1<<30) | (int)x | (int)y<<10 | (int)z<<20;
    }

    private static final ThreadLocal<int[]> TAIL = ThreadLocal.withInitial(() -> new int[65536*4]);

    // Restore the original order of triangles and every attribute the stock client draws.
    static void expand(java.nio.IntBuffer packed,java.nio.IntBuffer out,int vertices) {
        for (int v=0;v<vertices;v+=4) {
            for (int k=0;k<6;k++) {
                int corner=k<3 ? k : k==3 ? 0 : k-2;
                int at=(v+corner)*4;
                int tag=packed.get(at);
                if (tag<0) {
                    int pos=at-tag*4;
                    out.put(packed.get(pos)).put(packed.get(pos+1)).put(packed.get(pos+2));
                } else {
                    for (int axis=0;axis<3;axis++) {
                        float p=tag>=1<<30 ? ((tag>>>(10*axis))&1023)*(1f/32f)
                                : ((tag>>>(12+5*axis))&31)+((tag>>>(3*corner+axis))&1);
                        out.put(Float.floatToRawIntBits(p));
                    }
                }
                out.put(packed.get(at+1)).put(packed.get(at+2)).put(packed.get(at+3)).put(0).put(0);
            }
        }
    }

    static boolean build(SectionMesh.Layer layer,long[] cells) {
        int[] out=layer.words;
        int[] in=layer.source==null ? out : layer.source;
        if (in == null || layer.mode!=4 || layer.count%6!=0) return false;
        int n=layer.vertices();
        // Compact one quad at a time. Four records always fit in six input vertices.
        int[] raw=TAIL.get();
        int dst=0, tail=n, faces=0;
        for (int i=0; i<layer.count*8; i+=48) {
            for (int k=0;k<6;k++)
                if (in[i+k]!=in[i+k+24] || in[i+k+16]!=in[i+k+32]) return false;
            int patch=surface(cells,in,i);
            if (patch>=0) faces++;
            for (int corner : CORNERS) {
                int src=i+corner;
                int key=patch>=0 ? patch : grid(in,src);
                if (key<0) {
                    if (tail==65536) return false;
                    key=dst/4-tail;
                    System.arraycopy(in,src,raw,(tail-n)*4,3);
                    tail++;
                }
                out[dst]=key;
                System.arraycopy(in,src+3,out,dst+1,3);
                dst+=4;
            }
        }
        System.arraycopy(raw,0,out,n*4,(tail-n)*4);
        // Each following slice must also start at a multiple of four for gl_VertexID.
        layer.records=(tail+3)&~3;
        layer.faces=faces;
        return true;
    }
}
