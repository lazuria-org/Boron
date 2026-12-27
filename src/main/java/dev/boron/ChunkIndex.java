package dev.boron;

import java.util.*;
import java.util.function.*;

/**
 * Small direct-mapped read cache in front of a provider's private HashMap.
 * The original table remains authoritative for iteration and all writes.
 * Only a non-null hit can answer a lookup. A mutable view permanently
 * disables the cache because a later edit through an iterator is invisible.
 */
public final class ChunkIndex extends HashMap<Object, Object> {
    private static final long serialVersionUID = 1L;
    private static final int SLOTS = 1024;
    private transient int[] keys = new int[SLOTS];
    private transient Object[] chunks = new Object[SLOTS];

    private static int slot(int key) {
        return (key ^ (key >>> 11)) & (SLOTS - 1);
    }

    public static Object read(Map<?, ?> map, int key) {
        if (!(map instanceof ChunkIndex)) return map.get(key);
        return ((ChunkIndex)map).lookup(key);
    }

    private Object lookup(int key) {
        Object[] cache = chunks;
        int i = slot(key);
        if (cache != null && keys[i] == key && cache[i] != null) return cache[i];
        return fill(key, i);
    }

    private Object fill(int key, int i) {
        Object value = super.get(key);
        if (chunks != null && value != null) {
            keys[i] = key;
            chunks[i] = value;
        }
        return value;
    }

    public static boolean present(Map<?, ?> map, int key) {
        if (map instanceof ChunkIndex) {
            ChunkIndex index = (ChunkIndex) map;
            int slot = slot(key);
            if (index.chunks != null && index.keys[slot] == key && index.chunks[slot] != null)
                return true;
        }
        return map.containsKey(Integer.valueOf(key));
    }

    private void invalidate(Object key) {
        if (chunks == null) return;
        if (key instanceof Integer) chunks[slot((Integer) key)] = null;
        else retire();
    }

    private void retire() {
        chunks = null;
        keys = null;
    }

    @Override public Object put(Object key, Object value) {
        invalidate(key);
        Object old = super.put(key, value);
        if (chunks != null && value != null) {
            int k = (Integer)key;
            keys[slot(k)] = k;
            chunks[slot(k)] = value;
        }
        return old;
    }
    @Override public Object remove(Object key) {
        invalidate(key);
        return super.remove(key);
    }
    @Override public boolean remove(Object key, Object value) {
        retire();
        return super.remove(key, value);
    }
    @Override public void clear() {
        if (chunks != null) Arrays.fill(chunks, null);
        super.clear();
    }

    // Unknown external mutators can re-enter the provider. Keep normal HashMap
    // behavior for the rest of this instance's life.
    @Override public Set<Map.Entry<Object,Object>> entrySet() { retire(); return super.entrySet(); }
    @Override public Set<Object> keySet() { retire(); return super.keySet(); }
    @Override public Collection<Object> values() { retire(); return super.values(); }
    @Override public Object clone() { retire(); return super.clone(); }
    @Override public void putAll(Map<?,?> data) { retire(); super.putAll(data); }
    @Override public Object putIfAbsent(Object k, Object v) { retire(); return super.putIfAbsent(k,v); }
    @Override public Object replace(Object k, Object v) { retire(); return super.replace(k,v); }
    @Override public boolean replace(Object k, Object a, Object b) { retire(); return super.replace(k,a,b); }
    @Override public void replaceAll(BiFunction<? super Object,? super Object,?> f) {
        retire();
        super.replaceAll(f);
    }
    @Override public Object compute(Object k, BiFunction<? super Object,? super Object,?> f) {
        retire();
        return super.compute(k,f);
    }
    @Override public Object computeIfAbsent(Object k, Function<? super Object,?> f) {
        retire();
        return super.computeIfAbsent(k,f);
    }
    @Override public Object computeIfPresent(Object k, BiFunction<? super Object,? super Object,?> f) {
        retire();
        return super.computeIfPresent(k,f);
    }
    @Override public Object merge(Object k, Object v, BiFunction<? super Object,? super Object,?> f) {
        retire();
        return super.merge(k,v,f);
    }
}
