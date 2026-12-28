package dev.boron;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/** Exercise the packaged installer without touching a player's home. */
public final class Discovery {
    private static void expect(File actual,File expected) {
        if (!Objects.equals(actual,expected)) throw new AssertionError("Expected "+expected+", found "+actual);
    }

    public static void main(String[] args) throws Exception {
        Path root=Paths.get(args[0],"private home");
        File home=root.toFile(), roaming=root.resolve("Roaming").toFile();
        File game=Installer.gameDirectory("Windows 11",home,roaming.getPath());
        expect(game,new File(roaming,".minecraft"));
        expect(Installer.gameDirectory("Windows 10",home,null),new File(home,"AppData/Roaming/.minecraft"));
        expect(Installer.gameDirectory("Linux",home,null),new File(home,".minecraft"));
        expect(Installer.gameDirectory("Mac OS X",home,null),new File(home,"Library/Application Support/minecraft"));
        expect(Installer.findClient(game),null);
        if (game.exists()) throw new AssertionError("Discovery created a directory");

        Path client=Paths.get(args[1]);
        Path modern=game.toPath().resolve("versions/b1.7.3/b1.7.3.jar");
        Path legacy=game.toPath().resolve("bin/minecraft.jar");
        Files.createDirectories(modern.getParent());
        Files.createDirectories(legacy.getParent());
        Files.copy(Paths.get(args[2]),modern);
        expect(Installer.findClient(game),null);
        Files.copy(client,legacy);
        expect(Installer.findClient(game),legacy.toFile());
        Files.write(modern,new byte[]{1,2,3});
        expect(Installer.findClient(game),legacy.toFile());
        Files.copy(client,modern,StandardCopyOption.REPLACE_EXISTING);
        expect(Installer.findClient(game),modern.toFile());
        System.out.println("Client discovery passed for missing, patched, corrupt, legacy and versioned inputs.");
    }
}
