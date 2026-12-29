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

    // The measured route requested chunks up to ten away on either axis.
    // Include one more ring for population, as in the square mode.
    private static final int REACH=10;
    private static final int ROUTE_BUDGET=4096;

    private static final class Area {
        final int left,top,width,height;
        final String description;

        Area(int x0,int z0,int x1,int z1,int radius,String description) {
            int edge=radius+1;
            left=Math.min(x0,x1)-edge;
            top=Math.min(z0,z1)-edge;
            width=Math.abs(x1-x0)+2*edge+1;
            height=Math.abs(z1-z0)+2*edge+1;
            if ((long)width*height>ROUTE_BUDGET)
                throw new IllegalArgumentException("route exceeds "+ROUTE_BUDGET+" chunks including borders");
            this.description=description;
        }

        private static int chunk(long block) {
            long value=Math.floorDiv(block,16L);
            if (Math.abs(value)>1800000-REACH-1)
                throw new IllegalArgumentException("route outside world");
            return (int)value;
        }

        static Area route(String[] args,int x,int z) {
            long endX=(long)x+Integer.parseInt(args[3]);
            long endZ=(long)z+Integer.parseInt(args[4]);
            return new Area(chunk(x),chunk(z),chunk(endX),chunk(endZ),REACH,
                    "route="+x+","+z+".."+endX+","+endZ);
        }

        static Area square(int x,int z,int radius) {
            if (Math.abs((long)x)>1800000 || Math.abs((long)z)>1800000)
                throw new IllegalArgumentException("center outside world");
            return new Area(x,z,x,z,radius,"center="+x+","+z+" radius="+radius);
        }

        int x(int i) { return left+i/height; }
        int z(int i) { return top+i%height; }
        boolean interior(int x,int z) {
            return x>left && z>top && x<left+width-1 && z<top+height-1;
        }
    }

    private static void generate(Path stage,String name,long seed,int radius,String[] args,Area area) throws Exception {
        ie storage=new ie(stage.toFile(),name,true);
        dj world=new dj(storage,name,seed,new kp());
        ay spawn=world.n();
        if (area==null) area=args[2].equals("route") ? Area.route(args,spawn.a,spawn.c) :
                Area.square(spawn.a >> 4,spawn.c >> 4,radius);
        bl chunks=world.o();
        byte[][] expected=new byte[area.width*area.height][];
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
            int x=area.x(i),z=area.z(i);
            hi chunk=disk.a(world,x,z);
            check(chunk!=null && chunk.j==x && chunk.k==z &&
                  Arrays.equals(expected[i],snapshot(world,chunk)),"failed readback at "+x+","+z);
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
        int radius=route ? REACH : Integer.parseInt(args[2]);
        if (radius<0 || radius>14) throw new IllegalArgumentException("radius must be 0 to 14 chunks");
        Area area=null;
        if (route && args.length==7) area=Area.route(args,Integer.parseInt(args[5]),Integer.parseInt(args[6]));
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
