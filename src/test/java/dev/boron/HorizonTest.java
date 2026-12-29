package dev.boron;

import java.util.Arrays;
import java.util.Random;

/** Only observed geometry may appear. The persisted map belongs to one local save. */
public final class HorizonTest {
    private static void check(boolean yes,String message) {
        if (!yes) throw new AssertionError(message);
    }

    private static SectionMesh.Layer plane(int x,int z,int y,int color,boolean top) {
        SectionMesh.Layer layer=new SectionMesh.Layer();
        layer.words=new int[48];
        layer.complete=true;
        layer.count=6;
        int[] axisX={1,1,0,1,0,0},axisZ={1,0,0,1,0,1};
        for (int i=0;i<6;i++) {
            int a=top ? axisX[i] : axisZ[i], b=top ? axisZ[i] : axisX[i];
            layer.words[8*i]=Float.floatToIntBits(x+a);
            layer.words[8*i+1]=Float.floatToIntBits(y);
            layer.words[8*i+2]=Float.floatToIntBits(z+b);
            layer.words[8*i+3]=Float.floatToIntBits((6+a)/16f);
            layer.words[8*i+4]=Float.floatToIntBits((9+b)/16f);
            layer.words[8*i+5]=color;
        }
        return layer;
    }

    private static void capture() {
        SectionMesh m=new SectionMesh(1,-16,112,16);
        m.layers[0]=plane(15,4,16,0xff0000ff,true);
        m.layers[1]=plane(15,4,15,0xffffffff,true);
        int[] face=HorizonMap.sample(m);
        check(face[7]==0x001f9680,"signed height, atlas or red tint");
        m.layers[0]=plane(15,4,16,0xff00ff00,false);
        check(HorizonMap.sample(m)[7]==0xffff967f,"underside or second pass");
        m.layers[1]=plane(15,4,13,0xffff0000,true);
        m.layers[1].source=m.layers[1].words;
        m.layers[1].words=new int[2];
        check(HorizonMap.sample(m)[7]==0xf800967d,"immutable detached stream");
        m.layers[1].complete=false;
        check(HorizonMap.sample(m)==null,"unconfirmed geometry");
        m.layers[0]=plane(0,0,1,0xff00ff00,true);
        check(HorizonMap.sample(m)[0]==0x07e09671,"green tint");
    }

    private static void observed() {
        HorizonMap m=new HorizonMap();
        int[] water=new int[16], leaves=new int[16];
        water[0]=63;
        leaves[0]=81;
        m.publish(-1,3,-9,water);
        m.publish(-1,5,-9,leaves);
        m.retire(-1,3,-9);
        check(m.used==0,"near ownership");
        m.retire(-1,5,-9);
        HorizonMap.Region r=m.take();
        check(r.x()==-1 && r.z()==-2 && r.known==Long.MIN_VALUE,"negative region and edge");
        check(r.data[2+16*63]==81 && r.data[2+1024+63]==81,"peak");
        m.publish(-1,3,-9,water);
        m.publish(-1,5,-9,null);
        check(r.known==0 && r.queued,"old sample not withdrawn");
        m.retire(-1,5,-9);
        m.retire(-1,3,-9);
        check(m.pending()==1 && m.take().data[2+16*63]==63,"lowered peak");
        m.publish(-1,3,-9,water);
        m.publish(-1,5,-9,leaves);
        m.retire(-1,5,-9);
        m.begin(-1,5,-9);
        m.retire(-1,3,-9);
        check(m.take().data[2+16*63]==63,"dropped replacement restored a stale peak");
        m.forget(-1,-9);
        check(r.known==0 && r.data[2+1024+63]==0,"deletion");
        int next=-1+8*HorizonMap.SIDE;
        m.publish(next,3,-9,water);
        m.retire(next,3,-9);
        check(m.region(-1,-2)==null && m.pending()==1 && m.replaced==1,"reused tag and queued update");
        check(new HorizonMap().region(-1,-2)==null,"world handoff");
    }

    private static void capacity() {
        HorizonMap m=new HorizonMap();
        Random rand=new Random(173);
        int[] col=new int[16];
        for (int z=-256;z<256;z++) for (int x=-256;x<256;x++) {
            int best=0;
            for (int i=0;i<16;i++) {
                col[i]=(rand.nextInt()&0xffffff00)|1+rand.nextInt(128);
                if ((best&255)<(col[i]&255)) best=col[i];
            }
            m.publish(x,0,z,col);
            m.retire(x,0,z);
            HorizonMap.Region r=m.region(x>>3,z>>3);
            int cell=(z&7)*8+(x&7);
            check(r.data[2+1024+cell]==best,"coarse reference");
            for (int i=0;i<16;i++) check(r.data[2+16*cell+i]==col[i],"fine reference");
        }
        check(m.pending()==4096,"coalesced queue");
        for (int z=-32;z<32;z++) for (int x=-32;x<32;x++)
            check(m.region(x,z).known==-1L,"gap across region boundary");
        Arrays.fill(col,113);
        for (int x=0;x<100000;x++) {
            m.publish(x,7,x,col);
            m.retire(x,7,x);
        }
        check(m.pending()<=HorizonMap.LIMIT && m.used<=HorizonMap.LIMIT,"unbounded history");
        int count=0;
        while (m.take()!=null) count++;
        check(count==m.used,"missing or duplicated work");
    }

    private static void restart() throws Exception {
        java.nio.file.Path dir=java.nio.file.Files.createTempDirectory("boron-history");
        java.nio.file.Path file=dir.resolve("map");
        try {
            HorizonCache cache=new HorizonCache(file,777777L,0);
            HorizonMap map=new HorizonMap();
            int[] words=new int[16];
            for (int i=0;i<words.length;i++) words[i]=0xcab00000|i+1;
            for (int x:new int[]{-256,-1,0,127,255}) {
                map.publish(x,0,-1,words);
                map.retire(x,0,-1);
            }
            map.begin(0,0,-1);
            cache.write(map);
            HorizonMap copy=cache.read();
            check(copy.pending()==4,"unexpected restored regions");
            for (int x:new int[]{-256,-1,127,255}) {
                HorizonMap.Region region=copy.region(x>>3,-1);
                int cell=56+(x&7);
                check(region.known==(1L<<cell),"lost cell");
                check(region.data[2+HorizonMap.NEAR+cell]==words[15],"peak");
                for (int i=0;i<16;i++) check(region.data[2+cell*16+i]==words[i],"sample");
            }
            check(new HorizonCache(file,1,0).read().pending()==0,"seed leak");
            check(new HorizonCache(file,777777L,-1).read().pending()==0,"dimension leak");
            byte[] bytes=java.nio.file.Files.readAllBytes(file);
            for(int size:new int[]{0,1,15,bytes.length-1,bytes.length+1}) {
                java.nio.file.Files.write(file,Arrays.copyOf(bytes,size));
                check(cache.read().pending()==0,"partial or trailing cache");
            }
            bytes[bytes.length/2]^=1;
            java.nio.file.Files.write(file,bytes);
            check(cache.read().pending()==0,"corrupt surface accepted");
            cache.write(copy);
            check(cache.read().pending()==4,"could not replace corrupt cache");
            cache.write(new HorizonMap());
            check(cache.read().pending()==0,"old cells resurrected");
        } finally {
            java.nio.file.Files.deleteIfExists(file);
            java.nio.file.Files.delete(dir);
        }
    }

    public static void main(String[] args) throws Exception {
        restart();
        capture();
        observed();
        capacity();
        System.out.println("Horizon: both layers, edits, edges, reset and 262144 chunk reference passed");
    }
}
