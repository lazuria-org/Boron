import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** The same four input cells in object-free byte rows, packed ints and a native batch. */
public final class Layout {
    private static native void reduce(ByteBuffer input, ByteBuffer output);

    private static void bytes(byte[] in,byte[] out) {
        for (int i=0,j=0; i<in.length; i+=16,j+=4) {
            int rank=0, low=255, mask=0;
            for (int k=i;k<i+16;k+=4) {
                rank=Math.max(rank,(in[k]&255)|((in[k+1]&255)<<8));
                low=Math.min(low,in[k+2]&255);
                mask|=in[k+3];
            }
            out[j]=(byte)rank;
            out[j+1]=(byte)(rank>>8);
            out[j+2]=(byte)low;
            out[j+3]=(byte)mask;
        }
    }

    private static void packed(byte[] in,int[] cells,byte[] out) {
        for (int i=0,j=0;i<cells.length;i++,j+=4)
            cells[i]=(in[j]&255)|((in[j+1]&255)<<8)|((in[j+2]&255)<<16)|(in[j+3]<<24);
        for(int i=0;i<cells.length;i+=4) {
            int rank=0, low=255, mask=0;
            for(int j=i;j<i+4;j++) {
                rank=Math.max(rank,cells[j]&65535);
                low=Math.min(low,(cells[j]>>>16)&255);
                mask|=cells[j];
            }
            out[i]=(byte)rank;
            out[i+1]=(byte)(rank>>8);
            out[i+2]=(byte)low;
            out[i+3]=(byte)(mask>>>24);
        }
    }

    public static void main(String[] args) throws Exception {
        System.load(Paths.get(args[0]).toAbsolutePath().toString());
        byte[] in=Files.readAllBytes(Paths.get("rows.bin"));
        byte[] want=Files.readAllBytes(Paths.get("expected.bin"));
        if (in.length!=53125*16 || want.length!=53125*4) throw new AssertionError("fixture shape");
        byte[] out=new byte[want.length];
        int[] cells=new int[in.length/4];
        ByteBuffer src=ByteBuffer.allocateDirect(in.length),dst=ByteBuffer.allocateDirect(out.length);
        long[][] times=new long[3][120];
        for(int r=-90;r<120;r++) for(int slot=0;slot<3;slot++) {
            int mode=(slot+r+90)%3;
            Arrays.fill(out,(byte)0);
            long start=System.nanoTime();
            if(mode==0) bytes(in,out);
            if(mode==1) packed(in,cells,out);
            if(mode==2) {
                src.clear(); src.put(in); src.flip();
                dst.clear();
                reduce(src,dst);
                dst.get(out);
            }
            long elapsed=System.nanoTime()-start;
            if(!Arrays.equals(want,out)) throw new AssertionError("layout "+mode+" at "+r);
            if(r>=0) times[mode][r]=elapsed;
        }
        String[] labels={"bytes","packed","jni"};
        for(int i=0;i<3;i++) {
            Arrays.sort(times[i]);
            System.out.println("layout="+labels[i]+" rows=53125 median_ns="+times[i][59]+" p95_ns="+times[i][113]);
        }
    }
}
