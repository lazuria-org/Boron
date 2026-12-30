import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;

/** Private Beta server fixture. Every sample runs game code from the supplied original. */
public final class Frontier {
    private static final int WIDTH=32;
    private static final int WARM=8;
    private static final int LENGTH=32;

    public static void main(String[] args) throws Exception {
        long seed=Long.parseLong(args[1]);
        ie store=new ie(new File(args[0]),"trial",true);
        dj world=new dj(store,"trial",seed,new kp());
        boolean full=args[2].equals("world");
        boolean turn=args[2].equals("turn");
        bl gen=full ? world.o() : new pk(world,seed);
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        DataOutputStream out=new DataOutputStream(new OutputStream() {
            @Override public void write(int b) { digest.update((byte)b); }
            @Override public void write(byte[] data,int start,int len) { digest.update(data,start,len); }
        });
        hi[] seen=new hi[(LENGTH+WARM)*WIDTH];
        long[] rows=new long[LENGTH];
        for (int row=0;row<WARM+LENGTH;row++) {
            long start=System.nanoTime();
            for (int col=0;col<WIDTH;col++) {
                int a=row-20,b=col-16;
                int x=turn ? b : a;
                int z=turn ? (row%2==0 ? a : -a-1) : b;
                if (turn && row>=20) z+=100;
                if (turn && row%3==1) x=-x-1;
                hi item=gen.c(x,z);
                if (item.j!=x || item.k!=z) throw new AssertionError("wrong coordinates");
                seen[row*WIDTH+col]=item;
                if (full) while (world.f()) { /* drain pending lighting through the game */ }
            }
            if (row>=WARM) rows[row-WARM]=System.nanoTime()-start;
        }
        for (hi chunk : seen) {
            iq tag=new iq();
            mg.a(chunk,world,tag);
            ag.a(tag,(DataOutput)out);
        }
        System.out.print("FRONTIER "+args[2]+" "+seed+" "+seen.length+" ");
        for(byte value:digest.digest()) System.out.printf("%02x",value&255);
        System.out.println();
        Arrays.sort(rows);
        System.out.println("COST rows="+LENGTH+" width="+WIDTH+" p50="+rows[15]+" p95="+rows[30]+" max="+rows[31]);
        kq.a();
    }
}
