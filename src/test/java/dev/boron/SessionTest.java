package dev.boron;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;

import static dev.boron.SectorTest.require;

/** Describe the ownership checks a save optimization must preserve on both original JARs. */
final class SessionTest {
    private static final class Patched extends URLClassLoader {
        Patched(URL jar,String name) throws IOException {
            super(new URL[]{jar},Session.class.getClassLoader());
            try (InputStream in=open(name)) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buf=new byte[4096];
                for (int n;(n=in.read(buf))!=-1;) bytes.write(buf,0,n);
                SessionPatch patch=new SessionPatch();
                byte[] result=patch.transform(name,bytes.toByteArray());
                require(result!=null && patch.transform(name,result)==null,"ownership transform absent or repeated");
                defineClass(name,result,0,result.length);
            }
        }

        private InputStream open(String name) throws IOException {
            return findResource(name+".class").openStream();
        }
    }

    private static void rejected(Object storage,Method check,String failure) throws Exception {
        try {
            check.invoke(storage);
            throw new AssertionError("stale session accepted");
        } catch (InvocationTargetException expected) {
            if (!failure.equals(expected.getCause().getClass().getName())) throw expected;
        }
    }

    static void run(String jar,Path root,String owner,String failure) throws Exception {
        URL url=new File(jar).toURI().toURL();
        try (URLClassLoader stock=new URLClassLoader(new URL[]{url},null);
             URLClassLoader patched=new Patched(url,owner)) {
            exercise(stock,Files.createDirectory(root.resolve(owner+"-original")),owner,failure);
            exercise(patched,Files.createDirectory(root.resolve(owner+"-patched")),owner,failure);
        }
    }

    private static void exercise(URLClassLoader loader,Path root,String owner,String failure) throws Exception {
        Session.begin(false);
        try {
            Class<?> type=loader.loadClass(owner);
            Object storage=type.getConstructor(File.class,String.class,boolean.class)
                    .newInstance(root.toFile(),owner,false);
            Method check=type.getMethod("b");
            Path lock=root.resolve(owner).resolve("session.lock");
            byte[] current=Files.readAllBytes(lock);
            require(current.length==8,"session size");
            byte[] other=current.clone();
            other[7]^=1;
            FileTime stamp=Files.getLastModifiedTime(lock);
            for (int i=0;i<3;i++) check.invoke(storage);
            // The same pathname, timestamp and length can refer to another owner.
            Path fresh=Files.write(lock.resolveSibling("next"),other);
            Files.setLastModifiedTime(fresh,stamp);
            try (FileChannel old=FileChannel.open(lock)) {
                Files.move(fresh,lock,StandardCopyOption.REPLACE_EXISTING);
                require(Arrays.equals(Files.readAllBytes(lock),other),"replacement missing");
                // An open channel can still see the original generation at this point.
                ByteBuffer bytes=ByteBuffer.allocate(current.length);
                while (bytes.hasRemaining())
                    require(old.read(bytes)>0,"could not read previous session");
                require(Arrays.equals(current,bytes.array()),"stale-channel control failed");
                rejected(storage,check,failure);
            }
            Files.write(lock,current);
            Session.end();
            Session.begin(false);
            check.invoke(storage);
            Files.write(lock,other);
            Files.setLastModifiedTime(lock,stamp);
            rejected(storage,check,failure);
            for (int size=0;size<8;size++) {
                Files.write(lock,Arrays.copyOf(current,size));
                rejected(storage,check,failure);
            }
            Files.delete(lock);
            rejected(storage,check,failure);
            Files.write(lock,current);
            check.invoke(storage);
            System.out.println((loader instanceof Patched ? "Patched" : "Original")+" session ownership cases passed on "+owner);
        } finally { Session.end(); }
    }
}
