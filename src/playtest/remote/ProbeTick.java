package boron.check;

import java.lang.reflect.Method;
import lazuria.api.*;

public final class ProbeTick implements Adapter {
    private Method sample;
    public String id() { return "boron-peer"; }
    public int priority() { return 0; }
    public Claim classify(Archive file,Environment env) { return Claim.none(); }
    public void configure(AdapterContext context) {
        if ("dedicated".equals(System.getProperty("lazuria.host.mode"))) {
            context.events().on(Lifecycle.CLIENT_TICK,-1000,event -> tick(event.arg(0)));
        }
    }
    private void tick(Object client) {
        try {
            if (sample==null) sample=client.getClass().getClassLoader()
                .loadClass("probe.Peer").getMethod("host",Object.class);
            sample.invoke(null,client);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
