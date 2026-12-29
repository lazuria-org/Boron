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
| boron-stationapi.jar | One copy in Babric's mods directory with StationAPI 2.0.0-alpha.6.5 | Region writer, section serialization, compatible providers and client visibility. StationAPI owns terrain |
| boron-classic.jar | Java 8 installer for a private JarMod, or a startup agent | Region writer and compatible providers, visibility, stock terrain and the reviewed Forge 1.0.6 section builder |

`build/boron.jar` remains a byte-identical alias of the Lazuria edition.
Avoid a second copy under another name. The StationAPI mod uses the Babric
intermediary namespace. Its metadata requires Java 17 or later. The actual
standalone trial used Java 21 and Fabric Loader 0.19.3. Lazuria and Classic
were tested with Java 8.

### Classic without a JVM argument

1. Open `boron-classic.jar` with Java 8. If the desktop opens an archive
   viewer, use `java -jar boron-classic.jar`.
2. Check **JAR**. The installer looks for a Beta 1.7.3 client in
   `versions/b1.7.3/b1.7.3.jar`, then `bin/minecraft.jar`. It checks
   the version inside the archive. The base directory is
   `%APPDATA%\.minecraft` on Windows, `~/Library/Application Support/minecraft`
   on macOS and `~/.minecraft` on Linux. Use **Browse** or paste a path
   for a different client, a custom installation or a dedicated server.
   For a client with separate ModLoader, ModLoaderMP
   or Forge archives, expand **Compatibility**. Each loader's **Browse**
   button accepts one or more files. The installer identifies the contents
   and fills the matching rows. **Remove** clears one row. Collapsing the
   section keeps your selections active and lists them in the header.
   Skip this section for a stock game or layers already merged into the JAR.
3. Choose **Create JAR** and a new file name such as `boron-local.jar`.
   In a launcher that supports JarMods, install the result **last**, after
   the selected layers. In [Prism Launcher](https://prismlauncher.org/wiki/help-pages/instance-version/),
   open **Edit Instance → Version → Add to Minecraft.jar**. Verify the order.
   Keep the installer and the local overlay out of `mods/`.
4. To remove it, remove only the generated JarMod from the instance.
   Regenerate after changing the input stack or updating Boron. An overlay
   built against the wrong stack can override another mod's changes.

For a dedicated server, select only the original server JAR. Place the
output next to the input and run `java -jar boron-local.jar nogui` in
the normal server directory. The output uses a manifest link to the
original file. Keep the input at that location. Revert by launching
the original again.

The same preparation is available from a terminal. Pick the command
matching your installation and a fresh output path.

    java -jar boron-classic.jar prepare boron-local.jar client.jar
    java -jar boron-classic.jar prepare boron-local.jar client.jar ml.jar mp.jar forge.jar
    java -jar boron-classic.jar prepare boron-local.jar server.jar

The installer reads the effective class bytes without starting the game.
It refuses an existing destination, missing required inputs, duplicate
layers and a nested Boron installation. It checks the version marker
and targeted method shapes. It cannot certify unrelated mods. The
generated file includes patched game classes and can include patched
mod classes. Keep it private. Distribute only Boron's build artifacts.

### Classic startup agent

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

For a JarMod, review the preparation output and the class list in
`META-INF/boron.local`. Check the actual class origins at launch.
The offline installer and the agent use the same transformations.
For live adapters, `BORON_READY` identifies registration. Require `BORON_REGION`,
`BORON_CHUNKS`, `BORON_VISIBILITY`, `BORON_TERRAIN` or
`BORON_RENDER SECTION` for each optimization being claimed. Only a
graphical run can show actual submission. The classic Forge test sees
the original block submissions and skips the buried-cube optimization.
The tested ModLoader replacement provider stays untouched. The presence
of a stream or group hook alone cannot establish accelerated terrain.
Never install two Boron distributions together.

For region I/O, check `BORON_REGION_IO` for grouped writes,
`BORON_REGION_READ` for buffered inflation and `BORON_SECTOR` for the
[single-sector file reader](sectors.md). Require the actual class name
in the game log or in the local JarMod preparation log with the class
origin checked at launch. These markers identify the installed code.
The per-record decisions depend on the input file and slot.

For the [Windows session reader](ownership.md), look for
`BORON_SESSION` on the storage class and `BORON_SESSION_BATCH` on the
provider. The additional `BORON_SESSION_WORLD` marker identifies the
[outer save](tail.md) on compatible classes. Require
`BORON_SESSION_READ win64` in the running game before
crediting a native read. A private Classic overlay installed with
ModLoader skips the stock provider and session patches.

On Babric, check for `BORON_PALETTE` on PackedIntegerArray and
`BORON_STATE_WRITER` on BlockState. These identify installation of the
two [section serialization paths](palettes.md). Each has narrower
per-section or per-state conditions.

### Stock scene lifecycle

On the stock compact path the [distant surface](streaming.md) shares
the terrain renderer. Look for `BORON_SCENE CLIENT net/minecraft/client/Minecraft`
when transforming a stock client, plus the four terrain markers.
For a local JarMod check the installer output as well. The extra class
clears the scene even when a disconnect skips the usual renderer reload.
The ModLoader and Forge overlays exclude this class. The Babric artifact
excludes the distant renderer entirely.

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

The script first compares the patched array with StationAPI's own compact
method. The Babric candidate also runs a test-only audit at shutdown.
It compares the bytes and lifecycle of registered states and checks that
the original codec reads each tag back to the same state. The audit lives
outside the distributed JAR.

The script prepares a 961-chunk overworld once with the original server,
copies it to five disposable game directories and starts one host at a time.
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
    java src/playtest/platforms/Desktop.java --local
    java src/playtest/platforms/Desktop.java --stream
    java src/playtest/platforms/Desktop.java --rebuild /private/previous/boron-classic.jar

The separate `--stream` run exercises stock Classic with the agent
and a newly prepared local overlay. It requires a live distant pass.
The full and local suites check close and composite images in the same
process. See [streaming evidence](streaming.md) for input and scene limits.

The default suite uses the agent and Babric. The local suite generates an
overlay per Classic candidate, requires class origins from that file and
rejects agent registration. The rebuild comparison uses two stock
agent builds with the same scene and driver.

Each process gets a separate temporary game directory. The driver copies
the same starter for both arms. The output directory printed on startup
holds the logs, disposable saves and raw captures. The Classic graphical
fixture uses Java 8. The Forge pair loads a real ModLoader test mod that
checks the Forge version. A second test mod loads on plain ModLoader
without Forge or ModLoaderMP. The Babric pair boots Knot directly with
StationAPI. All three fixtures run independently of Lazuria.

### Automatic client selection

The Classic installer was exercised with disposable game directories on
Windows 11 and Linux with Java 8. Both filled the editable field from the
versioned and legacy paths and left it empty for a missing installation.
The Linux fixture also rejected a server renamed to the expected client
filename. Creating a stock overlay from the detected client left the
original untouched and produced the same class bytes as manual selection.
The macOS directory convention has a path test only.

## Private installation and renderer validation

Local tests on December 27, 2026 used Boron through 9d287ad and the
following artifacts. The earlier matrix below has its own build identities.

| Distribution | SHA-256 |
| --- | --- |
| Classic | `317933a4fa68b3ed642a971450d141eb7b05f6d807da090e00fb7f131f4f261e` |
| Lazuria | `fac3f4319923e5af6c94a4807d4798c34789135b0b71b2fb4764f6084726d988` |
| StationAPI | `1a3361232f75d15ce8691fc47befe62769e1bf7c76b73d2b6d1f3cb660cbdbdb` |

- The Java 8 Swing wizard created a stock overlay in a virtual desktop.
  The terminal fixture checked refusal of duplicate and incomplete layers,
  nested overlays and existing outputs. It checked unchanged input hashes.
- The Windows trial used equivalent JarMod class path ordering. It did
  not automate a launcher installation. The stock overlay matched all
  35 visible checkpoints and 1,200 seeded cameras. The field comparison
  passed. The ModLoader and Forge tests matched all three images and
  light levels 0, 15, 0. The frozen pairs matched all 784 uncompressed
  records each. The ModLoader-only terrain path stayed inactive.
- The original reader reopened all 961 overworld and 622 Nether chunks
  on the control, agent and local Classic servers. The Babric pair also
  matched 625 DIM1 chunks. The Classic server actually loaded jx and he
  from the overlay. The no-player scenario did not load jb. We confirmed
  its transformation by bytecode inspection only. An initial test
  incorrectly expected a live jb load. We rechecked the logs and worlds
  from the same five launches after separating the two checks.
- Three SDK checks, eight Chamber runs and six Lab runs completed on the
  packaged artifacts. The local preparation path has separate activation
  checks because the SDK alone cannot establish which classes a launcher
  loaded. The saves Chamber passed. The live Worldline comparisons
  matched one client scenario (basics) and one dedicated server scenario
  (arrow-explosion). The local logs are under `build/validation-9d287ad/`.
  Mango and Silver results below refer to the earlier build.

## Terrain rebuilds

On the stock compact path, Boron still takes visibility, texture and light
from game callbacks. It defers recording a second copy of eligible triangles
in a display list once the group hook has been observed. Until publication,
the client can restore the list from the immutable input while a worker
writes its own output. After upload, a separate staging buffer allows
restoration from the compact mesh without reading the live terrain buffer
directly. Direct readback dropped one test to 142 FPS and was discarded.
The original order, colors, UVs and per-section transforms are preserved.
A forced restore can still require synchronous GPU work. No such readback
is needed on the normal compact path. The spare array budget remains
8 MiB. Workers do not access OpenGL or world objects. Indexed and
third-party renderers do not use deferred lists.

The stock Java 8 trial used seed 777777, 960×540, an RTX 4060 and a frozen
world. `--rebuild` runs the previous agent, the current agent twice and
the previous agent again in fresh JVMs. Each arm discards a warm-up and
measures five full reloads, including worker drain and GPU completion.
Every measured reload must submit 5,408 sections and upload 3,742 layers.
One preliminary run fell back for 81 sections. Another run exposed an
extra control frame while draining the queue. Those timings are excluded.
The driver now compares six exact RGBA images per process after equal
numbers of frames, independently of the timed drain.

| Median of ten reloads | Previous Classic | Current Classic |
| --- | ---: | ---: |
| Time | 3,267.86 ms | 1,982.05 ms |
| New vertex array capacity | 265,290,688 bytes | 57,313,920 bytes |

Time fell by 39.3% and new array capacity by 78.4%. These counters cover
the captured streams and compact output scratch. They exclude the rest
of the Java heap, driver allocations and GPU storage.

A separate 1,600-pair draw comparison on each final build produced
243 to 455 FPS on Classic and 244 to 381 FPS on Lazuria. Each trial
alternated the original lists and accelerated submission in one JVM.
The median accelerated frame took 1.97 and 2.01 ms respectively. Both
matched the prior build at all 35 checkpoints and passed their own
1,200-camera sweeps. Background work varied across processes. A fixed
loader cost cannot be inferred from these averages. The independent
reload comparison measures a different workload from steady-state FPS.

## Earlier distribution matrix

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

The local reports under `build/distributions-339ad7a/` include the two Mango
results, the Silver summary, graphical observations and SDK logs. The paired
gameplay Lab used a process-local CPU pressure admission limit of 70 percent
after the default jobs stalled under load. Its times are diagnostic only.
The SDK microbenchmarks varied across repetitions, including a slower
StationAPI visibility median on the second run.

These checks cover specific fixtures. They do not certify every launcher,
third-party mod, remote multiplayer session or graphics driver. A pass on
the mixed Lazuria packs does not certify those packs on another loader.
