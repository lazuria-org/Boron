import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** JDK 21 desktop fixture. No launcher profile, real game home or network login. */
final class Desktop {
    private static Path input(String name) throws IOException {
        String path=System.getenv(name);
        if (path==null || path.isEmpty()) throw new IllegalArgumentException("Set "+name);
        return Path.of(path).toRealPath();
    }
    private final Path client=input("WL_REFERENCE_JAR"), natives=input("BORON_NATIVES");
    private final Path libs=input("BABRIC_LIBS"), api=input("STATION_API"), mods=input("CLASSIC_LIBS");
    private final Path driver=input("BORON_DRIVER"), seed=input("BORON_STARTER");
    private final Path java8=input("GAME_JDK").resolve("bin/java");
    private final Path java21=Path.of(System.getProperty("java.home"),"bin/java");
    private final Path root=Files.createTempDirectory("boron-clients-");
    private Path classic=Path.of("build/dist/boron-classic.jar").toRealPath();
    private final Path station=Path.of("build/dist/boron-stationapi.jar").toRealPath();

    private final boolean local;
    private Desktop(boolean local) throws IOException { this.local=local; System.out.println(root); }

    private Path run(String mode,boolean candidate) throws Exception {
        boolean babric=mode.startsWith("babric"), forge=mode.startsWith("forge");
        boolean field=mode.equals("classic-field"), stock=mode.equals("classic") || mode.startsWith("reload");
        boolean stream=mode.equals("stream");
        int view=stock || stream ? 0 : field ? 2 : 3;
        Path trial=Files.createDirectory(root.resolve(mode+(candidate ? "-on" : "-off")));
        Path game=Files.createDirectory(trial.resolve(".minecraft"));
        Files.createFile(game.resolve(".boron-disposable"));
        Files.createDirectory(game.resolve("mods"));
        Files.writeString(game.resolve("options.txt"),"music:0.0\nsound:0.0\nviewDistance:"+view+"\nfpsLimit:0\n");
        // Clone the exact starter for every arm, including the field scene. Independent
        // world generation can spawn different actors before the first tick.
        {
            if (!Files.isRegularFile(seed.resolve("level.dat"))) throw new IOException("Expected a starter save");
            Path copy=Files.createDirectory(game.resolve("saves")).resolve("world");
            try (var files=Files.walk(seed)) {
                for (Path file : files.toList()) {
                    if (Files.isSymbolicLink(file)) throw new IOException("Symlink in starter");
                    Files.copy(file,copy.resolve(seed.relativize(file)));
                }
            }
        }
        var args=new ArrayList<>(List.of((babric ? java21 : java8).toString(),"-Xms256m","-Xmx1900m",
                "-XX:ActiveProcessorCount=3","-XX:+UseSerialGC","-Djava.awt.headless=false",
                "-Dfabric.gameVersion=b1.7.3","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=1",
                "-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=1","-Duser.home="+trial,
                "-Djava.library.path="+natives,"-Dorg.lwjgl.librarypath="+natives,
                "-Dscene.view="+view,"-Dscene."+(stream ? "stream" : field ? "field" : stock ? "stock" : "standalone")+"=true"));
        if (mode.startsWith("reload")) args.addAll(List.of("-Dscene.rebuild=true","-Dscene.frozen=true"));
        if (field || mode.endsWith("-frozen")) args.add("-Dscene.frozen=true");
        if (babric) {
            Files.copy(api,game.resolve("mods").resolve(api.getFileName()));
            if (candidate) Files.copy(station,game.resolve("mods").resolve(station.getFileName()));
            for (String pkg : List.of("java.base/java.lang","java.base/java.util","java.base/java.io",
                    "java.base/java.nio","java.desktop/sun.awt","java.desktop/sun.java2d"))
                args.add("--add-opens="+pkg+"=ALL-UNNAMED");
            if (File.separatorChar=='\\') args.add("--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED");
            args.addAll(List.of("-cp",driver.resolve("knot")+File.pathSeparator+libs+File.separator+"*"+
                    File.pathSeparator+client,"StationBoot",driver.resolve("babric.jar").toString()));
        } else {
            var cp=new ArrayList<Path>();
            if (forge) {
                Files.copy(driver.resolve("probe.jar"),game.resolve("mods/probe.jar"));
                for (String jar : List.of("forge.jar","mp.jar","ml.jar")) cp.add(mods.resolve(jar));
            } else if (mode.startsWith("modloader")) {
                Files.copy(driver.resolve("loaderprobe.jar"),game.resolve("mods/loaderprobe.jar"));
                cp.add(mods.resolve("ml.jar"));
            }
            if (candidate) {
                Path agent=Files.createDirectory(game.resolve("agent")).resolve(classic.getFileName());
                Files.copy(classic,agent);
                if (local) {
                    Path jar=Files.createDirectory(game.resolve("jarmods")).resolve("boron-local.jar");
                    var prepare=new ArrayList<>(List.of(java8.toString(),"-jar",agent.toString(),
                            "prepare",jar.toString(),client.toString()));
                    for (Path layer : cp) prepare.add(layer.toString());
                    Process install=new ProcessBuilder(prepare).redirectErrorStream(true)
                            .redirectOutput(trial.resolve("prepare").toFile()).start();
                    if (install.waitFor()!=0) throw new IOException("Preparation failed in "+trial);
                    args.add("-verbose:class");
                    cp.add(0,jar);
                } else args.add("-javaagent:"+agent+"=client");
            }
            cp.addAll(List.of(driver.resolve("boot8"),driver.resolve("clientOfficial.jar"),libs.resolve("lwjgl.jar"),
                    libs.resolve("lwjgl_util-2.9.3.jar"),libs.resolve("jinput.jar"),client));
            args.addAll(List.of("-cp",String.join(File.pathSeparator,cp.stream().map(Path::toString).toList()),"ClassicBoot"));
        }
        ProcessBuilder pb=new ProcessBuilder(args).directory(game.toFile())
                .redirectOutput(trial.resolve("stdout").toFile()).redirectError(trial.resolve("stderr").toFile());
        for (String key : List.of("APPDATA","LOCALAPPDATA","HOME")) pb.environment().put(key,trial.toString());
        Process proc=pb.start();
        if (!proc.waitFor(380,TimeUnit.SECONDS)) {
            proc.destroyForcibly().waitFor();
            throw new IOException("Timed out in "+trial);
        }
        if (proc.exitValue()!=0) throw new IOException("Client failed in "+trial);
        return trial;
    }

    private void verify(String mode) throws Exception {
        System.out.println(mode);
        var args=new ArrayList<>(List.of(java21.toString(),"src/playtest/graphics/Frames.java",
                "--"+mode,(mode.startsWith("babric") ? station : classic).toString()));
        if (!mode.equals("classic")) args.add(run(mode,false).toString());
        args.add(run(mode,true).toString());
        if (new ProcessBuilder(args).inheritIO().start().waitFor()!=0) throw new AssertionError(mode);
    }

    public static void main(String[] args) throws Exception {
        if (args.length==1 && args[0].equals("--stream")) {
            for (boolean overlay:new boolean[]{false,true}) {
                var suite=new Desktop(overlay);
                Path dir=suite.run("stream",true);
                var lines=Files.readAllLines(dir.resolve("stdout"));
                for (String line:lines) if (line.startsWith("STREAM_")) System.out.println(line);
                if (!lines.contains("LIVESCENE passed") || lines.stream().noneMatch(line ->
                        line.startsWith("BORON_FIXTURE submitted=") && line.contains("disabled=false")))
                    throw new AssertionError("No live terrain witness in "+dir);
                if (overlay) lines=Files.readAllLines(dir.resolve("prepare"));
                if (!lines.contains("BORON_SCENE CLIENT net/minecraft/client/Minecraft"))
                    throw new AssertionError("Missing world hook in "+dir);
            }
            return;
        }
        if (args.length==2 && args[0].equals("--rebuild")) {
            var suite=new Desktop(false);
            Path before=Path.of(args[1]).toRealPath(), current=suite.classic;
            var check=new ArrayList<>(List.of(suite.java21.toString(),"src/playtest/graphics/Frames.java","--rebuild"));
            int i=0;
            for (Path artifact : List.of(before,current,current,before)) {
                suite.classic=artifact;
                check.add(suite.run("reload"+i++,true).toString());
            }
            if (new ProcessBuilder(check).inheritIO().start().waitFor()!=0) throw new AssertionError("reload");
            return;
        }
        if (args.length>1 || args.length==1 && !args[0].equals("--local"))
            throw new IllegalArgumentException("Desktop.java [--local | --stream | --rebuild PREVIOUS.jar]");
        var suite=new Desktop(args.length==1);
        for (String mode : List.of("classic","classic-field","modloader-frozen",
                "forge","forge-frozen","babric","babric-frozen"))
            if (!suite.local || !mode.startsWith("babric")) suite.verify(mode);
    }
}
