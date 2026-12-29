package dev.boron;

import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.concurrent.FutureTask;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static dev.boron.SectorTest.require;

/** The same scope transform used on a provider, with no game dependency. */
public final class SessionBatchTest extends ClassLoader {
    public interface Chunks {
        boolean save(boolean full,File progress) throws IOException;
    }

    public static class Stock implements Chunks {
        final File lock;
        int hits;
        Stock(File lock) { this.lock=lock; }

        public boolean save(boolean full,File progress) throws IOException {
            Session.provider(full,this);
            try {
                for (int i=0;i<48;i++) if (accelerated(lock)) hits++;
                require(!accelerated(lock),"over 48 provider reads");
                return true;
            } finally { Session.end(); }
        }
    }

    public static final class World {
        public Chunks provider;
        public File lock;
        public boolean first;
        public boolean abort;
        private void report(String text) {}
        public void save(boolean full,File progress) throws IOException {
            if (provider==null) return;
            report("Saving level");
            first=accelerated(lock);
            if (abort) throw new IOException("interrupted before provider");
            report("Saving chunks");
            provider.save(full,progress);
        }
    }

    private Class<?> world() throws IOException {
        String name=Type.getInternalName(World.class);
        String stock=Type.getInternalName(Stock.class);
        ClassNode node=new ClassNode();
        try (InputStream in=World.class.getResourceAsStream("/"+name+".class")) {
            new ClassReader(in).accept(node,0);
        }
        SessionPatch patch=new SessionPatch();
        ClassWriter out=new ClassWriter(0);
        node.accept(out);
        byte[] bytes=patch.world(name,out.toByteArray(),stock);
        require(bytes!=null && patch.world(name,bytes,stock)==null,"world patch absent or repeated");
        for (MethodNode m:node.methods) for (AbstractInsnNode op:m.instructions)
            if (op instanceof LdcInsnNode && "Saving chunks".equals(((LdcInsnNode)op).cst))
                ((LdcInsnNode)op).cst="unrecognized";
        out=new ClassWriter(0);
        node.accept(out);
        require(patch.world(name,out.toByteArray(),stock)==null,"unrecognized save accepted");
        return defineClass(null,bytes,0,bytes.length);
    }

    private static void handoff(File file,boolean fast) throws Exception {
        Class<?> type=new SessionBatchTest().world();
        Object instance=type.getConstructor().newInstance();
        Method save=type.getMethod("save",boolean.class,File.class);
        type.getField("lock").set(instance,file);
        save.invoke(instance,false,null);
        require(!accelerated(file),"empty world leaked scope");
        Stock stock=new Stock(file);
        type.getField("provider").set(instance,stock);
        type.getField("abort").setBoolean(instance,true);
        try {
            save.invoke(instance,false,null);
            throw new AssertionError("lost outer exception");
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof IOException)) throw e;
        }
        type.getField("abort").setBoolean(instance,false);
        require(!accelerated(file),"aborted world leaked scope");
        save.invoke(instance,false,null);
        require(type.getField("first").getBoolean(instance)==fast && stock.hits==(fast?48:0),"handoff");
        require(!accelerated(file),"normal world exit leaked scope");
        stock.hits=0;
        save.invoke(instance,true,null);
        require(!type.getField("first").getBoolean(instance) && stock.hits==0,"full world save");
        save.invoke(instance,false,file);
        require(!type.getField("first").getBoolean(instance),"progress callback");
        type.getField("provider").set(instance,new Stock(file) {});
        save.invoke(instance,false,null);
        require(!type.getField("first").getBoolean(instance),"foreign subclass");

        // The provider must see a new owner even if the replacement has
        // exactly the same size and last-write timestamp as the old lock.
        Path path=file.toPath(),replacement=path.resolveSibling("next");
        Files.write(replacement,ByteBuffer.allocate(8).putLong(174L).array());
        Files.setLastModifiedTime(replacement,Files.getLastModifiedTime(path));
        Session.world(false,null,stock,Stock.class.getName());
        try {
            require(accelerated(file)==fast,"before replacement");
            Files.move(replacement,path,StandardCopyOption.REPLACE_EXISTING);
            Session.provider(false,stock);
            try (InputStream stream=Session.open(file); DataInputStream input=new DataInputStream(stream)) {
                require(input.readLong()==174L,"detached session handle");
                require(stream instanceof FileInputStream,"replacement did not end reuse");
            } finally { Session.end(); }
        } finally {
            Session.end();
            Files.deleteIfExists(replacement);
            Files.write(path,ByteBuffer.allocate(8).putLong(173L).array());
        }

        Session.world(false,null,stock,Stock.class.getName());
        try {
            require(accelerated(file)==fast && !accelerated(file),"outer check limit");
            Stock other=new Stock(file);
            other.save(false,null);
            require(other.hits==0,"wrong provider inherited a handle");
            Files.write(file.toPath(),new byte[0]);
            try {
                stock.save(false,null);
                throw new AssertionError("stale world owner");
            } catch (EOFException expected) { /* re-read between phases */ }
        } finally {
            Session.end();
            Files.write(file.toPath(),ByteBuffer.allocate(8).putLong(173L).array());
        }
        require(!accelerated(file),"stale world leaked scope");
    }

    public static final class Save {
        public boolean save(boolean full,File file) throws IOException {
            if (file==null) return false;
            if (full) return accelerated(file);
            boolean fast=false;
            for (int i=0;i<24;i++) fast=accelerated(file);
            return fast;
        }
    }

    public static boolean accelerated(File file) throws IOException {
        try (InputStream stream=Session.open(file); DataInputStream in=new DataInputStream(stream)) {
            require(in.readLong()==173L,"session contents");
            return stream instanceof ByteArrayInputStream;
        }
    }

    private Class<?> provider() throws IOException {
        ClassNode node=new ClassNode();
        try (InputStream in=Save.class.getResourceAsStream("SessionBatchTest$Save.class")) {
            new ClassReader(in).accept(node,0);
        }
        SessionPatch.scope(node);
        ClassWriter out=new ClassWriter(0);
        node.accept(out);
        byte[] bytes=out.toByteArray();
        return defineClass(null,bytes,0,bytes.length);
    }

    private static void cases(File file,boolean required) throws Exception {
        Class<?> type=new SessionBatchTest().provider();
        Object provider=type.getConstructor().newInstance();
        Method run=type.getMethod("save",boolean.class,File.class);
        require(!accelerated(file),"retained outside save");
        require(!(Boolean)run.invoke(provider,true,file),"full save");
        require(!(Boolean)run.invoke(provider,false,null),"early return");
        File missing=new File(file.getParentFile(),"missing/session.lock");
        try {
            run.invoke(provider,false,missing);
            throw new AssertionError("accepted missing lock");
        } catch (InvocationTargetException error) {
            if (!(error.getCause() instanceof FileNotFoundException)) throw error;
        }
        require(!accelerated(file),"exception leaked batch");
        boolean fast=(Boolean)run.invoke(provider,false,file);
        if (required) require(fast,"native reader not exercised");
        handoff(file,fast);
        require(!accelerated(file),"ordinary exit leaked batch");
        Session.begin(false);
        try {
            require(accelerated(file)==fast,"new batch");
            Session.begin(false);
            try { require(!accelerated(file),"nested batch"); }
            finally { Session.end(); }
            FutureTask<Boolean> other=new FutureTask<>(() -> accelerated(file));
            new Thread(other).start();
            require(!other.get(),"other thread");
            for (int i=1;i<48;i++) require(accelerated(file)==fast,"premature release");
            require(!accelerated(file),"exceeded bound");
        } finally { Session.end(); }
        byte[] token=Files.readAllBytes(file.toPath());
        for (int size=0;size<8;size++) {
            Session.begin(false);
            try {
                require(accelerated(file)==fast,"unavailable before truncation");
                Files.write(file.toPath(),new byte[size]);
                try {
                    accelerated(file);
                    throw new AssertionError("stale content after truncation");
                } catch (EOFException expected) { /* same error as DataInputStream */ }
                Files.write(file.toPath(),token);
                require(!accelerated(file),"failed batch reactivated");
            } finally { Session.end(); }
        }
        System.out.println("Session scope, competing thread, errors and bounds passed. Native="+fast);
    }

    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("boron-save-scope-");
        Path file=dir.resolve("session.lock");
        try {
            Files.write(file,ByteBuffer.allocate(8).putLong(173L).array());
            cases(file.toFile(),args.length>0 && args[0].equals("native"));
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
}
