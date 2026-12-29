/** Offline coverage in generation order. All exposed positions are chunk coordinates. */
final class Area {
    static final int REACH=10;
    private static final int BUDGET=4096;
    final int left,top,width,height,count;
    final String description;
    private final int[] first,last;
    private final int[] xs,zs;

    static Area square(int x,int z,int radius) {
        if (Math.abs((long)x)>1800000 || Math.abs((long)z)>1800000)
            throw new IllegalArgumentException("center outside world");
        return new Area(16L*x,16L*z,16L*x,16L*z,radius,"center="+x+","+z+" radius="+radius);
    }

    static Area route(int x,int z,int dx,int dz) {
        long endX=(long)x+dx,endZ=(long)z+dz;
        String name="route="+x+","+z+".."+endX+","+endZ;
        for (long block:new long[]{x,z,endX,endZ})
            if (Math.abs(block>>4)>1800000-REACH-1) throw new IllegalArgumentException("route outside world");
        return dx<0 ? new Area(endX,endZ,x,z,REACH,name) : new Area(x,z,endX,endZ,REACH,name);
    }

    private static void budget(long cells) {
        if (cells>BUDGET) throw new IllegalArgumentException("route exceeds "+BUDGET+" chunks including borders");
    }

    // The first endpoint is the western one. Keep every previously supported rectangle
    // in its original X-major order. Only oversized routes need the swept corridor.
    private Area(long x0,long z0,long x1,long z1,int radius,String name) {
        int edge=radius+1;
        left=(int)(x0>>4)-edge;
        top=(int)(Math.min(z0,z1)>>4)-edge;
        width=(int)(x1>>4)+edge-left+1;
        height=(int)(Math.max(z0,z1)>>4)+edge-top+1;
        budget((long)Math.max(width,height)*(2*edge+1));
        boolean corridor=(long)width*height>BUDGET;
        description=corridor ? name+" shape=corridor" : name;
        first=new int[width];
        last=new int[width];
        int total=0;
        for (int i=0;i<width;i++) {
            if (corridor) {
                // Clip the trip to all player positions whose margin includes this column.
                // Linear Z reaches its extrema at the ends. Include exact corner crossings.
                int a=chunkZ(x0,z0,x1,z1,16L*(left+i-edge));
                int b=chunkZ(x0,z0,x1,z1,16L*(left+i+edge+1));
                first[i]=Math.min(a,b)-edge;
                last[i]=Math.max(a,b)+edge;
            } else {
                first[i]=top;
                last[i]=top+height-1;
            }
            total+=last[i]-first[i]+1;
            budget(total);
        }
        count=total;
        xs=new int[count];
        zs=new int[count];
        int n=0;
        for (int i=0;i<width;i++) for (int z=first[i];z<=last[i];z++) {
            xs[n]=left+i;
            zs[n++]=z;
        }
    }

    private static int chunkZ(long x0,long z0,long x1,long z1,long x) {
        long dx=x1-x0; // A vertical route is already rectangular or fails the budget.
        long t=Math.max(0,Math.min(dx,x-x0));
        return (int)Math.floorDiv(z0*dx+(z1-z0)*t,16*dx);
    }

    int x(int i) { return xs[i]; }
    int z(int i) { return zs[i]; }

    boolean interior(int x,int z) {
        int i=x-left;
        if (i<=0 || i>=width-1) return false;
        for (int j=i-1;j<=i+1;j++) if (z<=first[j] || z>=last[j]) return false;
        return true;
    }
}
