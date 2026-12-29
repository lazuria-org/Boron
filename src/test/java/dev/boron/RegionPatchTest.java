package dev.boron;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static dev.boron.SectorTest.require;

/** Exercise both readers and writers. No original classes or regions leave the fixture. */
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

        // An unfamiliar format byte disables the entire disk optimization.
        node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        for (MethodNode m:node.methods) if (m.desc.equals("(I[BI)V")) {
            for (AbstractInsnNode op:m.instructions) if (op instanceof MethodInsnNode &&
                    ((MethodInsnNode)op).name.equals("writeByte")) {
                require(op.getPrevious().getOpcode()==Opcodes.ICONST_2,"unknown compression tag");
                m.instructions.set(op.getPrevious(),new InsnNode(Opcodes.ICONST_1));
                break;
            }
        }
        writer=new ClassWriter(0);
        node.accept(writer);
        require(bulkCalls(patch.transform(owner,writer.toByteArray()))==0,"foreign disk writer");

        node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataInputStream;"))
            for (AbstractInsnNode op:m.instructions) if (op instanceof TypeInsnNode &&
                    ((TypeInsnNode)op).desc.equals("java/util/zip/InflaterInputStream")) {
                m.instructions.insertBefore(op,new InsnNode(Opcodes.NOP));
                break;
            }
        writer=new ClassWriter(0);
        node.accept(writer);
        byte[] foreign=patch.transform(owner,writer.toByteArray());
        require(bulkCalls(foreign)==3 && inputCalls(foreign)==0 && !single(foreign),"foreign reader");

        node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataInputStream;"))
            for (AbstractInsnNode op:m.instructions) if (op.getOpcode()==Opcodes.IF_ICMPNE &&
                    op.getPrevious().getOpcode()==Opcodes.ICONST_2) {
                m.instructions.set(op.getPrevious(),new InsnNode(Opcodes.ICONST_3));
                break;
            }
        writer=new ClassWriter(0);
        node.accept(writer);
        foreign=patch.transform(owner,writer.toByteArray());
        require(inputCalls(foreign)==1 && !single(foreign),"changed zlib tag");
    }

    private static boolean single(byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        for (MethodNode m:node.methods) for (AbstractInsnNode op:m.instructions)
            if (op instanceof MethodInsnNode && ((MethodInsnNode)op).owner.equals("dev/boron/RegionReads"))
                return true;
        return false;
    }

    private static int inputCalls(byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        int buffered=0,gzip=0;
        for (MethodNode m:node.methods) if (m.desc.equals("(II)Ljava/io/DataInputStream;"))
            for (AbstractInsnNode op:m.instructions) if (op instanceof MethodInsnNode) {
                String owner=((MethodInsnNode)op).owner;
                if (owner.equals("dev/boron/SectorInput")) buffered++;
                if (owner.equals("java/util/zip/GZIPInputStream")) gzip++;
            }
        require(gzip==1,"gzip reader changed");
        return buffered;
    }

    private static int bulkCalls(byte[] bytes) {
        ClassNode node=new ClassNode();
        new ClassReader(bytes).accept(node,0);
        int count=0;
        for (MethodNode m:node.methods) for (AbstractInsnNode op:m.instructions)
            if (op instanceof MethodInsnNode && ((MethodInsnNode)op).owner.equals("dev/boron/RegionWrites"))
                count++;
        return count;
    }

    private Class<?> writer(JarFile jar,String owner,String sink,boolean patched) throws IOException {
        byte[] bytes=load(jar,owner);
        if (patched) {
            RegionPatch patch=new RegionPatch(sink);
            shape(patch,owner,sink,bytes);
            bytes=patch.transform(owner,bytes);
            require(bytes!=null && patch.transform(owner,bytes)==null,"patch absent or applied twice");
            require(bulkCalls(bytes)==3,"missing record or index writes");
            require(inputCalls(bytes)==1,"missing zlib reader");
            require(single(bytes),"missing sector reader");
        }
        byte[] child=load(jar,sink);
        defineClass(sink,child,0,child.length);
        return defineClass(owner,bytes,0,bytes.length);
    }

    private static void cycle(Class<?> writer,Class<?> reader,File file,byte[][] data) throws Exception {
        Object region=writer.getConstructor(File.class).newInstance(file);
        try {
            for (int i=0;i<data.length;i++) {
                // An interrupted producer must leave the previous slot visible until close.
                byte[] before=Files.readAllBytes(file.toPath());
                try (DataOutputStream out=(DataOutputStream)writer.getMethod("b",int.class,int.class)
                        .invoke(region,i,31-i)) {
                    SectorTest.write(out,data[i]);
                    out.flush();
                    require(Arrays.equals(before,Files.readAllBytes(file.toPath())),"early publish");
                }
            }
        } finally {
            writer.getMethod("b").invoke(region);
        }
        readback(reader,file,data);
    }

    private static void readback(Class<?> reader,File file,byte[][] data) throws Exception {
        Object region=reader.getConstructor(File.class).newInstance(file);
        try {
            for (int i=0;i<data.length;i++) {
                try (DataInputStream in=(DataInputStream)reader.getMethod("a",int.class,int.class)
                        .invoke(region,i,31-i)) {
                    byte[] decoded=new byte[data[i].length];
                    decoded[0]=in.readByte();
                    in.readFully(decoded,1,decoded.length-1);
                    require(in.read()==-1 && Arrays.equals(decoded,data[i]),"wrong region content");
                }
            }
        } finally {
            reader.getMethod("b").invoke(region);
        }
    }

    private static void gzip(Class<?> original,Class<?> candidate,File file) throws Exception {
        byte[][] data={SectorTest.palette(1024,17)};
        cycle(original,original,file,data);
        ByteArrayOutputStream payload=new ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream out=new java.util.zip.GZIPOutputStream(payload)) {
            out.write(data[0]);
        }
        try (RandomAccessFile region=new RandomAccessFile(file,"rw")) {
            // Slot (0,31) was allocated by the original writer. Replace only its payload.
            region.seek(4L*32*31);
            int entry=region.readInt();
            require((entry>>>8)>=2 && (entry&255)==1 && payload.size()<=4091,"gzip fixture");
            region.seek((entry>>>8)*4096L);
            region.writeInt(payload.size()+1);
            region.writeByte(1);
            region.write(payload.toByteArray());
        }
        readback(original,file,data);
        readback(candidate,file,data);
    }

    private static void pair(String file,String owner,String sink,File root) throws Exception {
        try (JarFile jar=new JarFile(file)) {
            Class<?> original=new RegionPatchTest().writer(jar,owner,sink,false);
            Class<?> candidate=new RegionPatchTest().writer(jar,owner,sink,true);
            gzip(original,candidate,new File(root,owner+"-gzip.mcr"));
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
                    if (i%4==1) data[i]=SectorTest.palette(43008+turn*4096,1000+100*((turn+i)%5));
                }
                cycle(original,original,stock,data);
                cycle(candidate,original,changed,data);
                readback(candidate,stock,data);
                readback(candidate,changed,data);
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
        SessionTest.run(args[0],root.toPath(),"fm","us");
        SessionTest.run(args[1],root.toPath(),"dq","my");
        System.out.println("region rewrites and stock reads passed on both sides");
    }
}
