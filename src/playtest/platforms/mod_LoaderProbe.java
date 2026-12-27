/** The plain ModLoader fixture must not require Forge or ModLoaderMP. */
public final class mod_LoaderProbe extends BaseMod {
    public mod_LoaderProbe() { System.out.println("CLASSIC_MODLOADER_OK"); }
    public String Version() { return "1.0"; }
}
