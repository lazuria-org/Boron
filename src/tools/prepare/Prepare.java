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
    private static byte[] snapshot(dj world,hi chunk) throws Exception {
        iq tag=new iq();
        mg.a(chunk,world,tag);
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        ag.a(tag,(DataOutput)new DataOutputStream(bytes));
        return digest.digest(bytes.toByteArray());
    }

    private static void generate(Path stage,String name,long seed,int radius,String[] args) throws Exception {
        ie storage=new ie(stage.toFile(),name,true);
        dj world=new dj(storage,name,seed,new kp());
        ay spawn=world.n();
        int centerX=args.length==5 ? Integer.parseInt(args[3]) : spawn.a >> 4;
        int centerZ=args.length==5 ? Integer.parseInt(args[4]) : spawn.c >> 4;
        check(Math.abs((long)centerX)<=1800000 && Math.abs((long)centerZ)<=1800000,"center outside world");
        // A ring around the requested square allows the game to populate its edges.
        // At radius 14 the whole window still fits inside the 32 by 32 chunk cache.
        int edge=radius+1, width=edge*2+1;
        int left=centerX-edge, top=centerZ-edge;
        bl chunks=world.o();
        for (int x=left;x<left+width;x++) for (int z=top;z<top+width;z++) {
            hi chunk=chunks.c(x,z);
            check(chunk.j==x && chunk.k==z,"could not generate "+x+","+z);
            while (world.f()) { /* drain pending light work without advancing time */ }
        }

        byte[][] expected=new byte[width*width][];
        for (int i=0;i<expected.length;i++) {
            int x=left+i/width,z=top+i%width;
            check(chunks.a(x,z),"chunk evicted");
            hi chunk=chunks.b(x,z);
            if (Math.abs(x-centerX)<=radius && Math.abs(z-centerZ)<=radius)
                check(chunk.n,"unfinished population at "+x+","+z);
            expected[i]=snapshot(world,chunk);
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
            int x=left+i/width,z=top+i%width;
            hi chunk=disk.a(world,x,z);
            check(chunk!=null && chunk.j==x && chunk.k==z &&
                  Arrays.equals(expected[i],snapshot(world,chunk)),"failed readback at "+x+","+z);
        }
        System.out.printf("seed=%d spawn=%d,%d center=%d,%d radius=%d verified=%d time=%d%n",
            seed,spawn.a,spawn.c,centerX,centerZ,radius,expected.length,meta.f());
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=3 && args.length!=5)
            throw new IllegalArgumentException("prepare NEW_DIRECTORY SEED RADIUS [CHUNK_X CHUNK_Z]");
        long seed=Long.parseLong(args[1]);
        int radius=Integer.parseInt(args[2]);
        if (radius<0 || radius>14) throw new IllegalArgumentException("radius must be 0 to 14 chunks");
        Path target=Paths.get(args[0]).toAbsolutePath();
        // Let the filesystem resolve the parent, including any symlinks or '..' components.
        if (target.getFileName()==null) throw new FileAlreadyExistsException(target.toString());
        target=target.getParent().toRealPath().resolve(target.getFileName());
        if (Files.exists(target,LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        String name=target.getFileName().toString();
        Path stage=Files.createTempDirectory(target.getParent(),".boron-");
        System.out.println("Preparing a new unmodded overworld in "+stage);
        try {
            generate(stage,name,seed,radius,args);
        } finally {
            kq.a();
        }
        Files.move(stage.resolve(name),target);
        Files.delete(stage);
        System.out.println("Prepared "+target);
    }
}
