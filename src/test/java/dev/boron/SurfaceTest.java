package dev.boron;

import java.util.Arrays;

/** Decode with ordinary integer operations and compare each supplied triangle attribute. */
final class SurfaceTest {
    private static final int[] ORDER = {0, 1, 2, 0, 2, 3};
    private static final int[][] FACES = {
        {6,2,0,4}, {5,1,3,7}, {4,0,1,5}, {7,3,2,6}, {2,3,1,0}, {6,4,5,7}
    };

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static int position(SectionMesh.Layer layer, int index, int axis) {
        int[] data = layer.words;
        int code = data[index*4];
        if (code < 0) {
            int target = index-code;
            check(target >= layer.vertices() && target < layer.records, "invalid position reference");
            return data[target*4+axis];
        }
        float value;
        if ((code & (1<<30)) != 0) {
            value = ((code >>> (10*axis)) & 1023)/32f;
        } else {
            int start = (code >>> (12+5*axis)) & 31;
            value = start + ((code >>> (3*(index%4)+axis)) & 1);
        }
        return Float.floatToRawIntBits(value);
    }

    private static void roundTrip(int[] source, long[] cells, int expected) {
        SectionMesh.Layer layer = new SectionMesh.Layer();
        layer.mode = 4;
        check(layer.capture(source,source.length,source.length/8,7), "input");
        check(SurfaceMesh.build(layer,cells), "surface build");
        check(layer.faces == expected, "wrong count of ordinary faces");
        check(layer.records >= layer.vertices() && layer.records%4 == 0, "quad alignment");
        for (int i=0; i<layer.count; i++) {
            int v = i/6*4+ORDER[i%6];
            for (int axis=0; axis<3; axis++) {
                check(position(layer,v,axis)==source[i*8+axis], "position");
                check(layer.words[v*4+1+axis]==source[i*8+3+axis], "texture or color");
            }
        }
    }

    static void run() {
        int[] data = new int[48*6];
        long[] cells = new long[64];
        for (int p=0; p<4096; p++) {
            Arrays.fill(cells,0);
            cells[p>>6] = 1L << p;
            for (int face=0; face<6; face++) for (int v=0; v<6; v++) {
                int corner = FACES[face][ORDER[v]];
                int dst = face*48+v*8;
                for (int axis=0; axis<3; axis++) {
                    float offset = (p >> (4*axis)) & 15;
                    data[dst+axis] = Float.floatToRawIntBits(offset+((corner>>axis)&1));
                    data[dst+3+axis] = 1234567*(p+axis+corner);
                }
            }
            roundTrip(data,cells,6);
        }
        // A custom shape, an exact fractional vertex and a position outside the section.
        Arrays.fill(cells,0);
        data[0] = data[24] = Float.floatToRawIntBits(0.1f);
        data[8] = Float.floatToRawIntBits(0.5f);
        data[16] = data[32] = Float.floatToRawIntBits(-2.375f);
        roundTrip(data,cells,0);
        data[24]++;
        SectionMesh.Layer broken = new SectionMesh.Layer();
        broken.mode = 4;
        check(broken.capture(data,data.length,data.length/8,7) && !SurfaceMesh.build(broken,cells),
            "disagreeing triangle corners");
    }
}
