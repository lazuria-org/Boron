package dev.boron;

import java.io.*;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import net.modificationstation.stationapi.api.util.collection.PackedIntegerArray;
import net.modificationstation.stationapi.impl.world.chunk.Palette;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Run StationAPI itself twice, defining only the patched array in a child loader. */
public final class PaletteTest extends ClassLoader {
    private final Constructor<?> array;
    private final Method compact;
    private int samples;

    PaletteTest() throws Exception {
        ClassNode node=new ClassNode();
        new ClassReader(PalettePatch.ARRAY).accept(node,0);
        if (!PalettePatch.apply(node) || PalettePatch.apply(node)) throw new AssertionError("shape");
        ClassWriter out=new ClassWriter(0);
        node.accept(out);
        byte[] bytes=out.toByteArray();
        Class<?> type=defineClass(null,bytes,0,bytes.length);
        array=type.getConstructor(int.class,int.class,long[].class);
        compact=type.getMethod("compact",Palette.class,Palette.class,short[].class);
        for (String target:List.of(PalettePatch.ARRAY,PalettePatch.MANAGER)) {
            ClassNode changed=new ClassNode();
            new ClassReader(target).accept(changed,0);
            for (MethodNode m:changed.methods)
                if (m.name.equals("compact") || m.name.equals("<clinit>"))
                    m.instructions.insert(new InsnNode(Opcodes.NOP));
            if (PalettePatch.apply(changed)) throw new AssertionError("accepted unfamiliar "+target);
        }
    }

    static final class Trace implements Palette<Integer> {
        final List<Integer> calls=new ArrayList<>();
        final Map<Integer,Integer> ids=new HashMap<>();
        final int fault;
        Trace(int fault,int base) {
            this.fault=fault;
            for (int i=0;i<base;i++) ids.put(i,base-i-1);
        }
        void record(int event) {
            calls.add(event);
            if (fault==calls.size()) throw new IllegalArgumentException("palette fault");
        }
        public Integer get(int i) { record(i); return i; }
        public int index(Integer value) { record(~value); return ids.computeIfAbsent(value,k -> ids.size()); }
        public boolean hasAny(Predicate<Integer> p) { throw new AssertionError(); }
        public void readPacket(ByteBuffer packet) { throw new AssertionError(); }
        public void writePacket(ByteBuffer packet) { throw new AssertionError(); }
        public int getPacketSize() { throw new AssertionError(); }
        public int getSize() { throw new AssertionError(); }
        public Palette<Integer> copy() { throw new AssertionError(); }
    }

    void compare(int bits,int size,long[] words,int output,int fault,int base,short[] saved) throws Exception {
        Trace a=new Trace(fault,base),b=new Trace(fault,base);
        short[] before=new short[output];
        Arrays.fill(before,(short)-1);
        short[] after=before.clone();
        Class<?> left=null,right=null;
        try {
            new PackedIntegerArray(bits,size,words.clone()).compact(a,a,before);
        } catch (RuntimeException e) { left=e.getClass(); }
        try {
            compact.invoke(array.newInstance(bits,size,words.clone()),b,b,after);
        } catch (InvocationTargetException e) { right=e.getCause().getClass(); }
        if (left!=right || !a.calls.equals(b.calls) || !Arrays.equals(before,after) ||
                (saved!=null && !Arrays.equals(saved,after)) ||
                (fault==0 && output==size && left!=null))
            throw new AssertionError("section "+samples+" bits="+bits+" size="+size+" "+left+"/"+right);
        samples++;
    }

    void exercise() throws Exception {
        Random random=new Random(173);
        for (int bits:new int[]{1,3,4,5,6,8,12}) {
            for (int size:new int[]{1,15,16,17,4095,4096,4097}) {
                int per=64/bits;
                long[] words=new long[(size+per-1)/per];
                for (int i=0;i<words.length;i++) words[i]=random.nextLong();
                compare(bits,size,words,size,0,7,null);
            }
        }
        long[] words=new long[256];
        for (int id=0;id<16;id++) {
            Arrays.fill(words,id*0x1111111111111111L);
            compare(4,4096,words,4096,0,16,null);
            // First unknown at each position of the last word, including a failed lookup.
            words[255]^=15L<<(4*id);
            for (int fault:new int[]{0,3,4}) compare(4,4096,words,4096,fault,0,null);
        }
        compare(4,4096,words,4095,0,0,null);
        for (int j=0;j<256;j++) {
            for (int i=0;i<256;i++) words[i]=(i<=j || random.nextBoolean())?0:random.nextLong();
            compare(4,4096,words,4096,0,j%17,null);
        }
    }

    void replay(Path file) throws Exception {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            while (in.available()>0) {
                if (in.readInt()!=4 || in.readInt()!=256 || in.readInt()!=4096) throw new IOException("shape");
                long[] words=new long[256];
                short[] saved=new short[4096];
                for (int i=0;i<words.length;i++) words[i]=in.readLong();
                for (int i=0;i<saved.length;i++) saved[i]=in.readShort();
                compare(4,4096,words,4096,0,0,saved);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        PaletteTest test=new PaletteTest();
        test.exercise();
        int generated=test.samples;
        if (args.length>0) test.replay(Path.of(args[0]));
        System.out.println("StationAPI compact matched "+generated+" generated and "+
                (test.samples-generated)+" captured sections");
    }
}
