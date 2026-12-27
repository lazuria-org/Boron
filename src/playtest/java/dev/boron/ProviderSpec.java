package dev.boron;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class ProviderSpec extends PlaytestSpec {
    @Override protected void define() {
        test("chunks on both sides of a negative boundary are independent", () -> {
            ChunkIndex map = new ChunkIndex();
            map.put(-1, "west");
            map.put(0, "east");
            expect(ChunkIndex.read(map, -1)).toEqual("west");
            map.remove(-1);
            expect(ChunkIndex.present(map, -1)).toEqual(false);
            expect(ChunkIndex.read(map, 0)).toEqual("east");
        });
        test("a mod keeps a mutable view across a read", () -> {
            ChunkIndex map = new ChunkIndex();
            map.put(17, "old");
            java.util.Map.Entry<Object,Object> entry = map.entrySet().iterator().next();
            expect(ChunkIndex.read(map,17)).toEqual("old");
            entry.setValue("new");
            expect(ChunkIndex.read(map,17)).toEqual("new");
        });
        test("touching the clip plane differs from crossing it", () -> {
            float[][] planes = new float[6][4];
            for (float[] plane : planes) plane[0] = 1;
            expect(Visibility.visible(planes, -1,-1,-1,0,1,1)).toEqual(false);
            expect(Visibility.visible(planes, -1,-1,-1,0.001,1,1)).toEqual(true);
        });
    }
}
