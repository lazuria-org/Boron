package dev.boron;

import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.lwjgl.opengl.GLContext;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;

/** Entry points bound to the game's client thread by RenderPatch. Never enter GL on a worker. */
public final class Renderer {
    private Renderer() {}

    private static final class Slot {
        final SectionMesh input;
        final RegionBuffers.Slice[] slices = new RegionBuffers.Slice[2];
        Portals.Node node;
        Slot(SectionMesh mesh) { input = mesh; }
    }

    private static final int LIMIT = 192;
    private static final int QUEUED_BYTES = 24*1024*1024;
    private static final ThreadLocal<int[]> QUEUE = ThreadLocal.withInitial(() -> new int[4096]);
    private static Scene scene;
    private static HorizonCache cache;
    private static HorizonMap restored;
    private static DeferredLists deferred;
    // The group hook is bound once per game classloader and survives terrain reloads.
    private static boolean grouped;
    private static int listId;
    private static SectionMesh current;
    private static SectionMesh.Layer layer;
    private static boolean unsupported;

    private static final class Scene {
        final Streams streams = new Streams();
        final RegionBuffers buffers = new RegionBuffers();
        final Portals portals = new Portals();
        final Map<Integer, Slot> slots = new HashMap<>();
        // Direct-mapped display list cache. An ID collision falls back to the game list.
        final Slot[] passes = new Slot[32768];
        final ArrayBlockingQueue<SectionMesh> ready = new ArrayBlockingQueue<>(LIMIT);
        final ThreadPoolExecutor workers;
        final DrawBatches batches = new DrawBatches();
        final HorizonMap history;
        final HorizonDraw horizon;
        int inFlight, queued, eyeX, eyeY, eyeZ, settling;
        long submitted, retired, declined, custom, drawn, hidden, original, groups;

        Scene(boolean stock) {
            int n = Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()-1));
            workers = new ThreadPoolExecutor(n,n,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(LIMIT),r -> {
                Thread t = new Thread(r,"Boron mesh");
                t.setDaemon(true);
                return t;
            });
            workers.allowCoreThreadTimeOut(true);
            buffers.start(stock);
            if (stock && buffers.batch.linked()) deferred=new DeferredLists();
            history=stock && buffers.batch.linked() ? (restored==null ? new HorizonMap() : restored) : null;
            restored=null;
            horizon=history==null ? null : new HorizonDraw(history);
        }

        void drop(int id) {
            Slot old = slots.remove(id);
            if (old==null) return;
            old.input.retired = true;
            if (history!=null && old.node!=null) history.retire(old.input.x,old.input.y,old.input.z);
            if (deferred!=null) {
                deferred.forget(id);
                deferred.forget(id+1);
            }
            portals.remove(old.node);
            settling = 16;
            for (int i=0; i<2; i++) {
                int p = (id+i) & (passes.length-1);
                if (passes[p]==old) passes[p] = null;
                buffers.release(old.slices[i]);
            }
        }

        void restore(SectionMesh input) {
            if (deferred==null) return;
            deferred.restore(input.id);
            deferred.restore(input.id+1);
        }

        void submit(SectionMesh input) {
            int bytes = input.bytes();
            if (inFlight>=16 || queued+bytes>QUEUED_BYTES) collect();
            if (inFlight>=LIMIT || queued+bytes>QUEUED_BYTES) { declined++; restore(input); return; }
            queued+=bytes;
            slots.put(input.id,new Slot(input));
            submitted++;
            inFlight++;
            workers.execute(() -> {
                try {
                    if (!input.build(QUEUE.get())) input.rejected = true;
                } catch (RuntimeException invalid) {
                    input.rejected = true;
                } finally {
                    ready.add(input);
                }
            });
        }

        void collect() {
            // A saturated worker pool leaves the section on its original list without waiting.
            SectionMesh input = ready.poll();
            if (input==null) return;
            int bound = glGetInteger(GL_ARRAY_BUFFER_BINDING);
            try {
                do {
                    inFlight--;
                    queued-=input.bytes();
                    Slot slot = slots.get(input.id);
                    if (slot==null || slot.input!=input || input.retired) {
                        retired++;
                    } else if (input.rejected) {
                        declined++;
                        restore(input);
                        drop(input.id);
                    } else {
                        publish(slot);
                    }
                } while ((input=ready.poll())!=null);
            } finally {
                glBindBuffer(GL_ARRAY_BUFFER,bound);
            }
        }

        void publish(Slot slot) {
            SectionMesh mesh = slot.input;
            for (int i=0; i<2; i++) {
                if (mesh.layers[i]==null) continue;
                RegionBuffers.Slice slice = buffers.upload(mesh,mesh.layers[i]);
                if (slice==null) {
                    declined++;
                    restore(mesh);
                    drop(mesh.id);
                    return;
                }
                mesh.layers[i].location=slice;
                slot.slices[i] = slice;
                passes[(mesh.id+i)&(passes.length-1)] = slot;
            }
            slot.node = portals.add(mesh);
            if (history!=null) history.publish(mesh.x,mesh.y,mesh.z,mesh.surface);
            settling = 16;
        }

        String stats() {
            return "submitted="+submitted+" pending="+inFlight+" stale="+retired+" rejected="+declined
                +" deferred="+(deferred==null?0:deferred.avoided)+" restored="+(deferred==null?0:deferred.restored)
                +" downloads="+(deferred==null?0:deferred.downloads)
                +" custom="+custom+" uploaded="+buffers.uploads+" freed="+buffers.frees
                +" reused="+buffers.reused+" pages="+buffers.pageCount()+" live="+buffers.live
                +" peak="+buffers.peak+" drawn="+drawn+" culled="+hidden+" original="+original
                +" faces="+buffers.faces+" reserved="+buffers.reserved+" queued="+queued
                +" multi="+buffers.batch.calls+" batched="+buffers.batch.sections
                +" mixed="+buffers.batch.mixed+" streamRaw="+streams.copied+" streamNew="+streams.allocated
                +" streamReuse="+streams.reused+" scratch="+streams.scratch
                +" groups="+groups+" spans="+batches.spans+" listBatches="+batches.calls+" lists="+batches.commands
                +(history==null ? "" : " horizon="+horizon.draws+" regions="+history.used+" revisions="+history.revisions
                  +" distantBytes="+horizon.bytes+" dirty="+history.pending()+" farCells="+horizon.cells+" disabled="+horizon.failed);
        }

        void draw(IntBuffer lists) {
            if (inFlight!=0) collect();
            if (!buffers.eligible()) {
                if (deferred!=null) deferred.restore(lists);
                original += lists.remaining();
                glCallLists(lists);
                return;
            }
            // A new section invalidates the whole graph. Draw conservatively until
            // the scene has settled instead of walking every section on each upload.
            boolean cull = inFlight==0 && settling==0;
            if (settling>0) settling--;
            if (cull) portals.update(eyeX,eyeY,eyeZ);
            for (int i=lists.position(); i<lists.limit(); i++) {
                int id = lists.get(i);
                Slot slot = passes[id&(passes.length-1)];
                int pass = slot==null ? -1 : id-slot.input.id;
                if (pass<0 || pass>1 || slot.input.layers[pass]==null) {
                    if (deferred!=null && deferred.has(id)) {
                        batches.flush(buffers);
                        deferred.restore(id);
                    }
                    batches.add(buffers,id,null);
                    original++;
                } else if (!cull || slot.node.visible) {
                    batches.add(buffers,id,slot.slices[pass]);
                    drawn++;
                } else hidden++;
            }
            batches.flush(buffers);
            groups++;
            if (groups==1 || groups==128)
                System.out.println("BORON_DRAW "+stats());
        }

        void close() {
            for (Slot slot : slots.values()) slot.input.retired = true;
            workers.shutdownNow();
            if (horizon!=null) horizon.close();
            buffers.close();
        }
    }

    public static String stats() { return scene==null ? "inactive" : scene.stats(); }

    public static void world(Object world) {
        reset();
        cache=HorizonCache.local(world);
        restored=cache==null ? null : cache.read();
        if (restored!=null) System.out.println("BORON_HISTORY restored="+restored.used);
    }

    public static void reset() {
        if (scene!=null) {
            System.out.println("BORON_RESET "+scene.stats());
            if (cache!=null && scene.history!=null && scene.history.revisions!=0) {
                scene.history.finish();
                cache.write(scene.history);
            }
            scene.close();
            scene = null;
        }
        layer = null;
        current = null;
        unsupported = false;
        if (deferred!=null) deferred.close();
        deferred=null;
    }

    public static void invalidate(int id) {
        if (scene!=null) scene.drop(id);
    }

    public static void begin(int id,int x,int y,int z,boolean dirty,boolean stock) {
        layer = null;
        current = null;
        if (!dirty || unsupported) return;
        if (scene==null) {
            if (!GLContext.getCapabilities().OpenGL32 || java.nio.ByteOrder.nativeOrder()!=java.nio.ByteOrder.LITTLE_ENDIAN) {
                unsupported = true;
                return;
            }
            scene = new Scene(stock);
        }
        scene.drop(id);
        if (id<=0 || ((x|y|z)&15)!=0 || y<0 || y>112) return;
        current = new SectionMesh(id,x,y,z);
        if (scene.history!=null) {
            scene.history.begin(current.x,current.y,current.z);
            current.distant=true;
        }
        current.compact = scene.buffers.batch.linked();
        layer = null;
    }

    public static int cell(int id,int x,int y,int z) {
        if (current!=null) current.observe(id,x,y,z);
        return id;
    }

    public static void list(int id,int mode) {
        listId=id;
        if (current!=null) {
            int pass = id-current.id;
            if (pass<0 || pass>1 || current.layers[pass]!=null || mode!=GL_COMPILE) current.rejected = true;
            else current.layers[pass] = layer = new SectionMesh.Layer(scene.streams);
        }
        glNewList(id,mode);
    }

    public static void shift(float x,float y,float z) {
        transform(0,x,y,z);
        glTranslatef(x,y,z);
    }

    public static void scale(float x,float y,float z) {
        transform(1,x,y,z);
        glScalef(x,y,z);
    }

    private static void transform(float op,float x,float y,float z) {
        if (layer==null) return;
        if (layer.operations>=layer.transform.length || layer.words!=null) current.rejected = true;
        else layer.op(op,x,y,z);
    }

    public static void record(int[] data,int size,int count,int mode,boolean colored,boolean textured,boolean normals) {
        if (layer==null || count==0 || current.foreign || current.rejected) return;
        if (!colored || !textured || normals || !layer.capture(data,size,count,mode)) current.rejected = true;
    }

    public static void arrays(int mode,int first,int count) {
        if (layer!=null && count!=0) {
            if (first!=0 || layer.count!=count || layer.mode!=0) current.rejected = true;
            layer.mode = mode;
            if (mode==GL_TRIANGLES && layer.complete && grouped && deferred!=null && !current.foreign && !current.rejected
                    && deferred.defer(listId,layer)) return;
        }
        glDrawArrays(mode,first,count);
    }

    public static void endList() {
        glEndList();
        layer=null;
    }

    public static void finish() {
        if (current==null) return;
        SectionMesh mesh = current;
        current = null;
        layer = null;
        if (mesh.foreign) { scene.restore(mesh); scene.custom++; return; }
        if (mesh.rejected) { scene.restore(mesh); scene.declined++; return; }
        for (int i=0; i<2; i++) if (mesh.layers[i]!=null && mesh.layers[i].words==null) mesh.layers[i] = null;
        scene.submit(mesh);
    }

    public static void horizon(int pass,double delta,double px,double py,double pz,double x,double y,double z) {
        if (pass==0 && scene!=null && scene.horizon!=null && current==null)
            scene.horizon.draw(px+(x-px)*delta,py+(y-py)*delta,pz+(z-pz)*delta);
    }

    public static void eye(double x,double y,double z) {
        if (scene==null) return;
        scene.eyeX=(int)Math.floor(x/16);
        scene.eyeY=(int)Math.floor(y/16);
        scene.eyeZ=(int)Math.floor(z/16);
    }

    public static void submit(IntBuffer ids) {
        grouped=true;
        if (scene==null || current!=null) {
            if (deferred!=null) deferred.restore(ids);
            glCallLists(ids);
        }
        else scene.draw(ids);
    }
}
