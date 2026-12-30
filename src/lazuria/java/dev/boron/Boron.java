package dev.boron;

import java.util.Collections;
import java.util.List;
import lazuria.api.*;

/** Lazuria discovers this adapter on both sides before defining game classes. */
public final class Boron implements Adapter {
    static boolean stock(List<Archive> archives) {
        if (archives.size() != 2) return false;
        boolean loader = false, boron = false;
        for (Archive file : archives) {
            if (file.origin() != Archive.Origin.HOST) return false;
            if (file.has("dev/boron/Boron.class")) boron = true;
            else if (file.has("lazuria/api/Adapter.class")) loader = true;
            else return false;
        }
        return loader && boron;
    }

    public String id() { return "boron"; }
    public int priority() { return 650; }
    public Claim classify(Archive archive, Environment env) { return Claim.none(); }

    public void configure(AdapterContext context) {
        Environment env = context.environment();
        boolean client = env.side() == Side.CLIENT;
        if (!"b1.7.3".equals(env.gameVersion()) && !"1.0.0-beta.7.3".equals(env.gameVersion())) {
            System.out.println("Boron inactive for " + env.gameVersion());
            return;
        }
        String ns = client ? "clientOfficial" : "serverOfficial";
        SessionPatch session=new SessionPatch();
        install(context, ns, client ? "fm" : "dq", "session", session::transform);
        String provider=context.mappings().mapClass(ns, client ? "ok" : "he");
        install(context, ns, client ? "fd" : "dj", "save",
                (name,bytes) -> session.world(name,bytes,provider));
        install(context, ns, client ? "ok" : "he", "provider", new ProviderPatch()::transform);
        install(context, ns, client ? "qj" : "jx", "region",
            new RegionPatch(context.mappings().mapClass(ns, client ? "hz" : "fh"))::transform);
        if (client) {
            install(context, ns, "dr", "visibility", new VisibilityPatch()::transform);
            boolean stock = stock(context.archives());
            if (java.awt.GraphicsEnvironment.isHeadless() || "dedicated".equals(System.getProperty("lazuria.host.mode"))) {
                if (stock) install(context, ns, "dk", "terrain", new MeshPatch()::transform);
            } else {
                for (RenderPatch.Target t : RenderPatch.Target.values()) {
                    if (!stock && t==RenderPatch.Target.CLIENT) continue;
                    String id=t==RenderPatch.Target.CLIENT ? "scene" : "render-"+t.official;
                    install(context, ns, t.official, id, new RenderPatch(t,stock)::transform);
                }
            }
        } else {
            install(context, ns, "jb", "secondary", new ProviderPatch()::transform);
            if (stock(context.archives()) && knownNoise(context))
                install(context, ns, "pk", "forecast", new ForecastPatch()::transform);
        }
        System.out.println("BORON_READY " + (client ? "client" : "server"));
    }

    private static boolean knownNoise(AdapterContext c) {
        return ForecastPatch.known(c.gameClassBytes("net/minecraft/unmapped/C_43697299"),
                    "13e9f6ed6c3442815ad9f9d261e2d006b9815567ccba30c424315bca1b8465a3")
            && ForecastPatch.known(c.gameClassBytes("net/minecraft/unmapped/C_64070979"),
                    "9acad1c4938450b19f48d229a3689666396c27c5b90a0d03fc83a51779adcf4d");
    }

    private static void install(AdapterContext c, String ns, String owner, String id, ClassTransform patch) {
        String target = c.mappings().mapClass(ns, owner);
        if (target == null || target.isEmpty()) return;
        c.transforms().register("boron-" + id, ClassTransform.Phase.PATCH, 50,
            ClassTransform.Scope.GAME, Collections.singleton(target), patch);
    }
}
