import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Ask the original Beta region reader to reopen every occupied server slot. */
final class Readback {
    private static BitSet region(Path path) throws IOException {
        BitSet slots=new BitSet(1024);
        byte[] buffer=new byte[8192];
        jx file=new jx(path.toFile());
        try {
            for (int i=0;i<1024;i++) {
                int x=i%32,z=i/32;
                if (!file.c(x,z)) continue;
                try (DataInputStream in=file.a(x,z)) {
                    if (in==null || in.read()!=10) throw new IOException("Missing compound in "+path+" slot "+i);
                    int bytes=1,n;
                    while ((n=in.read(buffer))!=-1) {
                        bytes+=n;
                        if (bytes>1048576) throw new IOException("Oversized chunk in "+path);
                    }
                    if (bytes<=16) throw new IOException("Empty chunk in "+path);
                    slots.set(i);
                }
            }
        } finally { file.b(); }
        return slots;
    }

    private static Map<Path,BitSet> world(Path root) throws IOException {
        Map<Path,BitSet> regions=new TreeMap<>();
        try (java.util.stream.Stream<Path> files=Files.walk(root)) {
            for (Path file : (Iterable<Path>)files.filter(p -> p.toString().endsWith(".mcr"))::iterator) {
                regions.put(root.relativize(file),region(file));
            }
        }
        Map<Path,Integer> counts=new TreeMap<>();
        regions.forEach((path,slots) -> counts.merge(path.getParent(),slots.cardinality(),Integer::sum));
        if (counts.size()<2 || Collections.min(counts.values())<=0) throw new IOException("Missing regions in "+root);
        System.out.println(root.getParent().getFileName()+" original region reader "+counts);
        return regions;
    }

    public static void main(String[] args) throws IOException {
        for (String mode : new String[]{"classic","stationapi"}) {
            Map<Path,BitSet> a=world(Paths.get(args[0],mode+"-control","world"));
            Map<Path,BitSet> b=world(Paths.get(args[0],mode+"-candidate","world"));
            if (mode.equals("classic") && !a.equals(world(Paths.get(args[0],"classic-local","world"))))
                throw new IOException("Local installation differs from control");
            if (!a.equals(b)) throw new IOException("Region files or occupied slots differ");
        }
    }
}
