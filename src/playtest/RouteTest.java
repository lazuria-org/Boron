/** Compare the planned coverage with independent samples along a straight trip. */
public final class RouteTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("route coverage");
    }

    private static Area plan(int x,int z,int dx,int dz) {
        return Area.route(x,z,dx,dz);
    }

    private static void crossing(int x,int z,int dx,int dz) {
        Area route=plan(x,z,dx,dz);
        Area reverse=plan(x+dx,z+dz,-dx,-dz);
        check(route.count==reverse.count && route.count<=4096 && route.count<route.width*route.height);
        boolean[][] present=new boolean[route.width][route.height];
        for (int i=0;i<route.count;i++) {
            int a=route.x(i), b=route.z(i);
            check(a==reverse.x(i) && b==reverse.z(i));
            check(i==0 || route.x(i-1)<a || (route.x(i-1)==a && route.z(i-1)<b));
            present[a-route.left][b-route.top]=true;
        }
        // Sample each eighth of a block, independent of the planner's per-column formula.
        int steps=Math.max(Math.abs(dx),Math.abs(dz))*8;
        int lastX=Integer.MIN_VALUE,lastZ=Integer.MIN_VALUE;
        for (int i=0;i<=steps;i++) {
            int cx=(int)Math.floor((x+dx*(double)i/steps)/16);
            int cz=(int)Math.floor((z+dz*(double)i/steps)/16);
            if (cx==lastX && cz==lastZ) continue;
            lastX=cx;
            lastZ=cz;
            for (int a=cx-11;a<=cx+11;a++) for (int b=cz-11;b<=cz+11;b++) {
                check(present[a-route.left][b-route.top]);
                if (Math.abs(cx-a)<=10 && Math.abs(cz-b)<=10) check(route.interior(a,b));
            }
        }
        for (int i=0;i<route.count;i++) {
            int a=route.x(i),b=route.z(i);
            if (route.interior(a,b)) {
                for(int u=a-1;u<=a+1;u++) for(int v=b-1;v<=b+1;v++)
                    check(present[u-route.left][v-route.top]);
            }
        }
    }

    private static void refuse(int dx,int dz) {
        try { plan(0,0,dx,dz); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("accepted oversized route");
    }

    public static void main(String[] args) {
        check(plan(-1,0,1,80).count==672);
        check(plan(0,0,0,128).count==713);
        check(plan(0,0,656,656).count==4096);
        check(Area.square(-1,0,2).count==49);
        for(int sx:new int[]{1,-1}) for(int sz:new int[]{1,-1}) {
            crossing(0,0,sx*672,sz*672);
            crossing(-19,15,sx*956,sz*503);
            crossing(15,-19,sx*503,sz*956);
            crossing(sx*28000000,sz*28000000,sx*672,sz*672);
        }
        refuse(1600,1600);
        refuse(0,65536);
        refuse(65536,0);
        refuse(Integer.MAX_VALUE,1);
        System.out.println("Route margins, population rings, ordering and budgets passed");
    }
}
