# Boron

Boron optimizes the original Beta 1.7.3 client and dedicated server. Use
**one** distribution per process. Each side can run independently.
The game owns world state and block callbacks. No Aero or Worldline
installation is required to play. See the [installation and verification guide](docs/overview.md).

| Runtime | File under `build/dist/` | Installation |
| --- | --- | --- |
| LazuriaLoader | `boron-lazuria.jar` | Put it in `mods/`. This is the same file as `build/boron.jar`. |
| Babric with StationAPI 2.0.0-alpha.6.5 | `boron-stationapi.jar` | Put it in `mods/`. Tested on Java 21. StationAPI retains terrain rendering. |
| Classic Beta class path, including the tested ModLoader and Forge client | `boron-classic.jar` | Open with Java 8. Choose your game and any installed Classic layers. Add the generated client JarMod last, or launch the generated server JAR. The startup agent also remains available. |

Share only the three build artifacts. The Classic installer prepares a private
overlay containing modified classes from the selected installation. Keep the
overlay local and regenerate it whenever the input JARs or Boron change.

See [distributions and verification](docs/distributions.md) for the exact
loader requirements, tested combinations and activation checks.

- A stock Classic or Lazuria dedicated server can [predict three height
  samples](docs/frontier.md) for the next adjacent chunk. Only independent
  noise calculations use workers. An unfinished result never holds up a
  tick. Use `./boron frontier` to check these calls on the original server.
- A provider's private HashMap stays authoritative. A bounded index caches
  non-null hits by integer key on the owning thread. A mutable view or an
  unrecognized bulk change retires the cache permanently for that provider.
- The stock region writer can use a faster zlib stream when the complete
  result fits in one sector. Larger results use the original compressor.
  Saving remains synchronous. The original session checks and chunk sink
  still run on both sides. For a recognized region writer, Boron combines
  the header and data of a single-sector record into one write. See
  [autosave costs](docs/autosave.md) and [session checks and disk writes](docs/session.md).
- On Babric, Boron [compacts four-bit sections and encodes simple
  block states](docs/palettes.md) during StationAPI saves. The original
  codec reads all states and writes states with properties.
- For a recognized incremental save on supported Windows x64 systems,
  Boron can [reuse a session handle](docs/ownership.md) for up to 48
  provider reads plus the preceding world check on [matched saves](docs/tail.md).
  It checks the file identity around every read and leaves
  the game's comparison in place. Full saves keep ordinary file opens.
- On a matching region reader, Boron fetches a [single-sector zlib
  record](docs/sectors.md) in one file read. The [buffered inflater](docs/reads.md)
  batches small NBT reads within each stream. Neither step caches data
  between opens. The game still checks session ownership on every save.
- A known client clipping predicate uses a support vertex for each plane.
  It retains the original strict boundary and uses the original coordinate
  precision. The transform checks the method shape and its field accesses.
- On a stock client with Classic or only LazuriaLoader and Boron, the section builder
  can skip a known cube surrounded on all six sides by opaque neighbors.
  Only the builder's initial lookup changes. The original renderer still
  reads the full world for lighting and for every adjacent block.
- Up to four workers build a compact surface mesh and compute visibility
  through each section. On the tested stock desktop path, Boron submits
  terrain in game order across up to six buffers per batch, with radial
  fog. The game supplies face data and light on the client thread.
  [Deferred lists](docs/distributions.md#terrain-rebuilds) avoid duplicating
  eligible geometry in display lists until the original path needs it.
- On the stock compact path, [distant terrain](docs/streaming.md) summarizes
  surfaces already seen in this world. A server supplies the same chunks
  as before. Local worlds can restore their own visual history. Online
  sessions start empty and discard the map on disconnect.
- The indexed path works on a compatible OpenGL 3.2 context. The compact
  path has additional [driver requirements](docs/renderer.md). A renderer
  supplied by another mod retains control of its custom sections.
- Changes require the reviewed game version and matching runtime shapes.
  Other providers and renderers keep their own behavior. A pack can leave
  the terrain path inactive. Check the log before crediting Boron with a gain.

The renderer reuses up to 8 MiB of detached vertex arrays per scene. This
limit covers spare arrays only. All editions include the Windows session
reader. No separate installation or JVM flag is required.

See [save costs and first visits](docs/saves.md),
[the current measurements and frame analysis](docs/render-tail.md),
[the stream reuse experiments](docs/optimization.md),
[the terrain renderer and frame tests](docs/renderer.md),
[the earlier terrain measurements](docs/terrain.md),
[evidence and limits](docs/evidence.md) and
[performance research](docs/research.md).

## Build

Use Bash on Linux or WSL with JDK 21 in JAVA_HOME. Run setup once against
a built LazuriaLoader checkout. Setup copies build inputs to a new private
BORON_DEPS directory and refuses to replace an installation. Choose a fresh
path to change the loader. No dependency is downloaded during a build.

Building the bundled x64 DLL also requires Clang, LLD with `lld-link`
and MinGW headers. On Ubuntu these are `clang`, `lld` and
`mingw-w64-common`. For a private installation, set `MINGW_HEADERS`
to the directory containing `windows.h`. No Windows SDK or Windows
machine is needed to build. Native execution is tested on Windows.

    export BORON_DEPS="$HOME/.local/share/lazuria/boron-173"
    ./boron setup /absolute/path/to/built-loader
    ./boron build
    ./boron test
    export STATION_API=/path/to/StationAPI-2.0.0-alpha.6.5.jar
    ./boron dist

The private directory contains lazuria-loader-b1.7.3-client-0.1.0.jar,
lazuria-loader-b1.7.3-server-0.1.0.jar, asm-9.10.1.jar,
asm-tree-9.10.1.jar, asm-commons-9.10.1.jar, sponge-mixin-0.17.3+mixin.0.8.7.jar,
lwjgl-2.9.3.jar, hazards.tsv and SHA256SUMS.
Older installations can set BORON_LWJGL to the loader's local copy of
lwjgl-2.9.3.jar. The launcher verifies this compile-time dependency.
For an existing setup, point BORON_PLATFORM_DEPS at the loader's
`local/loader-deps` directory for ASM Commons and Mixin. The StationAPI
adapter compiles against the pinned DataFixerUpper 9.1.20 from STATION_API.
An extracted `datafixerupper-9.1.20.jar` under BORON_PLATFORM_DEPS (default
BORON_DEPS) also works. Boron never packages that dependency. Only Classic
bundles ASM core and tree under a private package and includes the license.

## Prepare a new world offline

Use this only for an unmodded overworld. The local Beta server generates
terrain before the first visit. Pick a new output directory under an
existing parent. The command refuses existing destinations. It never
loads the player's installation or adds a background generator to the mod.

    SERVER_JAR=/private/server.jar ./boron prepare /tmp/new-world 777777 10

The arguments are the output directory, numeric seed and radius in chunks
(0 to 14). The default center is the spawn chunk. Append two signed chunk
coordinates to select another center. The game also generates a one-chunk
border and may load chunks while choosing spawn. The tool verifies the
saved square before moving the new world into place. Generation order can
change features. See [scope and readback](docs/saves.md) before using it.

To cover a planned journey, specify a displacement in **blocks** instead.
This example goes 80 blocks south from the spawn selected by the server.

    SERVER_JAR=/private/server.jar ./boron prepare /tmp/new-route 777777 route 0 80

Append a start X and Z in blocks to plan around another location. The
tool prints the endpoints and the chunk bounds it verified. See the
[route measurements and first-open limitations](docs/saves.md#route-coverage)
before using a server-generated world in singleplayer.

See the [terrain experiment](docs/lod.md) for CPU reductions and the
original desktop comparison. The [live path](docs/streaming.md) has
separate tests for travel, replay at 128 and 256 chunks and disconnect.

## Verify

Install Worldline 3's native SDK with experiment and experiment.sh, its
private offline runtime and the Playtest runner. Set WORLDLINE to the
Worldline 3 checkout for live paired tests. GAME_JDK selects a Java 8
installation. Both the visibility and terrain oracles use a private
original client JAR.
Reports, raw rows and activation records stay under build.

    ./boron check
    ./boron verify-dist
    ./boron playtest
    ./boron chamber chunks
    WL_REFERENCE_JAR=/private/client.jar SERVER_JAR=/private/server.jar ./boron chamber saves
    WL_REFERENCE_JAR=/private/client.jar ./boron chamber visibility
    WL_REFERENCE_JAR=/private/client.jar ./boron chamber terrain
    ./boron chamber lod 173
    ./boron bench lod 173
    ./boron chamber horizon
    ./boron bench chunks
    ./boron bench linear
    ./boron bench saves
    ./boron bench writes
    ./boron bench reads
    ./boron bench sectors
    WL_REFERENCE_JAR=/private/client.jar ./boron bench visibility
    WL_PROFILER=/private/meter.so ./boron profile chunks
    ./boron compare client basics
    ./boron compare server arrow-explosion
    ./boron lab client basics 2
    ./boron lab server arrow-explosion 2

Compare runs the original game against the loader with Boron. Lab isolates
the mod by running the loader in both arms. The log line BORON_READY
confirms registration. BORON_CHUNKS, BORON_REGION, BORON_REGION_IO,
BORON_REGION_READ, BORON_SECTOR, BORON_SESSION, BORON_SESSION_BATCH,
BORON_SESSION_WORLD, BORON_VISIBILITY and BORON_TERRAIN identify applied
transformations in the game log. The terrain Chamber
also exercises the adapter offline. Only a graphical client can measure
section rebuilds and completed frames. See the [graphical test protocol](docs/renderer.md#replay).

## Mod packs

The pack commands use the LazuriaLoader adapter. These earlier graphical
results cover the reviewed loader and disposable copies of each pack.
Standalone results are tracked [separately](docs/distributions.md).

| Installation | Verified behavior |
| --- | --- |
| Mango and Silver with ModLoader Beta 1.7.3 and Forge 1.0.6 | Mixed terrain rendering and seven images per pack matched their controls. |
| Mango plus StationAPI 2.0.0-alpha.6.5 on Java 21 | The three APIs initialized together. Region and visibility patches applied. The pack owned terrain rendering. All seven images matched. |

See the [mixed client test](docs/renderer.md#stationapi-with-classic-mods).
These checks do not cover every mod, multiplayer with StationAPI or a
performance gain from that combination.

Use the prepared pack inputs listed in Worldline's Mango guide. Set
LAZURIA to a stable built loader tree, MANGO_LIBS to its launcher library
cache, and MANGO_GAME to a prepared Volume 3 .minecraft directory.
SILVER_GAME points at the reviewed mixed installation with the 1.2.5
BuildCraft selection. SILVER_CLIENT points to the original 1.2.5 client JAR.
Never check in pack contents or launch against a player's world.

    ./boron mango
    ./boron silver

Both tests copy only fresh launch inputs to temporary directories. The
Mango driver needs the named game and mappings produced by the loader build.
It compares a control and a candidate with two solo and two hosted runs each.
If Worldline completes an arm with an unresolved verdict, Boron still
collects the other arm for diagnosis. A change in the first observed
arrival tick also returns unresolved, even when delivery agrees at 240
ticks. Inspect the per-arm .first and .delivery files alongside the logs.
Worldline now observes the host every game tick. It writes the paired
report to `matrix.json` and checks that the only additional input is
the candidate JAR. To recheck both arms without launching the game,
run `./wl routes mango --matrix /absolute/path/to/mango-report` from
the Worldline checkout. Keep the raw observations and both manifests.
The Silver host checks the specific ModLoader provider, the loaded mod list
and the list/save/stop lifecycle in ABBA order. These jobs use the loopback
ports 28973 and 28974 and must run once per pack at a time.

On 2026-12-29 the prepared Mango Volume 3 and mixed Silver fixtures
passed on Java 8 with LazuriaLoader `920cb8f2` and `f4df56f1` and the Worldline
route runner from `5e50607`. Both runners request the raw host console
so the automated checks can read the original mod messages. Normal
interactive startup is unchanged. Mango matched all 12 outcomes and
first observed ticks in each of four paired runs per revision. Silver
matched both controls in four host starts per revision. These results apply to the prepared
inputs. No guest joined the pack hosts.

A separate run combined the `f4df56f1` loader with Aero's disposable
pack consumer (`9c6797a`), Boron (`f8f5007`) and the Worldline host
tick probe (`e4c6034`). The only difference between the paired manifests
was Boron. Every Mango process verified 32 animated poses in five CPU
batches. The four paired runs matched on all 48 outcomes and observed
arrival times. In each run the six chest inputs stored their items.
Only the top face delivered to the unpowered macerator's input slot.
The bottom face reached another slot and the four horizontal routes
ejected the item, consistently with the reference. These runs cover
BuildCraft pipes, without Logistics Pipes or a connected guest.

With the same Aero consumer, all four Silver hosts completed the
list, save and stop sequence. Each logged the Aero witness once and
reported zero conservation violations. No items were routed in this
fixture. It checks startup and shutdown only.

## Connected inventory transfers

Use the pack inputs above, a JDK 21 build toolchain, `GAME_JDK` for
Java 8 and `WORLDLINE` pointing at a checkout with the `peer` judge.
Run one pack at a time. The runner creates disposable game homes and
uses loopback ports 28979 for Mango and 28980 for Silver.

    ./boron remote mango
    ./boron remote silver
    ./boron remote logistics

The runner prints a private directory under `build/`. Retain it to
recheck both ends with `./wl peer /private/remote-run` in Worldline.
Each arm starts a host and one connected guest in separate JVMs. The
host acknowledges each committed menu transfer by changing a block.
Only the temporary worlds use the fixture's spawn and login settings.

Mango feeds a chest with one iron ore through two BuildCraft 2.1.1
pipes. A second pair sends one ore into the top of an unpowered IC2
macerator. The host checks slot zero, the other slots and both pipes
while the guest is present. Silver uses a direct chest deposit in the
mixed 1.2.5 pack. One guest must take the chest ore and put it back
with an empty cursor after each move.

The logistics profile runs a separate Silver session. It issues orders
through Logistics Pipes 0.2.5B with a connected guest, inspects the two
branches and verifies delivery to the macerator and guest chest. See
[the routed inventory study](docs/expedition.md#routed-inventories).
It leaves GUI ordering, powered processing, concurrent writers and
public-network latency outside the measurement.

## Dedicated multiplayer travel

    ./boron expedition

Use the same build and game inputs as `./boron frontier`, plus a
`WORLDLINE` checkout with the expedition judge. Allow loopback port
29821. The default runs two and four scripted clients in separate
pairs of original and Classic servers. Use `./boron expedition 8` for
eight routes and `./boron expedition 50` to compare fifty clients
travelling together and separately. Both larger runs use a maximum
heap of 6 GiB. Use `./boron expedition gc` for a four-client Classic
comparison with Flight Recorder. Keep the output under `build/`
to recheck it with `./wl expedition /private/run`. See the
[workload, results and limitations](docs/expedition.md).

The [StationAPI travel study](docs/stalls.md#stationapi-travel-with-aero-december-29)
covers a separate graphical client.
