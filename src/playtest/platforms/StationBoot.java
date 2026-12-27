import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

/** Boot Babric with the intermediary driver outside the mods directory. */
public final class StationBoot {
    public static void main(String[] args) throws Exception {
        if (!Files.isRegularFile(Path.of(".boron-disposable")) || args.length!=1)
            throw new IllegalArgumentException("Disposable game directory and driver required");
        ClassLoader game=new Knot(EnvType.CLIENT).init(new String[]{"--gameDir",Path.of("").toAbsolutePath().toString()});
        Thread.currentThread().setContextClassLoader(game);
        FabricLauncherBase.getLauncher().addToClassPath(Path.of(args[0]).toAbsolutePath());
        game.loadClass("RouteClient").getMethod("play").invoke(null);
    }
}
