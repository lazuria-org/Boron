package dev.boron;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Summaries of top faces actually submitted by the client.
 * Never asks a provider for a chunk. Empty cells stay empty, including on a server.
 */
final class HorizonMap {
    static final int SIDE = 65, LIMIT = SIDE * SIDE;
    static final int NEAR = 64 * 16, FAR = 64, WORDS = 2 + NEAR + FAR;
    private static final int ACTIVE_LIMIT = 2048;
    private final Region[] ring = new Region[LIMIT];
    private final ArrayDeque<Region> dirty = new ArrayDeque<>();
    private final Map<Long, Column> active = new HashMap<>();
    long revisions, replaced, uploads;
    int used;

    // b1.7.3 tessellation emits triangles 012,023. Retain the original atlas tile
    // and the four corner colors, which already include lighting and biome tint.
    // A zero height means no surface. The other fields are tile and RGB565.
    static int[] sample(SectionMesh mesh) {
        int[] result = null;
        for (SectionMesh.Layer layer : mesh.layers) {
            if (layer == null || !layer.complete || layer.count % 6 != 0) continue;
            int[] a = layer.source == null ? layer.words : layer.source;
            for (int p = 0; p < layer.count * 8; p += 48) {
                float y = f(a,p+1);
                if (!(y > 0 && y <= 16) || Math.abs(y-f(a,p+9)) > .5f ||
                        Math.abs(y-f(a,p+17)) > .5f || Math.abs(y-f(a,p+41)) > .5f) continue;
                float x=f(a,p), z=f(a,p+2), bx=f(a,p+8), bz=f(a,p+10);
                float cx=f(a,p+16), cz=f(a,p+18), dx=f(a,p+40), dz=f(a,p+42);
                if (!((bz-z)*(cx-x)-(bx-x)*(cz-z) > .90f)) continue;
                float mx=(x+bx+cx+dx)*.25f, mz=(z+bz+cz+dz)*.25f;
                if (!(mx>=0 && mx<16 && mz>=0 && mz<16)) continue;
                int index=((int)mx>>2) + (((int)mz>>2)<<2);
                int height=mesh.y*16+Math.round(y);
                if (height==0 || result!=null && (result[index]&255)>=height) continue;
                int u=tile(a,p+3), v=tile(a,p+4);
                if ((u|v)<0 || u>=16 || v>=16) continue;
                int rgb=0;
                for (int shift=0;shift<24;shift+=8) {
                    int c=((a[p+5]>>>shift)&255)+((a[p+13]>>>shift)&255)
                            +((a[p+21]>>>shift)&255)+((a[p+45]>>>shift)&255);
                    rgb|=((c+2)>>2)<<shift;
                }
                if (result==null) result=new int[16];
                result[index]=height | u<<8 | v<<12 | (rgb&0xf8)<<13
                        | (rgb&0xfc00)<<11 | (rgb&0xf80000)<<8;
            }
        }
        return result;
    }

    private static float f(int[] data,int i) { return Float.intBitsToFloat(data[i]); }
    private static int tile(int[] data,int i) {
        float uv=f(data,i)+f(data,i+8)+f(data,i+16)+f(data,i+40);
        return uv>=0 && uv<4 ? (int)(uv*4) : -1;
    }

    static final class Region {
        final int slot;
        final int[] data = new int[WORDS];
        boolean queued;
        long known;
        Region(int slot) { this.slot=slot; }
        int x() { return data[0]; }
        int z() { return data[1]; }
    }

    private static final class Column {
        final int[][] layers=new int[8][];
        int present;
    }
    static int slot(int rx,int rz) {
        return Math.floorMod(rx,SIDE) + SIDE*Math.floorMod(rz,SIDE);
    }

    Region region(int rx,int rz) {
        Region r=ring[slot(rx,rz)];
        return r!=null && r.x()==rx && r.z()==rz ? r : null;
    }

    private void queue(Region r) {
        if (!r.queued) {
            r.queued=true;
            dirty.add(r);
        }
    }

    int pending() { return dirty.size(); }

    boolean nextSlot(int slot) {
        return !dirty.isEmpty() && dirty.peek().slot==slot;
    }

    Region occupied(int slot) {
        Region r=ring[slot];
        return r==null || r.known==0 ? null : r;
    }

    boolean restore(Region r) {
        if (ring[r.slot]!=null) return false;
        ring[r.slot]=r;
        used++;
        queue(r);
        return true;
    }

    // Called once when retiring a scene, after the final draw.
    void finish() {
        for (Map.Entry<Long,Column> e:active.entrySet()) {
            long key=e.getKey();
            remember((int)(key>>32),(int)key,e.getValue());
        }
        active.clear();
    }

    Region take() {
        Region r=dirty.poll();
        if (r!=null) r.queued=false;
        return r;
    }

    // Withdraw the previous extent immediately. Never show a removed peak until a rebuild lands.
    void forget(int x,int z) {
        Region r=region(x>>3,z>>3);
        int cell=(z&7)*8+(x&7);
        if (r==null || (r.known & 1L<<cell)==0) return;
        r.known &= ~(1L<<cell);
        java.util.Arrays.fill(r.data,2+16*cell,2+16*cell+16,0);
        r.data[2+NEAR+cell]=0;
        queue(r);
    }

    private static long key(int x,int z) { return ((long)x<<32) ^ (z&0xffffffffL); }

    // An edit can be dropped or rejected before a replacement reaches publish().
    // Never resurrect its old layer when the rest of the column rotates out.
    void begin(int x,int y,int z) {
        forget(x,z);
        Column col=active.get(key(x,z));
        if (col!=null) col.layers[y]=null;
    }

    // A recycled list retires only its live reference. The last observed summary
    // remains visible until this column is seen again, evicted or the scene closes.
    void retire(int x,int y,int z) {
        long k=key(x,z);
        Column col=active.get(k);
        if (col==null) return;
        col.present &= ~(1<<y);
        if (col.present==0) {
            active.remove(k);
            remember(x,z,col);
        }
    }

    void publish(int x,int y,int z,int[] surface) {
        long k=key(x,z);
        Column col=active.get(k);
        if (col==null) {
            forget(x,z);
            if (active.size()>=ACTIVE_LIMIT) return;
            col=new Column();
            active.put(k,col);
        }
        col.present |= 1<<y;
        col.layers[y]=surface;
        revisions++;
    }

    // Keep an entire column off the far pass while the near renderer owns any
    // of it. During a list rotation, retain the last valid sample of each layer.
    private void remember(int x,int z,Column col) {
        boolean any=false;
        for (int[] layer:col.layers) if (layer!=null) { any=true; break; }
        if (!any) return;
        int rx=x>>3, rz=z>>3, slot=slot(rx,rz);
        Region r=ring[slot];
        if (r==null) {
            r=ring[slot]=new Region(slot);
            used++;
        } else if (r.x()!=rx || r.z()!=rz) {
            java.util.Arrays.fill(r.data,0);
            r.known=0;
            replaced++;
        }
        r.data[0]=rx;
        r.data[1]=rz;
        int cell=(z&7)*8+(x&7), best=0;
        for (int i=0;i<16;i++) {
            int top=0;
            for (int j=7;j>=0;j--) {
                int[] s=col.layers[j];
                if (s!=null && s[i]!=0) { top=s[i]; break; }
            }
            r.data[2+cell*16+i]=top;
            if ((best&255)<(top&255)) best=top;
        }
        r.data[2+NEAR+cell]=best;
        if (best!=0) r.known |= 1L<<cell;
        else r.known &= ~(1L<<cell);
        queue(r);
    }
}
