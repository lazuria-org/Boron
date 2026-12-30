---
publish: true
title: Boron on Beta 1.7.3
description: Install one Boron distribution and verify it on Beta 1.7.3.
status: stable
since: 2026-12-27
---

# Boron on Beta 1.7.3

Use one Boron distribution per JVM. Clients and dedicated servers can
install it independently. None requires Aero. Keep the original game and
installed mods in charge of world state and block callbacks.

| Installation | Distribution in Boron's `build/dist/` | How to load it |
| --- | --- | --- |
| LazuriaLoader, including mixed packs | `boron-lazuria.jar` | Put one copy in `mods/`. Remove any previous `boron.jar` from that installation first. |
| Babric with StationAPI 2.0.0-alpha.6.5 | `boron-stationapi.jar` | Put it in `mods/`. The tested pair uses Fabric Loader 0.19.3 and Java 21. |
| Original Beta JVM class path, including a ModLoader and Forge client | `boron-classic.jar` | Open the Java 8 installer and generate a private JarMod. |

For Classic, open `boron-classic.jar` and check the **JAR** field. The
installer looks for a Beta 1.7.3 client in the standard game directory,
trying the versioned JAR before the legacy `bin/minecraft.jar`. Use
**Browse** for a custom location. Only clients with separate loader archives need
**Compatibility**. Expand it and select the files together or separately.
Check the ModLoader, ModLoaderMP and Forge rows. Collapsing the section
keeps the selected files active.
Choose **Create JAR** and save a new `boron-local.jar`. Add it as the last
JarMod in your launcher. Keep both files outside `mods/`.

On a dedicated server, select the original server JAR and run the
generated JAR alongside it. Only the installer is distributable. The
generated file contains patched classes from the selected installation.
Rebuild it after changing inputs or upgrading Boron.

The terminal equivalent for an unmodified client or server is

    java -jar boron-classic.jar prepare boron-local.jar game.jar

For the existing Classic startup agent, skip the installation step and
add one of these JVM arguments before the main class or `-jar`.
Quote the whole argument for a path containing spaces.

    -javaagent:/absolute/path/boron-classic.jar=client
    -javaagent:/absolute/path/boron-classic.jar=server

The Classic agent requires the game on the system class path with its original
names. A launcher that creates a child loader for the game is outside this
scope. The standalone Babric installation keeps StationAPI's renderer.
Check for `BORON_READY classic` or `BORON_READY stationapi` and the
individual transform messages before crediting an optimization. For a
local JarMod, the installer records the transformed classes. Use the
desktop fixture with `--local` to check which classes loaded from it.

On StationAPI, `BORON_PALETTE` and `BORON_STATE_WRITER` identify the
section compactor and saved-state encoder. The first reuses indices
already assigned in a four-bit section. The second handles simple default
states from the game registry. StationAPI retains its decoder, custom
state handling, save schedule and terrain renderer.

The standalone Forge client test uses ModLoader Beta 1.7.3, ModLoaderMP,
Forge 1.0.6 and a test mod. The mixed pack tests use LazuriaLoader.
In the Windows Mango client with ModLoader
Beta 1.7.3, Forge 1.0.6 and StationAPI 2.0.0-alpha.6.5, the pack kept its
terrain renderer. Boron's region and visibility transforms applied. The
seven verification images matched the control. This result is specific
to the tested client and says nothing about a StationAPI multiplayer host.

## Development

Build with JDK 21, Clang, LLD and MinGW headers (`mingw-w64-common`
on Ubuntu). Shared Java code, Lazuria and Classic target Java 8.
The StationAPI adapter targets Java 17. Supply a private BORON_DEPS directory with
the client and server loader JARs, ASM core, tree and commons, Mixin, LWJGL 2.9.3 and the reviewed loader
hazard list. For `dist` and `verify-dist`, supply DataFixerUpper 9.1.20 in BORON_DEPS
or set STATION_API to the local StationAPI 2.0.0-alpha.6.5 JAR.
The repository README lists exact filenames. Use an installed
[Worldline kit](https://github.com/lazuria-org/Worldline/blob/main/docs/overview.md) and the Playtest distribution for
the verification commands.

    ./boron dist
    ./boron verify-dist
    ./boron check
    ./boron chamber chunks
    ./boron chamber saves
    ./boron chamber visibility
    ./boron chamber terrain
    ./boron bench chunks
    ./boron bench linear
    ./boron bench saves
    ./boron bench writes
    ./boron bench reads
    ./boron bench sectors
    ./boron bench visibility

The distribution check uses the Worldline SDK on each built JAR. It runs
the visibility, chunk, compression and file write checks for all editions.
It checks terrain on Classic and Lazuria. Use the client and server fixtures in Boron's
`docs/distributions.md` to verify each independent boot. The pack, live
comparison and gameplay Lab commands below exercise the Lazuria edition.

Visibility and terrain use the local original client JAR as an oracle.
Set WL_REFERENCE_JAR to that private file. The terrain Chamber checks the
section builder against a modified method and asks the game which cube
faces should be visible. It exercises the adapter in isolation. Measure
section rebuilds and frame times separately in a graphical client.

The saves Chamber uses both original JARs. Set WL_REFERENCE_JAR for the
client, SERVER_JAR for the Beta 1.7.3 server and GAME_JDK for Java 8. It
rewrites disposable region slots, reopens them with the stock reader and
checks the sector layout. It also tests offline generation and refusal to
overwrite a world. The session tests exercise changed, replaced, missing and
truncated locks in disposable worlds. The installed mod changes compression
and groups writes for a recognized region writer. It keeps the original
save interval, ownership checks and synchronous writes.

All three distributions bundle a Windows x64 session reader. On a
matching incremental save it can reuse one handle for up to 48 provider
reads. When a silent world save calls the expected provider, the same
handle can also cover the first check before that batch.
It checks the current file identity before and after reading the owner.
Any failed check returns to the ordinary game reader. Full saves and
unsupported systems also keep ordinary opens. Look for `BORON_SESSION`
and `BORON_SESSION_BATCH` on the storage and provider classes. The
additional `BORON_SESSION_WORLD` marker identifies the outer hook. Require
`BORON_SESSION_READ win64` for evidence of an actual native read.
See Boron's docs/ownership.md for the tests and limitations.

The same Chamber reads the original and rewritten slots through both
readers. It checks truncated streams, invalid checksums and independent
opens. On a matching region reader the game logs `BORON_REGION_READ`
followed by the actual class name. The patch batches small zlib reads
inside a single slot. Gzip and custom storage providers keep their own
readers. The mod does not preload a world or keep chunks across opens.

The additional `BORON_SECTOR` marker identifies a matching file reader.
It can fetch the length, tag and payload of a single-sector zlib record
in one read. It restores the file position and keeps the original path
for larger records. The marker proves installation. Count actual file
calls to measure how many records used it.

Use `./boron bench saves` to compare compression of 24 synthetic chunk
payloads per batch. The Lab checks decompressed contents after timing.
Use `./boron bench writes` for 24 existing slots in a temporary file.
This second workload verifies the complete file after each batch. It
measures writes through the OS file cache and excludes compression and
durability barriers. Measure full stalls in the game, where the route
also includes session checks and serialization.

Use `./boron bench reads` to compare decoding eight synthetic slots with
arrays of packed numbers and bulk bytes. The Lab checks every decoded
value after each batch. Disk access, NBT object construction and the
first tick of gameplay are outside this timer.

Use `./boron bench sectors` for 167 shuffled one-sector records in a
temporary region file. This timer includes seeks, reads and opening
the streams. The Lab inflates and verifies every byte after timing.
See Boron's docs/sectors.md for the separate in-game measurements and
the remaining session delays.

The linear workload exercises a different key distribution from the
spatial workload. Both matter.

## Prepare a new unmodded overworld

From the Boron checkout on Linux or WSL, supply the original server JAR.
The tool checks the archive, then runs the game's generator offline.

    SERVER_JAR=/private/server.jar ./boron prepare /tmp/new-world 777777 10

Use an unused directory name under an existing parent. The last two values
are the numeric seed and radius in chunks (0 through 14). The center
defaults to the spawn chunk. Append two chunk coordinates to select a
different center. The game populates the requested square with the help of
an extra ring. The tool rereads the square and its ring before moving the
result into place. On failure the staging directory can remain beside the
intended output.

For a trip, use a signed displacement in **blocks** from the actual
spawn. This example prepares 80 blocks of travel toward positive Z.

    SERVER_JAR=/private/server.jar ./boron prepare /tmp/new-route 777777 route 0 80

Append a start X and Z in blocks to use a fixed origin. This changes
the area, leaving the player spawn alone. The tool includes ten
chunks on each side of the path for the observed client and one
outer ring for population. The maximum including borders is 4,096
chunks. When the rectangle around the endpoints exceeds that budget,
the tool tries a narrower corridor along the straight line between
them. For example, `route 672 672 0 0` prepares a diagonal trip.
If the output says `shape=corridor`, the printed bounds include
unprepared corners. Follow the line. An oversized corridor is refused.
The measured route avoided generation during movement. Initial reads,
autosaves and travel beyond the prepared area can still stall.

For singleplayer with StationAPI, first open and save the new vanilla
world in the original client. Test the conversion on a copy. Direct
conversion of a fresh server world logged an entity read exception
on StationAPI 2.0.0-alpha.6.5 with and without Boron. The original
client step avoided it in the tested world.

Use this only for a new world with vanilla generation. The command does
not load packs, expand existing saves or prepare the Nether. Spawn and
decoration can vary with generation order. The installed mod does not
run this command.

## Compare a release

Set WORLDLINE to the verified Worldline 3 checkout. Use the same loader
build and mod bytes for the whole run.

    ./boron compare client basics
    ./boron compare server arrow-explosion
    ./boron lab client basics 2
    ./boron lab server arrow-explosion 2

Compare checks the original game against the loader with Boron. Lab uses
the loader alone as the control to isolate Boron's contribution. Inspect the
game logs. BORON_READY only witnesses registration. BORON_CHUNKS,
BORON_REGION, BORON_REGION_IO, BORON_REGION_READ, BORON_SECTOR,
BORON_VISIBILITY and BORON_TERRAIN identify transformations that took
effect. Never count a skipped optimization as a speedup.

On Lazuria, the terrain optimization skips work for buried full cubes in the stock
client section builder. It requires the reviewed method and exactly the
LazuriaLoader and Boron archives. A third archive leaves that path
unchanged so a mod can supply its own rendering behavior. The provider
and clipping checks remain independent. The server does not build meshes.

## Graphical verification

For the combined Mango and StationAPI client use the separate compatibility
check below. Keep the four converted region files in each disposable
trial. All 784 decompressed chunks must match even when the compressed
bytes differ. The regular pack check still requires active terrain draws.

    java src/playtest/graphics/Frames.java --station build/boron.jar \
      "$STATION_TRIAL" "$STATION_CONTROL"

The graphical path requires a compatible OpenGL 3.2 context. The game
still produces faces, light and block callbacks. On the stock compact
path, the renderer delays copying a section's triangles into an original
display list until needed. Other paths retain the original lists.
Workers generate a mesh from detached streams and compute which section
faces connect. Only the render thread calls OpenGL. After an upload it
can keep up to 8 MiB of spare vertex arrays per scene. In the statistics,
streamRaw counts input bytes, streamNew counts new array capacity and
streamReuse counts reused capacity. Both capacity counters include worker
output scratch. The scratch counter records the requested output bytes.
These counters exclude other heap use.
Stock desktop runs must show actual reuse, fewer newly allocated array
bytes than input bytes and no queued jobs on reset. Pack checks allow a
foreign renderer to handle submission.

On the stock client, ordered multi-draw additionally requires OpenGL
4.0, shader draw parameters, NV fog distance, sufficient texture buffer
capacity and compatible fixed-function state. A worker records ordinary
cube surfaces as origins and corner orders. Other geometry retains exact
positions. The shader reconstructs the corners, section transforms and
fog. A client without the compact path can use indexed drawing. Unknown
sections keep the game's own lists.

Check BORON_RENDER for the four hooks. Inspect BORON_DRAW for uploaded,
drawn, culled and original counts. The multi and batched counters give
the number of calls and the number of layers they submitted. A compact
run can cover up to six buffers in original draw order. The mixed counter
counts runs that used more than one buffer. The faces
counter tracks encoded unit faces. The reserved counter measures the
active mesh bytes, including alignment and extra positions. An installation
using InfSprites can keep its own terrain submission even with all four
hooks installed.
The headless commands above cannot measure frame time.

Run these checks from the Boron checkout on existing private desktop
trials. The replay protocol and driver build are in Boron's docs/renderer.md.

    java src/playtest/graphics/Frames.java build/boron.jar "$STOCK_TRIAL"
    java src/playtest/graphics/Frames.java build/boron.jar "$PACK_TRIAL" "$PACK_CONTROL"
    java src/playtest/graphics/Frames.java --travel build/boron.jar \
      "$CONTROL1" "$CANDIDATE1" "$CONTROL2" "$CANDIDATE2"

The first check compares 24 views and 11 stops along a 40-block trip
against bracketing controls. It requires a positive median timing gain,
actual cross-section batches, mesh reuse and a stable 1,200-pose sweep at
seed 1703. It checks a run across multiple buffers, the six texture buffer
bindings on return and the active atlas unit. Use a compatible accelerated desktop for this check. The second
compares five adjacent-section states with both machine and pipe mods and two game
frames. Use disposable copies of the same save, pack and loader.

The travel check needs two 1920 by 1080 clients and a private copy of the
same pregenerated world for each. Use the loader alone in A and the loader
with Boron in B. Both clients warm up on the actual route. The fixture
removes roaming animals from both copies before motion so independent AI
choices cannot move pixels. The verifier compares all 14 frames, including
five during motion, all eight rebuild counts and the Java mod archives.
It requires faster total time over four measured trips in each order.
Supply both orders together, abbabaab first and baababba second. The two
controls must agree on every pixel.
The benchmark pauses game ticks and measures rendering through a saved
world. Network play, terrain generation and input latency need separate
evidence.

## Active travel and field checks

For an advancing world, use the same pair setup and both orders with
`-Dscene.live=true` on the graphical driver. Supply the loader control
and Boron run for abbabaab first, then both for baababba.

    java src/playtest/graphics/Frames.java --live build/boron.jar \
      "$CONTROL1" "$CANDIDATE1" "$CONTROL2" "$CANDIDATE2"

Each trip includes 360 frames, 60 game ticks and outstanding rebuilds.
After the five startup comparisons, independently ticking clients may
diverge. The driver freezes each final world to compare list submission,
Boron and list submission again. The verifier checks images, clock,
queue and timing consistency. Each FRAME row records the slot, frame,
trip start in JVM uptime milliseconds, setup including any tick, drawing,
wait for completion and the rebuild count. The three intervals use
nanoseconds. The verifier reconstructs motion time, maximum duration,
p99 and rebuild totals from all 360 rows. The wait includes driver costs.
Read the time delta separately. This
workload cannot establish a gameplay frame rate or a latency guarantee.

For a diagnostic comparison between two Boron builds, put
`--against "$PREVIOUS_JAR"` before `--travel` or `--live`. Supply the
current JAR and the same four directories in the same order. A now needs
the previous JAR and B needs the current JAR. The checker requires
distinct builds and verifies both against the installed bytes. It reports
timing differences without approving a release. Use the same current test
driver for both arms. Drivers from before the frame pool reset correction
can retain temporary objects across frames.

Use `-Dscene.field=true -Dscene.view=2` on a fresh disposable stock
world to exercise light across a section edge, hidden entities and
animation after a wall opens. Repeat with the same inputs and Boron.
The driver edits each copy. Require FIELD complete and a clean exit.

    java src/playtest/graphics/Frames.java --field build/boron.jar \
      "$FIELD_CONTROL" "$FIELD_CANDIDATE"

Three views must agree across clients. All five states, including two
after texture ticks, must also agree with the same frozen world's original
submission on either side of the test image. The field driver also checks
30 combinations of viewpoint and wall openings with 64 animals. It requires
both partial and visible groups. This visibility experiment stays in the
test world. The game needs no new settings.
Boron documents the private region, packet, explosion and visibility
workloads in docs/optimization.md. Its src/playtest/performance/run.sh
script is only for offline tests. The saves workload checks recovery
on throwaway region copies with test markers and a separate writer JVM.
Run `bash src/playtest/performance/run.sh reads "$PRIVATE_DIRECTORY"`
on an existing private directory to compare fresh session-file reads.
The harness creates and replaces a temporary file and checks missing
and truncated input. No player lock file is read or modified. The final
`SESSION` rows separate opening, reading and closing the file over 49
checks. `SESSION_NS` reports the median, p99 and maximum for 101 batches.
See Boron's docs/session.md for the timing protocol.
Never point graphical tests at a player's game directory.

## Offline distant terrain study

Run these from the Boron checkout with Clang 18, LLVM 18 development
tools and LLD on Linux x64. Set `CAPSULE_C` to a checkout with the task
inspector or place it at `../capsule-c`. The default fixture uses the
private Worldline Beta server JAR, JDK 21 and the Java 8 game runtime.

    ./boron chamber lod 173
    ./boron chamber lod -173
    ./boron bench lod 173

The Chamber checks four levels of surface reduction against saved
columns and verifies the coverage of mesh strips across chunk seams.
The benchmark compares in-memory CPU batches with independent answers.
Both create disposable saves and discard them at exit. These commands
do not change the installed renderer or increase draw distance. See
Boron's docs/lod.md for the scope and evidence.

### Distant terrain in the game

On a stock Classic client or a stock Lazuria client with Boron alone,
the compact desktop renderer can keep a low-detail view of places you
have already seen. Look back after travelling. Only columns that have
left the close renderer can enter this view. The outer limit is 256
chunks along each axis. On a fresh connection you see ordinary terrain.
Unvisited areas stay empty. Neither the server view distance nor the
number of simulated chunks changes.

The view uses the last observed heights, atlas tiles and lighting.
Distant water, foliage and shadows can look different. A changed column
updates when the client sees it again. A local world saves this view in
its own `data/boron-horizon-<dimension>.bin` file. Reopening the world
can restore it. If the landscape changed while Boron was absent, close
the game and remove that file to forget the old view. The world remains
playable without it. Multiplayer history stays in memory and disappears
on disconnect. No extra mod or command-line option is required.

The pass requires the stock compact path and a texture buffer of at
least 4,605,250 entries. StationAPI and modded terrain keep their own
renderers. For a stock Classic installation, regenerate an older local
JarMod with the current installer. The installer now includes a client
world-change hook in the stock overlay.

### Private desktop horizon

Run the small mesh calibration from the Boron root. A separate command
builds a large private input for the original graphical client. Use a new
output path outside the checkout.

    ./boron chamber horizon
    HORIZON_JOBS=7 bash src/playtest/performance/lod/horizon.sh 256 /private/new.bin

Use the stock disposable RouteBoot fixture at seed 777777 with the
reviewed Lazuria Loader, Boron and real LWJGL natives. Follow Boron's
docs/renderer.md and docs/lod.md. Add these JVM properties to the desktop
driver only.

    -Dscene.horizon=/private/new.bin -Dscene.view=0 -Dscene.hd=true -Dscene.count=600

Validate the private log with JDK 21.

    java src/playtest/graphics/HorizonReport.java /private/trial/stdout

The driver alternates normal Far, 128 and 256 chunks in the same
paused world. It checks that the outer band reaches the screen and
that camera rejection preserves the sampled image. The Windows RTX 4060
study used five JVMs and 9,000 timed frames. The distant surface is a
fixed approximation captured from separate server worlds. Loading, motion
through new terrain, edits, packs and multiplayer remain outside the
measurement. The live path has its own moving-camera and disconnect
checks in Boron's docs/streaming.md.

## Exploring new terrain on a dedicated server

On an original overworld with Classic or bare Lazuria, Boron can
calculate three height fields for the next adjacent chunk ahead of
time. The server uses the result only if it has already finished and
all inputs match. The game thread owns the world, lighting and block
updates. The worker pool uses up to three threads and stays idle on
JVMs with at most two available processors. Pack hosts, replacement
generators and StationAPI keep their existing paths.

Classic uses 1,024 independent tables for the stock server's pending
block updates. The server still chooses the order and timing with its
original priority queue. The hash method and the membership set are
each restricted to the reviewed game class. The installer overlay
and the startup agent use the same changes. The client, Lazuria and
StationAPI keep their original scheduling paths.

Run `./boron frontier` with a private original server, Java 8 for the
game and the distribution build dependencies. Across two routes and
two seeds, median time per 32 new chunks fell by 37% to 50% in the
first run and 50% to 61% on repeat. Each run compared the serialized
output of 5,120 generator requests per arm and checked 3,264,000
height samples against the original in the same JVM. All comparisons
matched. One turning route had a higher worst batch, 151 ms against
112 ms. On repeat the same route peaked at 84 ms against 156 ms.
These measurements cover the generator. The separate travel test
below measures server ticks with players. Full populated worlds can
differ between two original runs.

### Two and four simultaneous explorers

Use `./boron expedition` with the frontier prerequisites and a
`WORLDLINE` checkout. Allow local port 29821. The harness starts
scripted clients over loopback, using two seeds and both the original
server and Classic. Guests fly 320 blocks in different directions
at one block per tick. The original server runs on Java 8 with six
visible processors and a view distance of six chunks. The driver
targets 20 ticks per second (TPS).

The December 29 run with no pack trial in progress gave the following
results. Each pair shows original / Boron. The p99 column gives the
time in milliseconds within which 99% of server ticks finished.

| Players | Seed | TPS | p99 in ms | Ticks ≥ 50 ms |
| ---: | ---: | ---: | ---: | ---: |
| 2 | 173 | 19.92 / 19.94 | 140.9 / 86.1 | 31 / 11 |
| 2 | -173 | 19.95 / 19.88 | 94.2 / 44.0 | 24 / 2 |
| 4 | 173 | 16.86 / 19.72 | 211.2 / 111.1 | 81 / 69 |
| 4 | -173 | 17.34 / 19.69 | 214.8 / 115.5 | 79 / 59 |

Worldline verified the same fresh chunk positions, 520 per two-player
trip and 1,040 per four-player trip. Each guest received terrain data
without position corrections. Peak pauses varied. On the second
four-player route the worst tick increased from 295 to 319 ms.
The server tick measurement excludes client rendering and real-world
network delay. To recheck a run, use `./wl expedition` with the private
output directory in Worldline.

### Eight and fifty explorers

Run `./boron expedition 8` or `./boron expedition 50` to measure
larger groups. Both profiles use G1, a 2 to 6 GiB heap and six
processors visible to Java 8. Compare the original and Classic
within a row. The smaller runs above used a different collector
and heap size.

Each client connects to the dedicated server over local TCP. The
fifty-player study uses the same seed for a group in one strip of
terrain and players opening fifty separate strips. Each row shows one
run per arm. The columns give original / Boron for 320 ticks.

| Players | Seed | New chunks | TPS | p99 in ms | Ticks ≥ 50 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 8 separate | 173 | 2,080 | 11.49 / 16.30 | 365.4 / 181.0 | 79 / 79 |
| 8 separate | -173 | 2,080 | 11.97 / 16.88 | 332.5 / 173.2 | 79 / 79 |
| 50 together | 173 | 260 | 19.84 / 19.97 | 139.4 / 64.7 | 13 / 7 |
| 50 separate | 173 | 13,000 | 2.14 / 3.30 | 1,529.0 / 749.9 | 320 / 316 |

The group stayed close to 20 TPS. With fifty independent routes
the original took 149.8 seconds and Classic took 97.1 seconds.
Both servers had their slowest tick at index 240, taking 3.90 and
3.80 seconds respectively. A separate recording of Classic showed
the server resizing a hash table for scheduled block updates during
this peak. Neither server sustained normal tick speed in this
workload. A group moving through one area and fifty players
flying over new terrain place very different demands on the server.

The comparison covers terrain delivery and movement on a local
server with no mods other than Classic in the candidate. It excludes
login, initial views, player combat, machines, ordinary survival
activity, rendering and public network delays. Use a representative
world before setting a player limit.

To investigate stalls, `./boron expedition gc` reruns one four-player
route with Classic and Flight Recorder under two collectors. In this
run, switching from Serial GC to G1 reduced the maximum from 336 to
130 ms while p99 increased from 92 to 121 ms. Measure the actual
workload before changing the collector.

### Scheduled update follow-up

The December 30 repeat used the same seed and routes. With fifty
guests travelling together, Classic sustained 19.97 TPS. With
everyone exploring separately, the previous Classic took 97.21
seconds and the new build took 81.87 seconds. That raised the
effective rate from 3.29 to 3.91 TPS.

The original server ran at 2.05 TPS on the separate routes in the
final pair. Its slowest tick took 4,033 ms.

| Separate routes | Previous Classic | Updated Classic |
| --- | ---: | ---: |
| Tick 240 | 2,471 ms | 488 ms |
| Slowest tick | 2,471 ms | 707 ms |
| p99 | 778 ms | 532 ms |
| Ticks at least 50 ms | 318 of 320 | 314 of 320 |

Both builds generated the same 13,000 fresh coordinates. The
largest remaining spike coincided with 364 new chunks in one tick.
The server still falls well short of 20 TPS on separate routes.
These single-run comparisons measure local travel on Java 8. They
do not establish a capacity for a live modpack.

The separate `./boron frontier` check exercises 66,048 pending
updates. The original server, the Classic agent and the local
installer overlay produced identical ordered coordinates, block
IDs and deadlines after a change of world time. This check covers
the tested queue operations. It does not establish a player limit
or equivalence across modpacks.

## Pack boundaries

The Mango route suite checks the pack’s transport pipes into chests and
unpowered machines, solo and hosted, against the same pack without the
mod. The Silver host test uses a prepared installation and the original 1.2.5
client for the bridge. It checks startup, registry messages, list, save and
shutdown. Each launch owns a fresh world. Neither case certifies connected
multiplayer, every mod interaction or the displayed image. Preserve private
pack inputs outside the repositories.

On December 29, 2026, we tested the same Boron JAR with Java 8 and
two revisions of LazuriaLoader, `920cb8f2` and `f4df56f1`. Both passed
the two pack suites. Mango matched all 12 routes at 240 ticks
and the first observed transfer tick in both solo and both hosted pairs.
The routes cover a chest and an unpowered macerator from six sides.
In a further run with Aero and the per-tick observer, all 48 paired
outcomes and arrival times matched. The chest accepted all six inputs.
Only the top route reached the machine's input slot. The bottom route
reached a different slot and the horizontal routes dropped the item.
Those outcomes also occurred in the control.
Silver matched its two control launches across four fresh hosts. These
checks do not install the distant renderer in either pack.

### One connected guest

Set `WORLDLINE` to the Worldline checkout and use the prepared pack
inputs from the Boron README. From the Boron checkout run

    ./boron remote mango
    ./boron remote silver
    ./boron remote logistics

Each check starts two local JVMs per arm with disposable game data.
The guest opens a chest, takes one ore, waits for server confirmation
and returns it. Mango feeds the chest through two pipes. A separate
pair of pipes must deliver a second ore into the top input of an
unpowered macerator during the visit. Silver starts from a direct
chest deposit. The judge requires both peers to see the same chest,
four moves and no conservation violations. Keep the private run
directory to check the logs again with `./wl peer` in Worldline.
The separate logistics check starts a Silver host and connects one
guest. It sends the orders through the mod API. It requires a refusal
for an unavailable item, then delivers one ore to a machine and one
to the guest chest through two branches of the same pipe network.
The guest takes the item and puts it back. The host checks the stock,
both destinations and the six pipes. This covers a local connection.
GUI ordering, powered processing and simultaneous writers remain
untested.

On December 29, both packs passed with loader `f4df56f1` and the Aero
test consumer on each peer. Both hosts per pack reported four moves
and zero violations. The Mango machine received one ore in its input
with the other slots and both pipes empty in both runs. Worldline
rejected a copy of the record with the ore in another slot.

The routed test also passed with and without Boron. The three initial
ores ended up one apiece in the supply chest, the machine input and
the guest chest. Both hosts reported four moves and zero violations.
Worldline rejected altered observations of a wrong branch, loss,
duplication and a missing refusal.
