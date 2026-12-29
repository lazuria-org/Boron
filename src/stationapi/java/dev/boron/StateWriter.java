package dev.boron;

import com.mojang.serialization.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Collection;

/** Only used as the element encoder of the private saved-section codec.
 * Ask the live registry for every name. Never retain a tag across writes. */
public final class StateWriter implements Encoder<Object> {
    private final Codec<Object> original, blocks;
    private final Class<?> stateType;
    private final MethodHandle blockOf, defaultOf, properties;

    public static Codec<Object> wrap(Codec<Object> codec,Class<?> state) {
        try {
            StateWriter writer=new StateWriter(codec,state);
            System.out.println("BORON_STATE_WRITER "+state.getName());
            return Codec.of(writer,codec,"Boron section state");
        } catch (ReflectiveOperationException missing) {
            return codec;
        }
    }

    @SuppressWarnings("unchecked")
    private StateWriter(Codec<Object> codec,Class<?> state) throws ReflectiveOperationException {
        original=codec;
        stateType=state;
        // Resolve public APIs once without bundling intermediary game classes.
        String api="net.modificationstation.stationapi.api.";
        ClassLoader loader=state.getClassLoader();
        Class<?> registry=loader.loadClass(api+"registry.BlockRegistry");
        Class<?> block=loader.loadClass(api+"block.StationFlatteningBlock");
        blocks=(Codec<Object>)registry.getMethod("getCodec").invoke(registry.getField("INSTANCE").get(null));
        MethodHandles.Lookup lookup=MethodHandles.publicLookup();
        blockOf=lookup.unreflect(state.getMethod("getBlock"));
        defaultOf=lookup.unreflect(block.getMethod("getDefaultState"));
        properties=lookup.unreflect(state.getMethod("getProperties"));
    }

    private Object plainBlock(Object state) {
        if (state==null || state.getClass()!=stateType) return null;
        try {
            Object block=blockOf.invoke(state);
            if (block==null || !block.getClass().getName().startsWith("net.minecraft.class_") ||
                    !((Collection<?>)properties.invoke(state)).isEmpty() || defaultOf.invoke(block)!=state)
                return null;
            return block;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    @Override public <T> DataResult<T> encode(Object state,DynamicOps<T> ops,T prefix) {
        if (ops.getClass().getName().equals("net.modificationstation.stationapi.api.nbt.NbtOps") &&
                prefix==ops.empty()) {
            Object block=plainBlock(state);
            if (block!=null) {
                DataResult<T> key=blocks.encodeStart(ops,block);
                if (key.isSuccess()) {
                    T name=key.getOrThrow();
                    // A mod can register an ordinary game block in its own namespace.
                    String id=ops.getStringValue(name).result().orElse("");
                    if (id.startsWith("minecraft:"))
                        return ops.mergeToMap(prefix,ops.createString("Name"),name).setLifecycle(Lifecycle.stable());
                }
            }
        }
        return original.encode(state,ops,prefix);
    }
}
