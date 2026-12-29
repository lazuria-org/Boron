# Terrain submission on Beta 1.7.3

Local evaluation of Boron 14f1059, December 27, 2026. The installed mod
has a single automatic rendering policy. The desktop driver lives outside
the product. See [earlier terrain work](terrain.md) for the CPU optimization
and the original buffer experiment.

| Artifact | SHA-256 |
| --- | --- |
| Boron | `ea705f69bb9d234c42d6dc6deeebd5568870444d2d5884aff16aec243dff084b` |
| Graphical client loader | `02106020b4133506b06de8afe5a719435dd6745d68f60e99fa4f44212a3f9d07` |

## Ownership and limits

- The original client still generates faces, queries lighting, calls each
  block renderer and compiles its display lists. The game thread captures
  local vertices and the ordered section transforms. Both passes keep the
  original order. Server execution has no graphics dependency.
- Up to four Java workers index detached triangle streams into four unique
  corners per quad and compute six-face connectivity through each section.
  They never touch the live world or OpenGL. Only this part of meshing
  runs in parallel. Work is capped at 24 sections. Saturation keeps the
  existing list for that build. Replacing a slot retires its earlier jobs.
- The render thread publishes verified streams into reusable region pages.
  A page holds 65,536 vertices of 36 bytes each. Groups of 32 pages share
  a 72 MiB buffer. The upper bound for vertex storage is six buffers
  (432 MiB), plus indices, staging, the original lists and game resources.
  A small scene can still cost a full slab. There is no total memory saving
  claim. Released ranges coalesce and an empty slab releases its GL buffer.
- Section visibility uses only a small allowlist of opaque cubes. Missing
  neighborhoods, the eye area, walls and an extra seam margin stay visible.
  Skipping the rim changed a single pixel at yaw 35 and pitch 55 in one
  control. The retained boundary rule fixed it. The earlier JAR fails the
  same frame check at byte 1,677,548.
- Consecutive compatible indexed draws share array and buffer state.
  Consecutive original lists are submitted together with glCallLists.
  Indexed sections still issue a draw per visible layer. Preserving each
  local transform matters for rasterization. A trial that recompiled groups
  into larger display lists ran at 8.9 FPS and was rejected. This release
  does not collapse all terrain in a region into one GPU draw.
- The indexed path requires little endian and OpenGL 3.2 in a context
  compatible with the game's fixed function API. Unexpected streams,
  sections with foreign block IDs, unknown builders and unavailable
  capacity retain game lists. The tests do not cover every possible
  replacement of an existing block ID or renderer.

## Desktop evidence

Windows, RTX 4060, driver 610.88, Java 21, 960 × 540, view distance 0,
fancy graphics, ambient occlusion, no vsync. Use a copy of the same
private save at seed 777777 and pause the simulation. Warm 860 frames
plus 64 pairs. In each pair alternate which submission runs first,
waiting for the GPU on both sides. Each original arm draws the game's
lists with the same Boron CPU changes. A paired gain measures submission
only. FPS is the number of completed frames divided by total elapsed
render time in that arm.

| Run | Original FPS | Indexed FPS | Original p99 | Indexed p99 | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| First | 166.2 | 187.2 | 20.21 ms | 18.78 ms | 919/1600 |
| Repeated | 149.8 | 166.7 | 19.77 ms | 19.27 ms | 840/1600 |
| Final driver with movement checks | 161.8 | 173.2 | 17.18 ms | 17.14 ms | 829/1600 |

Across 4,800 pairs, aggregate throughput rose from 159.0 to 175.3 FPS
(+10.3%). The new path won 2,588 pairs. The smallest paired median
advantage was only 61 microseconds. A separate 50-pair prelude to a
movement check went the other way, 251.3 to 233.5 FPS. That short
sample and the earlier rejected designs are outside the three long runs.

Other software was active on the test machine. These are three runs of
one paused scene, with no evidence about an Adreno phone, render distance
32, gameplay FPS, moving p99 or performance relative to Halite.

All three runs compared all RGBA bytes in 24 views between two control frames.
All 72 comparisons matched and the bracketing controls were stable.
On the second run 5,408 sections produced 3,742 uploads and 7,055,376
live vertices in 116 pages. Moving 40 blocks and back produced 795
releases, 490 allocations from previously used pages and 13 discarded
stale results. There were no pending jobs at the last observation and
the renderer reported inactive after reload. The first trip kept four builds on
original lists. The final driver sampled 11 stops during the trip, rotating the
camera and settling the view before taking each comparison. All 11
matched both controls. That trip kept five builds on game lists
and eight stale results. This check does not time continuous motion.

## Pack evidence

Compare the pack and loader alone to the same installation with Boron.
Both game clients used Java 8. The mixed-section fixture builds two
adjacent sections, one with an IC2 machine or BuildCraft pipe and the
other with common blocks. Compare empty, machine, pipe, machine and
empty, followed by two ordinary game frames. The driver requires a
visible difference between the three distinct fixture states.

| Pack | OpenGL environment | Machine and pipe IDs | Matched frames |
| --- | --- | --- | ---: |
| MangoPack | Windows, RTX 4060 | 118 and 145 | 7/7 |
| Silverpack | Linux, Mesa llvmpipe under Xvfb | 118 and 31655 | 7/7 |

The mixed fixture observed three custom builds and both indexed and
original draws. In each pack a burst of 18 rebuilds followed by deletion
left zero pending jobs, pages and live vertices. Both packs installed
InfSprites WorldRendererProxy for normal world sections. Those ordinary
views continued to use their original lists. The mixed fixture explicitly
exercises the reviewed section class. No acceleration is attributed to
InfSprites. These results leave connected multiplayer, different shaders,
additional mods and arbitrary block combinations unverified.

## Headless checks

The repository build matched the desktop JAR byte for byte. The seven
Playtest cases passed. The chunks, visibility and terrain Chambers each
had 128 stable groups at seed 173, zero differences and 128 detections
of the planted defect. Client basics and server arrow-explosion each
matched the original on Worldline. The client and server Lab each ran
two rounds. Both receipts verified, with eight candidate activations per
side. The server only recorded the chunk provider transform. Private
receipts and frame digests are in build/renderer-evidence on the test
machine. The Silver host passed its ABBA
startup, list, save and shutdown sequence with 91 mod loading messages.
These jobs ran under CPU contention. The local Worldline scheduler was
allowed to start jobs at up to 85% pressure. Their timings are excluded
from the desktop evidence.

In Mango Volume 3, an initial control timed out after printing the
transfer rows. A fresh control and candidate used the same Java 8
Serial GC and tier-1 JIT settings. The candidate's two solo and two
hosted observations were stable and Worldline passed all 12 routes.
The first observed arrival in four horizontal chest routes was tick 151
in one hosted control and tick 152 in the other. Both corresponding
candidate runs reported 151. Callback sampling can miss intermediate
world ticks. The cause of that one-tick difference remains open.

Every delivery record at 240 world ticks matched across all 48 paired
rows. This includes the unchanged behavior of the unpowered macerator.
The strict comparison still returns unresolved. We ran the second arm
separately after Worldline flagged the control. The launcher now collects
both arms after a complete unresolved capture, checks the activation
records and reports delivery separately from the observed tick. A missing
capture stops the run. Neither arm used a connected guest.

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
      -Dscene.view=0 -Dscene.warm=860 -Dscene.count=1600 \
      -cp "$CLIENT_CP:/private/driver/boot" RouteBoot "$PWD" /private/driver \
      >"$TRIAL/stdout" 2>"$TRIAL/stderr"

For the pack runs add -Dscene.pack=true, use view 3, warm 60 frames,
measure 20 frames and set lazuria.bridge125.client-jar to the private
bridge input. Run each arm with its own copy of the same inputs. The
driver records the GPU, transformed classes, observed builders, counters
and raw frames. Back in the Boron checkout, use JDK 21 to verify them.

    java src/playtest/graphics/Frames.java build/boron.jar "$STOCK_TRIAL"
    java src/playtest/graphics/Frames.java build/boron.jar "$MANGO_TRIAL" "$MANGO_CONTROL"
    java src/playtest/graphics/Frames.java build/boron.jar "$SILVER_TRIAL" "$SILVER_CONTROL"

A missing witness, an unstable control, an unexpected candidate JAR or a
different pixel fails verification. Frame files, saves and logs remain
private. Headless Worldline jobs cannot substitute for these checks.
