# Distant terrain experiment

The CPU study checks reductions against a disposable save. A separate
[desktop trial](#desktop-horizon) draws distant terrain in the original
client with Boron and Lazuria Loader. Both workloads belong to Playtest.
The measurements below predate the [live renderer](streaming.md).
The fixed map and the server capture tool stay in Playtest. No player saves are used.

## Reproduce

Use Linux x64 with the same JDK 21, Java 8 and private server JAR as
`./boron prepare`. The default server comes from Worldline's private
artifacts. Set `SERVER_JAR` to override it. The launcher checks the same
digest as the preparation tool. Point `CAPSULE_C` at a checkout with
`capc tasks`, Clang and LLVM 18 development headers. The default checkout
is `../capsule-c`. The native benchmark also needs LLD.

    ./boron chamber lod 173
    ./boron chamber lod -173
    ./boron bench lod 173
    ../capsule-c/capc check src/playtest/performance/lod/crest
    ../capsule-c/capc lab src/playtest/performance/lod/crest --prove
    ../capsule-c/capc evolve src/playtest/performance/lod/crest

The first three commands use the real save. Each creates its own temporary
directory. The remaining three isolate the four-child kernel, including a
synthetic search over algorithms and schedules. The search measures a
different input size and distribution. It cannot choose a production plan
by itself.

## Crossing the Java boundary

`./boron bench lod 173` also checks three layouts on Java 8. The
reference comes from the same private fixture as the native study.
Every iteration must produce the same 212,500 bytes for 53,125 rows.
Each arm reuses its buffers. The packed arm includes conversion to
words. The JNI arm copies 850,000 input bytes into a direct buffer,
calls the C reduction once and copies the result back to the JVM.
The driver rotates the order for 90 warmups and 120 timed rounds.

| Layout | Median | p95 |
| --- | ---: | ---: |
| Java bytes | 493 µs | 1,183 µs |
| Java packed words | 642 µs | 2,504 µs |
| C through JNI | 226 µs | 1,411 µs |

On this busy Linux x64 host the batch median favored C. The p95
did not improve over the byte layout. A complete batch also differs
from a live frame with a few dirty regions. The C kernel stays in
Playtest. None of the three distributions requires a native library.

## What is preserved

[Surface.java](../src/playtest/performance/lod/Surface.java) reads only
populated chunks through the server's disk API. A radius of 12 around
chunk (0,0) gives 625 chunks surrounded by a population ring. For each
of the 160,000 columns it records the top non-air block ID and height
plus a category for empty, known opaque, fluid or other. The original
game supplies the columns. It has no reference implementation for this LOD.

[crest](../src/playtest/performance/lod/crest/capsule.h) folds four records
into four bytes. The greatest height wins, breaking ties by unsigned ID.
Minimum height and the union of categories survive. All 53,125 parent
records across four levels must equal direct scans of the original columns.
CBMC checked 254 claims for the kernel. Both Lab implementations passed
the bounded model. Changing the tie rule broke the judge. The six surviving
mutations among 33 planted changes replace strict comparisons with inclusive
ones on equal operands. Both choices then have the same value.

[scene.c](../src/playtest/performance/lod/scene.c) uses the greater absolute
chunk coordinate to select a maximum cell width of 1, 2, 4, 8 or 16 blocks
at radii 0, 3, 6, 9 and 11. Refinement takes place within each chunk.
A wall belongs to its taller column. The exterior of the capture stays
open. Eight-byte strips merge adjacent faces with equal direction,
material and height bounds inside a chunk. A second walk checks the
decoded strips for missing, duplicate, misplaced and extra faces,
including seams. The Chamber removes west walls at chunk edges to
check that the walk objects. The encoded size excludes all working memory.

| Policy | Rule | Strips on seed 173 | Max rise | Changed top IDs | Strips on seed -173 | Max rise | Changed top IDs |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 0 | Distance alone | 38,141 | 54 | 42,628 | 17,211 | 20 | 23,966 |
| 1 | Split above two blocks of relief or mixed categories | 114,127 | 2 | 3,387 | 29,706 | 2 | 3,789 |
| 2 | Also split on mixed IDs | 117,365 | 2 | 0 | 31,571 | 2 | 0 |
| 3 | Also split on any height difference | 146,780 | 0 | 0 | 40,708 | 0 | 0 |

Use policy 3 as the reference surface. On seed 173, its 267,033 unit
faces became 146,780 strips with 6,885 seam walls. The model is a height
field. It omits overhangs, interior layers, block metadata, actual side
materials, custom geometry, transparency, texture coordinates, lighting
and fog. Even policy 3 can differ visibly from the game. Neither pack nor
StationAPI receives this mesh.

## Measured batch costs

The native command uses Clang with native CPU tuning and ThinLTO. It
times 53,125 prearranged reductions per sample, checks every output and
reports the median and p95 after five warmups and 30 timed samples.
Worker count zero runs directly. For a single record per task, zero grain
lets Capsule C choose the team size and contiguous ranges. The compiler
can inline the reduction across each range. A positive grain sets a limit
on the number of records claimed at a time. The historical grouped adapter
uses static partitioning and 125 reductions per call. The fixed-borrow
inspection covers the individual reduction only.

### First comparison before loop fusion

A separate local comparison on 2026-12-29 used Calx nightly
`0.1.0-nightly.202612252353` and Clang 18.1.3 on an AMD Ryzen 7 7700
under WSL. Both programs used Clang, O3, x86-64-v3 and ThinLTO, pinned
to logical CPUs 0, 2, 4 and 6. Ten alternating process pairs yielded
300 samples per configuration per seed. Input packing, file access,
pool creation, verification and mesh generation were outside the timer.
C used byte records. Calx used predecoded little-endian u32 lists.
Both checked the same outputs. Only the private benchmark used Calx.

| Median microseconds per batch | 173 | -173 |
| --- | ---: | ---: |
| Direct C | 83.19 | 66.59 |
| Direct Calx | 149.51 | 106.56 |
| C pool, 2 workers, 125 per call | 132.42 | 118.30 |
| Calx parallel loop, 2 workers | 91.48 | 55.32 |
| C pool, 4 workers, 125 per call | 154.37 | 139.69 |
| Calx parallel loop, 4 workers | 63.03 | 44.15 |

Direct C was the best C plan in these runs. The four-worker Calx loop
won on median. Tail latency varied. For seed 173 its p95 was 311.47 µs
against 121.12 µs for direct C. For seed -173 the corresponding values
were 76.10 and 88.66 µs. The host was shared. Treat these as local
observations. The timed work excludes streaming, cache invalidation,
JNI transfers, world updates and rasterization. No FPS or view distance
claim follows. Release evidence is still missing for native execution
on the five Capsule C targets.

### Parallel comparison after loop fusion

On the same machine and compiler versions, we kept the Calx program,
reduction, expected outputs, core set, flags and alternating order fixed.
Each seed supplied 625 populated chunks and 53,125 reductions per batch.
Each process ran five warmups and 30 timed batches per configuration.
Ten pairs gave 300 samples per configuration and seed. We held seed
20261229 back until the implementation was frozen.

The C column always uses one record per logical task and zero grain.
The pool reuses threads, counts the caller as one worker and lets any
available worker claim the next range. The table reports median and
nearest-rank p95 in microseconds. A pair win means that C had the lower
median in one pair of processes for the indicated worker count.

| Seed | Workers | Capsule C median / p95 | Calx median / p95 | Calx median ÷ C median | C pair wins |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 173 | 2 | 39.505 / 66.350 | 70.565 / 108.801 | 1.79× | 10/10 |
| 173 | 4 | 27.572 / 64.558 | 50.912 / 221.763 | 1.85× | 10/10 |
| -173 | 2 | 41.676 / 100.893 | 66.913 / 119.808 | 1.61× | 9/10 |
| -173 | 4 | 28.644 / 79.865 | 59.141 / 130.957 | 2.06× | 9/10 |
| 20261229 | 2 | 41.931 / 130.415 | 58.794 / 152.223 | 1.40× | 9/10 |
| 20261229 | 4 | 27.858 / 92.232 | 44.342 / 178.830 | 1.59× | 10/10 |

The direct C medians were 69.861, 72.059 and 73.516 µs respectively.
Four workers delivered a 2.52–2.64× speedup over direct C. These numbers
compare absolute batch costs on this host. Relative scaling from each
language's own serial loop is a separate question. In particular, Calx
on seed 173 went from 146.151 to 50.912 µs, a 2.87× speedup.
Host activity affects the tails. The results apply to CPU reductions on
prearranged inputs only. The game still uses its existing renderer.

The local evidence bundle `build/lod-parallel-20261229.zip` contains
the comparison driver, input and source digests, per-process samples for
the default configurations and an offline audit. Extract it and run
`bash audit.sh` to recompute the table without any game files.

### Repeat on a busy host

A separate run reused the binaries and data for seed 20261229 while
other jobs ran on the host. Load was uncontrolled. With two workers
the C and Calx medians were 65.981 and 165.825 µs. With four they were
82.189 and 185.303 µs. Two workers beat four for the default C plan under
this load. The scheduler sizes ranges from record widths and counts.
It cannot predict the CPU time available from the OS. The additional
2,400 observations are separate from the main table. Recompute these
results with `bash loaded/audit.sh` in the extracted evidence bundle.

## Desktop horizon

The driver measures a resident, static surface on a real GPU. A private
Beta client with the usual Boron JAR supplies the near scene. No distribution
includes this driver, the mesh or a switch for it.

### Build the private input

From the checkout root use the prerequisites above. The short Chamber uses
nine tiles, checks the release mesh against ASan and UBSan, then verifies
that removing walls at changes of detail causes an independent check to fail.

    ./boron chamber horizon
    HORIZON_JOBS=7 bash src/playtest/performance/lod/horizon.sh 256 /private/new.bin

Use a new output path outside the repository. The script accepts 128 for a
smaller diagnostic run. The pool for generating the input uses one to eight
independent Java 8 processes with a 624 MiB heap limit each. The default is
four. Temporary tile data lives under /dev/shm. Keep the result private.

[HorizonCapture.java](../src/playtest/performance/lod/HorizonCapture.java)
asks the pinned server for 32 by 32 populated chunks per tile, plus a
two-chunk perimeter on every side. Tiles are independent worlds with the
same seed 777777. The capture uses the actual top block ID and height at
each position. It discards interiors, block metadata and light. It also
discards decoration outside the tile. The near save comes from a separate
copy of the desktop fixture. Repeated population and different generation
orders can change the surface. Two fresh 32-radius runs had 265,020 and
265,024 quads. A separate repeat of the center tile changed 42 heights and
34 material IDs among 262,144 columns. Freeze the input across arms. This fixture
cannot establish equality with an explored player save.

[horizon.c](../src/playtest/performance/lod/horizon.c) uses Capsule C with
four lanes for the reductions. It checks each selected peak and material
against a direct scan. The square spans chunk coordinates from −R inclusive
to R exclusive on both axes. An 8 by 8 chunk region is one draw range.
The central 16 by 16 chunks stay with the original renderer. At distances
of 8, 16, 32 and 64 chunks from the origin, footprint widths become 2, 4,
8 and 16 blocks. A high edge touching smaller cells splits into shorter
walls. The independent decoder checks each unit of coverage on the reduced
surface, including duplicated, missing and misplaced faces. The outside
edge stays open. The check covers this height field only.

### Run the original client

Build the [private graphical driver](renderer.md) with its normal loader
checkout. Use a disposable copy of the stock overworld at seed 777777, a
reviewed Lazuria client loader and Boron in mods. Use the normal RouteBoot
classpath and the following additional JVM properties. Use a fresh copy
for each run. Keep the mesh and camera unchanged between arms.

    -Dscene.horizon=/private/new.bin -Dscene.view=0 -Dscene.hd=true -Dscene.count=600

On JDK 21, check a full three-arm stdout log from the checkout root.

    java src/playtest/graphics/HorizonReport.java /private/trial/stdout

[HorizonLab](../src/playtest/graphics/HorizonLab.java) draws the distant
surface before the opaque terrain pass. Its own depth projection ends at
the handoff. It restores GL bindings and render state and extends terrain
fog for the two horizon arms. The shader assigns approximate material
colors. It does not reconstruct the game's textures, lighting, translucent
layers, leaves, caves, custom block geometry or biome colors. A control
with the ordinary fog and draw distance runs in the same process.

Each distance has eight views. Two bracketing controls must match. A
draw with all regions and a draw with camera rejection must also match.
A diagnostic pass colors only the last 16 chunks of the active radius.
At least one pixel must change there in every view. These tests establish
visibility and culling behavior on the sampled views. They cannot prove
the intended appearance of a feature absent from the original game.

### Measured on 2026-12-29

Windows, RTX 4060, driver 610.88, Java 21, OpenGL 4.6 compatibility,
1920 by 1080, fancy graphics and ambient occlusion, VSync off. The client
draws into the private back buffer. Each frame includes the game render
and glFinish. Presentation, ticks, travel, generation, loading, uploads,
image readbacks and saving are outside the clock. The camera rotates
through 360 degrees at height 120 with an 8 degree downward pitch. The
three arms use the same pose in all six orders. Each JVM warms the world,
checks views and discards 90 timed poses before recording 600 per arm.

| Distance | Frames | FPS | Median ms | p95 ms | p99 ms | Max ms | Over 16.67 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Usual Boron Far | 3,000 | 594.38 | 1.406 | 3.068 | 6.476 | 25.398 | 2 |
| 128 chunks | 3,000 | 554.75 | 1.541 | 3.301 | 5.352 | 19.573 | 1 |
| 256 chunks | 3,000 | 556.10 | 1.543 | 3.281 | 5.199 | 32.977 | 1 |

Five fresh JVMs produced 9,000 frame timings. FPS divides frame count by
total elapsed time. Percentiles use nearest rank. Work on the host varied.
The 256 arm ranged from 475 to 683 FPS. Its median took 0.137 ms more
than the control. The difference between 128 and 256 was too small to
rank them. The 80 view checks passed. All nine captured PNGs had the
same respective digests in each JVM. The outer marker changed at least
81 pixels at 256 chunks. The visual checks also required all four Boron
renderer adapters and actual uploaded and drawn geometry.

The large capture needed roughly 13 minutes with seven Java workers.
It supplied 262,144 chunks and 67,108,864 columns to the square. The four
lane C stage took 1.10 s including file I/O and verification. The mesh had
972,226 eight-byte quads including the covered center. The desktop driver
uploaded 7,777,808 bytes once per JVM in 6.95–20.80 ms. Both distant
arms reuse the same buffer. The timing cannot establish the cost of
uploading while moving. Continuous travel would need bounded streaming,
changes to existing columns, invalidation and an ownership rule for
missing data, especially in multiplayer. No pack or other platform has
been qualified for this pass.

The local bundle `build/horizon-20261229.zip` includes filtered raw logs,
the checker, hashes and a pooled audit. Extract it and run `bash pooled.sh`
with Java 21. It excludes game files, terrain data and screenshots.
