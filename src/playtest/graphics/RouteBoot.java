import java.nio.file.Paths;
import lazuria.launch.Launch;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.fabricmc.loader.impl.launch.knot.Knot;

public final class RouteBoot {
    public static void main(String[] args) throws Exception {
        if (args.length!=2 || !java.nio.file.Files.isRegularFile(Paths.get(args[0],".boron-disposable")) ||
                !java.nio.file.Files.isSameFile(Paths.get(args[0]),Paths.get(".")))
            throw new IllegalArgumentException("Run in the disposable .minecraft directory with .boron-disposable");
        Launch.prepare(Paths.get(args[0]), false);
        ClassLoader game = new Knot(EnvType.CLIENT).init(new String[] {"--gameDir", args[0]});
        FabricLauncherBase.getLauncher().addToClassPath(Paths.get(args[1],System.getProperty("fabric.runtimeMappingNamespace","intermediary")+".jar"));
        Thread.currentThread().setContextClassLoader(game);
        game.loadClass("RouteClient").getMethod("play").invoke(null);
    }
}
