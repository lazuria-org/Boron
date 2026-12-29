# Terrain renderer on Beta 1.7.3

For the current build, see [deferred terrain lists and measured reloads](distributions.md#terrain-rebuilds).
The [ordered terrain batches and long frames](render-tail.md) report covers the preceding implementation.
[Stream reuse and active-world checks](optimization.md) preceded this change.

Earlier evidence for Boron 52f0379, December 27, 2026. The
[previous renderer](renderer-849113a.md) and
[earlier CPU trials](terrain.md) used different artifacts.

| Artifact | SHA-256 |
| --- | --- |
| Boron | `f3878db03483e3fe5dbc32ff25711710da5fffed89796bddc265bf919b553f36` |
| Graphical client loader | `02106020b4133506b06de8afe5a719435dd6745d68f60e99fa4f44212a3f9d07` |

## What runs where

1. The stock client still chooses faces, samples light, invokes the block
   renderers and compiles its own display lists. Boron can skip buried
   ordinary cubes in the reviewed unmodified builder. It captures an
   occupancy mask and private copies of the triangle streams for both
   passes. Original callbacks and list compilation still cost client
   thread time. A fully asynchronous replacement for those operations
   would need a different source of material and lighting data.
2. Up to four Java workers build meshes without world or GL access. A
   worker matches the face orientation to the cell, checks the outward
   neighbor and validates all four corners. It encodes a unit face as
   the origin and winding. Other positions on a 1/32 grid round-trip
   exactly. Off-grid vertices retain three full floats in an extra record.
   Both UVs and the original packed color travel with each corner. The
   same job computes connectivity through air for the visibility graph.
3. A scene accepts at most 192 outstanding jobs with at most 24 MiB of
   queued input arrays. At saturation, the original list stays in use.
   The render thread releases old ranges, discards stale jobs and uploads
   complete results. A range is reclaimed when a section moves or changes.
   Empty slabs release their GL objects. Reload retires the scene.
4. A section remains visible if the eye can reach a face through the
   connectivity graph. The camera neighborhood, missing neighbors and
   one inner ring around reachable or exposed sections are retained.
   Reversing the last two operations lost pixels through rasterization
   seams. Pose 24 at seed 1703 reproduced one such failure. Restoring a
   single section at (-1, 1, -1) fixed the pixel. A rule protecting only
   the camera column still failed four other poses. A changed section
   invalidates the graph. During a rebuild burst Boron keeps sections
   visible until all jobs finish and at least 16 eligible draw groups
   have passed since the latest removal or upload. This avoids repeated
   graph walks while the camera is moving.
5. Consecutive layers in one slab use `glMultiDrawArrays` in game order.
   The vertex shader pulls records by vertex ID and uses a separate
   section offset per draw, with up to 256 entries. It reconstructs cube
   corners and the four original transforms. A fragment shader matches
   the tested radial fog arithmetic. Changing rounding order produced
   visible differences in the byte comparisons. Unknown draws and
   original lists break the batch. Neither pass is globally reordered.

## Driver and mod boundaries

The graphical path requires a little-endian client and a compatible
OpenGL 3.2 context. Compact submission additionally requires the
recognized stock installation, OpenGL 4.0, shader draw parameters,
NV fog distance, a sufficient texture buffer and linked shaders.
The desktop measurements below used a Windows NVIDIA compatibility
context. They establish no accelerated coverage for other drivers.

A client without that capability can use the indexed path with the
game's per-section transforms. A compact scene uses the game lists
when the active GL state is incompatible, for example when lighting is
enabled, another program is active or the fog mode changes. Unsupported
streams, nonstandard compact transforms, capacity failures and custom
sections retain game lists. A provider owned by a mod stays in place.
The dedicated server installs no terrain hooks.

## Frame evidence

Windows, RTX 4060, NVIDIA 610.88, OpenGL 4.6, JDK 21, 960 by 540,
view distance 0 (Far), no VSync, fancy graphics, ambient occlusion,
advanced OpenGL off. The disposable world used seed 777777 and 5,408
sections. Each fresh JVM warmed for 780 frames and 64 discarded pairs.
The driver alternated which arm ran first and used `glFinish` on both.
Each number below covers 1,600 measured frames per arm.

| Run | Game lists FPS | Boron FPS | Game lists p99 ms | Boron p99 ms | Boron wins |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 | 253.98 | 408.57 | 9.36 | 6.67 | 1485 |
| 2 | 243.15 | 387.33 | 11.19 | 8.83 | 1442 |
| 3 | 243.35 | 380.77 | 9.79 | 8.96 | 1452 |

Pooled by total elapsed time, 246.73 to 391.87 FPS (+58.8%). Both
arms ran Boron with the same CPU optimizations. Only terrain submission
changed. The camera was still and ticks were paused. This measures
submission under that load. It cannot establish live gameplay FPS,
section generation latency, moving p99, performance at other resolutions
or a comparison with Halite.

At the first stationary checkpoint, cumulative counters showed
4,357,168 batched layers in 285,948 calls. The active mesh stored
7,055,376 vertices in 119,538,496 bytes, including extra positions
and alignment. Storing those vertices at 36 bytes each would use
253,993,536 bytes. The 52.9% reduction applies to used vertex bytes.
Each slab has 32 pages of 65,536 records. At 16 bytes per record
the 123 pages occupied four 32 MiB allocations. The 192-page limit
caps compact vertex buffers at 192 MiB and indexed vertex buffers
at 432 MiB. These numbers exclude the game lists, Java arrays,
indices, drivers and other resources.

Each run matched both bracketing controls in all 24 stationary views
and 11 stops on a 40-block trip. The first trip recorded 746 releases,
418 reused ranges, 75 stale jobs and zero rejected jobs. At the last
checkpoint the worker queue was empty. Every reload reported inactive.
A separate seeded sweep compared all RGBA bytes at 1,200 poses on each
run. The HUD is hidden during this sweep because its vignette adapts
to altitude between frames. The driver waits 16 frames after compiling
each view and rejects unstable controls, GL errors and renderer changes.
The current [distant-surface test](streaming.md#close-renderer-regression-test)
keeps this close comparison and repeats it with the same background
in both arms.

## Moving camera at 1920 by 1080

A separate protocol measures the complete Boron mod against the loader
alone. Each arm has its own Windows JVM, private save and OpenGL context
on the same RTX 4060. Both run JDK 21 with four active processors, Serial
GC, a 384 MiB initial heap and a 1550 MiB maximum heap. Distance, lighting
and sync settings match the stationary run. The save is pregenerated.
Game ticks are paused during travel.

The camera travels 48 blocks out and back along Z in a cosine sweep of
720 frames. Each frame waits for GL completion. Both processes warm the
stationary view, then repeat the entire trip four times before the four
measured trips. A ready file gives one process at a time the turn to
render. Each trip has 128 untimed stationary frames before motion.
The driver counts rebuilds during motion and again after draining work.
Every measured trip had 598 rebuilds inside the timing window and 1,084
by the end of the drain. Timing excludes the drain and image readback.
An earlier trial with stationary warmup alone varied from 79 to 216 FPS
in the control. It is excluded from these sustained rates.

| Order | Loader FPS | With Boron FPS | Lower Boron p99 |
| --- | ---: | ---: | ---: |
| ABBA BAAB | 237.06 | 355.24 | 3 of 4 |
| BAAB ABBA | 287.61 | 441.12 | 3 of 4 |
| BAAB ABBA | 248.73 | 423.55 | 4 of 4 |
| ABBA BAAB | 232.18 | 412.86 | 4 of 4 |

Across 11,520 timed frames per arm, total elapsed time gives 249.64
versus 405.47 FPS (+62.4%). Travel p99 improved in 14 of 16 comparisons
by trip number. In the first run, trip four went from 8.02 to 12.73 ms.
In the second, trip one went from 6.52 to 6.66 ms. This workload does
not establish a frame rate floor, universal stutter reduction or game
performance with a live tick loop.

Comparing only settled images originally missed differences near sheep
during motion. Two independent loader controls also disagreed on animal
poses. After loading sections, the travel fixture removes roaming animals
from both disposable scenes and checks that none remain. No pixels are
masked. Each arm captures five views, five frames during its first trip
and four settled endpoints. All 14 full RGBA images matched per run.
Controls also matched in opposite orders. This protocol tests terrain
motion and excludes animal animation.

In separate negative trials the verifier rejected an extra mod archive,
a different rebuild count and an incorrect mid-trip image. The travel
driver and verifier are in commit fb259e5.

## Pack compatibility

Use the original reviewed client classes and the pack's own renderer.
A disposable fixture builds two adjacent sections, one with a machine
or pipe and the other with ordinary blocks. Match empty, machine, pipe,
machine and empty, followed by two normal world frames. The three states
must be visually distinct. The fixture submits both custom and indexed
geometry, retires pending jobs and releases its pages. The pack check
also requires zero compact submissions.

Both comparisons matched all seven frames, byte for byte. The MangoPack
trial used Windows, Java 8, an RTX 4060 and BuildCraft pipe 145. The
SilverPack trial used Linux, Java 8, Mesa llvmpipe 25.2.8 and the 1.2.5
bridge with pipe 31655. Both used IC2 block 118. Each reported InfSprites
WorldRendererProxy with 200 sections. The verifier compared the loader
and the JAR and ZIP files under mods, jarmods, coremods, agent and era125.
Both fixtures released all seven uploads. In ordinary pack views the
proxy retained its list path. These runs establish visual agreement for
these states and make no claim of pack FPS gains.

## Headless evidence

The byte-identical product passed ./boron check and all three Chambers
at seed 173. Each reported 128 stable cases, zero differences and 128
detected mutations. Client basics and server arrow-explosion matched the
original game in Compare. The two Lab rounds per side each passed with
and without profiling. All eight ABBA trace comparisons and both receipt
checks passed. The client recorded the provider, clipping and terrain
transforms. The dedicated server recorded the provider transform only.

Other work ran concurrently in WSL. The functional run used
WORLDLINE_PSI_MAX=85. The timings from these jobs do not establish
server performance or rule out tick spikes.

SilverPack matched across two controls and two candidates in ABBA order,
including startup, loaded mods, player list, save and shutdown. The
foreign provider retained control. The test did not connect a guest.

MangoPack matched on all 12 BuildCraft routes. Two solo and two hosted
trials per arm agreed on the first observed input tick and the item
counts at 240 world ticks. Each trial used six approaches to a chest and
six to an unpowered IC2 macerator. Each chest accepted its item. Only
the macerator route labeled up reached its input slot. The down route
reached another slot and the other four left the item on the ground.
Matching these outcomes preserves the pack's routing rules. It does not
add new machine inputs.

Both Mango arms used Serial GC and TieredStopAtLevel=1. An earlier
campaign on 21735ca remained unresolved because two loader-only hosts
disagreed on first observation by up to seven ticks. The final run
retained the same strict check. A callback sees the first observed
transfer, which can be later than the underlying world event. This
does not cover a connected multiplayer guest or Logistics Pipes.

Local receipts, activation records, frame hashes and the tested JAR are
under build/renderer-52f0379. The private bundle includes a SHA256SUMS
manifest. All the release checks above used the Boron bytes in the
artifact table. The graphical driver and offline verifier stay outside
the mod.

## Replay

Use JDK 21 and a local built loader for the driver. Keep the output and
all game files outside the repository.

    ./boron check
    ./boron chamber terrain
    LAZURIA=/private/loader bash src/playtest/graphics/build.sh /private/driver

Prepare a fresh disposable trial directory per process with a .minecraft
subdirectory, the same private world copied to saves/world, the loader
in mods, and boron.jar only for a candidate. Put .boron-disposable in
that directory. For a pack copy the reviewed pack inputs before adding
the loader and candidate. Never use a player's installation. The fixture
changes blocks and terminates the JVM at the end of the run.

Launch from the copied .minecraft with an isolated home and application
data directory. Use the loader's game classpath, real LWJGL natives and
the original client. Exclude the headless GL adapter. Supply the desktop
launcher JVM flags for the selected Java version and direct stdout to the
trial's stdout file. Run RouteBoot with absolute paths, for example on
Linux with the private runtime classpath in CLIENT_CP.

    java -Duser.home="$TRIAL" -Djava.library.path="$NATIVES" \
      -Dorg.lwjgl.librarypath="$NATIVES" -Dfabric.gameVersion=b1.7.3 \
      -Dscene.view=0 -Dscene.warm=780 -Dscene.count=1600 \
      -cp "$CLIENT_CP:/private/driver/boot" RouteBoot "$PWD" /private/driver \
      >"$TRIAL/stdout" 2>"$TRIAL/stderr"

For the 1080p travel run, start two clients with scene.view=0. Copy the
same pregenerated world into two fresh trials. Use a new empty directory
for the synchronization markers and pass the same absolute path in
-Dscene.sync and the same order to both JVMs. Set these properties on
each client.

    -Dscene.travel=true -Dscene.order=abbabaab -Dscene.sync=/private/fresh
    -Dscene.arm=a  # loader only
    -Dscene.arm=b  # loader with Boron

Use only one arm per JVM. Repeat with fresh directories, new processes and
-Dscene.order=baababba. Supply the abbabaab trials first and
the baababba trials second to the same verifier. The two controls must
match each other.

For the pack runs add -Dscene.pack=true, use view 3, warm 60 frames,
measure 20 frames and set lazuria.bridge125.client-jar to the private
bridge input. Run each arm with its own copy of the same inputs. The
driver records the GPU, transformed classes, observed builders, counters
and raw frames. Back in the Boron checkout, use JDK 21 to verify them.

    java src/playtest/graphics/Frames.java build/boron.jar "$STOCK_TRIAL"
    java src/playtest/graphics/Frames.java --travel build/boron.jar \
      "$CONTROL1" "$CANDIDATE1" "$CONTROL2" "$CANDIDATE2"
    java src/playtest/graphics/Frames.java build/boron.jar "$MANGO_TRIAL" "$MANGO_CONTROL"
    java src/playtest/graphics/Frames.java build/boron.jar "$SILVER_TRIAL" "$SILVER_CONTROL"

A missing witness, an unstable control, an unexpected candidate JAR or a
different pixel fails verification. Frame files, saves and logs remain
private. Headless Worldline jobs cannot substitute for these checks.

## StationAPI with classic mods

On 2026-12-27 a separate Windows client pair ran the private Mango pack
with StationAPI 2.0.0-alpha.6.5 added to both copies. Run the pack fixture
above on Java 21. Supply the reviewed Babric libraries, the matching
`intermediary-upstream-b1.7.3-v2.jar` in the game directory and the
LazuriaLoader JVM arguments for classic jar-mods. Use disposable worlds.
StationAPI converted 784 chunks in each copy. Never use a player save
for a conversion test.

    java src/playtest/graphics/Frames.java --station build/boron.jar \
      "$STATION_TRIAL" "$STATION_CONTROL"

With the [region build](saves.md) both clients initialized ModLoader
Beta 1.7.3, MinecraftForge 1.0.6 and StationAPI on the RTX 4060. The
candidate registered Boron and applied the region and visibility patches.
WORLD, GROUP and STREAM transforms were logged, but SECTION was absent.
The builder was `net.minecraft.unmapped.C_68333747` and the Boron terrain
fixture reported inactive. The five states (air, IC2 machine, wooden
BuildCraft pipe, machine, air) and both game frames were byte-identical.
The accelerated pack verifier correctly rejected this pair. There is
no evidence of a terrain speedup here.

The four converted region files occupied 3,457,024 bytes in each
installation. Of the 784 occupied slots, 194 had different compressed
streams. After decompression, all 784 payloads matched byte for byte.
The verifier compares the entire record, including StationAPI's extended
tags that a stock server NBT parser cannot read. A separate private copy
with the wrong location in slot zero failed at that slot. This tests
conversion and storage, not loading a converted save without StationAPI.

This result covers the Windows client with this set of archives. The
Linux mixed launch failed in both arms before display creation with a
local LWJGL and JDK 21 native library mismatch. The standalone Mango and
Silver checks and the host tests use separate installations without
StationAPI.
