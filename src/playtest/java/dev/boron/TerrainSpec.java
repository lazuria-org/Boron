package dev.boron;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class TerrainSpec extends PlaytestSpec {
    @Override protected void define() {
        test("one exposed face keeps a cube at a negative section boundary", () -> {
            int[][] offsets = {{-1,0,0},{1,0,0},{0,-1,0},{0,1,0},{0,0,-1},{0,0,1}};
            for (int[] d : offsets) for (int open : new int[]{0,8,18,20,44,85,255,4096}) {
                Terrain.Blocks blocks = (x,y,z) ->
                        x == -16+d[0] && y == 63+d[1] && z == -1+d[2] ? open : 1;
                expect(Terrain.sample(blocks,-16,63,-1)).toEqual(1);
            }
        });
        test("only the mesh lookup treats a buried cube as empty", () -> {
            int[] neighbor = {7};
            Terrain.Blocks blocks = (x,y,z) -> x == 16 ? neighbor[0] : 4;
            expect(Terrain.sample(blocks,15,32,0)).toEqual(0);
            expect(blocks.at(15,32,0)).toEqual(4);
            neighbor[0] = 20;
            expect(Terrain.sample(blocks,15,32,0)).toEqual(4);
            neighbor[0] = 2;
            expect(Terrain.sample(blocks,15,32,0)).toEqual(0);
        });
        test("skipping a cube preserves the sky light observation at its center", () -> {
            int[] reads = {0};
            Terrain.Blocks blocks = new Terrain.Blocks() {
                public int at(int x, int y, int z) { return 1; }
                public float brightness(int x, int y, int z) {
                    if (x != 15 || y != 70 || z != -1) throw new AssertionError("wrong light sample");
                    reads[0]++;
                    return 1;
                }
            };
            expect(Terrain.sample(blocks,15,70,-1)).toEqual(0);
            expect(reads[0]).toEqual(1);
        });
        test("height limits and unknown blocks never trigger extra reads", () -> {
            for (int[] cell : new int[][]{{0,1},{127,1},{42,0},{42,54},{42,255},{42,4096}}) {
                Terrain.Blocks blocks = (x,y,z) -> {
                    if (x != 0 || y != cell[0] || z != 0) throw new AssertionError("neighbor read");
                    return cell[1];
                };
                expect(Terrain.sample(blocks,0,cell[0],0)).toEqual(cell[1]);
            }
        });
    }
}
