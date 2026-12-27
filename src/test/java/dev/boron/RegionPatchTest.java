package dev.boron;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static dev.boron.SectorTest.require;

/** Exercise the two stock slot writers. No original classes or regions leave the fixture. */
public final class RegionPatchTest extends ClassLoader {
    private static byte[] load(JarFile jar,String name) throws IOException {
        try (InputStream in=jar.getInputStream(jar.getJarEntry(name+".class"))) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buffer=new byte[4096];
            for (int n;(n=in.read(buffer))!=-1;) out.write(buffer,0,n);
            return out.toByteArray();
        }
    }

    private static void shape(RegionPatch patch,String owner,String sink,byte[] bytes) {
        require(patch.transform("unknown",bytes)==null,"wrong owner");
        require(new RegionPatch("unknown").transform(owner,bytes)==null,"wrong sink");
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataOutputStream;")) {
            for (AbstractInsnNode op:m.instructions) if (op.getOpcode()==Opcodes.NEW &&
                    ((TypeInsnNode)op).desc.equals(sink)) {
                m.instructions.insertBefore(op,new InsnNode(Opcodes.NOP));
                break;
            }
        }
        ClassWriter writer=new ClassWriter(0);
        node.accept(writer);
        require(patch.transform(owner,writer.toByteArray())==null,"foreign construction");
    }

    private Class<?> writer(JarFile jar,String owner,String sink,boolean patched) throws IOException {
        byte[] bytes=load(jar,owner);
        if (patched) {
            RegionPatch patch=new RegionPatch(sink);
            shape(patch,owner,sink,bytes);
            bytes=patch.transform(owner,bytes);
            require(bytes!=null && patch.transform(owner,bytes)==null,"patch absent or applied twice");
        }
        byte[] child=load(jar,sink);
        defineClass(sink,child,0,child.length);
        return defineClass(owner,bytes,0,bytes.length);
    }

    private static void cycle(Class<?> writer,Class<?> reader,File file,byte[][] data) throws Exception {
        Object region=writer.getConstructor(File.class).newInstance(file);
        try {
            for (int i=0;i<data.length;i++) {
                try (DataOutputStream out=(DataOutputStream)writer.getMethod("b",int.class,int.class)
                        .invoke(region,i,31-i)) {
                    SectorTest.write(out,data[i]);
                }
            }
        } finally {
            writer.getMethod("b").invoke(region);
        }
        region=reader.getConstructor(File.class).newInstance(file);
        try {
            for (int i=0;i<data.length;i++) {
                try (DataInputStream in=(DataInputStream)reader.getMethod("a",int.class,int.class)
                        .invoke(region,i,31-i)) {
                    byte[] decoded=new byte[data[i].length];
                    in.readFully(decoded);
                    require(in.read()==-1 && Arrays.equals(decoded,data[i]),"wrong region content");
                }
            }
        } finally {
            reader.getMethod("b").invoke(region);
        }
    }

    private static void pair(String file,String owner,String sink,File root) throws Exception {
        try (JarFile jar=new JarFile(file)) {
            Class<?> original=new RegionPatchTest().writer(jar,owner,sink,false);
            Class<?> candidate=new RegionPatchTest().writer(jar,owner,sink,true);
            File stock=new File(root,owner+"-control.mcr");
            File changed=new File(root,owner+"-boron.mcr");
            Random random=new Random(173);
            for (int turn=0;turn<3;turn++) {
                byte[][] data=new byte[32][];
                for (int i=0;i<data.length;i++) {
                    data[i]=new byte[i%4==0 ? 145000 : 84000];
                    byte[] prefix=new byte[(i+turn)%5==0 ? data[i].length : (i*397+turn*2381)%5600];
                    random.nextBytes(prefix);
                    System.arraycopy(prefix,0,data[i],0,prefix.length);
                }
                cycle(original,original,stock,data);
                cycle(candidate,original,changed,data);
                require(stock.length()==changed.length(),"different file length");
                try (DataInputStream a=new DataInputStream(new FileInputStream(stock));
                     DataInputStream b=new DataInputStream(new FileInputStream(changed))) {
                    for (int i=0;i<1024;i++) require(a.readInt()==b.readInt(),"changed sector allocation");
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory(Paths.get(args[2]),"regions-").toFile();
        pair(args[0],"qj","hz",root);
        pair(args[1],"jx","fh",root);
        System.out.println("region rewrites and stock reads passed on both sides");
    }
}
