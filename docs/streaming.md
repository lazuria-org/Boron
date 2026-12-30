# Distant surfaces from observed terrain

The stock Classic and Lazuria clients can retain a coarse view behind
the ordinary renderer. A long view is possible where the player has
already explored. A new network connection has no distant map. Block
updates, game logic, view distance, packets and server work are unchanged.

## Ownership

- The renderer consumes the original top-facing triangles on mesh workers.
  The worker keeps the highest sample in each 4 by 4 block cell, its atlas
  tile and four-corner average tint in RGB565. The input includes both
  render passes and the game's lighting and biome colors.
- A result must still own its section when the render thread publishes it.
  A column enters the distant pass only after its last published section
  retires. Rebuilding withdraws an older sample even when the replacement
  job subsequently fails. Reload, world switch and disconnect release
  the active scene. Changes outside the received area cannot be known
  before the client sees that column again.
- Sections have eight vertical layers. The live table holds at most 2,048
  columns. Each of 65 by 65 signed, tagged slots owns up to 8 by 8 chunks.
  Each region contains 1,024 fine samples, 64 peaks and two coordinates.
  Reusing a slot invalidates the old coordinates. Changes to the same
  region coalesce. A queued region stays out of the draw until uploaded.
- The ring payload is at most 18,421,000 bytes on each of CPU and GPU.
  This excludes JVM objects, active sections, staging, driver overhead
  and the close mesh. The texture buffer is allocated on first use.
  The render thread copies at most eight regions (34,880 bytes) per
  frame. Adjacent queued slots share an upload. The budget counts pages
  regardless of how many calls the driver receives.
- From 544 to 760 blocks to the region center the shader blends height,
  texture coordinates and tint toward the per-chunk peak. At 768 blocks
  submission switches to one cell per chunk. The outer fade ends at
  4,096 blocks on each horizontal axis. Partial coverage, silhouettes
  and atlas details can change at boundaries. Top surfaces are opaque.
  Canopies, water and overhangs lose detail, and old samples retain the
  lighting from capture. The test does not certify an invisible seam.

The path requires the stock compact renderer, linear fog and sufficient
texture buffer space. The game supplies the atlas and the fog color.
The private capture from [the reduction study](lod.md) is never a game
input. The product never asks the provider for an extra chunk.
A modded provider or StationAPI retains control of its terrain. The
private Classic overlay must be rebuilt once to include the client hook.

## Reopening a local save

At a world change the client recognizes only the stock singleplayer world
and region store. It reads one file per dimension under the save's
`data/boron-horizon-<dimension>.bin`. The file contains the format, seed,
dimension, occupied regions, coverage masks, observed samples and CRC32.
The upper bound is 4,225 regions or 17373224 bytes. A failed read,
inconsistent mask, colliding region, truncated file or failed checksum
discards the entire snapshot. CRC32 detects accidental corruption.

A scene with changes flushes its remaining columns on teardown. It
writes a temporary file and requests an atomic replacement. Unsupported
storage can leave the last good snapshot in place. A renderer reset
clears the visible scene. The next world bind can restore the snapshot.
The game never uses it for physics, inventory, terrain generation or
progress. With the world closed, removing this one file clears the view.

In a fresh desktop test home, drive 128 blocks, retire the scene and
copy the disposable world into a second fresh home. Start the same
stream driver with `-Dscene.resume=true`. The second JVM must restore
visible history before travel. The reset control must still match.
The December 29 Lazuria run restored 20 regions. Switching off the
pass changed 96,784 pixels before travel and zero after reset. The
guest test disconnected cleanly with no local history marker.

## Reproduce

Run `./boron check` for geometry, column lifetime, replacement, signed
coordinates, 262,144 reference columns and eviction over 100,000 moves.
Run `./boron verify-dist` for edition boundaries and the Playtest drivers.
The [desktop setup](distributions.md#graphical-clients) supports this
additional command with Java 21 and the Java 8 game runtime.

    java src/playtest/platforms/Desktop.java --stream

It uses two fresh copies of the same starter, one for the Classic agent
and one for the private Classic JarMod. The scene driver checks that
turning off just the distant pass changes zero pixels at startup and
after reset. After 128 blocks of movement it requires a visible change.
Two consecutive controls around each treatment must match exactly.
After reset the driver places and removes a single stone at (1, 126, 120)
in the private single-player world. This follows the ordinary game
notifications and rebuilds. The live column must record a top at 127
and return to its original height after removal. Both Classic launch
methods and the Lazuria client observed 64, 127 and 64.

For the [Lazuria desktop driver](renderer.md#replay), use
`-Dscene.view=0 -Dscene.stream=true` in a disposable fixture. Add
`-Dscene.recording=/private/map256.bin` for the separate replay after
reset. Use the map produced by the horizon script for the requested
radius. The driver replays recorded heights with a diagnostic material,
omits the middle 27 by 27 chunks, drains the queue and measures alternating
arms with the same camera and glFinish. It then removes just the outer
16 chunks and requires changed pixels. Capturing and decoding the map are
outside the timed rotation. Only the driver can suppress this pass.

For a guest use `-Dscene.guest=PORT` with the stream driver and a
disposable original server on loopback. It waits for 300 connected
client ticks and sweeps the camera 160 blocks with network ticks paused.
No synthetic position is sent during the sweep. The driver requires
visible history, a clean disconnect and no active scene afterwards.
This checks received terrain and lifecycle. It does not test a second
player editing blocks or install the pass in a pack.

## Desktop observations, 2026-12-29

Windows, RTX 4060, driver 610.88, 1920 by 1080. LazuriaLoader
`920cb8f2`, Java 21. The four Lazuria renderer markers identified
C_68333747, C_96603444, C_15682602 and C_24384787. The scene hook
identified net/minecraft/client/Minecraft. Classic uses dk, nw, tg,
n and the same client class. All tests used disposable homes.

| Lazuria trial | 128 chunks | 256 chunks |
| --- | ---: | ---: |
| Upload frames | 128 | 512 |
| Changed pixels from the outer band | 2,587 | 371 |
| FPS with the distant pass, two runs | 409.7 / 337.0 | 481.4 / 378.9 |
| FPS with only the close renderer | 439.1 / 368.3 | 559.4 / 493.8 |
| p99 with the distant pass | 6.52 / 8.66 ms | 5.28 / 5.44 ms |
| Worst upload frame | 14.61 / 33.28 ms | 33.64 / 53.26 ms |

Each run used a separate process with 60 warmup pairs and 240 measured
pairs. The second run also included the edit check before replay. The
128 trial used the prepared world and the 256 trial used the
starter. These samples show the extra cost in each process. They cannot
rank the two distances. Both draw an approximation in a paused scene.

| Live travel, 360 frames and 60 ticks | Median | p99 | Worst | Logic in worst frame |
| --- | ---: | ---: | ---: | ---: |
| Lazuria starter | 4.21 ms | 88.06 ms | 175.30 ms | 170.75 ms |
| Lazuria prepared | 4.44 ms | 26.63 ms | 41.51 ms | 37.67 ms |
| Classic agent starter | 6.05 ms | 103.61 ms | 279.05 ms | 271.15 ms |
| Classic JarMod starter | 8.47 ms | 92.06 ms | 226.77 ms | 220.64 ms |

All three starter runs peaked on frame 228 with no region upload in that
frame. Repeating Lazuria under load recorded 158.35 ms in the starter
on frame 228 (146.57 ms in logic) and 102.30 ms in the prepared world
on frame 66 (90.06 ms in frame submission). Neither peak included a
distant upload. A prepared area does not guarantee a frame-time ceiling.
The prepared world came from `./boron prepare DIR 777777 14 0 5`.
Preparation moves work out of travel. These unpaired trip samples cannot
isolate generation from the rest of game logic or rank the loaders.

Both Classic arms and Lazuria changed 92,578 pixels looking back on
the starter. The prepared world changed 91,525. The original server
guest changed 48,463. The paired controls were stable. The Lazuria
stationary replay matched all three control image checksums on both
the legacy and current LWJGL paths. The legacy path exercises typed
vertex pointers when a deferred list returns to the game.

### Coalesced uploads

On the same RTX 4060 the December 29 recording replay gave these results.
The visible difference compares a pass to its disabled control. The outer
band test removes only the last 16 chunks. It checks reach, not quality.

| Radius in chunks | Pages | Upload calls | Frames to drain | Changed pixels | Outer band |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 128 | 1,018 | 161 | 128 | 348,449 | 2,587 |
| 256 | 4,090 | 577 | 512 | 358,771 | 398 |

The earlier single-page uploads changed the same pixel counts. In one
256-chunk resident rotation the median frame took 1.93 ms with the pass
and 1.58 ms without. This fixture replays known samples. It excludes
world generation, loading new terrain, a live pack and remote players.
The Classic agent and JarMod travel tests both changed 92,578 pixels,
with zero unstable or post-reset pixels. Their worst frames reached
169 and 152 ms under load.

## Separating generation from rendering

The private desktop build also emits `frontier.jar`. For a Lazuria
stream trip, add `-javaagent:/private/driver/frontier.jar` alongside
`-Dscene.stream=true` with ASM and ASM Tree on the test class path.
The agent records original overworld generation (G) and population (P)
calls on the client thread during each tick. It checks the transformed
generator inside the game class loader. Require both `FRONTIER_TARGET`
lines, 360 `STREAM_FRAME` rows, `LIVESCENE passed`, `FRONTIER_COMPLETE`
with 60 ticks, and a successful process exit. Missing records cannot
establish zero generation. A tick with no calls has no detail line.

Each frame row contains its zero-based index, UTC start in milliseconds,
movement and tick time, submission time, final GL wait (all three in
nanoseconds), and distant bytes uploaded. Tick **n** runs on frame
**6n**. Submission may also block in the graphics driver. The explicit
wait measures the final drain, not total GPU work.

Two pairs in opposite order on Windows, JDK 21 and an RTX 4060 used the
same 128-block path, loader `920cb8f2` and Boron build. Each process
started from a fresh copy. The second fixture came from
`prepare NEW_DIRECTORY 777777 route 0 128 0 0` (713 verified slots).
The table shows frame 228, the slowest frame in both starter runs.

| Source | Trip calls | G / P at tick 38 | Movement ms | Submit ms | GL wait ms | Worst frame of trip ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Starter | 119 | 18 / 18 | 176.80 | 7.41 | 0.58 | 184.78 |
| Prepared | 0 | 0 / 0 | 10.94 | 3.38 | 0.27 | 40.90 |
| Prepared | 0 | 0 / 0 | 9.58 | 3.45 | 0.30 | 33.29 |
| Starter | 122 | 19 / 18 | 184.62 | 5.43 | 0.23 | 190.28 |

All four crossings uploaded zero distant bytes. This locates the long
delay before rendering. Counts describe calls, not distinct chunks or
time inside individual methods. The prepared save moves generation
outside play for this path. It is a separate world, with a different
travel image. Neither cross-world pixel equality nor stall-free travel
outside the area follows. See [route coverage](saves.md#route-coverage).

## Close-renderer regression test

The original desktop control detached the entire scene to force ordinary
display lists. After travel this also removed the new background. The
first run detected that difference on pose 5. Playtest now compares
two complete sets of 1,200 poses with the HUD hidden.

1. The original-list control and candidate both omit the distant pass.
2. The control draws the same distant background just before its
   original list submission. The candidate uses the production hook.

Each candidate must match both surrounding controls byte for byte. The
two controls must agree too. At least one pose must show a difference
between the two sets. This checks composition independently of the
geometry sampling tests. The game has no test switches.

In the Java 8 Classic agent run both sets matched. The background
changed 160 views. All 24 fixed and 11 moving checkpoints also matched.
The regenerated Classic JarMod matched both sets and the same 160
extended views. The initial 960 by 540 near submission test won 973
of 1,200 pairs for the agent and 1,011 for the JarMod, with median
savings of 1.50 ms and 1.60 ms. This times the close renderer with no
retired columns. It cannot measure the cost of a full distant view.

## Worldline controls

The Lazuria JAR under test had SHA-256
`24f9d7aff463ab28eb64833a5461ae7a71c02e69249e3c5244bf8e318e0cf46d`.
With loader `920cb8f2`, the original game comparison matched for
`client basics` and `server arrow-explosion`. The separate Worldline
Lab runs kept the loader on both sides, alternating control and Boron
in two rounds. Four trace comparisons per scenario passed, covering
both profiled and ordinary runs. These probes run without the desktop
terrain path. They do not validate distant rendering.

| Scenario | Mean instructions without / with Boron | Mean peak RSS in KiB without / with Boron | Median ordinary run in seconds without / with Boron |
| --- | ---: | ---: | ---: |
| Client basics | 67.58 / 63.31 billion | 386,841 / 360,016 | 13.92 / 17.36 |
| Server arrow-explosion | 206.14 / 186.42 billion | 428,230 / 413,893 | 141.71 / 37.53 |

Each mean uses four profiled runs per arm. The instruction counters
ran throughout. The profiler reported one lost sample on one control
in each scenario. The host was under load and Worldline queued launches
for CPU pressure. Even the four ordinary server controls ranged from
44 to 254 seconds. The timings cannot establish a speedup. Keep these
tests separate from the rotating-camera timings and the StationAPI
[wait investigation](palettes.md#following-the-two-stalls-outside-saves).

The pack replay also ran on `f4df56f1` using a separate clean build of
the loader and the same Boron artifact. The two loader builds passed
607 and 612 loader tests respectively. Both matched the prepared Mango
and Silver controls. The desktop and Lab numbers above apply to the
first revision only.
