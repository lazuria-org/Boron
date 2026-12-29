import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/** Private Playtest input. Generate only disposable worlds with the original server. */
public final class HorizonCapture {
    private HorizonCapture() {}
    private static final int SIDE = 32, HALO = 2;

    private static void capture(int tx, int tz, long seed) throws Exception {
        int x0 = tx * SIDE - SIDE / 2, z0 = tz * SIDE - SIDE / 2;
        Path stage = Files.createTempDirectory(Paths.get("."), "tile-");
        String name = "overworld";
        ie storage = new ie(stage.toFile(), name, true);
        dj world = new dj(storage, name, seed, new kp());
        bl provider = world.o();
        for (int x = x0 - HALO; x < x0 + SIDE + HALO; x++)
            for (int z = z0 - HALO; z < z0 + SIDE + HALO; z++) {
                hi chunk = provider.c(x, z);
                if (chunk.j != x || chunk.k != z) throw new IllegalStateException("wrong location");
                while (world.f()) { /* drain light updates */ }
            }
        Path tile = Paths.get(tx + "_" + tz + ".tile");
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(
                stage.resolve("columns"), StandardOpenOption.CREATE_NEW))) {
            for (int cz = z0; cz < z0 + SIDE; cz++) for (int cx = x0; cx < x0 + SIDE; cx++) {
                if (!provider.a(cx, cz)) throw new IllegalStateException("evicted");
                hi chunk = provider.b(cx, cz);
                if (chunk.j != cx || chunk.k != cz || !chunk.n) throw new IllegalStateException("incomplete");
                for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    int top = 128, id = 0;
                    while (top > 0 && (id = chunk.a(x, top - 1, z)) == 0) top--;
                    if (id < 0 || id > 255) throw new IllegalStateException("bad id");
                    out.write(id);
                    out.write(top);
                }
            }
        } finally { kq.a(); }
        Files.move(stage.resolve("columns"), tile);
        System.out.println("verified " + tile);
    }

    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]);
        if (seed != 777777L) throw new IllegalArgumentException("expected the desktop fixture seed");
        for (int i = 1; i < args.length; i++) {
            String[] coords = args[i].split("_");
            capture(Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), seed);
        }
    }
}
