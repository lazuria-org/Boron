package dev.boron;

import java.util.Collections;
import lazuria.api.*;

/** Lazuria discovers this adapter on both sides before defining game classes. */
public final class Boron implements Adapter {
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
        install(context, ns, client ? "ok" : "he", "provider", new ProviderPatch());
        install(context, ns, client ? "qj" : "jx", "region",
            new RegionPatch(context.mappings().mapClass(ns, client ? "hz" : "fh")));
        if (client) {
            install(context, ns, "dr", "visibility", new VisibilityPatch());
            boolean stock = MeshPatch.stock(context.archives());
            if (java.awt.GraphicsEnvironment.isHeadless() || "dedicated".equals(System.getProperty("lazuria.host.mode"))) {
                if (stock) install(context, ns, "dk", "terrain", new MeshPatch());
            } else {
                for (RenderPatch.Target t : RenderPatch.Target.values())
                    install(context, ns, t.official, "render-" + t.official, new RenderPatch(t,stock));
            }
        } else install(context, ns, "jb", "secondary", new ProviderPatch());
        System.out.println("BORON_READY " + (client ? "client" : "server"));
    }

    private static void install(AdapterContext c, String ns, String owner, String id, ClassTransform patch) {
        String target = c.mappings().mapClass(ns, owner);
        if (target == null || target.isEmpty()) return;
        c.transforms().register("boron-" + id, ClassTransform.Phase.PATCH, 50,
            ClassTransform.Scope.GAME, Collections.singleton(target), patch);
    }
}
