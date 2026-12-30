package dev.boron;

import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.zip.*;

/** Optional visual history. Only the stock local world owns this sidecar. */
final class HorizonCache {
    private static final int FORMAT=0x42484d01;
    private final Path file;
    private final long seed;
    private final int dimension;

    HorizonCache(Path file,long seed,int dimension) {
        this.file=file;
        this.seed=seed;
        this.dimension=dimension;
    }

    // Resolve once at setWorld. A network or third-party world must never inherit
    // a local map. No provider calls and no reflection in the frame loop.
    static HorizonCache local(Object world) {
        if (world==null) return null;
        Class<?> type=world.getClass();
        boolean named=type.getName().equals("net.minecraft.unmapped.C_64041439");
        if (!named && !type.getName().equals("fd")) return null;
        try {
            Field field=type.getDeclaredField(named?"f_16447254":"w");
            field.setAccessible(true);
            Object store=field.get(world);
            if (store==null || !store.getClass().getName().equals(
                    named?"net.minecraft.unmapped.C_50240030":"mx")) return null;
            Object dim=type.getField(named?"f_00524883":"t").get(world);
            int id=dim.getClass().getField(named?"f_09977150":"g").getInt(dim);
            long seed=(Long)type.getMethod(named?"m_92966154":"s").invoke(world);
            File path=(File)store.getClass().getMethod(named?"m_31366301":"a",String.class)
                    .invoke(store,"boron-horizon");
            Path file=path.toPath().resolveSibling("boron-horizon-"+id+".bin");
            return new HorizonCache(file,seed,id);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            System.err.println("BORON_HISTORY unavailable "+unavailable.getClass().getSimpleName());
            return null;
        }
    }

    HorizonMap read() {
        try {
            if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) return new HorizonMap();
            CRC32 crc=new CRC32();
            try (DataInputStream in=new DataInputStream(new CheckedInputStream(
                    new BufferedInputStream(Files.newInputStream(file)),crc))) {
                if (in.readInt()!=FORMAT || in.readLong()!=seed || in.readInt()!=dimension) return new HorizonMap();
                int count=in.readInt();
                if (count<0 || count>HorizonMap.LIMIT) return new HorizonMap();
                HorizonMap result=new HorizonMap();
                for (int i=0;i<count;i++) {
                    int x=in.readInt(),z=in.readInt();
                    long mask=in.readLong();
                    if (mask==0 || Math.abs((long)x)>250000 || Math.abs((long)z)>250000)
                        return new HorizonMap();
                    HorizonMap.Region r=new HorizonMap.Region(HorizonMap.slot(x,z));
                    r.data[0]=x;
                    r.data[1]=z;
                    r.known=mask;
                    while (mask!=0) {
                        int cell=Long.numberOfTrailingZeros(mask),best=0;
                        mask&=mask-1;
                        for (int j=0;j<16;j++) {
                            int word=in.readInt(),height=word&255;
                            if (height>128 || height==0 && word!=0) return new HorizonMap();
                            r.data[2+16*cell+j]=word;
                            if (height>(best&255)) best=word;
                        }
                        if (best==0) return new HorizonMap();
                        r.data[2+HorizonMap.NEAR+cell]=best;
                    }
                    if (!result.restore(r)) return new HorizonMap();
                }
                int expected=(int)crc.getValue();
                if (in.readInt()==expected && in.read()==-1) return result;
            }
        } catch (IOException | SecurityException unreadable) {
            // Incomplete caches are disposable. Do not return a partially filled ring.
        }
        return new HorizonMap();
    }

    void write(HorizonMap map) {
        try {
            Path temp=Files.createTempFile(file.getParent(),"boron-horizon-", ".tmp");
            try {
                CRC32 crc=new CRC32();
                try (DataOutputStream out=new DataOutputStream(new CheckedOutputStream(
                        new BufferedOutputStream(Files.newOutputStream(temp)),crc))) {
                    out.writeInt(FORMAT);
                    out.writeLong(seed);
                    out.writeInt(dimension);
                    int count=0;
                    for (int i=0;i<HorizonMap.LIMIT;i++) if (map.occupied(i)!=null) count++;
                    out.writeInt(count);
                    for (int i=0;i<HorizonMap.LIMIT;i++) {
                        HorizonMap.Region r=map.occupied(i);
                        if (r==null) continue;
                        out.writeInt(r.x());
                        out.writeInt(r.z());
                        out.writeLong(r.known);
                        for (long mask=r.known;mask!=0;mask&=mask-1) {
                            int offset=2+16*Long.numberOfTrailingZeros(mask);
                            for (int j=0;j<16;j++) out.writeInt(r.data[offset+j]);
                        }
                    }
                    out.writeInt((int)crc.getValue());
                }
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temp); }
        } catch (IOException | SecurityException failed) {
            System.err.println("BORON_HISTORY not saved "+failed.getClass().getSimpleName());
        }
    }
}
