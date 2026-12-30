import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.Arrays;

/** Offline only. Compile against the pinned, unmodified Beta server in its default package. */
public final class Prepare {
    private static void check(boolean ok,String message) throws IOException {
        if (!ok) throw new IOException(message);
    }

    // Ask the game to serialize the full chunk, including lights, entities and block entities.
    // One writer belongs to this offline run. Stream into the digest so neither
    // verification pass has to buffer and then copy an entire serialized chunk.
    private static final class Snapshot extends OutputStream {
        private final MessageDigest digest;
        private final DataOutputStream output=new DataOutputStream(this);

        Snapshot() throws java.security.NoSuchAlgorithmException {
            digest=MessageDigest.getInstance("SHA-256");
        }

        @Override public void write(int b) { digest.update((byte)b); }
        @Override public void write(byte[] b,int off,int len) { digest.update(b,off,len); }

        byte[] of(dj world,hi chunk) throws IOException {
            iq tag=new iq();
            mg.a(chunk,world,tag);
            ag.a(tag,(DataOutput)output);
            return digest.digest();
        }
    }

    private static Area route(String[] args,int x,int z) {
        return Area.route(x,z,Integer.parseInt(args[3]),Integer.parseInt(args[4]));
    }

    private static void generate(Path stage,String name,long seed,int radius,String[] args,Area area) throws Exception {
        ie storage=new ie(stage.toFile(),name,true);
        dj world=new dj(storage,name,seed,new kp());
        ay spawn=world.n();
        if (area==null) area=args[2].equals("route") ? route(args,spawn.a,spawn.c) :
                Area.square(spawn.a >> 4,spawn.c >> 4,radius);
        bl chunks=world.o();
        Snapshot snapshot=new Snapshot();
        byte[][] expected=new byte[area.count][];
        for (int i=0;i<expected.length;i++) {
            int x=area.x(i),z=area.z(i);
            hi chunk=chunks.c(x,z);
            check(chunk.j==x && chunk.k==z,"could not generate "+x+","+z);
            while (world.f()) { /* drain pending light work without advancing time */ }
        }

        for (int i=0;i<expected.length;i++) {
            int x=area.x(i),z=area.z(i);
            check(chunks.a(x,z),"chunk evicted");
            hi chunk=chunks.b(x,z);
            if (area.interior(x,z)) check(chunk.n,"unfinished population at "+x+","+z);
            expected[i]=snapshot.of(world,chunk);
        }
        world.a(true,null);
        storage.e();
        kq.a();

        ct meta=storage.c();
        check(meta!=null && meta.b()==seed && meta.f()==0 && meta.c()==spawn.a &&
              meta.d()==spawn.b && meta.e()==spawn.c,"invalid saved level");
        // A direct storage lookup cannot generate missing chunks like a provider can.
        an disk=storage.a(world.t);
        for (int i=0;i<expected.length;i++) {
            int x=area.x(i),z=area.z(i);
            hi chunk=disk.a(world,x,z);
            check(chunk!=null && chunk.j==x && chunk.k==z &&
                  Arrays.equals(expected[i],snapshot.of(world,chunk)),"failed readback at "+x+","+z);
        }
        System.out.printf("seed=%d spawn=%d,%d %s verified=%d time=%d bounds=%d,%d..%d,%d%n",
            seed,spawn.a,spawn.c,area.description,expected.length,meta.f(),
            area.left,area.top,area.left+area.width-1,area.top+area.height-1);
    }

    public static void main(String[] args) throws Exception {
        boolean route=args.length>2 && args[2].equals("route");
        if (route ? args.length!=5 && args.length!=7 : args.length!=3 && args.length!=5)
            throw new IllegalArgumentException("prepare NEW_DIRECTORY SEED RADIUS [CHUNK_X CHUNK_Z]"+
                " or prepare NEW_DIRECTORY SEED route DX DZ [START_BLOCK_X START_BLOCK_Z]");
        long seed=Long.parseLong(args[1]);
        int radius=route ? Area.REACH : Integer.parseInt(args[2]);
        if (radius<0 || radius>14) throw new IllegalArgumentException("radius must be 0 to 14 chunks");
        Area area=null;
        if (route && args.length==7) area=route(args,Integer.parseInt(args[5]),Integer.parseInt(args[6]));
        if (!route && args.length==5) area=Area.square(Integer.parseInt(args[3]),Integer.parseInt(args[4]),radius);
        Path target=Paths.get(args[0]).toAbsolutePath();
        // Let the filesystem resolve the parent, including any symlinks or '..' components.
        if (target.getFileName()==null) throw new FileAlreadyExistsException(target.toString());
        target=target.getParent().toRealPath().resolve(target.getFileName());
        if (Files.exists(target,LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        String name=target.getFileName().toString();
        Path stage=Files.createTempDirectory(target.getParent(),".boron-");
        System.out.println("Preparing a new unmodded overworld in "+stage);
        try {
            generate(stage,name,seed,radius,args,area);
        } finally {
            kq.a();
        }
        Files.move(stage.resolve(name),target);
        Files.delete(stage);
        System.out.println("Prepared "+target);
    }
}
