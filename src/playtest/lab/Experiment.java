import dev.boron.ChunkIndex;
import dev.boron.Visibility;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** JVM driver. The original clipping predicate is called as a black box. */
public final class Experiment {
    private final Random random;
    private final float[][] planes;
    private final MethodHandle reference;
    private final MethodHandle candidate;
    private static volatile long escape;

    private Experiment(long seed, boolean boxes) throws Exception {
        random = new Random(seed);
        if (!boxes) {
            planes = null;
            reference = candidate = null;
            return;
        }
        Class<?> type = Class.forName("dr");
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object oracle = constructor.newInstance();
        Field field = type.getDeclaredField("a");
        field.setAccessible(true);
        planes = (float[][])field.get(oracle);
        Class<?> d = double.class;
        Method m = type.getDeclaredMethod("a", d,d,d,d,d,d);
        m.setAccessible(true);
        reference = MethodHandles.lookup().unreflect(m).bindTo(oracle);
        Method v = Visibility.class.getMethod("visible", float[][].class, d,d,d,d,d,d);
        candidate = MethodHandles.lookup().unreflect(v).bindTo(planes);
    }

    private void varyPlanes(int trial) {
        for (int p = 0; p < 6; p++) {
            float[] row = planes[p];
            for (int j = 0; j < 3; j++) {
                float axis = p / 2 == j ? (p % 2 == 0 ? 1 : -1) : 0;
                row[j] = trial % 2 == 0 ? axis : random.nextFloat() * 2 - 1;
            }
            row[3] = trial % 3 == 0 ? 0 : 64;
        }
    }

    private void boxes(int trial) throws Throwable {
        varyPlanes(trial);
        int changed = 0, mutant = 0;
        double[] rare = {Double.NaN, 0, -0.0, Double.MAX_VALUE, Double.NEGATIVE_INFINITY,
                         Double.POSITIVE_INFINITY, Double.MIN_VALUE, 0.0000000001};
        for (int i = 0; i < 8192; i++) {
            double x = random.nextInt(256)-128, y = random.nextInt(256)-128, z = random.nextInt(256)-128;
            double a = x + random.nextInt(64) - 8;
            double b = y + random.nextInt(64) - 8;
            double c = z + random.nextInt(64) - 8;
            if (i < 64) { x = rare[i / 8]; a = rare[i % 8]; y = z = -1; b = c = 1; }
            boolean expected = (boolean)reference.invokeExact(x,y,z,a,b,c);
            boolean actual = (boolean)candidate.invokeExact(x,y,z,a,b,c);
            if (expected != actual) {
                if (changed++ == 0) System.err.println("box " + trial + " offset " + i);
            }
            // Defect: using the minimum corner alone discards intersecting boxes.
            if (expected != (boolean)candidate.invokeExact(x,y,z,x,y,z)) mutant++;
        }
        System.out.println(trial + "\t0\t" + changed + "\t" + mutant);
    }

    private void chunks(int trial) {
        Map<Object,Object> oracle = new HashMap<>();
        ChunkIndex index = new ChunkIndex();
        int changed = 0, mutant = 0;
        for (int j = 0; j < 8192; j++) {
            int k = random.nextInt(64) * 64 - 2048;
            Object stale = ChunkIndex.read(index,k);
            String value = j % 7 == 0 ? null : Integer.toString(j);
            switch (random.nextInt(16)) {
                case 0: oracle.remove(k); index.remove(k); break;
                case 1:
                    if (j > 8170) { oracle.keySet().remove(k); index.keySet().remove(k); }
                    break;
                case 2:
                    if (j > 8180) { oracle.clear(); index.clear(); }
                    break;
                case 3: case 4: case 5: oracle.put(k,value); index.put(k,value); break;
                default: break;
            }
            if (oracle.get(k) != ChunkIndex.read(index,k)
                    || oracle.containsKey(k) != ChunkIndex.present(index,k)) changed++;
            if (oracle.get(k) != stale) mutant++;
        }
        System.out.println(trial + "\t0\t" + changed + "\t" + mutant);
    }

    private static int key(int n, boolean spatial) {
        return spatial ? ((n >>> 5) << 16) | (n & 31) : n + 50000;
    }

    private void bench(boolean boxes, boolean fast, boolean terrain) throws Throwable {
        final int count = 16384;
        int[] keys = new int[count];
        double[] points = new double[3 * count];
        Map<Object,Object> index = fast ? new ChunkIndex() : new HashMap<>();
        for (int i = 0; i < 1024; i++) index.put(key(i, terrain),i);
        for (int i = 0; i < count; i++) {
            keys[i] = key((i / 128 * 16 + random.nextInt(16)) & 1023, terrain);
            for (int j = 0; j < 3; j++) points[3*i+j] = random.nextInt(256)-128;
        }
        if (boxes) varyPlanes(1);
        MethodHandle test = fast ? candidate : reference;
        for (int sample = boxes ? -240 : -1600; sample < 101; sample++) {
            long sum = 0;
            long start = System.nanoTime();
            if (boxes) {
                for (int i = 0; i < points.length; i += 3) {
                    double x = points[i], y = points[i+1], z = points[i+2];
                    if ((boolean)test.invokeExact(x,y,z,x+16,y+16,z+16)) sum += i+1;
                }
            } else {
                for (int key : keys) sum += (Integer)(fast ? ChunkIndex.read(index,key) : index.get(key));
            }
            long elapsed = System.nanoTime() - start;
            escape = sum;
            if (sample >= 0) System.out.println(sample + "\t" + elapsed + "\t" + sum);
        }
    }

    public static void main(String[] args) throws Throwable {
        if ("saves".equals(args[2])) {
            long seed=Long.parseLong(args[1]);
            if ("chamber".equals(args[0])) SaveExperiment.chamber(seed);
            else SaveExperiment.bench(seed,"candidate".equals(args[0]));
            return;
        }
        if ("terrain".equals(args[2]) && "chamber".equals(args[0])) {
            // The StationAPI build only ships the shared experiments.
            Class.forName("TerrainOracle").getDeclaredMethod("run",long.class).invoke(null,Long.parseLong(args[1]));
            return;
        }
        boolean boxes = args[2].equals("visibility");
        if (!boxes && !args[2].equals("chunks") && !args[2].equals("linear")) throw new IllegalArgumentException(args[2]);
        Experiment run = new Experiment(Long.parseLong(args[1]), boxes);
        if ("chamber".equals(args[0])) {
            for (int trial = 0; trial < 128; trial++) {
                if (boxes) run.boxes(trial);
                else run.chunks(trial);
            }
        } else run.bench(boxes, "candidate".equals(args[0]), args[2].equals("chunks"));
    }
}
