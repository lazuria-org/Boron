import java.io.BufferedOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/** Read a disposable save through Beta's own storage API. No provider fallback. */
public final class Surface {
    private Surface() {}

    private static int coverage(int id) {
        if (id == 0) return 1;
        if (id >= 8 && id <= 11) return 4;
        return dev.boron.Terrain.opaque(id) ? 2 : 8;
    }

    public static void main(String[] args) throws Exception {
        File save = new File(args[0]).getCanonicalFile();
        if (!new File(save, "level.dat").isFile()) throw new IllegalArgumentException("missing fixture");
        ie storage = new ie(save.getParentFile(), save.getName(), true);
        ct level = storage.c();
        if (level == null || level.b() != Long.parseLong(args[1])) throw new IllegalStateException("wrong seed");
        dj world = new dj(storage, save.getName(), level.b(), new kp());
        an disk = storage.a(world.t);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(
                Paths.get(args[2]), StandardOpenOption.CREATE_NEW))) {
            for (int cz = -12; cz <= 12; cz++) for (int cx = -12; cx <= 12; cx++) {
                hi chunk = disk.a(world, cx, cz);
                if (chunk == null || chunk.j != cx || chunk.k != cz || !chunk.n)
                    throw new IllegalStateException("missing or incomplete chunk " + cx + "," + cz);
                for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    int top = 128, id = 0;
                    while (top > 0 && (id = chunk.a(x, top - 1, z)) == 0) top--;
                    if (id < 0 || id > 255) throw new IllegalStateException("invalid block ID");
                    out.write(id);
                    out.write(top);
                    out.write(top);
                    out.write(coverage(id));
                }
            }
        } finally {
            kq.a();
        }
    }
}
