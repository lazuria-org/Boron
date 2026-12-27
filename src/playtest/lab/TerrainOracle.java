import dev.boron.Terrain;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Random;

/** Ask the original Beta client which faces a full cube exposes to a neighboring block. */
final class TerrainOracle implements Terrain.Blocks {
    private static final int[] CENTERS = {1,3,4,12,13,14,15,16,21,24};
    private static final int[] NEIGHBORS = {1,2,3,4,7,12,13,14,15,16,21,24};
    private static final int[] OPEN = {0,8,9,10,11,18,20,31,37,44,50,65,66,78,85};
    private final boolean[][][] exposed = new boolean[256][6][256];
    private final int[] neighbor = new int[6];
    private int center, x, y, z, lightReads;

    private TerrainOracle() throws Exception {
        Class<?> view = Class.forName("xp");
        Class<?> block = Class.forName("uu");
        Object[] blocks = (Object[])block.getField("m").get(null);
        Method solid = block.getMethod("c");
        Method face = block.getMethod("b",view,int.class,int.class,int.class,int.class);
        for (int n = 0; n < blocks.length; n++) {
            if (n != 0 && blocks[n] == null) continue;
            boolean closed = n != 0 && (boolean)solid.invoke(blocks[n]);
            Object oneNeighbor = Proxy.newProxyInstance(view.getClassLoader(), new Class<?>[]{view},
                (proxy,method,args) -> {
                    if (!method.getName().equals("g")) throw new AssertionError(method);
                    return closed;
                });
            for (int id : CENTERS) for (int side = 0; side < 6; side++)
                exposed[id][side][n] = (boolean)face.invoke(blocks[id],oneNeighbor,0,64,0,side);
        }
    }

    public int at(int a, int b, int c) {
        int dx = a-x, dy = b-y, dz = c-z;
        if (dx == 0 && dy == 0 && dz == 0) return center;
        if (Math.abs(dx)+Math.abs(dy)+Math.abs(dz) != 1) throw new AssertionError("non-adjacent read");
        if (dy != 0) return neighbor[dy < 0 ? 0 : 1];
        if (dz != 0) return neighbor[dz < 0 ? 2 : 3];
        return neighbor[dx < 0 ? 4 : 5];
    }

    @Override public float brightness(int a, int b, int c) {
        if (a != x || b != y || c != z) throw new AssertionError("wrong light sample");
        lightReads++;
        return 0;
    }

    private void cohort(Random random, int trial) {
        int differences = 0, mutant = 0;
        for (int i = 0; i < 8192; i++) {
            center = CENTERS[random.nextInt(CENTERS.length)];
            x = random.nextInt(64)*16 - 512 + (i & 15);
            z = random.nextInt(64)*16 - 512 + ((i >> 4) & 15);
            y = (i >> 6) & 127;
            for (int k = 0; k < 6; k++) neighbor[k] = NEIGHBORS[random.nextInt(NEIGHBORS.length)];
            int gap = random.nextInt(8);
            if (gap < 6) neighbor[gap] = OPEN[random.nextInt(OPEN.length)];
            if (y == 0) neighbor[0] = 0;
            if (y == 127) neighbor[1] = 0;
            int wanted = 0;
            for (int k = 0; k < 6; k++) if (exposed[center][k][neighbor[k]]) wanted |= 1 << k;
            lightReads = 0;
            int result = Terrain.sample(this,x,y,z);
            // A retained cube still goes through the original renderer.
            if (result == 0 ? wanted != 0 || lightReads != 1 : result != center || lightReads != 0)
                differences++;
            // Deliberately seal one face even when the neighbor is transparent.
            int side = trial % 6;
            int before = neighbor[side];
            neighbor[side] = 1;
            if (wanted != 0 && Terrain.sample(this,x,y,z) == 0) mutant++;
            neighbor[side] = before;
        }
        System.out.println(trial + "\t0\t" + differences + "\t" + mutant);
    }

    static void run(long seed) throws Exception {
        PrintStream output = System.out;
        TerrainOracle oracle;
        // Beta prints recipe counts during class initialization. Keep the result stream numeric.
        try {
            System.setOut(System.err);
            oracle = new TerrainOracle();
        } finally { System.setOut(output); }
        Random random = new Random(seed);
        for (int i = 0; i < 128; i++) oracle.cohort(random,i);
    }
}
