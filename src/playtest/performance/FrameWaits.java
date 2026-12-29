import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import jdk.jfr.consumer.*;

/** Correlate the desktop scene clock with JFR. Never turn unobserved time into a cause. */
public final class FrameWaits {
    private static final String HEADER = "frame_ns\tcallback_ns\tupdate_ns\tallocated\tallocated_frame\tgc_ms\tgc_count\theap\tutc\tframe\tsimulation_ns\tchunks";
    record Frame(int lap,int number,long start,long end,long elapsed,long movement,long callback,long display,long collections) {}
    record Span(long start,long end,String event) {}
    record Sample(long time,String location) {}

    private static String location(RecordedStackTrace trace) {
        StringJoiner names=new StringJoiner(">");
        for (RecordedFrame frame:trace.getFrames()) {
            if (!frame.isJavaFrame()) continue;
            RecordedMethod method=frame.getMethod();
            String owner=method.getType().getName();
            names.add(owner+"."+method.getName());
            if (!owner.startsWith("org.lwjgl.")) break;
        }
        return names.toString();
    }

    private static long nanos(Instant time) {
        return time.getEpochSecond()*1_000_000_000L+time.getNano();
    }

    static List<Frame> read(Path folder,int laps) throws IOException {
        List<Frame> frames=new ArrayList<>();
        for (int lap=1;lap<=laps;lap++) {
            List<String> rows=Files.readAllLines(folder.resolve("scene"+lap+".tsv"));
            if (rows.size()!=961 || !rows.get(0).equals(HEADER)) throw new IOException("Incomplete lap "+lap);
            for (int i=1;i<rows.size();i++) {
                String[] v=rows.get(i).split("\t");
                if (v.length!=12 || Integer.parseInt(v[9])!=i-1) throw new IOException("Bad frame "+i);
                long elapsed=Long.parseLong(v[0]), end=Long.parseLong(v[8])*1_000_000L;
                long move=Long.parseLong(v[10]), display=Long.parseLong(v[2]);
                long callback=Long.parseLong(v[1]);
                if (elapsed<=0 || move<0 || display<0 || callback<0 || callback>elapsed || move+display>elapsed)
                    throw new IOException("Invalid timing in lap "+lap);
                frames.add(new Frame(lap,i-1,end-elapsed,end,elapsed,move,callback,display,Long.parseLong(v[6])));
            }
        }
        return frames;
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=3) throw new IllegalArgumentException("scene directory, laps and recording.jfr");
        List<Frame> frames=read(Path.of(args[0]),Integer.parseInt(args[1]));
        if (frames.isEmpty()) throw new IOException("Missing frames");
        long first=Long.MAX_VALUE,last=Long.MIN_VALUE;
        List<Span> events=new ArrayList<>();
        List<Sample> samples=new ArrayList<>();
        try (RecordingFile file=new RecordingFile(Path.of(args[2]))) {
            while (file.hasMoreEvents()) {
                RecordedEvent e=file.readEvent();
                long start=nanos(e.getStartTime()),end=nanos(e.getEndTime());
                first=Math.min(first,start);
                last=Math.max(last,end);
                String name=e.getEventType().getName();
                if (name.equals("jdk.NativeMethodSample") || name.equals("jdk.ExecutionSample")) {
                    RecordedThread thread=e.getThread("sampledThread");
                    if (thread!=null && "main".equals(thread.getJavaName()) && e.getStackTrace()!=null)
                        samples.add(new Sample(start,location(e.getStackTrace())));
                }
                if (end-start<1_000_000L) continue;
                if (!name.equals("jdk.GCPhasePause") && !name.equals("jdk.SafepointBegin")) {
                    if (e.getThread()==null || !"main".equals(e.getThread().getJavaName())) continue;
                    if (!Set.of("jdk.ThreadPark","jdk.ThreadSleep","jdk.JavaMonitorWait","jdk.JavaMonitorEnter",
                            "jdk.FileRead","jdk.FileWrite","jdk.SocketRead","jdk.SocketWrite").contains(name)) continue;
                }
                events.add(new Span(start,end,name.substring(4)));
            }
        }
        frames.sort(Comparator.comparingLong(Frame::elapsed).reversed());
        samples.sort(Comparator.comparingLong(Sample::time));
        int covered=0,slow=0,printed=0;
        for (Frame f:frames) {
            boolean recorded=f.start>=first && f.end+1_000_000L<=last;
            if (recorded) covered++;
            if (f.elapsed>=100_000_000L) slow++;
            if (printed>=8 && f.elapsed<100_000_000L) continue;
            StringJoiner seen=new StringJoiner(",");
            if (recorded) for (Span e:events) {
                // The frame clock is truncated to UTC milliseconds. Only count overlap
                // present for every possible sub-millisecond alignment.
                long overlap=Math.min(f.end,e.end)-Math.max(f.start+1_000_000L,e.start);
                if (overlap>0) seen.add(e.event+"="+overlap/1000+"us");
            }
            System.out.printf(Locale.ROOT,"lap=%d frame=%d total=%.3f move=%.3f callback=%.3f display=%.3f gc=%d overlap=%s%n",
                    f.lap,f.number,f.elapsed/1e6,f.movement/1e6,f.callback/1e6,f.display/1e6,f.collections,
                    !recorded?"outside":seen.length()==0?"unattributed":seen);
            // Samples locate the main thread at an instant. They cannot time a call.
            if (recorded) for (Sample s:samples)
                if (s.time>=f.start+1_000_000L && s.time<f.end)
                    System.out.printf(Locale.ROOT,"  at ~%.2f ms %s%n",(s.time-f.start)/1e6,s.location);
            printed++;
        }
        System.out.println("frames="+frames.size()+" withinRecording="+covered+" atLeast100ms="+slow);
        if (covered==0) throw new IOException("The recording does not overlap the supplied laps");
    }
}
