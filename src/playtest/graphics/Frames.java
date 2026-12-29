import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.Inflater;

/** Offline evidence check, run with JDK 21 outside the game. */
final class Frames {
    private record Trial(Path game, List<String> log) {
        static Trial read(Path dir, String resolution) throws IOException {
            return read(dir,resolution,false);
        }

        static Trial read(Path dir, String resolution, boolean active) throws IOException {
            Trial t = open(dir,resolution);
            if (active) t.require("ACTIVE ", "drain=");
            else t.require("MEASURED ", "fps=");
            return t;
        }

        static Trial open(Path dir,String resolution) throws IOException {
            Path stdout = Files.isRegularFile(dir.resolve("stdout")) ? dir.resolve("stdout") : dir.resolve("out");
            Trial t = new Trial(dir.resolve(".minecraft"),
                    Files.readAllLines(stdout, StandardCharsets.ISO_8859_1));
            t.require("RENDERER ", resolution);
            return t;
        }

        void require(String prefix, String text) {
            if (log.stream().noneMatch(line -> line.startsWith(prefix) && line.contains(text)))
                throw new AssertionError("Missing " + prefix + text + " in " + game);
        }

        long value(String prefix, String key) {
            String line = log.stream().filter(s -> s.startsWith(prefix)).findFirst()
                    .orElseThrow(() -> new AssertionError("Missing " + prefix));
            for (String part : line.split(" ")) {
                if (part.startsWith(key + "=")) return Long.parseLong(part.substring(key.length()+1));
            }
            throw new AssertionError("Missing " + key + " in " + line);
        }

        Path frame(String prefix, int i) throws IOException {
            Path path = game.resolve(prefix + i + ".rgba");
            if (Files.size(path) != 960L*540*4) throw new AssertionError("Wrong size " + path);
            return path;
        }
    }

    private static void equal(Path a, Path b) throws IOException {
        long byteIndex = Files.mismatch(a,b);
        if (byteIndex != -1) throw new AssertionError(a + " differs from " + b + " at byte " + byteIndex);
    }

    // Only the stock fixtures require the detached path. Foreign providers
    // can legitimately submit everything themselves.
    private static void streams(Trial t) {
        String key="BORON_RESET ";
        long raw=t.value(key,"streamRaw");
        long allocated=t.value(key,"streamNew");
        long reused=t.value(key,"streamReuse");
        long scratch=t.value(key,"scratch");
        if(allocated<=0 || allocated>=raw || reused<raw+scratch-allocated || reused>2*(raw+scratch)-allocated ||
                t.value(key,"pending")!=0 || t.value(key,"queued")!=0)
            throw new AssertionError("Missing stream savings or unfinished worker ownership");
        System.out.println("Stream array bytes "+allocated+" for "+raw+" input bytes");
    }

    private static void stock(Trial t) throws IOException {
        streams(t);
        if (t.value("STATS ","deferred")<=0 || t.value("STATS ","downloads")<=0 ||
                t.value("STATS ","restored")>t.value("STATS ","deferred"))
            throw new AssertionError("Missing deferred list or forced restoration");
        t.require("PAIRS ", "medianGainNS=");
        t.require("BINDINGS ","preserved=6 active=0");
        if (t.value("STATS ","mixed")<=0) throw new AssertionError("No multi-buffer run");
        t.require("MEASURED arm=0 ", "p99MS=");
        t.require("MEASURED arm=1 ", "p99MS=");
        t.require("RESET ", "inactive");
        t.require("SWEEP seed=1703 ", "matched=1200");
        t.require("COMPOSITE seed=1703 ", "matched=1200");
        if (t.log.stream().noneMatch(s -> s.matches("MOVED .*reused=[1-9]\\d* .*drawn=[1-9]\\d* culled=[1-9]\\d* .*")))
            throw new AssertionError("No evidence of reuse, indexed drawing and occlusion");
        long calls = t.value("STATS ", "multi");
        long layers = t.value("STATS ", "batched");
        if (calls <= 0 || layers <= calls || layers > t.value("STATS ", "drawn"))
            throw new AssertionError("No cross-section draw reduction");
        long live = t.value("STATS ", "live");
        long bytes = t.value("STATS ", "reserved");
        if (t.value("STATS ", "faces") <= 0 || bytes < live*16 || bytes >= live*36)
            throw new AssertionError("No compact terrain mesh");
        if (t.value("MOVED ", "queued") != 0 || t.value("MOVED ", "pending") != 0)
            throw new AssertionError("Unfinished mesh jobs");
        long samples = t.value("PAIRS ", "n");
        long wins = t.value("PAIRS ", "wins");
        if (samples < 1 || wins <= samples/2 || wins > samples || t.value("PAIRS ", "medianGainNS") <= 0)
            throw new AssertionError("No paired frame gain");
        System.out.println(layers + " layers submitted in " + calls + " multi-draws");
        for (int i=0; i<35; i++) {
            Path before = t.frame("shot", 1+3*i);
            equal(before,t.frame("shot", 3+3*i));
            equal(before,t.frame("shot", 2+3*i));
        }
        t.require("PATH=39 ", "B");
        System.out.println("24 views and 11 movement checkpoints matched both controls");
    }

    private static List<Path> archives(Path game) throws IOException {
        var files = new java.util.ArrayList<Path>();
        for (String name : List.of("mods", "jarmods", "coremods", "agent", "era125")) {
            Path root = game.resolve(name);
            if (!Files.exists(root)) continue;
            try (var paths = Files.walk(root)) {
                paths.filter(Files::isRegularFile)
                        .filter(p -> p.toString().matches("(?i).*\\.(jar|zip)$"))
                        .map(game::relativize).forEach(files::add);
            }
        }
        files.sort(null);
        return files;
    }

    private static void paired(Trial control, Trial candidate) throws IOException {
        paired(control,candidate,null);
    }

    private static void paired(Trial control, Trial candidate, Path previous) throws IOException {
        Path mod=Path.of("mods","boron.jar");
        List<Path> expected=archives(control.game);
        if (previous==null) {
            if (Files.exists(control.game.resolve(mod)) ||
                    control.log.stream().anyMatch(s -> s.startsWith("BORON_")))
                throw new AssertionError("Boron in control");
        } else {
            if (!expected.remove(mod)) throw new AssertionError("Missing reference build");
            equal(previous,control.game.resolve(mod));
            if (Files.mismatch(previous,candidate.game.resolve(mod))==-1)
                throw new AssertionError("Identical Boron builds");
            for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
                control.require("BORON_RENDER "+target+" ", "");
            control.require("BORON_TERRAIN ", "");
            streams(control);
        }
        List<Path> actual=archives(candidate.game);
        if (!actual.remove(mod) || !actual.equals(expected))
            throw new AssertionError("Different mod archives");
        for (Path file : expected) equal(control.game.resolve(file),candidate.game.resolve(file));
        if (!control.log.stream().filter(s -> s.startsWith("RENDERER ")).toList()
                .equals(candidate.log.stream().filter(s -> s.startsWith("RENDERER ")).toList()))
            throw new AssertionError("Different graphics devices");
        equal(control.game.resolve("mods/lazuria-loader-b1.7.3-client-0.1.0.jar"),
                candidate.game.resolve("mods/lazuria-loader-b1.7.3-client-0.1.0.jar"));
    }

    private static void blockSequence(Trial control, Trial candidate) throws IOException {
        paired(control,candidate);
        for (Trial t : List.of(control,candidate)) {
            t.require("MODBLOCK 118 ", "ic2.BlockMachine");
            t.require("FIXTURE step=1 ", "block=118");
            if (t.log.contains("FIXTURE step=2 block=145"))
                t.require("MODBLOCK 145 ", "buildcraft.transport.BlockWoodenPipe");
            else {
                t.require("FIXTURE step=2 ", "block=31655");
                t.require("MODBLOCK 31655 ", "buildcraft.transport.BlockGenericPipe");
            }
            t.require("FIXTURE step=4 ", "block=0");
            equal(t.frame("image",0), t.frame("image",4));
            equal(t.frame("image",1), t.frame("image",3));
            for (int i=0; i<3; i++) for (int j=i+1; j<3; j++) {
                if (Files.mismatch(t.frame("image",i), t.frame("image",j)) == -1)
                    throw new AssertionError("Missing visual change between states " + i + " and " + j);
            }
        }
        for (int i=0; i<7; i++) equal(control.frame("image",i),candidate.frame("image",i));
    }

    // StationAPI writes extended tags. Compare the entire decompressed record without
    // passing it through a vanilla NBT parser that cannot represent those tags.
    private static int record(ByteBuffer file, int slot, byte[] raw) throws IOException {
        int location=file.getInt(slot*4);
        if (location==0) return 0;
        long offset=(location>>>8)*4096L;
        int capacity=(location&255)*4096;
        if (offset<8192 || capacity==0 || offset+capacity>file.limit())
            throw new IOException("Invalid region location");
        file.position((int)offset);
        int size=file.getInt()-1;
        if (size<=0 || size>capacity-5 || file.get()!=2)
            throw new IOException("Invalid zlib slot");
        Inflater z=new Inflater();
        try {
            z.setInput(file.array(),file.position(),size);
            int length=z.inflate(raw);
            if (length==0 || !z.finished() || z.getRemaining()!=0)
                throw new IOException("Incomplete or oversized StationAPI record");
            file.position(file.position()+size);
            return length;
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException(e);
        } finally {
            z.end();
        }
    }

    private static void convertedRegions(Trial control, Trial candidate) throws IOException {
        byte[] left=new byte[1<<20], right=new byte[left.length];
        int records=0, changed=0;
        for (int x=-1;x<=0;x++) for (int z=-1;z<=0;z++) {
            Path region=Path.of("saves/world/region/r."+x+"."+z+".mcr");
            ByteBuffer a=ByteBuffer.wrap(Files.readAllBytes(control.game.resolve(region)));
            ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(candidate.game.resolve(region)));
            if (a.limit()!=b.limit()) throw new AssertionError("Region size changed in "+region);
            for (int i=0;i<1024;i++) {
                int n=record(a,i,left), m=record(b,i,right);
                if (n!=m || !java.util.Arrays.equals(left,0,n,right,0,m))
                    throw new AssertionError("Payload mismatch in "+region+" slot "+i);
                if (n==0) continue;
                records++;
                int startA=(a.getInt(i*4)>>>8)*4096+5, startB=(b.getInt(i*4)>>>8)*4096+5;
                if (!java.util.Arrays.equals(a.array(),startA,a.position(),b.array(),startB,b.position())) changed++;
            }
        }
        if (records!=784 || changed==0) throw new AssertionError("Missing conversion or compression witness");
        System.out.println(records+" converted payloads matched, "+changed+" compressed streams changed");
    }

    // A compatibility check only. A missing section hook still fails the accelerated pack test.
    private static void station(Trial control, Trial candidate) throws IOException {
        blockSequence(control,candidate);
        String mappings = "intermediary-upstream-b1.7.3-v2.jar";
        equal(control.game.resolve(mappings),candidate.game.resolve(mappings));
        for (Trial t : List.of(control,candidate)) {
            t.require("ModLoader Beta 1.7.3 ", "Initializing");
            t.require("MinecraftForge V1.0.6 ", "Initialized");
            t.require("[lazuria-loader] stationapi-bridge: ", "StationAPI-2.0.0-alpha.6.5.jar bridged");
            t.require("", "Station|API - Total conversion count is 784");
            t.require("BUILDER net.minecraft.unmapped.C_68333747 ", "count=");
            t.require("FIXTURE step=2 ", "block=145");
        }
        candidate.require("BORON_READY ", "client");
        candidate.require("BORON_REGION ", "net/minecraft/unmapped/C_89060550");
        candidate.require("BORON_VISIBILITY ", "net/minecraft/unmapped/C_26019040");
        candidate.require("BORON_FIXTURE ", "inactive");
        if (candidate.log.stream().anyMatch(s -> s.startsWith("BORON_RENDER SECTION ") ||
                s.startsWith("BORON_TERRAIN ") || (s.startsWith("BORON_FIXTURE ") &&
                !s.equals("BORON_FIXTURE inactive"))))
            throw new AssertionError("Expected the pack to own terrain rendering");
        convertedRegions(control,candidate);
        System.out.println("StationAPI, ModLoader and Forge matched in 7 images with Boron terrain inactive");
    }

    private static void pack(Trial control, Trial candidate) throws IOException {
        blockSequence(control,candidate);
        for (Trial t : List.of(control,candidate))
            t.require("BUILDER net.mine_diver.infsprites.proxy.WorldRendererProxy", "count=");
        if (candidate.log.stream().noneMatch(s -> s.matches("BORON_FIXTURE .*pending=0 .*custom=3 "
                + "uploaded=[1-9]\\d* .*pages=0 live=0 .*drawn=[1-9]\\d* .*original=[1-9]\\d* .*")))
            throw new AssertionError("No mixed draw and release witness");
        if (candidate.log.stream().filter(s -> s.startsWith("BORON_FIXTURE submitted="))
                .anyMatch(s -> !s.contains(" multi=0 batched=0 ")))
            throw new AssertionError("Stock shader active in pack");
        System.out.println("5 mixed-section states and 2 game frames matched");
    }

    private static void travel(Path previous, Path jar, Trial control, Trial candidate, String order) throws IOException {
        streams(candidate);
        paired(control,candidate,previous);
        equal(jar,candidate.game.resolve("mods/boron.jar"));
        for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
            candidate.require("BORON_RENDER "+target+" ", "");
        candidate.require("BORON_TERRAIN ", "");
        if (candidate.value("STATS ", "mixed")<=0) throw new AssertionError("Only one buffer per run");
        if (candidate.value("STATS ", "multi")<=0 || candidate.value("STATS ", "pending")!=0)
            throw new AssertionError("Inactive or unfinished travel geometry");
        control.require("TRAVEL_FIXTURE ", "animals=0");
        candidate.require("TRAVEL_FIXTURE ", "animals=0");
        control.require("TRAVEL a ", order+" complete");
        candidate.require("TRAVEL b ", order+" complete");
        List<String> builds=control.log.stream().filter(s -> s.startsWith("REBUILT ")).toList();
        if (builds.size()!=8 || builds.stream().anyMatch(s -> !s.matches("REBUILT [1-9]\\d* settled=\\d+ pending=\\d+"))
                || !builds.equals(candidate.log.stream().filter(s -> s.startsWith("REBUILT ")).toList()))
            throw new AssertionError("Different movement workloads");
        for (int i=0;i<14;i++) {
            Path frame=control.game.resolve("shot"+i+".rgba");
            if (Files.size(frame)!=1920L*1080*4) throw new AssertionError("Wrong size "+frame);
            equal(frame,candidate.game.resolve("shot"+i+".rgba"));
        }
        long original=0, optimized=0;
        for (int i=0;i<8;i++) {
            boolean a=order.charAt(i)=='a';
            Trial trial=a ? control : candidate;
            trial.require("WARMED slot="+(i-8)+" ", "count=720");
            String prefix="MEASURED slot="+i+" count=720 ";
            trial.require(prefix, "p99MS=");
            long duration=trial.value(prefix, "wall");
            if (duration<=0) throw new AssertionError("Invalid movement time");
            if (a) original+=duration;
            else optimized+=duration;
        }
        System.out.println("Matched 14 frames and eight rebuild counts per arm. FPS "
                +(2880e9/original)+" vs "+(2880e9/optimized));
        if (previous!=null) {
            if (control.value("BORON_RESET ","multi")<=0 || control.value("BORON_RESET ","pending")!=0)
                throw new AssertionError("Inactive reference renderer");
            for (Trial t:List.of(control,candidate))
                System.out.println(t.value("BORON_RESET ","batched")+" layers in "+t.value("BORON_RESET ","multi")+" calls");
        } else if (optimized>=original) throw new AssertionError("No moving frame gain");
    }

    private static void timing(Trial t,int slot,String prefix,long motion) {
        List<String> lines=t.log.stream().filter(s->s.startsWith("FRAME "+slot+" ")).toList();
        if(lines.size()!=360) throw new AssertionError("Incomplete frame trace");
        long[] samples=new long[360];
        long sum=0, rebuilt=0, simulation=0, rendering=0, completion=0, start=-1;
        for(int i=0;i<samples.length;i++) {
            String[] f=lines.get(i).split(" ");
            if(f.length!=8 || Integer.parseInt(f[2])!=i)
                throw new AssertionError("Unexpected frame order");
            long clock=Long.parseLong(f[3]), sim=Long.parseLong(f[4]), draw=Long.parseLong(f[5]);
            long gpu=Long.parseLong(f[6]), updates=Long.parseLong(f[7]);
            if(i==0) start=clock;
            if(clock!=start || start<0 || sim<0 || draw<0 || gpu<0 || updates<0)
                throw new AssertionError("Invalid frame interval");
            samples[i]=Math.addExact(Math.addExact(sim,draw),gpu);
            sum=Math.addExact(sum,samples[i]);
            rebuilt=Math.addExact(rebuilt,updates);
            simulation+=sim;
            rendering+=draw;
            completion+=gpu;
        }
        java.util.Arrays.sort(samples);
        long p99=samples[(int)Math.ceil(.99*samples.length)-1];
        if(sum!=motion || t.value(prefix,"p99")!=p99 || t.value(prefix,"max")!=samples[samples.length-1]
                || t.value(prefix,"rebuilt")!=rebuilt)
            throw new AssertionError("Frame trace disagrees with active summary");
        System.out.println("slot="+slot+" setup_tick_ns="+simulation+" render_ns="+rendering+
                " finish_ns="+completion+" p99_ns="+p99+" max_ns="+samples[samples.length-1]);
    }

    private static long active(Trial t,String order,char arm,boolean loader) throws IOException {
        t.require("TRAVEL "+arm+" ",order+" complete");
        t.require("TRAVEL_FIXTURE ","animals=0");
        List<String> drains=t.log.stream().filter(s->s.startsWith("DRAIN ")).toList();
        if (t.log.stream().filter(s->s.startsWith("FRAME ")).count()!=1440 || drains.size()!=4 || t.log.stream().filter(s->s.startsWith("ACTIVE ")).count()!=4)
            throw new AssertionError("Incomplete active trial");
        long total=0, moving=0, drain=0;
        int trip=0;
        for (int slot=0;slot<order.length();slot++) {
            if (order.charAt(slot)!=arm) continue;
            String prefix="ACTIVE slot="+slot+" frames=360 ticks=60 ";
            long elapsed=t.value(prefix,"wall"), motion=t.value(prefix,"motion"), tail=t.value(prefix,"drain");
            if (tail<=0 || motion<=0 || elapsed!=motion+tail || t.value(prefix,"p99")<=0
                    || t.value(prefix,"max")<t.value(prefix,"p99") || t.value(prefix,"rebuilt")<=0
                    || t.value(prefix,"settled")<t.value(prefix,"rebuilt")
                    || t.value(prefix,"time")!=66+60L*trip)
                throw new AssertionError("Invalid active timing or world clock");
            timing(t,slot,prefix,motion);
            String state=drains.get(trip);
            if (arm=='b' && !state.matches("DRAIN .*mixed=[1-9]\\d* .*"))
                throw new AssertionError("No active multi-buffer run");
            if (loader ? !state.equals("DRAIN loader") :
                    !state.matches("DRAIN .*pending=0 .*drawn=[1-9]\\d* .*queued=0 multi=[1-9]\\d* .*"))
                throw new AssertionError("Inactive renderer or unfinished jobs");
            int shot=5+3*trip++;
            Path before=t.game.resolve("shot"+shot+".rgba");
            if (Files.size(before)!=1920L*1080*4) throw new AssertionError("Invalid active image");
            equal(before,t.game.resolve("shot"+(shot+2)+".rgba"));
            equal(before,t.game.resolve("shot"+(shot+1)+".rgba"));
            total+=elapsed;
            moving+=motion;
            drain+=tail;
        }
        System.out.println(arm+" total_ns="+total+" motion_ns="+moving+" drain_ns="+drain);
        return total;
    }
    private static void live(Path previous,Path jar,Path a,Path b,String order) throws IOException {
        Trial control=Trial.read(a,"1920x1080",true), candidate=Trial.read(b,"1920x1080",true);
        streams(candidate);
        paired(control,candidate,previous);
        equal(jar,candidate.game.resolve("mods/boron.jar"));
        for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
            candidate.require("BORON_RENDER "+target+" ", "");
        for (int i=0;i<5;i++) {
            Path view=control.game.resolve("shot"+i+".rgba");
            if (Files.size(view)!=1920L*1080*4) throw new AssertionError("Invalid startup image");
            equal(view,candidate.game.resolve("shot"+i+".rgba"));
        }
        long original=active(control,order,'a',previous==null), optimized=active(candidate,order,'b',false);
        System.out.println(order+" finished with stable same-world comparisons. Time change "
                +100.0*(optimized-original)/original+"%");
    }

    private static void standalone(Path jar,Trial a,Trial b,String mode) throws IOException {
        boolean station=mode.startsWith("--babric"), frozen=mode.endsWith("-frozen");
        Path install=station ? Path.of("mods/boron-stationapi.jar") : Path.of("agent/boron-classic.jar");
        equal(jar,b.game.resolve(install));
        var inputs=new java.util.ArrayList<>(archives(b.game));
        boolean local=!station && inputs.remove(LOCAL);
        if (!inputs.remove(install) || !inputs.equals(archives(a.game)))
            throw new AssertionError("Different mods in control and candidate");
        for (Path input : inputs) equal(a.game.resolve(input),b.game.resolve(input));
        if (a.log.stream().anyMatch(s -> s.startsWith("BORON_") && !s.startsWith("BORON_TEST_")))
            throw new AssertionError("Boron active in control");
        Trial applied=local ? prepared(b,mode.startsWith("--modloader") ? List.of("qj","dr")
                : List.of("qj","dr","dk","n","tg","nw")) : b;
        if (!local) b.require("BORON_READY ",station ? "stationapi" : "classic client modded");
        applied.require("BORON_REGION ",station ? "net/minecraft/class_353" : "qj");
        applied.require("BORON_VISIBILITY ",station ? "net/minecraft/class_84" : "dr");
        if (station) {
            b.require("BORON_CHUNKS net/minecraft/class_326 ","reads=3");
            if (b.log.stream().anyMatch(s -> s.startsWith("BORON_RENDER ")))
                throw new AssertionError("Unexpected renderer replacement");
        } else if (mode.startsWith("--modloader")) {
            for (Trial t : List.of(a,b)) {
                t.require("CLASSIC_MODLOADER_OK","");
                t.require("Mod Loaded: ","mod_LoaderProbe");
            }
            b.require("BORON_FIXTURE ","inactive");
        } else {
            for (Trial t : List.of(a,b)) {
                t.require("CLASSIC_FORGE_OK ","1.0.6");
                t.require("Mod Loaded: ","mod_BoronProbe");
            }
            for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
                applied.require("BORON_RENDER "+target+" ","");
            if (b.value("BORON_FIXTURE ","drawn")<=0 || b.value("BORON_FIXTURE ","pending")!=0 ||
                    b.value("BORON_FIXTURE ","faces")!=0) throw new AssertionError("Unexpected Forge mesh path");
        }
        for (Trial t : List.of(a,b)) {
            var cells=t.log.stream().filter(s -> s.startsWith("BORON_TEST_CELL ")).toList();
            if (!cells.equals(List.of("BORON_TEST_CELL 0 0","BORON_TEST_CELL 89 15","BORON_TEST_CELL 0 0")))
                throw new AssertionError("Unexpected block or light");
            if (!t.log.contains("BORON_TEST_COMPLETE "+(frozen ? 2 : 4))) throw new AssertionError("Wrong tick");
            if (Files.mismatch(t.frame("shot",0),t.frame("shot",1))<0)
                throw new AssertionError("No visible transition");
        }
        for (int i=0;i<3;i++) equal(a.frame("shot",i),b.frame("shot",i));
        System.out.println("Three standalone images and light transitions matched");
        if (frozen) convertedRegions(a,b);
    }

    private static final Path LOCAL=Path.of("jarmods/boron-local.jar");

    // An offline patch log proves what was prepared. Require the VM to load each
    // resulting class from the actual JarMod before accepting those witnesses.
    private static Trial prepared(Trial t,List<String> classes) throws IOException {
        if (t.log.stream().anyMatch(line -> line.startsWith("BORON_READY ")))
            throw new AssertionError("Startup agent in JarMod trial");
        for (String id:classes) t.require("[Loaded "+id+" from ","/boron-local.jar]");
        return new Trial(t.game,Files.readAllLines(t.game.getParent().resolve("prepare"),StandardCharsets.ISO_8859_1));
    }

    private static void classic(Path jar,Trial t) throws IOException {
        equal(jar,t.game.resolve("agent/boron-classic.jar"));
        if (Files.isRegularFile(t.game.resolve(LOCAL))) t=prepared(t,List.of("qj","dr","ok","dk","n","tg","nw"));
        else t.require("BORON_READY ","classic client stock");
        t.require("BORON_TERRAIN ","dk");
        t.require("BORON_REGION ","qj");
        t.require("BORON_CHUNKS ok ","reads=3");
        t.require("BORON_VISIBILITY ","dr");
        for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
            t.require("BORON_RENDER "+target+" ", "");
    }

    // ABBA
    private static void rebuild(String[] args) throws IOException {
        Trial first=null;
        long[][] times=new long[2][10], arrays=new long[2][10];
        int[] index={0,0};
        for (int arm=0;arm<4;arm++) {
            int group=arm==1 || arm==2 ? 1 : 0;
            Trial t=Trial.open(Path.of(args[1+arm]),"960x540");
            if (first==null) first=t;
            t.require("BORON_READY ","classic client stock");
            for (int i=-1;i<5;i++) {
                String prefix="RELOAD "+i+" ";
                equal(first.frame("shot",i+1),t.frame("shot",i+1));
                if (t.value(prefix,"submitted")!=5408 || t.value(prefix,"uploaded")!=3742 ||
                        t.value(prefix,"pending")!=0 || t.value(prefix,"rejected")!=0)
                    throw new AssertionError("Different build workload");
                if (group==1 && (t.value(prefix,"deferred")<=0 || t.value(prefix,"restored")!=0))
                    throw new AssertionError("Expected the stock deferred path");
                if (i<0) continue;
                int n=index[group]++;
                times[group][n]=t.value(prefix,"ns");
                arrays[group][n]=t.value(prefix,"streamNew");
            }
        }
        for (int group=0;group<2;group++) {
            java.util.Arrays.sort(times[group]);
            java.util.Arrays.sort(arrays[group]);
            System.out.println("REBUILD arm="+group+" medianMs="+(times[group][4]+times[group][5])/2e6+
                    " medianArrayBytes="+(arrays[group][4]+arrays[group][5])/2);
        }
    }
    public static void main(String[] args) throws IOException {
        if (args.length==5 && args[0].equals("--rebuild")) { rebuild(args); return; }
        if (args.length==4 && args[0].matches("--((babric|forge)(-frozen)?|modloader-frozen)")) {
            standalone(Path.of(args[1]),Trial.open(Path.of(args[2]),"960x540"),
                    Trial.open(Path.of(args[3]),"960x540"),args[0]);
            return;
        }
        if (args.length==3 && args[0].equals("--classic")) {
            Trial t=Trial.read(Path.of(args[2]),"960x540");
            classic(Path.of(args[1]),t);
            stock(t);
            return;
        }
        if (args.length==4 && args[0].equals("--station")) {
            Trial candidate=Trial.read(Path.of(args[2]),"960x540");
            equal(Path.of(args[1]),candidate.game.resolve("mods/boron.jar"));
            station(Trial.read(Path.of(args[3]),"960x540"),candidate);
            return;
        }
        if (args.length==4 && (args[0].equals("--field") || args[0].equals("--classic-field"))) {
            Trial a=Trial.open(Path.of(args[2]),"960x540"), b=Trial.open(Path.of(args[3]),"960x540");
            if (args[0].equals("--classic-field")) {
                if (!archives(a.game).isEmpty() || a.log.stream().anyMatch(s -> s.startsWith("BORON_")))
                    throw new AssertionError("Unexpected control mod");
                classic(Path.of(args[1]),b);
            } else {
                paired(a,b);
                equal(Path.of(args[1]),b.game.resolve("mods/boron.jar"));
            }
            streams(b);
            if (!args[0].equals("--classic-field")) {
                for (String target : List.of("SECTION","GROUP","STREAM","WORLD"))
                    b.require("BORON_RENDER "+target+" ", "");
            }
            for (Trial t : List.of(a,b)) {
                for(int x=15;x<=16;x++) for(int requests:new int[]{0,1,32}) {
                    String prefix="LIGHT x="+x+" requests="+requests+" transitions=32 samples=928 ns=";
                    if(t.log.stream().filter(line->line.startsWith(prefix)).count()!=(requests==0 ? 1 : 2))
                        throw new AssertionError("Incomplete light exercise");
                }
                for(int i=0;i<3;i++) t.require("ENTITY shot="+i+" hidden="+(i==0)+" actors=64 frames=128 ","guarded=");
                t.require("ANIMATION hidden=true changed=false ","ticks=64");
                t.require("REVEAL ticks=64 ","changed=true");
                t.require("ANIMATION hidden=false changed=true ","ticks=64");
                t.require("VIEWPORT trials=30 ", "frames=960 ");
                if (t.value("VIEWPORT ","partial")>30 || t.value("VIEWPORT ","visible")>30 ||
                        t.value("VIEWPORT ","omitted")>=30*64) throw new AssertionError("Impossible visibility counts");
                for (String key : List.of("partial", "visible", "omitted", "normal", "guarded"))
                    if (t.value("VIEWPORT ",key)<=0) throw new AssertionError("Missing visibility evidence");
                t.require("FIELD ","complete");
            }
            for(String key : List.of("partial","visible","omitted"))
                if(a.value("VIEWPORT ",key)!=b.value("VIEWPORT ",key)) throw new AssertionError("Visibility counts differ");
            for(int i=0;i<5;i++) {
                int start=i*3;
                for(Trial t:List.of(a,b)) {
                    equal(t.frame("field",start),t.frame("field",start+2));
                    equal(t.frame("field",start),t.frame("field",start+1));
                }
                // The last two states follow unseeded texture animation.
                if(i<3) equal(a.frame("field",start),b.frame("field",start));
            }
            System.out.println("Three cross-client views and five frozen field comparisons per client matched");
            return;
        }
        Path previous=null;
        if (args.length>0 && args[0].equals("--against")) {
            if (args.length!=8 || !(args[2].equals("--travel") || args[2].equals("--live")))
                throw new IllegalArgumentException("--against previous.jar --travel|--live jar a1 b1 a2 b2");
            previous=Path.of(args[1]);
            args=java.util.Arrays.copyOfRange(args,2,args.length);
            System.out.println("Isolated build comparison. Timing is diagnostic only.");
        }
        if (args.length==6 && args[0].equals("--live")) {
            live(previous,Path.of(args[1]),Path.of(args[2]),Path.of(args[3]),"abbabaab");
            live(previous,Path.of(args[1]),Path.of(args[4]),Path.of(args[5]),"baababba");
            return;
        }
        if (args.length>0 && args[0].equals("--travel")) {
            if (args.length!=6)
                throw new IllegalArgumentException("--travel jar control1 candidate1 control2 candidate2");
            Path jar=Path.of(args[1]);
            Trial first=Trial.read(Path.of(args[2]),"1920x1080");
            Trial second=Trial.read(Path.of(args[4]),"1920x1080");
            travel(previous,jar,first,Trial.read(Path.of(args[3]),"1920x1080"),"abbabaab");
            travel(previous,jar,second,Trial.read(Path.of(args[5]),"1920x1080"),"baababba");
            equal(first.game.resolve("mods/lazuria-loader-b1.7.3-client-0.1.0.jar"),
                    second.game.resolve("mods/lazuria-loader-b1.7.3-client-0.1.0.jar"));
            for (int i=0; i<14; i++)
                equal(first.game.resolve("shot"+i+".rgba"),second.game.resolve("shot"+i+".rgba"));
            System.out.println("Opposite orders matched with stable controls");
            return;
        }
        if (args.length!=2 && args.length!=3)
            throw new IllegalArgumentException("Frames.java boron.jar candidate [pack-control]");
        Trial candidate = Trial.read(Path.of(args[1]),"960x540");
        equal(Path.of(args[0]),candidate.game.resolve("mods/boron.jar"));
        for (String target : List.of("SECTION", "GROUP", "STREAM", "WORLD"))
            candidate.require("BORON_RENDER " + target + " ", "");
        if (args.length==2) stock(candidate);
        else pack(Trial.read(Path.of(args[2]),"960x540"),candidate);
    }
}
