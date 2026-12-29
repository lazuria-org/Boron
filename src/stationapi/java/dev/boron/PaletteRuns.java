package dev.boron;

import java.util.Arrays;

/** Expand complete 16-voxel words using the current section's live remap.
 * A zero in that table belongs to StationAPI's palette insertion path. */
public final class PaletteRuns {
    private PaletteRuns() {}

    public static int expand(long[] words,int start,short[] remap,short[] out) {
        if (remap.length!=16 || words.length!=256 || out.length!=4096) return 0;
        int word=start;
        while (word<words.length) {
            long packed=words[word];
            int offset=word<<4;
            int first=(int)packed&15;
            if (packed==0x1111111111111111L*first) {
                int id=remap[first];
                if (id==0) break;
                do { word++; } while (word<words.length && words[word]==packed);
                Arrays.fill(out,offset,word<<4,(short)(id-1));
            } else {
                for (int j=0;j<16;j++) {
                    int id=remap[(int)packed&15];
                    // Let the original loop redo this word and resolve the new
                    // entry. Only already-resolved indices can have been written.
                    if (id==0) return word-start;
                    out[offset+j]=(short)(id-1);
                    packed>>>=4;
                }
                word++;
            }
        }
        return word-start;
    }
}
