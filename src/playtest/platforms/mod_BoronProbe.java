/** Real ModLoader entry point used only in a disposable Forge fixture. */
public final class mod_BoronProbe extends BaseMod {
    public mod_BoronProbe() {
        forge.MinecraftForge.versionDetectStrict("Worldline probe",1,0,6);
        System.out.println("CLASSIC_FORGE_OK 1.0.6");
    }

    public String Version() { return "1.0"; }
}
