package dev.boron;

import java.util.Arrays;
import java.util.Random;

/** Contracts for the detached geometry, allocator and conservative visibility graph. */
public final class RendererTest {
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    private static void geometry() {
        int[] packed = new int[96];
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int v = 0; v < 12; v++) {
            packed[v*8] = order[v%6] + 4*(v/6);
            packed[v*8+5] = 0xff003399;
        }
        SectionMesh.Layer layer = new SectionMesh.Layer();
        check(!layer.capture(packed, 95, 12, 7), "partial stride");
        check(!layer.capture(packed, 96, 12, 4), "unexpected primitive");
        check(layer.capture(packed, 96, 12, 7), "quad stream");
        check(!layer.capture(packed, 96, 12, 7), "second stream");
        layer.mode = 4;
        packed[24]++;
        check(layer.index() && layer.vertices()==8, "detached quad indexing");
        for (int i=0; i<8; i++) {
            int offset = SectionMesh.Layer.WORDS*i;
            check(layer.words[offset]==i, "corner order");
            check(layer.words[offset+5]==Float.floatToRawIntBits(153*(1f/255f)), "red conversion");
            check(layer.words[offset+8]==Float.floatToRawIntBits(1f), "alpha conversion");
        }
        layer.release();
        check(layer.words==null && layer.vertices()==8, "retained CPU stream");

        SectionMesh.Layer broken = new SectionMesh.Layer();
        broken.mode = 4;
        check(broken.capture(packed, 96, 12, 7) && !broken.index(), "diverging shared corner");
        SectionMesh mesh = new SectionMesh(1, -16, 0, -32);
        mesh.observe(1, -1, 0, -17);
        mesh.observe(1, -1, 0, -17);
        check(mesh.filled==1 && mesh.x==-1 && mesh.z==-2, "duplicate or negative coordinate");
        mesh.observe(118, 0, 0, 0);
        check(mesh.foreign, "custom block");
        mesh.retired = true;
        check(!mesh.build(new int[4096]), "retired job produced geometry");
    }

    private static void transforms() {
        SectionMesh.Layer layer = new SectionMesh.Layer();
        layer.op(0,-16,112,32);
        layer.op(0,-8,-8,-8);
        layer.op(1,1.000001f,1.000001f,1.000001f);
        check(!layer.standardTransform(), "partial transform reached multi-draw");
        layer.op(0,8,8,8);
        check(layer.standardTransform(), "ordinary section transform refused");
        for (int i=0; i<16; i++) {
            float previous = layer.transform[i];
            layer.transform[i] = i>0 && i<4 ? Float.NaN : previous+1;
            check(!layer.standardTransform(), "nonstandard transform reached multi-draw at " + i);
            layer.transform[i] = previous;
        }
    }

    private static void ranges() {
        Ranges space = new Ranges(256);
        int[] sizes = new int[256];
        boolean[] used = new boolean[256];
        Random r = new Random(173);
        int total = 0;
        for (int op=0; op<10000; op++) {
            int start = r.nextInt(256);
            if (sizes[start]!=0) {
                int n = sizes[start];
                space.give(start,n);
                sizes[start] = 0;
                Arrays.fill(used,start,start+n,false);
                total -= n;
            } else {
                int n = r.nextInt(32)+1;
                start = space.take(n);
                if (start<0) {
                    int run = 0;
                    for (boolean taken : used) {
                        run = taken ? 0 : run+1;
                        check(run<n, "lost hole");
                    }
                } else {
                    for (int i=start; i<start+n; i++) check(!used[i], "overlap");
                    Arrays.fill(used,start,start+n,true);
                    sizes[start] = n;
                    total += n;
                }
            }
            check(space.used==total, "live capacity");
        }
        for (int i=0; i<sizes.length; i++) if (sizes[i]!=0) space.give(i,sizes[i]);
        check(space.take(256)==0 && space.take(1)==-1, "fragmentation");
        space.give(80,20);
        try {
            space.give(79,2);
            throw new AssertionError("double release");
        } catch (IllegalArgumentException expected) {
            check(space.used==236, "rejected release mutated allocator");
        }
    }

    private static void visibility() {
        int[] scratch = new int[4096];
        for (int hole : new int[]{-1, 0, 15}) {
            SectionMesh wall = new SectionMesh(1,0,0,0);
            for (int z=0; z<16; z++) for (int y=0; y<16; y++)
                if (z!=hole || y!=7) wall.observe(1,8,y,z);
            check(((wall.connectivity(scratch)&2)!=0)==(hole!=-1), "section aperture");
        }
        Portals graph = new Portals();
        Portals.Node center = null, rim = null, farRim = null, interior = null;
        for (int x=-2; x<=2; x++) for (int y=-2; y<=2; y++) for (int z=-2; z<=2; z++) {
            SectionMesh mesh = new SectionMesh(1,x*16,(y+3)*16,z*16);
            Arrays.fill(mesh.solid,-1L);
            mesh.filled = 4096;
            check(mesh.build(scratch) && mesh.paths==0, "full section");
            Portals.Node n = graph.add(mesh);
            if (y==0 && z==0 && x==0) center = n;
            if (y==0 && z==0 && x==-2) rim = n;
            if (y==0 && z==0 && x==2) farRim = n;
            if (y==-1 && z==0 && x==0) interior = n;
        }
        graph.update(-6,3,0);
        check(rim.visible && !center.visible, "sealed center");
        check(farRim.visible, "far boundary raster seam");
        check(interior.visible, "inner layer above the exposed floor");
        graph.update(0,3,0);
        check(center.visible, "camera inside section");
        graph.remove(rim);
        graph.update(-6,3,0);
        check(center.visible, "missing neighbor and seam");
        Portals.Node replacement = graph.add(new SectionMesh(2,0,48,0));
        graph.remove(center);
        graph.update(0,3,0);
        check(replacement.visible, "stale section removed replacement");
    }

    private static void streamOwnership() {
        Streams pool=new Streams();
        int[] src=new int[192];
        Arrays.fill(src,17);
        SectionMesh.Layer a=new SectionMesh.Layer(pool), b=new SectionMesh.Layer(pool);
        check(a.capture(src,96,12,7) && a.words.length==128, "round up detached stream");
        int[] first=a.words;
        Arrays.fill(src,29);
        check(b.capture(src,96,12,7) && first!=b.words && first[0]==17, "live worker alias");
        check(pool.copied==2*96*4 && pool.allocated==2*128*4, "capture accounting");
        a.release();
        a.release();
        check(pool.retained==128 && a.words==null, "double release");
        SectionMesh.Layer c=new SectionMesh.Layer(pool);
        Arrays.fill(src,37);
        check(c.capture(src,120,15,7) && c.words==first, "same bucket");
        check(c.words[119]==37 && b.words[95]==29 && pool.retained==0, "copy wrote stale data");
        check(pool.reused==128*4, "reuse accounting");
        c.release();
        b.release();
        int[] large=new int[Streams.MAX_WORDS+8];
        int kept=pool.retained;
        pool.recycle(pool.copy(large,large.length));
        check(pool.retained==kept, "retained oversize input");
        Streams full=new Streams();
        for(int i=0;i<12;i++) full.recycle(new int[Streams.MAX_WORDS]);
        check(full.retained==Streams.LIMIT, "scene budget");
        for(int i=0;i<8;i++) full.copy(large,Streams.MAX_WORDS);
        check(full.retained==0 && full.allocated==0, "did not reuse large streams");
        for(int i=0;i<32;i++) full.recycle(new int[64]);
        check(full.retained==16*64, "bucket budget");
    }

    public static void main(String[] args) {
        streamOwnership();
        geometry();
        SurfaceTest.run();
        transforms();
        ranges();
        visibility();
        System.out.println("Renderer geometry, allocation and visibility checks passed");
    }
}
