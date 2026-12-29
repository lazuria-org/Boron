import java.awt.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.entity.mob.animal.AnimalEntity;
import net.minecraft.client.render.world.*;
import org.lwjgl.opengl.*;
import static org.lwjgl.opengl.GL11.*;

public final class RouteClient extends Minecraft {
    private static final boolean LIVE=Boolean.getBoolean("scene.live");
    private static final boolean TRAVEL=LIVE || Boolean.getBoolean("scene.travel");
    private static final boolean STREAM=Boolean.getBoolean("scene.stream");
    private static final boolean HD=TRAVEL || STREAM || (System.getProperty("scene.horizon")!=null && Boolean.getBoolean("scene.hd"));
    private static final int W=HD?1920:960,H=HD?1080:540;
    private static final boolean PACK=Boolean.getBoolean("scene.pack");
    private RouteClient(Canvas canvas) { super(null,canvas,null,W,H,false); session=new Session("RenderTrial","-"); }
    public void handleCrash(net.minecraft.util.crash.CrashReport failed) {
        failed.exception.printStackTrace();
        Runtime.getRuntime().halt(2);
    }
    public void pauseGame(){}
    public void lockMouse(){}
    public void unlockMouse(){}
    public static void play() {
        try {
            Frame frame=new Frame("Worldline offline GL");
            frame.setUndecorated(true);
            frame.setFocusableWindowState(false);
            Canvas canvas=new Canvas();
            canvas.setPreferredSize(new Dimension(W,H));
            frame.add(canvas);
            frame.pack();
            RouteClient c=new RouteClient(canvas);
            if (!PACK) { c.start(); return; }
            Thread game = new Thread(c, "Minecraft main thread");
            game.start();
            game.join();
        } catch(Throwable t){t.printStackTrace(); Runtime.getRuntime().halt(2);}
    }
    @Override public void run(){try{start();}catch(Throwable t){t.printStackTrace();Runtime.getRuntime().halt(3);}}
    private void start() throws Exception {
        running=true;
        init();
        exercise();
    }
    // The driver runs the game directly and bypasses Minecraft.run's frame boundary.
    // Force identical full recompiles, including the worker drain and first visible frame.
    private void rebuild() throws Exception {
        Class<?> renderer=Class.forName("dev.boron.Renderer");
        java.lang.reflect.Method stats=renderer.getMethod("stats");
        for (int run=-1;run<5;run++) {
            glFinish();
            long start=System.nanoTime();
            worldRenderer.reload();
            drawFrame();
            for (int i=0;!worldRenderer.compileChunks(player,false);i++)
                if (i>10000) throw new AssertionError("Reload did not settle");
            int frames=0;
            while (frames<33) {
                frames++;
                drawFrame();
                if (stats.invoke(null).toString().contains(" pending=0 ")) break;
            }
            glFinish();
            long elapsed=System.nanoTime()-start;
            String state=stats.invoke(null).toString();
            if (!state.contains(" pending=0 ") || glGetError()!=0) throw new AssertionError(state);
            System.out.println("RELOAD "+run+" ns="+elapsed+" "+state);
            // Keep the frame clock identical when a control needs more drain draws.
            for (int i=frames;i<33;i++) drawFrame();
            capture();
        }
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }
    private static void beginFrame() {
        net.minecraft.util.math.Box.resetPool();
        net.minecraft.util.math.Vec3d.resetPool();
    }

    void drawFrame() {
        beginFrame();
        gameRenderer.render(.5f);
    }

    private int ticks;
    @Override public void tick(){super.tick(); if(PACK && ++ticks==40)try{exercise();}catch(Throwable t){t.printStackTrace();Runtime.getRuntime().halt(4);}}
    private void exercise() throws Exception {
        System.out.println("RENDERER "+glGetString(GL_RENDERER)+" "+glGetString(GL_VERSION)+" "+width+"x"+height);
        Display.setVSyncEnabled(false);
        options.musicVolume=0;
        options.soundVolume=0;
        options.fpsLimit=0;
        options.viewDistance=Integer.getInteger("scene.view",0);
        options.fancyGraphics=true;
        options.advancedOpengl=false;
        options.ambientOcclusion=true;
        if (STREAM && System.getProperty("scene.guest")!=null) {
            if (PACK || TRAVEL || !Files.isRegularFile(Paths.get(".boron-disposable"))) throw new AssertionError("fixture");
            new StreamTrial(this).guest(Integer.getInteger("scene.guest"));
            report();
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
        interactionManager=new SurvivalInteractionManager(this);
        if (System.getProperty("scene.horizon")!=null) {
            if (PACK || TRAVEL || !Files.isRegularFile(Paths.get(".boron-disposable"))) throw new AssertionError("fixture");
            worldRenderer.releaseGlLists();
            worldRenderer=new HorizonLab(this,Paths.get(System.getProperty("scene.horizon")));
        } else if (!STREAM && !TRAVEL && !PACK && !Boolean.getBoolean("scene.field")
                && !Boolean.getBoolean("scene.standalone") && !Boolean.getBoolean("scene.rebuild")) {
            worldRenderer.releaseGlLists();
            worldRenderer=new StreamTrial.Reference(this);
        }
        for(net.minecraft.block.Block block:net.minecraft.block.Block.BY_ID) if(block!=null&&block.id>96) System.out.println("MODBLOCK "+block.id+" "+block.getClass().getName());
        startGame("world","world",777777L);
        openScreen(null);
        paused=false;
        System.out.println("STARTED "+getWorldDebugInfo());
        player.setPositionAndAngles(0.5,91,0.5,0,20);
        world.setAllowedMobSpawns(false,false);
        world.random.setSeed(777777L);
        if (net.minecraft.world.World.class.getName().equals("net.minecraft.class_18")) {
            java.lang.reflect.Field random=net.minecraft.world.World.class.getDeclaredField("field_203");
            random.setAccessible(true);
            random.setInt(world,173);
        } else world.randomTickLCG=173;
        int warmup=Boolean.getBoolean("scene.frozen") ? 0 : 2;
        for(int t=0;t<warmup;t++){
            player.setPositionAndAngles(0.5,91,0.5,0,20);
            openScreen(null);
            paused=false;
            beginFrame();
            tick();
        }
        player.setPositionAndAngles(0.5,91,0.5,0,20);
        player.lastX=player.prevX=player.x;
        player.lastY=player.prevY=player.y;
        player.lastZ=player.prevZ=player.z;
        player.lastYaw=player.yaw=0;player.lastPitch=player.pitch=20;
        openScreen(null);
        paused=false;
        camera=player;
        drawFrame();
        int builds=0;
        while(!worldRenderer.compileChunks(player,false)){
            if (++builds>10000) throw new IllegalStateException("build did not settle");
        }
        System.out.println("BUILT "+builds);
        if (STREAM) {
            if (PACK || TRAVEL || !Files.isRegularFile(Paths.get(".boron-disposable"))) throw new AssertionError("fixture");
            new StreamTrial(this).run();
            report();
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
        if (worldRenderer instanceof HorizonLab) {
            ((HorizonLab)worldRenderer).run();
            report();
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
        if (Boolean.getBoolean("scene.rebuild")) { rebuild(); return; }
        if (Boolean.getBoolean("scene.standalone")) {
            if (!Files.isRegularFile(Paths.get(".boron-disposable"))) throw new AssertionError("fixture");
            int before=world.getBlock(0,89,5);
            if (before!=0) throw new AssertionError("occupied cell");
            for (int block:new int[]{0,89,0}) {
                if (world.getBlock(0,89,5)!=block && !world.setBlock(0,89,5,block))
                    throw new AssertionError("block change failed");
                while(world.doLightUpdates()) { /* finish light updates */ }
                for (int i=0; i<60; i++) drawFrame();
                int drain=0;
                while (!worldRenderer.compileChunks(player,false)) {
                    if (++drain>10000) throw new AssertionError("terrain work pending");
                }
                glFinish();
                if (world.getBlock(0,89,5)!=block) throw new AssertionError("wrong cell");
                System.out.println("BORON_TEST_CELL "+block+" "+world.getLight(net.minecraft.world.LightType.BLOCK,0,89,5));
                capture();
            }
            world.save(true,null);
            report();
            System.out.println("BORON_TEST_COMPLETE "+world.getTime());
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
        if (Boolean.getBoolean("scene.field")) {
            new FieldLab(this).run();
            report();
            worldRenderer.reload();
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
        if (TRAVEL) { travel(); return; }
        if (!PACK) {
            compareTerrain();
            return;
        }
        for(Class<?> c=worldRenderer.getClass();c!=null;c=c.getSuperclass()) {
            for(java.lang.reflect.Field f:c.getDeclaredFields()) if(f.getType()==RenderChunk[].class){
                f.setAccessible(true);
                RenderChunk[] sections=(RenderChunk[])f.get(worldRenderer);
                if(sections!=null&&sections.length>0&&sections[0]!=null)
                    System.out.println("BUILDER "+sections[0].getClass().getName()+" count="+sections.length);
            }
        }
        report();
        fixture();
        int warm=Integer.getInteger("scene.warm",450);
        int count=Integer.getInteger("scene.count",1200);
        for(int i=0;i<warm;i++){
            drawFrame();
            if((i%100)==0)System.out.println("WARM "+i+" "+getRenderChunkDebugInfo());
        }
        glFinish();
        report();
        System.out.println("SCENE "+getRenderChunkDebugInfo()+" "+getRenderEntityDebugInfo()+" "+getWorldDebugInfo());
        if (glGetError()!=0)throw new IllegalStateException("OpenGL state error");
        capture();
        long[] ns=new long[count];
        long now=System.nanoTime(),start=now;
        for(int i=0;i<count;i++){
            drawFrame();
            glFinish();
            long end=System.nanoTime();
            ns[i]=end-now;
            now=end;
        }
        if (glGetError()!=0) throw new IllegalStateException("OpenGL error");
        System.out.println("END "+getRenderChunkDebugInfo()+" "+getRenderEntityDebugInfo());
        capture();
        Arrays.sort(ns);
        System.out.println("MEASURED count="+count+" wall="+(now-start)+" fps="+(1e9*count/(now-start))+
            " medianMS="+ns[(count-1)/2]/1e6+" p99MS="+ns[(int)Math.ceil(0.99*count)-1]/1e6);
        report();
        worldRenderer.reload();
        report();
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }
    // Two independent disposable clients take turns. The live trial also
    // advances the simulation and times the drain after each trip.
    private void travel() throws Exception {
        // Saved animals pick different headings even in loader-only controls.
        // Initial compilation loads more chunks. Prepare the fixture after it.
        for (Object e : world.entities.toArray()) {
            if (e instanceof AnimalEntity) world.removeEntity((AnimalEntity)e);
        }
        world.tickEntities();
        player.setPositionAndAngles(.5,91,.5,0,20);
        player.lastX=player.prevX=player.x;
        player.lastY=player.prevY=player.y;
        player.lastZ=player.prevZ=player.z;
        player.lastYaw=player.yaw=0;
        player.lastPitch=player.pitch=20;
        for (Object e : world.entities) if (e instanceof AnimalEntity)
            throw new AssertionError("Uncontrolled animal in travel fixture");
        System.out.println("TRAVEL_FIXTURE animals=0");
        Path sync=Paths.get(System.getProperty("scene.sync")).toRealPath();
        String order=System.getProperty("scene.order");
        String arm=System.getProperty("scene.arm");
        if (!("abbabaab".equals(order) || "baababba".equals(order))
                || !("a".equals(arm) || "b".equals(arm)) || PACK)
            throw new IllegalArgumentException("Invalid motion trial");
        for (int i=0; i<580; i++) drawFrame();
        glFinish();
        capture();
        for (int i=1; i<=4; i++) {
            player.lastYaw=player.yaw=90*i;
            for (int j=0; j<35; j++) drawFrame();
            capture();
        }
        Files.createFile(sync.resolve(arm));
        long start=System.nanoTime();
        // Only the paused trial repeats a full untimed circuit.
        String schedule=LIVE ? order : order+order;
        for (int slot=0; slot<schedule.length(); slot++) {
            if (schedule.charAt(slot)!=arm.charAt(0)) continue;
            while (!Files.exists(sync.resolve("a")) || !Files.exists(sync.resolve("b"))
                    || (slot>0 && !Files.exists(sync.resolve("done"+(slot-1))))) {
                if (System.nanoTime()-start>450_000_000_000L)
                    throw new IllegalStateException("Missing motion partner");
                Thread.sleep(25);
            }
            for (int i=0; i<128; i++) {
                drawFrame();
                glFinish();
            }
            if (LIVE) activeTrip(slot);
            else trip(slot-order.length(), slot<2);
            Files.createFile(sync.resolve("done"+slot));
        }
        if ("b".equals(arm) && !LIVE) {
            System.out.println("STATS "+Class.forName("dev.boron.Renderer").getMethod("stats").invoke(null));
        }
        worldRenderer.reload();
        System.out.println("TRAVEL "+arm+" "+order+" complete");
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    // Advance the original client and world on a fixed frame schedule. Wall
    // time includes remaining section work and uploads, without readback.
    private void activeTrip(int slot) throws Exception {
        int before=RenderChunk.updateCounter;
        long clock=world.getTime();
        long[] ns=new long[360], simulation=new long[360], render=new long[360];
        int[] work=new int[360];
        int completed=before;
        long uptime=java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime();
        long start=System.nanoTime(), last=start;
        for (int i=0; i<ns.length; i++) {
            beginFrame();
            double z=.5+40*(1-Math.cos(2*Math.PI*(i+1)/ns.length));
            player.setPositionAndAngles(.5,91,z,0,20);
            if (i%6==0) {
                openScreen(null);
                paused=false;
                tick();
                player.setPositionAndAngles(.5,91,z,0,20);
            }
            player.lastX=player.prevX=player.x;
            player.lastY=player.prevY=player.y;
            player.lastZ=player.prevZ=player.z;
            player.lastYaw=player.yaw=0;
            player.lastPitch=player.pitch=20;
            long ready=System.nanoTime();
            gameRenderer.render(.5f);
            long submitted=System.nanoTime();
            glFinish();
            long now=System.nanoTime();
            simulation[i]=ready-last;
            render[i]=submitted-ready;
            work[i]=RenderChunk.updateCounter-completed;
            completed=RenderChunk.updateCounter;
            ns[i]=now-last;
            last=now;
        }
        int moving=RenderChunk.updateCounter-before, iterations=0;
        while (!worldRenderer.compileChunks(player,false))
            if (++iterations>20000) throw new IllegalStateException("Active trip did not settle");
        for(int i=0; i<32; i++) drawFrame();
        glFinish();
        long end=System.nanoTime();
        // Emit only after measuring the drain. Each row describes one completed frame.
        StringBuilder profile=new StringBuilder(24000);
        for(int i=0;i<ns.length;i++) profile.append("FRAME ").append(slot).append(' ').append(i)
            .append(' ').append(uptime).append(' ').append(simulation[i]).append(' ').append(render[i])
            .append(' ').append(ns[i]-simulation[i]-render[i]).append(' ').append(work[i]).append('\n');
        System.out.print(profile);
        if(world.getTime()-clock!=60 || glGetError()!=0)
            throw new IllegalStateException("Unstable tick clock "+(world.getTime()-clock));
        try {
            String state=(String)Class.forName("dev.boron.Renderer").getMethod("stats").invoke(null);
            System.out.println("DRAIN "+state);
            if (!state.contains(" pending=0 ") || !state.contains(" queued=0 "))
                throw new IllegalStateException("Worker queue did not settle");
        } catch(ClassNotFoundException control) {
            System.out.println("DRAIN loader");
        }
        // The original game advances animation and entity state independently
        // in each JVM. Compare the same world with no tick between samples.
        Class<?> renderer=null;
        try { renderer=Class.forName("dev.boron.Renderer"); }
        catch (ClassNotFoundException control) { /* loader alone */ }
        java.lang.reflect.Field field=renderer==null ? null : renderer.getDeclaredField("scene");
        if (field!=null) field.setAccessible(true);
        Object scene=field==null ? null : field.get(null);
        if (renderer!=null && scene==null) throw new AssertionError("Missing scene");
        try {
            for (int i=0;i<3;i++) {
                if (field!=null) field.set(null,i==1 ? scene : null);
                drawFrame();
                glFinish();
                capture();
            }
        } finally { if (field!=null) field.set(null,scene); }
        Arrays.sort(ns);
        System.out.println("ACTIVE slot="+slot+" frames="+ns.length+" ticks=60 time="+world.getTime()
                +" entities="+world.entities.size()+" rebuilt="+moving+" settled="+(RenderChunk.updateCounter-before)
                +" wall="+(end-start)+" motion="+(last-start)+" drain="+(end-last)
                +" p99="+ns[(int)Math.ceil(.99*ns.length)-1]+" max="+ns[ns.length-1]);
        System.out.flush();
    }

    private void trip(int slot, boolean sample) throws Exception {
        int before=RenderChunk.updateCounter;
        long[] ns=new long[720];
        long start=System.nanoTime(), last=start;
        for (int i=0; i<ns.length; i++) {
            double z=.5+24*(1-Math.cos(2*Math.PI*(i+1)/ns.length));
            player.setPositionAndAngles(.5,91,z,0,20);
            player.lastX=player.prevX=player.x;
            player.lastY=player.prevY=player.y;
            player.lastZ=player.prevZ=player.z;
            player.lastYaw=player.yaw=0;
            player.lastPitch=player.pitch=20;
            drawFrame();
            glFinish();
            // Sample the first trip in each JVM during rebuilds, outside measured slots.
            if (sample && (i+1)%120==0 && i+1<ns.length) capture();
            long now=System.nanoTime();
            ns[i]=now-last;
            last=now;
        }
        if (glGetError()!=0) throw new IllegalStateException("OpenGL during trip");
        int rebuilt=RenderChunk.updateCounter-before;
        int pending=0;
        while (!worldRenderer.compileChunks(player,false)) {
            if (++pending>10000) throw new IllegalStateException("Trip did not settle");
        }
        System.out.println("REBUILT "+rebuilt+" settled="+(RenderChunk.updateCounter-before)+" pending="+pending);
        for (int i=0; i<32; i++) drawFrame();
        if (slot<0) {
            System.out.println("WARMED slot="+slot+" count="+ns.length);
            return;
        }
        capture();
        Arrays.sort(ns);
        System.out.println("MEASURED slot="+slot+" count="+ns.length+" wall="+(last-start)
                +" fps="+(1e9*ns.length/(last-start))+" medianMS="+ns[(ns.length-1)/2]/1e6
                +" p99MS="+ns[(int)Math.ceil(.99*ns.length)-1]/1e6);
        System.out.flush();
    }

    // The atlas is on unit zero. The remaining buffer bindings belong to
    // the caller and must survive every batch, including intervening lists.
    private void verifyBindings() {
        int[] old=new int[6], marker=new int[6];
        if(glGetInteger(GL13.GL_ACTIVE_TEXTURE)!=GL13.GL_TEXTURE0) throw new AssertionError("unexpected atlas unit");
        try {
            for(int i=0;i<marker.length;i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE1+i);
                old[i]=glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER);
                marker[i]=glGenTextures();
                glBindTexture(GL31.GL_TEXTURE_BUFFER,marker[i]);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            drawFrame();
            glFinish();
            if(glGetInteger(GL13.GL_ACTIVE_TEXTURE)!=GL13.GL_TEXTURE0) throw new AssertionError("lost atlas unit");
            for(int i=0;i<marker.length;i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE1+i);
                if(marker[i]==0 || glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER)!=marker[i])
                    throw new AssertionError("changed texture binding "+(i+1));
            }
        } finally {
            for(int i=0;i<marker.length;i++) if(marker[i]!=0) {
                GL13.glActiveTexture(GL13.GL_TEXTURE1+i);
                glBindTexture(GL31.GL_TEXTURE_BUFFER,old[i]);
                glDeleteTextures(marker[i]);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if(glGetError()!=0)throw new AssertionError("GL error during state check");
        System.out.println("BINDINGS preserved=6 active=0");
    }

    // Switch only submission in a paused private world. World and renderer callbacks
    // remain attached. Controls must agree on either side of a candidate frame.
    private void compareTerrain() throws Exception {
        int warm=Integer.getInteger("scene.warm",450);
        int count=Integer.getInteger("scene.count",1200);
        for(int i=0;i<warm;i++){
            drawFrame();
            if((i%100)==0)System.out.println("WARM "+i+" "+getRenderChunkDebugInfo());
        }
        glFinish();
        System.out.println("SCENE "+getRenderChunkDebugInfo()+" "+getRenderEntityDebugInfo()+" "+getWorldDebugInfo());
        if (glGetError()!=0)throw new IllegalStateException("OpenGL state error");
        capture();
        Class<?> renderer=Class.forName("dev.boron.Renderer");
        java.lang.reflect.Field f=renderer.getDeclaredField("scene");
        f.setAccessible(true);
        Object scene=f.get(null);
        if(scene==null)throw new AssertionError("no renderer");
        verifyBindings();
        long[][] nanos=new long[2][count];
        int wins=0;
        for(int i=-64;i<count;i++){
            for(int j=0;j<2;j++){
                int arm=(i+j)&1;
                f.set(null,arm==0?null:scene);
                long start=System.nanoTime();
                drawFrame();
                glFinish();
                if(i>=0)nanos[arm][i]=System.nanoTime()-start;
            }
            if(i>=0 && nanos[0][i]>nanos[1][i]) wins++;
        }
        f.set(null,scene);
        if(glGetError()!=0)throw new AssertionError("GL error");
        long[] diff=new long[count];
        for(int i=0;i<count;i++)diff[i]=nanos[0][i]-nanos[1][i];
        Arrays.sort(diff);
        System.out.println("PAIRS wins="+wins+" n="+count+" medianGainNS="+diff[count/2]);
        for(int arm=0;arm<2;arm++){
            long[] ns=nanos[arm];long elapsed=0;
            for(long value:ns) elapsed+=value;
            Arrays.sort(ns);
            System.out.println("MEASURED arm="+arm+" fps="+(1e9*count/elapsed)+" medianMS="+ns[count/2]/1e6+" p99MS="+ns[(int)Math.ceil(.99*count)-1]/1e6);
        }
        System.out.println("STATS "+renderer.getMethod("stats").invoke(null));
        ((StreamTrial.Reference)worldRenderer).bind(f,scene);
        int n=0;
        for(int yaw:new int[]{0,65,109,-137,180,-70,15,25,35,45,55,95,125,155,165,-10,-30,-60,-90,-120,-160,230,260,295}){
            player.lastPitch=player.pitch= n<6?20:n<12?55:n<18?0:78;
            player.lastYaw=player.yaw=yaw;
            for(int i=0;i<24;i++)drawFrame();
            bracket(f,scene,"ANGLE="+yaw);
            n++;
        }
        for(int k=0;k<40;k++){
            int z=(k<=20?k:40-k)*2;
            player.lastZ=player.prevZ=player.z=0.5+z;
            drawFrame();
            for (int i=0; !worldRenderer.compileChunks(player,false); i++) {
                if (i>10000) throw new IllegalStateException("moving build did not settle");
            }
            for(int i=0;i<4;i++) drawFrame();
            if(k%4==0 || k==39) {
                player.lastPitch=player.pitch=20;
                player.lastYaw=player.yaw=k*9;
                for(int i=0;i<48;i++)drawFrame();
                bracket(f,scene,"PATH="+k);
            }
        }
        if(glGetError()!=0)throw new AssertionError("movement");
        System.out.println("MOVED "+renderer.getMethod("stats").invoke(null));
        sweep(f,scene);
        worldRenderer.reload();
        System.out.println("RESET "+renderer.getMethod("stats").invoke(null));
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    // Compare terrain with the HUD off. The vignette adapts to camera altitude
    // across render calls even when ticks are paused.
    private void sweep(java.lang.reflect.Field field, Object scene) throws Exception {
        ByteBuffer before=org.lwjgl.BufferUtils.createByteBuffer(W*H*4);
        ByteBuffer actual=org.lwjgl.BufferUtils.createByteBuffer(W*H*4);
        ByteBuffer after=org.lwjgl.BufferUtils.createByteBuffer(W*H*4);
        Random random=new Random(1703);
        double[] heights={92.62,57.625,67.325,129.031,80.125,105,45.9,63.1};
        StreamTrial.Reference reference=(StreamTrial.Reference)worldRenderer;
        ByteBuffer close=org.lwjgl.BufferUtils.createByteBuffer(W*H*4);
        int extended=0;
        boolean hud=options.hideGui;
        options.hideGui=true;
        for (int i=0; i<1200; i++) {
            player.lastY=player.prevY=player.y=heights[i/30%heights.length];
            player.lastX=player.prevX=player.x=i%5==0 ? 0.5 : random.nextDouble()*7+.1;
            player.lastZ=player.prevZ=player.z=i%5==0 ? 0.5 : random.nextDouble()*7+.1;
            player.lastYaw=player.yaw=random.nextFloat()*360f-180f;
            player.lastPitch=player.pitch=random.nextFloat()*170f-85f;
            drawFrame();
            for (int j=0; !worldRenderer.compileChunks(player,false); j++) {
                if (j>10000) throw new IllegalStateException("sweep build did not settle");
            }
            for (int j=0; j<16; j++) drawFrame();
            for (int arm=0;arm<2;arm++) {
                reference.include(arm==1);
                sample(field,null,before);
                sample(field,scene,actual);
                sample(field,null,after);
                field.set(null,scene);
                if (!before.equals(after)) throw new AssertionError("Unstable sweep control "+i+" arm "+arm);
                if (!actual.equals(before)) throw new AssertionError("Terrain differs at sweep "+i+" arm "+arm
                        +" position "+player.x+" "+player.y+" "+player.z+" angles "+player.yaw+" "+player.pitch);
                if (arm==0) {
                    close.clear();
                    close.put(actual.duplicate()).flip();
                }
                else if (!close.equals(actual)) extended++;
            }
        }
        options.hideGui=hud;
        System.out.println("SWEEP seed=1703 matched=1200");
        if (extended==0) throw new AssertionError("No distant geometry in sweep");
        System.out.println("COMPOSITE seed=1703 matched=1200 changed="+extended);
    }

    private void sample(java.lang.reflect.Field field, Object scene, ByteBuffer frame) throws Exception {
        field.set(null,scene);
        drawFrame();
        glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,frame);
        if (glGetError()!=0 || field.get(null)!=scene) throw new AssertionError("Invalid sweep sample");
    }

    private void bracket(java.lang.reflect.Field field, Object scene, String view) throws Exception {
        for(char arm:new char[]{'A','B','A'}){
            Object selected=arm=='A' ? null : scene;
            field.set(null,selected);
            drawFrame();
            glFinish();
            if(field.get(null)!=selected) throw new AssertionError("Renderer changed during control");
            System.out.println(view+" "+arm);
            capture();
        }
        field.set(null,scene);
    }

    // Render two adjacent sections, one with mod callbacks, then retire queued work.
    void fixture() throws Exception {
        int pipe=0;
        for(net.minecraft.block.Block b:net.minecraft.block.Block.BY_ID) if(b!=null && (b.getClass().getName().endsWith(".BlockWoodenPipe")||b.getClass().getName().endsWith(".BlockGenericPipe"))) pipe=b.id;
        if(pipe==0||!net.minecraft.block.Block.BY_ID[118].getClass().getName().equals("ic2.BlockMachine")) throw new AssertionError("missing mod");
        int base=glGenLists(6);
        RenderChunk[] chunks={new RenderChunk(world,new ArrayList<>(),0,96,0,16,base),new RenderChunk(world,new ArrayList<>(),16,96,0,16,base+3)};
        for(int x=0;x<32;x++) for(int z=0;z<16;z++) for(int y=96;y<112;y++)
            if(world.getBlock(x,y,z)!=0) world.setBlockQuietly(x,y,z,0);
        for(int x=9;x<23;x++)for(int z=4;z<=10;z++) world.setBlockQuietly(x,98,z,1);
        world.setBlockQuietly(16,99,7,20);
        world.setBlockQuietly(17,99,7,4);
        for(int step=0;step<5;step++) {
            int block = new int[]{0,118,pipe,118,0}[step];
            world.setBlockQuietly(14,99,7,block);
            if(world.getBlock(14,99,7)!=block) throw new AssertionError("wrong block");
            for(RenderChunk chunk:chunks) {chunk.markDirty();chunk.compile();chunk.visible=true;}
            glPushAttrib(GL_ALL_ATTRIB_BITS);
            glMatrixMode(GL_PROJECTION);glPushMatrix();glLoadIdentity();
            glOrtho(-8,8,-4.5,4.5,-100,100);
            glMatrixMode(GL_MODELVIEW);glPushMatrix();glLoadIdentity();glRotatef(22,1,0,0);glRotatef(15,0,1,0);
            glDisable(GL_LIGHTING);glDisable(GL_CULL_FACE);glDisable(GL_FOG);glEnable(GL_TEXTURE_2D);
            glEnable(GL_DEPTH_TEST);glDepthMask(true);glClearColor(.1f,.18f,.4f,1);
            glColor4f(1,1,1,1);
            for(int frame=0;frame<3;frame++) {
                glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
                for(int pass=0;pass<2;pass++) {
                    if(pass==1){glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);} else glDisable(GL_BLEND);
                    textureManager.bind(textureManager.load("/terrain.png"));
                    ChunkRenderer group=new ChunkRenderer();
                    group.init(0,0,0,16,99,7);
                    for(RenderChunk c:chunks) if(c.getGlList(pass)>=0)group.addGlList(c.getGlList(pass));
                    group.render();
                }
                glFinish();
                Thread.sleep(12);
            }
            System.out.println("FIXTURE step="+step+" block="+block);
            capture();
            report();
            glMatrixMode(GL_MODELVIEW);glPopMatrix();glMatrixMode(GL_PROJECTION);glPopMatrix();glMatrixMode(GL_MODELVIEW);glPopAttrib();
        }
        for(int t=0;t<18;t++) {
            RenderChunk c=chunks[0];
            world.setBlockQuietly(14,99,7,t%2==0?4:0);
            c.markDirty();c.compile();
        }
        for(RenderChunk c:chunks)c.delete();
        glDeleteLists(base,6);
        Thread.sleep(50);
        try {
            Class.forName("dev.boron.Renderer").getMethod("submit",java.nio.IntBuffer.class).invoke(null,org.lwjgl.BufferUtils.createIntBuffer(0));
        } catch(ClassNotFoundException absent){}
        if(glGetError()!=0) throw new AssertionError("OpenGL after rebuild");
        report();
    }
    void report() throws Exception {
        try{System.out.println("BORON_FIXTURE "+Class.forName("dev.boron.Renderer").getMethod("stats").invoke(null));}catch(ClassNotFoundException absent){}
    }
    private int shot;
    private void capture() throws Exception {
        ByteBuffer buf=org.lwjgl.BufferUtils.createByteBuffer(width*height*4);
        glReadPixels(0,0,width,height,GL_RGBA,GL_UNSIGNED_BYTE,buf);
        if(glGetError()!=0)throw new IllegalStateException("image not read");
        System.out.println("POS "+player.x+" "+player.y+" "+player.z+" "+player.pitch+" "+player.yaw+" "+screen+" "+world.getSeed());

        java.util.zip.CRC32 crc=new java.util.zip.CRC32();
        java.util.HashSet<Integer> colors=new java.util.HashSet<>();
        for (int i=0;i<buf.limit();i+=128)colors.add(buf.getInt(i));
        byte[] bytes=new byte[buf.limit()];
        buf.duplicate().get(bytes);
        java.nio.file.Files.write(java.nio.file.Paths.get((PACK?"image":"shot")+(shot++)+".rgba"),bytes);
        crc.update(buf);
        System.out.println("IMAGE "+crc.getValue()+" colors "+colors.size());
        if (colors.size()<16)throw new IllegalStateException("blank frame");
    }
}
