import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Stop a disposable writer only between completed region calls. */
final class RecoveryLab {
    private static final String KEY="BoronTestGeneration";
    private static final int STOPPED=73;

    private static byte[] update(iq tag) throws IOException {
        if(tag.b(KEY)) throw new IOException("unexpected generation marker");
        tag.a(KEY,173);
        return SaveLab.Region.raw(tag);
    }

    // CREATE_NEW protects both the input and any existing destination.
    private static void child(Path source,Path dir,String stage) throws IOException {
        System.loadLibrary("boronsave");
        SaveLab.Region r=new SaveLab.Region(source);
        Path live=Files.copy(source,dir.resolve("live.mcr"));
        boolean inplace=stage.equals("inplace");
        Path path=inplace ? live : Files.copy(live,dir.resolve("staged.mcr"));
        jx target=new jx(path.toFile());
        try {
            for(int n=0;n<1024;n++) if(r.tags[n]!=null) {
                if(!SaveLab.write(target,n,update(r.tags[n]),7)) throw new IOException("incomplete stream");
                if(inplace) Runtime.getRuntime().halt(STOPPED);
            }
        } finally {target.b();}
        if(stage.equals("after")) Files.move(path,live,StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        Runtime.getRuntime().halt(STOPPED);
    }

    private static void run(Path source,String stage) throws Exception {
        Path dir=Files.createTempDirectory("boron-interrupt");
        Path live=dir.resolve("live.mcr");
        try {
            Process writer=new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
                "-Djava.library.path="+System.getProperty("java.library.path"),
                "-Djava.io.tmpdir="+dir, "-cp",System.getProperty("java.class.path"),
                "RecoveryLab",source.toString(),dir.toString(),stage).inheritIO().start();
            if(!writer.waitFor(60,TimeUnit.SECONDS)) {
                writer.destroyForcibly().waitFor();
                throw new IOException("writer timeout");
            }
            if(writer.exitValue()!=STOPPED) throw new IOException("did not reach stop point");
            SaveLab.Region expected=new SaveLab.Region(source);
            int updated=0, occupied=0;
            for(int n=0;n<1024;n++) if(expected.tags[n]!=null) {
                occupied++;
                if(stage.equals("after") || stage.equals("inplace") && updated==0) {
                    expected.expected[n]=update(expected.tags[n]);
                    updated++;
                }
            }
            expected.verify(live);
            System.out.println("REOPEN "+stage+" updated="+updated+" occupied="+occupied);
        } finally {
            Files.deleteIfExists(dir.resolve("staged.mcr"));
            Files.deleteIfExists(live);
            Files.delete(dir);
        }
    }

    static void check(Iterable<SaveLab.Region> inputs) throws Exception {
        for(SaveLab.Region r:inputs) {
            int occupied=0;
            for(iq tag:r.tags) if(tag!=null) occupied++;
            if(occupied<2) continue;
            for(String stage:new String[]{"inplace","before","after"}) run(r.path,stage);
            return;
        }
        throw new IOException("need two occupied slots in a region");
    }

    public static void main(String[] args) throws Exception {
        child(Paths.get(args[0]),Paths.get(args[1]),args[2]);
    }
}
