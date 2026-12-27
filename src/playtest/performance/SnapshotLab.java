import dev.boron.Terrain;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Find buried cells using a private snapshot. Boundary cells stay with the game. */
final class SnapshotLab {
    private static final int N=16*128*16;
    private static final int WORDS=N/16;
    private static final int WIDTH=128;
    private static int id(byte[] b,int x,int y,int z) { return b[x*2048+z*128+y]&255; }

    // Return one bit per cell, grouped along X. The scalar and parallel
    // implementations must agree on every bit, not just cardinality.
    private static int[] scalar(byte[] b) {
        int[] mask=new int[WORDS];
        for(int z=1;z<15;z++) for(int y=1;y<127;y++) for(int x=1;x<15;x++) {
            if(Terrain.cube(id(b,x,y,z)) && Terrain.opaque(id(b,x-1,y,z))
                    && Terrain.opaque(id(b,x+1,y,z)) && Terrain.opaque(id(b,x,y-1,z))
                    && Terrain.opaque(id(b,x,y+1,z)) && Terrain.opaque(id(b,x,y,z-1))
                    && Terrain.opaque(id(b,x,y,z+1))) mask[z*WIDTH+y]|=1<<x;
        }
        return mask;
    }

    private static int[] rows(byte[] b) {
        int[] mask=new int[WORDS], solid=new int[WORDS];
        for(int x=0;x<16;x++) {
            int bit=1<<x;
            for(int p=0;p<WORDS;p++) {
                int block=b[x*WORDS+p]&255;
                if(Terrain.cube(block)) mask[p]|=bit;
                if(Terrain.opaque(block)) solid[p]|=bit;
            }
        }
        Arrays.fill(mask,0,WIDTH,0);
        Arrays.fill(mask,WORDS-WIDTH,WORDS,0);
        for(int z=1;z<15;z++) {
            int off=z*WIDTH;
            mask[off]=mask[off+127]=0;
            for(int y=1;y<127;y++) {
                int k=off+y;
                mask[k]&=(solid[k]<<1)&(solid[k]>>>1)&solid[k-1]&solid[k+1]
                        &solid[k-WIDTH]&solid[k+WIDTH];
            }
        }
        return mask;
    }

    private static void load(Path path,List<byte[]> blocks) throws Exception {
        Path copy=Files.createTempFile("boron-region",".mcr");
        Files.copy(path,copy,StandardCopyOption.REPLACE_EXISTING);
        jx region=new jx(copy.toFile());
        try {
            for(int n=0;n<1024;n++) if(region.c(n%32,n/32)) {
                try(DataInputStream in=region.a(n%32,n/32)) {
                    byte[] chunk=ag.a((DataInput)in).k("Level").j("Blocks");
                    if(chunk.length!=N) throw new IOException("missing cells");
                    blocks.add(chunk);
                }
            }
        } finally {region.b(); Files.delete(copy);}
    }

    public static void main(String[] args) throws Exception {
        List<byte[]> inputs=new ArrayList<>();
        for(String arg:args) load(Paths.get(arg),inputs);
        if(inputs.isEmpty()) throw new IllegalStateException("missing inputs");
        List<int[]> reference=new ArrayList<>();
        long cells=0;
        for(byte[] b:inputs) {
            int[] bits=scalar(b);
            reference.add(bits);
            for(int row:bits)cells+=Integer.bitCount(row);
        }
        if(cells==0) throw new AssertionError("no buried blocks");
        System.out.println("chunks="+inputs.size()+" buried="+cells);
        ExecutorService pool=Executors.newFixedThreadPool(4);
        try {
            for(int pass=-8;pass<20;pass++)for(int k=0;k<4;k++) {
                int mode=(pass+k+8)%4;
                List<Future<int[]>> tasks=new ArrayList<>();
                int[][] output=new int[inputs.size()][];
                long start=System.nanoTime();
                for(int i=0;i<inputs.size();i++) {
                    byte[] bytes=inputs.get(i);
                    if(mode==0) output[i]=scalar(bytes);
                    else if(mode==1) output[i]=rows(bytes);
                    else {
                        byte[] copy=bytes.clone();
                        tasks.add(pool.submit(()->mode==2 ? scalar(copy) : rows(copy)));
                    }
                }
                long posted=System.nanoTime();
                for(int i=0;i<tasks.size();i++) output[i]=tasks.get(i).get();
                long end=System.nanoTime();
                for(int i=0;i<output.length;i++) if(!Arrays.equals(output[i],reference.get(i)))
                    throw new AssertionError("changed classification in "+i);
                if(pass>=0)System.out.println(pass+" "+mode+" "+(posted-start)+" "+(end-start));
            }
        } finally {pool.shutdownNow();}
    }
}
