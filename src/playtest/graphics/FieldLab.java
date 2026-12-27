import java.nio.ByteBuffer;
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

    private void lights() {
        for(int x=15;x<=16;x++) {
            int y=96,z=15, original=world.getBlock(x,y,z);
            if(original!=0) throw new IllegalStateException("Occupied test cell");
            long t=System.nanoTime();
            for(int step=0;step<32;step++) {
                boolean on=(step&1)==0;
                if(!world.setBlock(x,y,z,on?89:0)) throw new AssertionError("missing lamp");
                relight();
                for(int p=x-14;p<=x+14;p++) {
                    int n=world.getLight(LightType.BLOCK,p,y,z);
                    int expect=on ? 15-Math.abs(p-x) : 0;
                    if (n!=expect) throw new AssertionError("light at "+p+" got "+n+" expected "+expect);
                }
            }
            System.out.println("LIGHT x="+x+" transitions=32 samples=928 ns="+(System.nanoTime()-t));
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

    @SuppressWarnings({"unchecked","rawtypes"})
    private void entities(boolean hidden) {
        // Measure the maximum recoverable time before any visibility queries.
        List entities=world.entities;
        List saved=new ArrayList(entities);
        long normal=0, suppressed=0;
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
            if ((trial&1)!=0) normal+=draw();
            if(!Arrays.equals(before,pixels()))throw new AssertionError("moving control");
            if(Arrays.equals(before,omitted)!=hidden)throw new AssertionError("visibility witness "+hidden);
        }
        System.out.println("ENTITY hidden="+hidden+" actors="+group.size()+" frames=128 normal="+normal+" omitted="+suppressed);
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

    void run() {
        game.options.hideGui=true;
        lights();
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
        barrier(true);
        entities(true);
        animation(true);
        barrier(false);
        entities(false);
        game.player.lastPitch=game.player.pitch=20;
        settle();
        animation(false);
        System.out.println("FIELD complete");
    }
}
