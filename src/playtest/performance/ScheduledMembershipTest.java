import dev.boron.ScheduledSet;
import java.util.*;

/** Model the private tick membership table using an ordinary Java set as the control. */
public final class ScheduledMembershipTest {
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("scheduled set disagrees with HashSet");
    }

    private static final class Collision {
        final int id;
        Collision(int id) { this.id = id; }
        @Override public int hashCode() { return 123; }
        @Override public boolean equals(Object other) {
            return other instanceof Collision && id == ((Collision)other).id;
        }
    }

    public static void main(String[] args) {
        Set<Object> original = new HashSet<>();
        Set<Object> candidate = new ScheduledSet();
        Random random = new Random(173);
        for (int i = 0; i < 1000000; i++) {
            Integer key = random.nextInt(100000) - 50000;
            if (random.nextBoolean()) check(original.add(key) == candidate.add(key));
            else check(original.remove(key) == candidate.remove(key));
            check(original.size() == candidate.size());
            check(original.contains(key) == candidate.contains(key));
        }
        check(original.equals(candidate) && candidate.equals(original));
        Iterator<Object> iterator = candidate.iterator();
        while (iterator.hasNext()) {
            Object value = iterator.next();
            iterator.remove();
            check(!candidate.contains(value));
        }
        check(candidate.isEmpty());
        for (int i = 0; i < 512; i++) check(candidate.add(new Collision(i)));
        for (int i = 0; i < 512; i += 2) check(candidate.remove(new Collision(i)));
        for (int i = 0; i < 512; i++) check(candidate.contains(new Collision(i)) == (i % 2 != 0));
        candidate.clear();
        check(candidate.isEmpty() && candidate.add(Integer.MIN_VALUE));
        System.out.println("Scheduled membership matched 1000000 operations and a 512-key collision cluster");
    }
}
