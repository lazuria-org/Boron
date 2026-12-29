import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Test host only. After saving, ask the live StationAPI registry and its
 * original codec to check every registered block state on the same JVM. */
public final class StateAudit {
    public static void premain(String args,Instrumentation vm) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                for (Class<?> type:vm.getAllLoadedClasses()) {
                    if (type.getName().equals("dev.boron.StateWriter")) {
                        verify(type);
                        return;
                    }
                }
                throw new AssertionError("State writer not loaded");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        },"StationAPI state audit"));
    }

    private static byte[] bytes(Object tag) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        Method write=tag.getClass().getDeclaredMethod("method_631",DataOutput.class);
        write.setAccessible(true);
        write.invoke(tag,new DataOutputStream(out));
        return out.toByteArray();
    }

    private static void verify(Class<?> writer) throws Exception {
        ClassLoader loader=writer.getClassLoader();
        Thread.currentThread().setContextClassLoader(loader);
        String api="net.modificationstation.stationapi.api.";
        Class<?> state=loader.loadClass(api+"block.BlockState");
        Object reference=state.getField("CODEC").get(null);
        Object ops=loader.loadClass(api+"nbt.NbtOps").getField("INSTANCE").get(null);
        Object registry=loader.loadClass(api+"block.StationFlatteningBlock").getField("STATE_IDS").get(null);
        String dfu="com.mojang.serialization.";
        Class<?> codec=loader.loadClass(dfu+"Codec"), dynamic=loader.loadClass(dfu+"DynamicOps");
        Method encode=loader.loadClass(dfu+"Encoder").getMethod("encodeStart",dynamic,Object.class);
        Method parse=loader.loadClass(dfu+"Decoder").getMethod("parse",dynamic,Object.class);
        Class<?> result=loader.loadClass(dfu+"DataResult");
        Method value=result.getMethod("getOrThrow"), lifecycle=result.getMethod("lifecycle");
        Object candidate=writer.getMethod("wrap",codec,Class.class).invoke(null,reference,state);
        if (candidate==reference) throw new AssertionError("inactive codec");
        int count=0;
        for (Object entry:(Iterable<?>)registry) {
            Object a=encode.invoke(reference,ops,entry);
            Object b=encode.invoke(candidate,ops,entry);
            Object tag=value.invoke(b);
            if (!Arrays.equals(bytes(value.invoke(a)),bytes(tag)) ||
                    !lifecycle.invoke(a).equals(lifecycle.invoke(b)) ||
                    value.invoke(parse.invoke(reference,ops,tag))!=entry)
                throw new AssertionError("Changed state "+entry);
            count++;
        }
        if (count<90) throw new AssertionError("incomplete block registry "+count);
        System.out.println("StationAPI verified state tags "+count);
    }
}
