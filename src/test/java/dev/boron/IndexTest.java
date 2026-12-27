package dev.boron;

import java.util.*;

/** A mod can use the provider as an ordinary Map. Test every writable escape. */
public final class IndexTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static void mutate(java.util.function.Consumer<ChunkIndex> f) {
        ChunkIndex map = new ChunkIndex();
        map.put(19, "before");
        check("before".equals(ChunkIndex.read(map,19)));
        f.accept(map);
        check(ChunkIndex.read(map,19) == map.get(19));
        check(!"before".equals(map.get(19)));
        check(ChunkIndex.present(map,19) == map.containsKey(19));
    }
    public static void main(String[] args) {
        mutate(m -> m.keySet().remove(19));
        mutate(m -> m.values().clear());
        mutate(m -> m.entrySet().iterator().next().setValue("after"));
        mutate(m -> m.put(19,null));
        mutate(m -> m.remove(19,"before"));
        mutate(m -> m.replace(19,"after"));
        mutate(m -> m.replace(19,"before","after"));
        mutate(m -> m.replaceAll((k,v) -> "after"));
        mutate(m -> m.putAll(Collections.singletonMap(19,"after")));
        mutate(m -> m.merge(19,"after",(old,v) -> v));
        mutate(m -> m.compute(19,(k,v) -> "after"));
        mutate(m -> m.computeIfPresent(19,(k,v) -> "after"));
        mutate(m -> { m.clear(); m.putIfAbsent(19,"after"); });
        mutate(m -> { m.remove(19); m.computeIfAbsent(19,k -> "after"); });
        mutate(m -> { Map<?,?> copy = (Map<?,?>)m.clone(); m.clear(); check("before".equals(copy.get(19))); });
        Map<Integer,String> external = new TreeMap<>();
        external.put(19,"mod");
        check(ChunkIndex.present(external,19) && "mod".equals(ChunkIndex.read(external,19)));
        System.out.println("Map compatibility passed");
    }
}
