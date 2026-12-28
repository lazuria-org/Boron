# Boron distributions for Beta 1.7.3

## Pick one per process

The same source tree produces three installations. No game file, Aero,
Worldline code, test driver or mod pack is shipped in the JARs. Build with
JDK 21 on Linux or WSL as described in the [README](../README.md).

    ./boron dist
    (cd build/dist && sha256sum -c SHA256SUMS)

| File | Install | What can run |
| --- | --- | --- |
| boron-lazuria.jar | One copy in LazuriaLoader's mods directory | Original loader SPI, region writer and compatible providers, visibility, reviewed client section builders |
| boron-stationapi.jar | One copy in Babric's mods directory with StationAPI 2.0.0-alpha.6.5 | Region writer and compatible providers, client visibility. StationAPI owns terrain |
| boron-classic.jar | Startup agent on the original Beta class path | Region writer and compatible providers, visibility, stock terrain and the reviewed Forge 1.0.6 section builder |

`build/boron.jar` remains a byte-identical alias of the Lazuria edition.
Avoid a second copy under another name. The StationAPI mod uses the Babric
intermediary namespace. Its metadata requires Java 17 or later. The actual
standalone trial used Java 21 and Fabric Loader 0.19.3. Lazuria and Classic
were tested with Java 8.

### Classic launch

Place the JAR outside the mods directory. Add just one JVM argument,
before the main class or `-jar`. Use a fully qualified path. For example,

    "-javaagent:C:/Games/Boron/boron-classic.jar=client"

A dedicated server can use

    java -javaagent:/opt/boron/boron-classic.jar=server -jar server.jar nogui

Use the original game names on the JVM system class path, including
any existing class replacements. Leave the original game and mod archives
alone. The startup agent carries its own relocated ASM. It checks the
requested side, the Beta version marker and the presence of other loaders
before registering its transformer. It cannot intercept an arbitrary
launcher-defined child class loader. Check the actual transformations in
the log. Dropping this JAR into ModLoader's mods directory has no effect.

### Activation

`BORON_READY` identifies registration. Require `BORON_REGION`,
`BORON_CHUNKS`, `BORON_VISIBILITY`, `BORON_TERRAIN` or
`BORON_RENDER SECTION` for each optimization being claimed. Only a
graphical run can show actual submission. The classic Forge test sees
the original block submissions and skips the buried-cube optimization.
The tested ModLoader replacement provider stays untouched. The presence
of a stream or group hook alone cannot establish accelerated terrain.
Never install two Boron distributions together.

## Reproduce

### Worldline

Use the private SDK, original client, GAME_JDK and JAVA_HOME described in
the README. Run `./boron verify-dist`. The command checks the actual output
JARs independently, bakes their drivers with Playtest, runs `wl check`
and exercises the applicable Chambers and Labs. For visibility the JVM
driver calls the original clipping method. For chunk lookup the reference
is a regular map. StationAPI's driver omits the terrain oracle entirely.
Kernel checks alone cannot show that a loader installed the hooks.

The Lazuria integration suite also uses `./boron check`, the four
`./boron chamber` commands in the README, `./boron compare client basics`,
`./boron compare server arrow-explosion`, the corresponding gameplay Lab
commands and the two pack jobs. These live Worldline commands use the
Lazuria host. The classic and Babric boots below are separate tests.

### Dedicated servers

Set SERVER_JAR to the private Beta server, STATION_API to the StationAPI
archive, BABRIC_LIBS to the Babric runtime folder, JAVA_HOME to JDK 21 and
GAME_JDK to Java 8. Use an available loopback port, 29843 by default.

    bash src/playtest/platforms/servers.sh

The script prepares a 961-chunk overworld once with the original server,
copies it to four disposable game directories and starts one host at a time.
It queues list, save and stop before the first tick. A wall-clock delay
between server readiness and saving allowed the simulations to advance
by different amounts. Generating four new worlds from the same seed
also produced different sets of chunk coordinates between controls.

The original Beta reader opens every occupied slot in all dimensions.
Readback compares the region names and exact occupied coordinates, checks
the compound root and reads the compressed stream through its end.
It does not interpret StationAPI tags or establish full gameplay equivalence.

### Graphical clients

Build the private driver with a local LazuriaLoader checkout for its
mapping tools only. Set LAZURIA, WL_REFERENCE_JAR (original client),
BABRIC_LIBS and CLASSIC_LIBS. The Babric folder contains the runtime for
Fabric Loader 0.19.3, intermediary-upstream-b1.7.3-v2.jar, LWJGL 2.9.3
as lwjgl.jar, lwjgl_util-2.9.3.jar and jinput.jar. The classic folder
contains the reviewed overlay archives as forge.jar, mp.jar and ml.jar.
Keep the driver, private libraries and saves outside this checkout.

    bash src/playtest/platforms/build.sh /private/new-driver-directory

On a graphical desktop, set BORON_DRIVER to that directory, BORON_NATIVES
to the matching LWJGL natives, STATION_API to the StationAPI archive and
BORON_STARTER to the private seed 777777 starter save used in the
[renderer trials](renderer.md#replay). Use paths native to the desktop
OS for all inputs. Run the following from the Boron checkout with JDK 21.

    java src/playtest/platforms/Desktop.java

Each process gets a separate temporary game directory. The driver copies
the same starter for both arms. The output directory printed on startup
holds the logs, disposable saves and raw captures. The Classic graphical
fixture uses Java 8. The Forge pair loads a real ModLoader test mod that
checks the Forge version. A second test mod loads on plain ModLoader
without Forge or ModLoaderMP. The Babric pair boots Knot directly with
StationAPI. All three fixtures run independently of Lazuria.

## Validation scope

The 2026-12-27 local build used the following SHA-256 identities.

| Distribution | Digest |
| --- | --- |
| Classic | `882e55e33585450d4dbd4a420c245467427e9a6e28ac73eaf9da67fd878044b7` |
| Lazuria | `83cff5a02e2c4524507ba586d6ddcc0080757bdb99f30142402a058518ddbfad` |
| StationAPI | `1a3361232f75d15ce8691fc47befe62769e1bf7c76b73d2b6d1f3cb660cbdbdb` |

- All three artifacts passed the seven Worldline open-cube cases. Eight
  Chamber runs at seed 173 each reported 128 stable trials, no differences
  and 128 detected mutations. Terrain ran on Classic and Lazuria only.
- On Windows with an RTX 4060, Classic and Lazuria both matched the two
  control submissions at 24 views and 11 movement checkpoints. The sweep
  checked 1,200 camera poses. The Classic field fixture checks light,
  entities, moving visibility and texture animation. Measurements from
  these local runs should not be extrapolated to another GPU or pack.
- The standalone ModLoader, ModLoaderMP and Forge 1.0.6 client and the
  standalone Babric and StationAPI client each matched three 960×540 RGBA
  captures and block light levels 0, 15, 0. The frozen trials matched all
  784 uncompressed region records per pair. Two compressed streams changed
  on Forge and 194 on StationAPI. Independently ticking worlds also showed
  entity motion and rotation differences between controls. The frozen trial
  isolates save encoding, while the advancing trial checks light and pixels.
- A separate ModLoader-only startup loaded a test mod and matched the
  three frozen views. Visibility and region hooks ran. The section renderer
  stayed inactive in that configuration.
- All four dedicated hosts saved at tick one. The original region reader
  opened the same 961 overworld and 610 Nether slots in each Classic
  server run. Babric and StationAPI added 625 slots in DIM1, also matched.
  This checks region compatibility and occupancy. The standalone Forge
  and ModLoader trials used the client. A dedicated legacy Forge server
  and connected remote players were outside this matrix.
- Lazuria matched the original in the live basics client and arrow-explosion
  server comparisons. Both gameplay Lab workloads also completed two
  rounds, each with a clean and a profiled ABBA comparison. All eight
  comparison verdicts passed and both Lab receipts verified.
- Silver completed two list, save and stop cycles per
  arm. The first Mango run matched final deliveries but one hosted downward
  chest transfer first appeared at tick 177 instead of 176. The complete
  rerun matched all deliveries and first ticks. The probe samples the world
  on callbacks, which can skip ticks. The initial difference remains
  unresolved.

The local reports under `build/distributions-493efc4/` include the two Mango
results, the Silver summary, graphical observations and SDK logs. The paired
gameplay Lab used a process-local CPU pressure admission limit of 70 percent
after the default jobs stalled under load. Its times are diagnostic only.
The SDK microbenchmarks varied across repetitions, including a slower
StationAPI visibility median on the second run.

These checks cover specific fixtures. They do not certify every launcher,
third-party mod, remote multiplayer session or graphics driver. A pass on
the mixed Lazuria packs does not certify those packs on another loader.
