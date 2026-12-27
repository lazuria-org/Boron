import java.nio.file.Files;
import java.nio.file.Paths;

/** Separate Java 8 process. The game, jar mods and driver share the system loader. */
public final class ClassicBoot {
    public static void main(String[] args) throws Exception {
        if (!Files.isRegularFile(Paths.get(".boron-disposable")))
            throw new IllegalArgumentException("Disposable game directory required");
        Class.forName("RouteClient").getMethod("play").invoke(null);
    }
}
