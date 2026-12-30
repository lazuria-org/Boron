import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.mob.MobEntity;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;

/** Private live replay with an optional, separate recorded-map capacity trial. */
final class StreamTrial {
    private final RouteClient client;
    private final ByteBuffer[] shots=new ByteBuffer[3];
    private Object draw;
    private Field failed;
    StreamTrial(RouteClient client) { this.client=client; }

    // During an original-list control the renderer scene is detached. Supply
    // exactly the same background at the same pass boundary in that arm.
    // The sweep pins previous and current camera coordinates to one pose.
    static final class Reference extends WorldRenderer {
        private Field scene, disabled;
        private Object horizon;
        private java.lang.reflect.Method draw;
        Reference(RouteClient client) { super(client,client.textureManager); }

        void bind(Field field,Object active) throws Exception {
            scene=field;
            horizon=field(active.getClass(),"horizon").get(active);
            disabled=field(horizon.getClass(),"failed");
            draw=horizon.getClass().getDeclaredMethod("draw",double.class,double.class,double.class);
            draw.setAccessible(true);
            if (disabled.getBoolean(horizon)) throw new AssertionError("Missing horizon");
        }

        void include(boolean enabled) throws Exception {
            if (!enabled && disabled.getBoolean(horizon)) throw new AssertionError("Lost horizon");
            disabled.setBoolean(horizon,!enabled);
        }

        @Override public int render(MobEntity camera,int pass,double delta) {
            if (pass==0 && horizon!=null) try {
                if (scene.get(null)==null && !disabled.getBoolean(horizon))
                    draw.invoke(horizon,camera.x,camera.y,camera.z);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            return super.render(camera,pass,delta);
        }
    }

    private static Field field(Class<?> type,String name) throws Exception {
        Field f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private Object scene() throws Exception {
        return field(Class.forName("dev.boron.Renderer"),"scene").get(null);
    }

    private void pose(double z) {
        pose(.5,z);
    }

    private void pose(double x,double z) {
        client.player.setPositionAndAngles(x,116,z,180,9);
        client.player.lastX=client.player.prevX=client.player.x;
        client.player.lastY=client.player.prevY=client.player.y;
        client.player.lastZ=client.player.prevZ=client.player.z;
        client.player.lastPitch=client.player.pitch=9;
        client.player.lastYaw=client.player.yaw=180;
    }

    // Let the stock client receive the terrain first. Pause network ticks
    // during the camera sweep. Never send a synthetic player move to the host.
    void guest(int port) throws Exception {
        if (port<1024 || port>65535) throw new IllegalArgumentException("Test port required");
        client.openScreen(new net.minecraft.client.gui.screen.ConnectScreen(client,"127.0.0.1",port));
        int ready=0;
        for (int tick=0;tick<1200 && ready<300;tick++) {
            net.minecraft.util.math.Box.resetPool();
            net.minecraft.util.math.Vec3d.resetPool();
            client.tick();
            if (client.world instanceof net.minecraft.client.world.MultiplayerWorld &&
                    client.player!=null && client.getNetworkHandler()!=null && client.screen==null) {
                client.drawFrame();
                ready++;
            }
            if (client.screen instanceof net.minecraft.client.gui.screen.DisconnectedScreen)
                throw new AssertionError("Guest disconnected");
            Thread.sleep(45);
        }
        if (ready<300 || !client.isMultiplayer()) throw new AssertionError("No live guest");
        double x=client.player.x,z=client.player.z;
        System.out.println("STREAM_GUEST received="+ready+" x="+x+" z="+z+" "+client.getWorldDebugInfo());
        client.options.hideGui=true;
        pose(x,z);
        settle();
        Object scene=scene();
        draw=field(scene.getClass(),"horizon").get(scene);
        failed=field(draw.getClass(),"failed");
        for (int i=1;i<=160;i++) {
            pose(x,z+i);
            client.drawFrame();
        }
        settle();
        if (compare("guest")==0) throw new AssertionError("No visible guest history");
        client.world.disconnect();
        client.setWorld(null);
        if (scene()!=null) throw new AssertionError("Guest history survived disconnect");
        System.out.println("LIVESCENE guest disconnected and cleared");
    }

    private void settle() {
        int count=0;
        while (!client.worldRenderer.compileChunks(client.player,false))
            if (++count>20000) throw new AssertionError("Scene did not settle");
        for (int i=0;i<90;i++) client.drawFrame();
        glFinish();
        if (glGetError()!=0) throw new AssertionError("GL error");
    }

    private int observedHeight(int x,int z) throws Exception {
        Object map=field(draw.getClass(),"map").get(draw);
        java.util.Map<?,?> active=(java.util.Map<?,?>)field(map.getClass(),"active").get(map);
        Object column=active.get(((long)(x>>4)<<32)^((z>>4)&0xffffffffL));
        if (column==null) throw new AssertionError("No active column for edit");
        int[][] layers=(int[][])field(column.getClass(),"layers").get(column);
        int index=((x&15)>>2)+4*((z&15)>>2);
        int height=0;
        for (int[] layer:layers) if (layer!=null) height=Math.max(height,layer[index]&255);
        return height;
    }

    // Only the disposable single-player fixture. Both changes go through the
    // original world notifications, renderer, worker and upload path.
    private void edit() throws Exception {
        int x=1,y=126,z=120;
        int before=observedHeight(x,z);
        if (before<=0 || before>=y || client.world.getBlock(x,y,z)!=0)
            throw new AssertionError("Invalid edit fixture "+before);
        if (!client.world.setBlock(x,y,z,1)) throw new AssertionError("Placement failed");
        settle();
        int peak=observedHeight(x,z);
        if (!client.world.setBlock(x,y,z,0)) throw new AssertionError("Removal failed");
        settle();
        int after=observedHeight(x,z);
        System.out.println("STREAM_EDIT before="+before+" peak="+peak+" after="+after);
        if (peak!=y+1 || after!=before) throw new AssertionError("Stale surface after an edit");
    }

    private ByteBuffer capture(boolean enable,int n) throws Exception {
        if (failed.getBoolean(draw)) throw new AssertionError("Far program unavailable");
        failed.setBoolean(draw,!enable);
        try { client.drawFrame(); } finally { if (!enable) failed.setBoolean(draw,false); }
        if (shots[n]==null) shots[n]=BufferUtils.createByteBuffer(4*client.width*client.height);
        ByteBuffer b=shots[n];
        glReadPixels(0,0,client.width,client.height,GL_RGBA,GL_UNSIGNED_BYTE,b);
        if (glGetError()!=0) throw new AssertionError("Readback failed");
        return b;
    }

    private int compare(String label) throws Exception {
        ByteBuffer a=capture(false,0),b=capture(true,1),c=capture(false,2);
        int delta=0,unstable=0;
        for (int i=0;i<a.limit();i+=4) {
            if (a.getInt(i)!=b.getInt(i)) delta++;
            if (a.getInt(i)!=c.getInt(i)) unstable++;
        }
        System.out.println("STREAM_VIEW "+label+" changed="+delta+" unstable="+unstable);
        if (unstable!=0) throw new AssertionError("Unstable control");
        return delta;
    }

    // Replay an external observation through the live upload queue. Only the
    // heights come from the capture. Tile zero and the tint are diagnostic.
    private void replay(String path) throws Exception {
        if (Files.size(Paths.get(path))>64L*1024*1024) throw new AssertionError("Capture too large");
        ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(Paths.get(path))).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt()!=0x31485242) throw new AssertionError("Unknown capture");
        int radius=b.getInt();
        if ((radius!=128 && radius!=256) || b.getInt()!=8 || b.getInt()!=777777)
            throw new AssertionError("Unexpected fixture");
        Object map=field(draw.getClass(),"map").get(draw);
        Class<?> type=map.getClass();
        java.lang.reflect.Method publish=type.getDeclaredMethod("publish",int.class,int.class,int.class,int[].class);
        java.lang.reflect.Method retire=type.getDeclaredMethod("retire",int.class,int.class,int.class);
        java.lang.reflect.Method pending=type.getDeclaredMethod("pending");
        publish.setAccessible(true);
        retire.setAccessible(true);
        pending.setAccessible(true);
        int across=radius/4;
        int[][] columns=new int[64][16];
        for (int j=0;j<across*across;j++) {
            int count=b.getInt();
            if (count<0 || count>5*64*256 || count>b.remaining()/8) throw new AssertionError("Invalid batch");
            for (int[] col:columns) Arrays.fill(col,0);
            int rx=j%across,rz=j/across;
            for (int k=0;k<count;k++) {
                int x=b.getShort()&65535, z=b.getShort()&65535, y=b.get()&255;
                b.get(); b.get();
                int code=b.get()&255;
                if (code>=16) continue;
                int step=1<<code;
                if (code>4 || x/128!=rx || z/128!=rz || x%step!=0 || z%step!=0 || y>128)
                    throw new AssertionError("Invalid top face");
                int[] col=columns[(x/16%8)+8*(z/16%8)];
                for(int dx=0;dx<step;dx+=4) for(int dz=0;dz<step;dz+=4) {
                    int cell=((x+dx)%16)/4+4*(((z+dz)%16)/4);
                    if (y>(col[cell]&255)) col[cell]=0x97f00000|y;
                }
            }
            for (int i=0;i<64;i++) {
                int x=rx*8-radius+i%8,z=rz*8-radius+i/8;
                if (Math.max(Math.abs(x),Math.abs(z))<14) continue;
                publish.invoke(map,x,0,z,columns[i]);
                retire.invoke(map,x,0,z);
            }
        }
        if (b.hasRemaining()) throw new AssertionError("Trailing data");
        long calls=field(draw.getClass(),"transfers").getLong(draw);
        long pages=field(map.getClass(),"uploads").getLong(map);
        int frames=0;
        long high=0;
        while ((int)pending.invoke(map)>0) {
            long prior=field(draw.getClass(),"bytes").getLong(draw);
            long start=System.nanoTime();
            client.drawFrame();
            glFinish();
            high=Math.max(high,System.nanoTime()-start);
            long bytes=field(draw.getClass(),"bytes").getLong(draw)-prior;
            if (bytes<=0 || bytes>8*1090*4 || ++frames>530) throw new AssertionError("Upload budget "+bytes);
        }
        calls=field(draw.getClass(),"transfers").getLong(draw)-calls;
        pages=field(map.getClass(),"uploads").getLong(map)-pages;
        if (calls<frames || calls>=pages) throw new AssertionError("Missing adjacent transfers");
        System.out.println("STREAM_UPLOAD radius="+radius+" frames="+frames+" maxNs="+high
                +" calls="+calls+" pages="+pages);
        if (compare("radius"+radius)==0) throw new AssertionError("No visible distant geometry");
        timed();
        // Remove only the last sixteen chunks. A counter alone cannot show
        // whether a fragment from the outer band reached the frame buffer.
        client.player.lastYaw=client.player.yaw=180;
        for(int i=0;i<24;i++) client.drawFrame();
        ByteBuffer full=capture(true,0);
        java.lang.reflect.Method forget=type.getDeclaredMethod("forget",int.class,int.class);
        forget.setAccessible(true);
        for (int z=-radius;z<radius;z++) for(int x=-radius;x<radius;x++)
            if(Math.max(Math.max(x,-x-1),Math.max(z,-z-1))>=radius-16) forget.invoke(map,x,z);
        for (int i=0;(int)pending.invoke(map)>0;i++) {
            if(i>530) throw new AssertionError("Eviction backlog");
            client.drawFrame();
        }
        ByteBuffer inner=capture(true,1);
        int pixels=0;
        for(int i=0;i<full.limit();i+=4) if(full.getInt(i)!=inner.getInt(i)) pixels++;
        System.out.println("STREAM_BAND radius="+radius+" changed="+pixels);
        if(pixels==0) throw new AssertionError("No visible outer band");
    }

    private void timed() throws Exception {
        long[][] samples=new long[2][240];
        for (int i=-60;i<240;i++) {
            client.player.lastYaw=client.player.yaw=180+i*1.5f;
            for (int j=0;j<2;j++) {
                int a=(i+j)&1;
                failed.setBoolean(draw,a==0);
                long start=System.nanoTime();
                client.drawFrame();
                glFinish();
                if(i>=0) samples[a][i]=System.nanoTime()-start;
                failed.setBoolean(draw,false);
            }
        }
        for (int i=0;i<2;i++) {
            long sum=0;
            for (long n:samples[i]) sum+=n;
            Arrays.sort(samples[i]);
            System.out.println("STREAM_RESIDENT enabled="+i+" fps="+(240e9/sum)
                    +" median="+samples[i][119]+" p99="+samples[i][237]+" max="+samples[i][239]);
        }
        if (glGetError()!=0) throw new AssertionError("GPU state");
    }

    void run() throws Exception {
        client.options.hideGui=true;
        for (int i=0;i<80;i++) client.gameRenderer.tick();
        pose(.5);
        settle();
        Object scene=scene();
        draw=field(scene.getClass(),"horizon").get(scene);
        if (draw==null) throw new AssertionError("No active horizon");
        failed=field(draw.getClass(),"failed");
        if (compare("start")!=0) throw new AssertionError("Fresh scene leaked history");
        if (Boolean.getBoolean("scene.resume")) {
            client.player.lastYaw=client.player.yaw=0;
            for (int i=0;i<24;i++) client.drawFrame();
            if (compare("restart")==0) throw new AssertionError("No restored foreground direction");
            pose(.5);
        }
        long[] times=new long[360];
        long[] startUtc=new long[times.length], ticks=new long[times.length],
                submission=new long[times.length], sentBytes=new long[times.length];
        long initial=client.world.getTime();
        int worst=-1;
        long slow=0,logic=0,submit=0,wait=0,uploads=0;
        Field bytes=field(draw.getClass(),"bytes");
        for (int i=0;i<times.length;i++) {
            long before=bytes.getLong(draw);
            startUtc[i]=System.currentTimeMillis();
            long start=System.nanoTime();
            double z=.5+128.*(i+1)/times.length;
            pose(z);
            if (i%6==0) {
                client.openScreen(null);
                client.paused=false;
                client.tick();
                pose(z);
            }
            long ready=System.nanoTime();
            client.drawFrame();
            long sent=System.nanoTime();
            glFinish();
            times[i]=System.nanoTime()-start;
            ticks[i]=ready-start;
            submission[i]=sent-ready;
            sentBytes[i]=bytes.getLong(draw)-before;
            if (times[i]>slow) {
                worst=i;
                slow=times[i];
                logic=ready-start;
                submit=sent-ready;
                wait=start+slow-sent;
                uploads=sentBytes[i];
            }
        }
        System.out.println("STREAM_SLOW frame="+worst+" logic="+logic+" submit="+submit+" wait="+wait+" uploaded="+uploads);
        // Buffer observations until the trip is over, including when stdout is redirected.
        for (int i=0;i<times.length;i++)
            System.out.println("STREAM_FRAME "+i+" "+startUtc[i]+" "+ticks[i]+" "+submission[i]
                    +" "+(times[i]-ticks[i]-submission[i])+" "+sentBytes[i]);
        settle();
        Arrays.sort(times);
        System.out.println("STREAM_TRIP frames="+times.length+" ticks="+(client.world.getTime()-initial)
            +" p50="+times[179]+" p95="+times[341]+" p99="+times[356]+" max="+times[359]);
        if (compare("travel")==0) throw new AssertionError("No visible history after movement");
        System.out.println("STREAM_WITNESS "+Class.forName("dev.boron.Renderer").getMethod("stats").invoke(null));
        client.worldRenderer.reload();
        if (scene()!=null) throw new AssertionError("History survived scene reload");
        for (int i=0;i<30;i++) client.drawFrame();
        settle();
        scene=scene();
        draw=field(scene.getClass(),"horizon").get(scene);
        if (compare("reset")!=0) throw new AssertionError("History crossed scenes");
        edit();
        String recording=System.getProperty("scene.recording");
        if (recording!=null) replay(recording);
        System.out.println("LIVESCENE passed");
    }
}
