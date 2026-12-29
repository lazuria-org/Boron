package dev.boron;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;

/** Reuse only the file handle during a bounded save. The game's comparison
 * still runs on the current eight bytes for every ownership check. */
public final class Session {
    private static final boolean AVAILABLE=load();
    private static volatile Thread owner;
    private static int depth,active,remaining;
    private static Object expected;
    private static boolean announced;

    private Session() {}

    // Invoked when storage is constructed, before the first autosave.
    public static void prepare() {
        SectorStream.prepare();
        RegionWrites.prepare();
    }

    private static synchronized native boolean read(String path,byte[] bytes);
    private static synchronized native void release();

    private static boolean load() {
        try {
            String arch=System.getProperty("os.arch","");
            if (!System.getProperty("os.name","").startsWith("Windows") ||
                    !("amd64".equalsIgnoreCase(arch) || "x86_64".equalsIgnoreCase(arch)) ||
                    System.getSecurityManager()!=null) return false;
            String file="boron-session-x64.dll";
            Path dir=Paths.get(System.getProperty("user.home"),".cache","boron").toAbsolutePath();
            Files.createDirectories(dir);
            Path lib=dir.resolve(SessionImage.SHA+".dll");
            if (!Files.exists(lib,LinkOption.NOFOLLOW_LINKS)) {
                try (InputStream input=Session.class.getResourceAsStream("/dev/boron/"+file)) {
                    if (input==null) return false;
                    Path tmp=Files.createTempFile(dir,"session-",".tmp");
                    try {
                        Files.copy(input,tmp,StandardCopyOption.REPLACE_EXISTING);
                        try { Files.move(tmp,lib); }
                        catch (FileAlreadyExistsException concurrent) { /* verify the winner below */ }
                    } finally { Files.deleteIfExists(tmp); }
                }
            }
            if (!Files.isRegularFile(lib,LinkOption.NOFOLLOW_LINKS) || Files.size(lib)>65536) return false;
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(lib));
            StringBuilder hex=new StringBuilder();
            for (byte b:digest) hex.append(String.format(Locale.ROOT,"%02x",b&255));
            if (!SessionImage.SHA.contentEquals(hex)) return false;
            System.load(lib.toString());
            // Resolve the JNI reader during storage initialization. No file is touched.
            read(null,null);
            release();
            return true;
        } catch (IOException | GeneralSecurityException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    // Only a silent incremental save through the exact stock provider may
    // share the outer read with the following bounded provider batch.
    public static synchronized void world(boolean full,Object progress,Object provider,String stock) {
        if (!AVAILABLE) return;
        if (owner==Thread.currentThread()) depth++;
        else if (!full && progress==null && owner==null && provider!=null &&
                provider.getClass().getName().equals(stock)) {
            owner=Thread.currentThread();
            depth=active=1;
            expected=provider;
            remaining=49;
        }
    }

    public static void begin(boolean full) { provider(full,null); }

    public static synchronized void provider(boolean full,Object instance) {
        if (!AVAILABLE) return;
        if (owner==Thread.currentThread()) {
            depth++;
            if (depth==2 && !full && instance!=null && expected==instance && remaining==48)
                active=2;
        } else if (!full && owner==null) {
            owner=Thread.currentThread();
            depth=active=1;
            remaining=48;
        }
    }

    public static InputStream open(File file) throws IOException {
        if (owner==Thread.currentThread() && depth==active && remaining>0 && file.getClass()==File.class &&
                "session.lock".equals(file.getName()) && System.getSecurityManager()==null) {
            byte[] bytes=new byte[8];
            if (read(file.getAbsolutePath(),bytes)) {
                if (--remaining==0) release();
                if (expected!=null && depth==1) active=0;
                if (!announced) {
                    announced=true;
                    System.out.println("BORON_SESSION_READ win64");
                }
                return new ByteArrayInputStream(bytes);
            }
            // A miss ends reuse for this batch, including on a rename or short file.
            remaining=0;
            release();
        }
        return new FileInputStream(file);
    }

    public static synchronized void end() {
        if (owner!=Thread.currentThread()) return;
        if (depth==active || depth==1) {
            active=0;
            expected=null;
            remaining=0;
            release();
        }
        if (--depth==0) owner=null;
    }
}
