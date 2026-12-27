import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.entity.mob.animal.PigEntity;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import static org.lwjgl.opengl.GL11.*;

/** Deliberately changes a disposable world. Do not run on a player's save. */
final class FieldLab {
    private final RouteClient game;
    private final World world;
    private final ByteBuffer image;
    private final List<PigEntity> group=new ArrayList<>();

    FieldLab(RouteClient game) {
        this.game=game;
        world=game.world;
        image=ByteBuffer.allocateDirect(game.width*game.height*4);
    }

    private void relight() {
        int limit=0;
        while(world.doLightUpdates())
            if(++limit>10000) throw new IllegalStateException("Light did not settle");
    }

    private void settle() {
        relight();
        game.gameRenderer.render(.5f);
        int limit=0;
        while(!game.worldRenderer.compileChunks(game.player,false))
            if(++limit>12000) throw new IllegalStateException("Scene did not settle");
        for(int i=0;i<32;i++) game.gameRenderer.render(.5f);
        glFinish();
    }

    private byte[] pixels() {
        game.gameRenderer.render(.5f);
        glReadPixels(0,0,game.width,game.height,GL_RGBA,GL_UNSIGNED_BYTE,image);
        if(glGetError()!=0) throw new IllegalStateException("OpenGL capture failed");
        byte[] bytes=new byte[image.capacity()];
        image.get(bytes);
        image.clear();
        return bytes;
    }

    // Animated surfaces vary between stock JVMs. Freeze the exact same
    // world, camera and texture state across the three submissions.
    private void capture(int shot) throws Exception {
        java.lang.reflect.Field scene=null;
        try { scene=Class.forName("dev.boron.Renderer").getDeclaredField("scene"); }
        catch(ClassNotFoundException stock) { /* loader only */ }
        if(scene!=null) scene.setAccessible(true);
        Object active=scene==null ? null : scene.get(null);
        if(scene!=null && active==null) throw new AssertionError("inactive field renderer");
        try {
            for(int i=0;i<3;i++) {
                if(scene!=null) scene.set(null,i==1 ? active : null);
                Files.write(Paths.get("field"+(3*shot+i)+".rgba"),pixels());
                if(scene!=null && scene.get(null)!=(i==1 ? active : null))
                    throw new AssertionError("scene changed");
            }
        } finally {
            if(scene!=null) scene.set(null,active);
        }
    }

    private void lights(int requests) {
        for(int x=15;x<=16;x++) {
            int y=96,z=15, original=world.getBlock(x,y,z);
            if(original!=0) throw new IllegalStateException("Occupied test cell");
            long t=System.nanoTime();
            for(int step=0;step<32;step++) {
                boolean on=(step&1)==0;
                if(!world.setBlock(x,y,z,on?89:0)) throw new AssertionError("missing lamp");
                // Repeated identical notifications with no intervening write or read.
                for(int i=0;i<requests;i++) world.updateLight(LightType.BLOCK,x,y,z,x,y,z);
                relight();
                for(int p=x-14;p<=x+14;p++) {
                    int n=world.getLight(LightType.BLOCK,p,y,z);
                    int expect=on ? 15-Math.abs(p-x) : 0;
                    if (n!=expect) throw new AssertionError("light at "+p+" got "+n+" expected "+expect);
                }
            }
            System.out.println("LIGHT x="+x+" requests="+requests+" transitions=32 samples=928 ns="+(System.nanoTime()-t));
        }
    }

    private void barrier(boolean closed) {
        for(int x=-9;x<=9;x++) for(int y=84;y<=102;y++)
            world.setBlock(x,y,4,closed?1:0);
        settle();
    }

    private long draw() {
        long start=System.nanoTime();
        for(int i=0;i<32;i++) {
            game.gameRenderer.render(.5f);
            glFinish();
        }
        return System.nanoTime()-start;
    }

    // In this fixed setup the eye and every actor are inside the XY extent
    // of the wall, on opposite sides of its Z plane. A single opening
    // invalidates the certificate for the whole group.
    private boolean blocked() {
        for(int x=-9;x<=9;x++) for(int y=84;y<=102;y++)
            if(world.getBlock(x,y,4)!=1) return false;
        return true;
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private void entities(int shot,boolean hidden) throws Exception {
        // Measure the maximum recoverable time before any visibility queries.
        List entities=world.entities;
        List saved=new ArrayList(entities);
        long normal=0, suppressed=0, guarded=0;
        capture(shot);
        for(int trial=0;trial<4;trial++){
            byte[] before=pixels(), omitted;
            if ((trial&1)==0) normal+=draw();
            try {
                entities.removeAll(group);
                omitted=pixels();
                suppressed+=draw();
            } finally {
                entities.clear();
                entities.addAll(saved);
            }
            long start=System.nanoTime();
            for(int frame=0;frame<32;frame++) {
                boolean skip=blocked();
                if(skip!=hidden) throw new AssertionError("barrier classifier");
                try {
                    if(skip) entities.removeAll(group);
                    game.gameRenderer.render(.5f);
                    glFinish();
                } finally {
                    if(skip) {
                        entities.clear();
                        entities.addAll(saved);
                    }
                }
            }
            guarded+=System.nanoTime()-start;
            if ((trial&1)!=0) normal+=draw();
            if(!Arrays.equals(before,pixels()))throw new AssertionError("moving control");
            if(Arrays.equals(before,omitted)!=hidden)throw new AssertionError("visibility witness "+hidden);
        }
        System.out.println("ENTITY shot="+shot+" hidden="+hidden+" actors="+group.size()+" frames=128 normal="+normal+" omitted="+suppressed+" guarded="+guarded);
    }

    private void animation(boolean hidden) {
        byte[] before=pixels();
        if(!Arrays.equals(before,pixels())) throw new AssertionError("moving backdrop");
        long start=System.nanoTime();
        for(int t=0;t<64;t++)game.textureManager.tick();
        glFinish();
        long elapsed=System.nanoTime()-start;
        boolean changed=!Arrays.equals(before,pixels());
        System.out.println("ANIMATION hidden="+hidden+" changed="+changed+" ticks=64 ns="+elapsed);
        if (changed==hidden) throw new AssertionError("animation witness "+hidden);
    }

    void run() throws Exception {
        game.options.hideGui=true;
        lights(0);
        for(int requests:new int[]{32,1,1,32}) lights(requests);
        game.player.lastPitch=game.player.pitch=0;
        game.player.lastYaw=game.player.yaw=0;
        for(int n=0;n<64;n++){
            PigEntity mob=new PigEntity(world);
            mob.setPositionAndAngles((n%8)-3,91,8+n/8,0,0);
            mob.lastX=mob.prevX=mob.x;
            mob.lastY=mob.prevY=mob.y;
            mob.lastZ=mob.prevZ=mob.z;
            if (!world.addEntity(mob))throw new AssertionError("missing actor");
            group.add(mob);
        }
        // Freeze a view of animated water. Closing the wall and opening it
        // without a texture tick must return exactly the same pixels.
        game.player.lastPitch=game.player.pitch=20;
        barrier(false);
        byte[] paused=pixels();
        barrier(true);
        barrier(false);
        if(!Arrays.equals(paused,pixels())) throw new AssertionError("unstable reveal");
        game.player.lastPitch=game.player.pitch=0;
        barrier(true);
        entities(0,true);
        for(int y=90;y<=94;y++) world.setBlock(0,y,4,0);
        settle();
        entities(1,false);
        barrier(false);
        entities(2,false);
        barrier(true);
        animation(true);
        barrier(false);
        game.player.lastPitch=game.player.pitch=20;
        settle();
        if(Arrays.equals(paused,pixels())) throw new AssertionError("missing animation phase witness");
        System.out.println("REVEAL ticks=64 changed=true");
        capture(3);
        animation(false);
        capture(4);
        System.out.println("FIELD complete");
    }
}
