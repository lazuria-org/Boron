import java.nio.file.Path;
import java.nio.file.Paths;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.fabricmc.loader.impl.launch.knot.Knot;

/** Two isolated JVMs. Both run the pack and take the ordinary game connection path. */
public final class PeerBoot {
    public static void main(String[] args) throws Exception {
        boolean host="host".equals(args[0]);
        if (host) System.setProperty("lazuria.host.mode","dedicated");
        Path home=Paths.get("").toAbsolutePath();
        lazuria.launch.Launch.prepare(home,false);
        ClassLoader game=new Knot(EnvType.CLIENT).init(new String[]{"--gameDir",home.toString()});
        FabricLauncherBase.getLauncher().addToClassPath(Paths.get(args[1]));
        Thread.currentThread().setContextClassLoader(game);
        if (host) {
            Class.forName("net.minecraft.client.Minecraft",false,game);
            game.loadClass("lazuria.multiplayer.game.server.DedicatedHost")
                    .getMethod("main",String[].class).invoke(null,(Object)new String[0]);
        } else {
            game.loadClass("probe.Peer$Client").getMethod("play").invoke(null);
        }
    }
}
