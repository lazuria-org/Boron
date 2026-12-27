package dev.boron;

import java.util.Map;
import java.util.TreeMap;

/** Vertex offsets in a single GPU page. Rejoin both neighbors as soon as a range retires. */
final class Ranges {
    private final TreeMap<Integer,Integer> holes = new TreeMap<>();
    final int capacity;
    int used;

    Ranges(int capacity) {
        this.capacity = capacity;
        holes.put(0,capacity);
    }

    int take(int count) {
        if (count <= 0) throw new IllegalArgumentException();
        if (count > capacity-used) return -1;
        Map.Entry<Integer,Integer> fit = null;
        for (Map.Entry<Integer,Integer> gap : holes.entrySet()) {
            if (gap.getValue() >= count) {
                fit = gap;
                break;
            }
        }
        if (fit == null) return -1;
        int start = fit.getKey(), remaining = fit.getValue()-count;
        holes.remove(start);
        if (remaining > 0) holes.put(start+count,remaining);
        used += count;
        return start;
    }

    void give(int first, int count) {
        if (count<=0 || first<0 || first>capacity-count || used<count) throw new IllegalArgumentException();
        Map.Entry<Integer,Integer> left = holes.floorEntry(first), right = holes.ceilingEntry(first);
        int start = first, end = first+count;
        if (left!=null && left.getKey()+left.getValue()>first || right!=null && right.getKey()<end)
            throw new IllegalArgumentException("overlapping range");
        if (left!=null && left.getKey()+left.getValue()==start) {
            start = left.getKey();
            holes.remove(start);
        }
        if (right!=null && right.getKey()==end) {
            end += right.getValue();
            holes.remove(right.getKey());
        }
        holes.put(start,end-start);
        used -= count;
    }
}
