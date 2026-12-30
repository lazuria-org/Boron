package dev.boron;

import java.util.*;

/**
 * Membership mirror for the stock server's ordered tick queue. The game still owns
 * the actual entries, priorities and deadlines. Split the table so one insertion
 * cannot trigger a rehash of the entire world.
 */
public final class ScheduledSet extends AbstractSet<Object> {
    private static final int BITS = 10;
    private final Object[][] parts = new Object[1 << BITS][];
    private final int[] counts = new int[parts.length];
    private int size;

    private static int key(Object value) {
        int h = value.hashCode();
        h = (h ^ (h >>> 16)) * 0x7feb352d;
        return h ^ (h >>> 15);
    }

    private static int locate(Object[] part, Object value, int h) {
        int mask = part.length - 1;
        int i = h & mask;
        while (part[i] != null && !value.equals(part[i])) i = (i + 1) & mask;
        return i;
    }

    @Override public int size() { return size; }

    @Override public boolean contains(Object value) {
        if (value == null) return false;
        int h = key(value);
        Object[] part = parts[h >>> (32 - BITS)];
        return part != null && part[locate(part, value, h)] != null;
    }

    @Override public boolean add(Object value) {
        int h = key(value);
        int id = h >>> (32 - BITS);
        Object[] part = parts[id];
        if (part == null) part = parts[id] = new Object[16];
        int pos = locate(part,value,h);
        if (part[pos] != null) return false;
        // Spread growth thresholds from 50% to just under 75% occupancy.
        if (counts[id] >= (part.length >>> 1) + ((part.length >>> 6) * (id & 15))) {
            Object[] larger = new Object[part.length * 2];
            for (Object old : part) {
                if (old != null) larger[locate(larger,old,key(old))] = old;
            }
            part = parts[id] = larger;
            pos = locate(part,value,h);
        }
        part[pos] = value;
        counts[id]++;
        size++;
        return true;
    }

    @Override public boolean remove(Object value) {
        if (value == null) return false;
        int h = key(value);
        int id = h >>> (32 - BITS);
        Object[] part = parts[id];
        if (part == null) return false;
        int pos = locate(part,value,h);
        if (part[pos] == null) return false;
        part[pos] = null;
        int mask = part.length - 1;
        // Close the gap without leaving tombstones in a long-running world.
        for (int i = (pos + 1) & mask; part[i] != null; i = (i + 1) & mask) {
            Object old = part[i];
            part[i] = null;
            part[locate(part,old,key(old))] = old;
        }
        counts[id]--;
        size--;
        return true;
    }

    @Override public void clear() {
        Arrays.fill(parts,null);
        Arrays.fill(counts,0);
        size = 0;
    }

    @Override public Iterator<Object> iterator() {
        // Time changes visit the members. Tick execution uses the separate ordered queue.
        ArrayList<Object> entries = new ArrayList<>(size);
        for (Object[] part : parts) {
            if (part != null) for (Object entry : part) if (entry != null) entries.add(entry);
        }
        return new Iterator<Object>() {
            private final Iterator<Object> it = entries.iterator();
            private Object current;
            @Override public boolean hasNext() { return it.hasNext(); }
            @Override public Object next() { return current = it.next(); }
            @Override public void remove() {
                if (current == null) throw new IllegalStateException();
                ScheduledSet.this.remove(current);
                current = null;
            }
        };
    }
}
