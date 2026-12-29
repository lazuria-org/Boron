import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Recompute the three-arm comparison from private desktop logs, ignoring printed summaries. */
public final class HorizonReport {
    private static final int[] RADII={0,128,256};
    private static void require(boolean ok,String why) {
        if (!ok) throw new IllegalArgumentException(why);
    }

    private static long value(String row,String key) {
        for (String field:row.split(" ")) if (field.startsWith(key+"="))
            return Long.parseLong(field.substring(key.length()+1));
        throw new IllegalArgumentException("Missing "+key);
    }

    private static int arm(String token) {
        int index=Arrays.binarySearch(RADII,Integer.parseInt(token));
        require(index>=0,"Unexpected arm");
        return index;
    }

    private static void run(Path path) throws Exception {
        Set<String> adapters=new HashSet<>(), views=new HashSet<>();
        List<List<Long>> frames=List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
        int completed=0;
        boolean active=false, loaded=false;
        String renderer=null;
        for (String line:Files.readAllLines(path)) {
            if (line.isBlank()) continue;
            String[] p=line.split(" ");
            switch (p[0]) {
            case "RENDERER" -> renderer=line;
            case "BORON_RENDER" -> adapters.add(p[1]);
            case "HORIZON" -> loaded=value(line,"radius")==256 && value(line,"bytes")>0;
            case "BORON_FIXTURE" -> active=value(line,"pending")==0 && value(line,"drawn")>0
                    && value(line,"uploaded")>0 && value(line,"rejected")==0;
            case "VIEW" -> {
                int i=Integer.parseInt(p[2]);
                require(arm(p[1])>0 && i>=0 && i<8 && views.add(p[1]+"-"+i),"Duplicate or invalid view");
                require(value(line,"control")==0 && value(line,"cull")==0 && value(line,"outer")>0 &&
                    value(line,"changed")>0 && value(line,"regions")>0,"Unstable or missing witness");
            }
            case "HFRAME" -> {
                List<Long> rows=frames.get(arm(p[1]));
                long ns=Long.parseLong(p[3]);
                require(Integer.parseInt(p[2])==rows.size() && ns>0,"Missing frame or bad time");
                rows.add(ns);
            }
            case "HORIZON_COMPLETE" -> {
                require(completed==0,"Duplicate result");
                completed=Integer.parseInt(p[1]);
            }
            default -> { }
            }
        }
        int n=frames.get(0).size();
        require(renderer!=null && loaded && active && adapters.containsAll(List.of("WORLD","STREAM","SECTION","GROUP")),
                "Missing renderer evidence");
        require(views.size()==16 && n>=600 && n%6==0 && completed==2*(n+90)+3*views.size(),
                "Incomplete comparison");
        System.out.println(path.getFileName()+" "+renderer);
        for (int i=0;i<3;i++) {
            List<Long> samples=frames.get(i);
            require(samples.size()==n,"Unequal frame counts");
            long[] t=samples.stream().mapToLong(Long::longValue).sorted().toArray();
            double sum=0;
            int slow=0,stalls=0;
            for (long ns:t) {
                sum+=ns;
                if(ns>16666667) slow++;
                if(ns>=100000000) stalls++;
            }
            System.out.printf(Locale.ROOT,
                "radius=%d frames=%d fps=%.2f median=%.3f p95=%.3f p99=%.3f max=%.3f above16ms=%d atLeast100ms=%d%n",
                RADII[i],n,1e9*n/sum,(t[n/2-1]+t[n/2])/2e6,t[(95*n+99)/100-1]/1e6,
                t[(99*n+99)/100-1]/1e6,t[n-1]/1e6,slow,stalls);
        }
    }

    public static void main(String[] args) throws Exception {
        require(args.length>0,"Expected a three-arm log");
        for(String arg:args) run(Path.of(arg));
    }
}
