import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/** Exercise the stock entry's equality and tie order separately from table occupancy. */
public final class ScheduledTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        File root = new File(args[0]);
        if (!root.mkdir()) throw new AssertionError("new home required");
        dj world = new dj(new ie(root,"trial",true),"trial",173L,new kp());
        Field members = dj.class.getDeclaredField("F");
        Field sorted = dj.class.getDeclaredField("E");
        members.setAccessible(true);
        sorted.setAccessible(true);
        Set<Integer> hashes = new HashSet<>();
        Set<ki> active = (Set<ki>)members.get(world);
        TreeSet<ki> order = (TreeSet<ki>)sorted.get(world);
        System.out.println("MEMBERS " + active.getClass().getName());
        check(active.isEmpty() && order.isEmpty());
        Random rand = new Random(173);
        int offered = 0;
        for (int z = 1280; z < 14800; z += 320) {
            for (int x = -256; x < 512; x++) {
                for (int id = 12; id <= 13; id++) {
                    ki entry = new ki(x, 64, z, id).a(rand.nextInt(16));
                    ki duplicate = new ki(x, 64, z, id).a(400);
                    check(entry.equals(duplicate) && entry.hashCode() == duplicate.hashCode());
                    check(!entry.equals(new ki(x, 65, z, id)));
                    check(active.add(entry) && !active.add(duplicate));
                    check(order.add(entry));
                    hashes.add(entry.hashCode());
                    offered++;
                }
            }
        }
        check(active.size() == offered);
        world.b(2000L);
        try (DataOutputStream trace = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[1])))) {
            long last = Long.MIN_VALUE;
            while (!order.isEmpty()) {
                ki entry = order.pollFirst();
                check(entry.e >= last);
                last = entry.e;
                check(active.remove(new ki(entry.a, entry.b, entry.c, entry.d)));
                trace.writeInt(entry.a);
                trace.writeInt(entry.b);
                trace.writeInt(entry.c);
                trace.writeInt(entry.d);
                trace.writeLong(entry.e);
            }
        }
        check(active.isEmpty() && offered == 66048);
        System.out.println("BUCKET_KEYS " + hashes.size());
    }
}
