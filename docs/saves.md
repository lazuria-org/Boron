# Synchronous saves and new worlds

The measurements and level-3 policy below describe the December 27 build.
See [adaptive autosave compression](autosave.md) for the current policy and tests.

Boron revision `248bae5`, SHA-256
`995af856862c4b9e6059c2cc08d40da2022c5d85452730c1caab25adbeae0a1b`.
The control for the save measurements was the previous Boron JAR
(`b20e67fe632c5cc299b18b1b432a775b1a92263018b84612d27b9d091614401f`).
See [the initial investigation](stalls.md) for the two triggers.

## Region writes

Only the reviewed output construction in the original region class
is eligible. The adapter registers on both sides. `BORON_REGION` in a
game log identifies an applied transform. The normal data stream still
targets the original in-memory region sink, and closing the sink still
publishes the slot. There is no queue, delayed save, change to session
ownership checks or change to the reader.

For a raw chunk up to 128 KiB, sample adjacent bytes every fifth byte
to estimate how many byte runs it contains. If the estimated count
exceeds the available bytes, use the normal compressor. Otherwise try
zlib level 3 in a 4,090-byte buffer. This limit accounts for the five-byte
header and Beta's allocation of an extra sector on exact multiples.
Only a **finished** stream can win. If the attempt fills the buffer
without finishing, discard it before writing anything. Longer inputs
switch to the standard streaming encoder as soon as they exceed the
raw buffer. One idle buffer and its deflater can be reused. Concurrent
streams have their own buffers.

The estimate only controls how much work to attempt. A poor estimate
can still cost a second compression. The bytes of a compressed record
can change. The required result is the original payload and a readable
region. This has no bearing on a mod that writes its own format.

### Checks

- `./boron check` covers byte and bulk input, flush and close order,
  incompressible data, a misleading sample, spill, I/O errors, nested
  streams and concurrent writers. It checks for a complete zlib member
  without trailing compressed data.
- `./boron chamber saves` uses both private original JARs. It rejects
  unexpected construction, wrong targets and double application. It
  writes 32 slots three times per side, reopens them through the stock
  reader, compares contents and checks the 1,024 sector entries and
  file length against a control each time. It also prepares an area
  across negative coordinates and checks the existing-world and radius
  refusals.

## Offline preparation

`./boron prepare NEW_DIRECTORY SEED RADIUS [CHUNK_X CHUNK_Z]` is a
separate Java 8 tool. It verifies the SHA-256 of a private copy of the
original server JAR before compiling against it. It requires JDK 21 for
compilation, GAME_JDK for execution and SERVER_JAR or the installed
Worldline input. No loader, Boron mod or decompiled game source is
needed. Use only a **new vanilla overworld**. No player save is opened.

The center defaults to the spawn chunk. Square mode accepts a radius
of 0 through 14. Both modes visit X then Z in ascending order, including
one extra ring for population. The tool drains
light updates without ticking the world and requires completed population
inside the requested area. It asks the game to serialize each chunk into
NBT and records a digest before saving. The same private writer streams
each serialization directly to SHA-256 and retains only the 32-byte
result per slot. This removes a growable NBT buffer and its full copy
from both verification passes. After closing region files it
checks the saved seed, spawn and zero clock, loads each slot directly
from storage without generation, and compares the reserialized NBT. The
ring is checked too. The game may also load chunks while selecting spawn.
Only the planned rectangle and ring have this per-slot readback guarantee.

Output is staged in a fresh sibling directory. The final move never
requests replacement. On failure the printed staging directory can
remain for inspection. The tool cannot prepare existing saves, modded
world generation or the Nether. Generation order can affect features.
Even spawn differed between starts with the same seed in this trial.
A readback pass establishes preservation of what the generator produced
on that run. It does not establish identical results for another order
of exploration.

### Why generation stays offline

[Calcite](https://github.com/ellipog/calcite#readme) runs entity ticks
on one thread and schedules chunk work separately. Its
[pregeneration guide](https://github.com/ellipog/calcite/blob/main/docs/pregen.md)
gives players priority, keeps task progress and explains how visit order
affects decoration. Beta exposes shared state and mod callbacks while
generating a chunk. Boron keeps the original order under one owner,
bounds the requested route and moves the work before play. It does
not resume partially prepared worlds or run a second generator beside
the game. On [the measured route](streaming.md#separating-generation-from-rendering)
this eliminated the observed generation calls. The next unexplored area
can still stall.

## Route coverage

Use `./boron prepare NEW_DIRECTORY SEED route DX DZ [START_X START_Z]`
for a planned trip. All four route coordinates are in **blocks**. Omit
the last pair to use the actual spawn. The other endpoint is the start
plus the two signed displacements. Coordinates round down to chunks,
including west and north of zero. The planner keeps the full rectangle
around both endpoints whenever it fits. It does not move the player.

    ./boron prepare /tmp/new-route 777777 route 0 80 0 0

The observed client requested chunks up to ten away along each axis.
Adding those margins and a population ring gives X = −11 through 11
and Z = −11 through 16 for the example, or 644 slots. Other view
distances, loaders or travel outside that rectangle may need more.
The budget is 4,096 slots including margins and ring. At the limit,
`route 656 656 0 0` verified 4,096 slots at time zero in 86 seconds
with about 1.03 GiB peak process memory in WSL. The Chamber also
checks a crossing from X = −1 to 0, refusal to replace an existing
world, a route over budget and an out-of-range endpoint.

Only a rectangle above the budget can produce `shape=corridor`.
For each X column the planner clips the straight line to the range
where the player's margin can reach it. It rounds the two extreme Z
positions down to chunks and includes the same margins and population
ring. The generation order stays X then Z. The printed bounds enclose
the result and include unprepared corners. The tool refuses the trip
if the selected cells still exceed 4,096.

On December 29, 2026, `route 672 672 0 0` with seed 777777 needed
2,461 slots. The bounding rectangle would need 4,225 and was
previously refused. The original server generated the corridor in
a disposable world. Preparation including rereading every selected
slot took 23.5 seconds on this WSL host. World time was still zero.
The spawn was at (384, −112), outside the planned diagonal. The
example starts at a fixed origin and does not cover travel from spawn.

The route test samples movement at eighth-block intervals in each
quadrant, including exact grid crossings, negative starts, reversed
paths, large coordinates and unequal axis lengths. It checks the
ten-chunk interior and the extra neighbors needed for population.
The [instrumented trip](streaming.md#separating-generation-from-rendering)
measured a straight north-south route on the client.

### StationAPI on December 28, 2026

Four Windows launches used the same StationAPI 2.0.0-alpha.6.5 setup,
JDK 21, RTX 4060, 960 × 540, seed 777777, Aero scene and Boron JAR
(`88b492864937235d7c5b732d3ae26fc235814eab311ea2adc6a63464e41df50f`).
These are disposable fixtures with identical starting player metadata.
Only their region inputs differ. The control covered −14 through 13 on
both axes. The route covered fewer slots in total but reached Z = 16.
Each launch moved from Z = 0.5 to 80.5 and back in 180 warmup frames,
then repeated over 960 frames. The client ticked every sixth frame.
The instrumented crossing below is **movement including the tick**
at warmup frame 90, excluding drawing. Counts include both passes.

| Launch order | Crossing ms | Generated | Decorated | First movement ms |
| --- | ---: | ---: | ---: | ---: |
| Control | 610.28 | 21 | 18 | 198.55 |
| Route | 29.24 | 0 | 0 | 197.76 |
| Route | 29.24 | 0 | 0 | 160.38 |
| Control | 512.77 | 22 | 19 | 273.28 |

At the crossing the controls generated terrain in row 14 and populated
row 13. Neither crossing involved a save or an ownership check. Each
launch still made 196 checks in four autosaves. The first movement
still read 166 or 167 slots. A separate 376.24 ms movement at frame
624 on the second prepared run recorded no generation, decoration,
region lookup, save, session check or increase in the GC counter. Its
cause remains open. Do not infer a frame-time bound from the crossing.

Three follow-up launches ran four, five and four laps on independent
copies of the prepared fixture. All 14,820 movements together recorded
zero generation and decoration, 61 saves and 2,989 checks. Excluding
the first movement of each pass and movements with a save, the slowest
movement took 48.50 ms. The slowest movement with a save took 238.43 ms,
including 118.61 ms in session checks. Only the last launch collected
thread stacks during long movements. It sampled decompression and
StationAPI chunk processing on entry and file opens in the session
check during saves. These samples cannot attribute the earlier outlier.

**First open matters.** The original server creates a world without a
singleplayer history. Direct conversion in this StationAPI setup logged
an empty NBT list exception while loading an entity, both with and without
Boron, even though the scene completed. A separate pilot with a distant
spawn also failed to place the test actor. Neither is a clean control.
Opening a fresh copy with the original client, saving it and then
opening that copy in StationAPI completed without that exception and
with zero generation and decoration during movement. This tested one
world. Do not transplant metadata or region files into player saves.

The local summaries are in `build/chunks-2812/`. The private game,
world copies and diagnostic agent stay outside the repository.

## Measurements on December 27, 2026

### First visit

Four fresh Windows clients used the release JAR, the same loader and a
copy of the same new `level.dat`. For two disposable controls only the
level metadata was copied, so the client generated its own regions.
The other two opened full copies from
`./boron prepare NEW_DIRECTORY 777777 14 0 3`. The tool verified 961
chunks (29 by 29 plus a ring). The output occupied about 4.2 MiB here.
Do not remove regions from an existing world to reproduce this experiment.

The [desktop route](stalls.md#measurement-details) starts at time 2 on
these new worlds. At Z = 80.35 on tick 32, in execution order:

| Input | Tick ms | Frame ms | Generator samples |
| --- | ---: | ---: | ---: |
| Metadata only | 123.86 | 129.68 | 33 |
| Prepared | 13.03 | 20.62 | 0 |
| Prepared | 34.87 | 59.15 | 0 |
| Metadata only | 146.75 | 157.35 | 30 |

All four passed the driver checks for 120 ticks, 720 frames, two sets
of frozen images and the installed archives. No session read or region
write was recorded at the crossing. Preparation moves work outside
play and costs time and space up front. A prepared frame still reached
59 ms. This does not measure modded generation or a remote host.

### Periodic client saves

Windows, RTX 4060, Temurin 21, seed 777777 and the previous fixture
starting at time 6. In the longer series, eight fresh clients ran six
laps each, in BAABABBA order with B the release and A the old Boron.
Each lap included 360 frames and 60 ticks. All 72 save ticks included
49 session reads and region writes. The other 2,808 ticks included
neither. The same-process frozen draws matched on all 48 laps.

| Six-lap series | Previous | Release |
| --- | ---: | ---: |
| Median save tick | 44.71 ms | 41.65 ms |
| Median corresponding frame | 52.40 ms | 48.00 ms |
| Save ticks at least 50 ms | 10/36 | 8/36 |
| Save frames at least 50 ms | 23/36 | 12/36 |
| Median save tick in laps 1 and 2 | 46.48 ms | 50.65 ms |
| Median save tick in laps 3 through 6 | 44.46 ms | 37.17 ms |

Results depended on load and warmup. In a separate short series under
heavy concurrent load (eight moving and eight stationary clients), the
moving save tick median fell from 61.61 to 54.18 ms, the stationary
median rose from 54.72 to 56.96 ms and both arms recorded 18 of 24
save ticks at or above 50 ms. Other verification jobs shared this PC
during both series. These observations give no upper bound on latency.

### Compression in isolation

A private driver decoded 784 client and 95 server slots. It shuffled
them with seed 173, wrote their uncompressed bytes in 8 KiB slices and
timed the current thread in ABBABAAB order. The median CPU cost
normalized to 24 slots was 18.42 to 11.72 ms for the client corpus
and 17.76 to 13.77 ms for the server corpus. All records round-tripped.
411 client and 45 server streams differed from stock. On the smaller
subset of 27 updated slots in a moving client sample, just five streams
changed. Whole-region averages need not predict the savings on dirty
chunks. The first prototype attempted compression on every eligible
buffer. It repeated too much work on the latter workload and was retired.

### Dedicated server

Each series ran eight fresh Java 8 processes in B A A B groups,
two processes per group. A private driver around the Worldline
arrow-explosion workload recorded 170 ticks per process on CPUs 0 to 3.
The game trace had to match the reference in every run. Calculate each
JVM's median for save ticks 40, 80, 120 and 160 and take the median
of the four JVM values per arm. The per-JVM p99 below is the second
slowest tick among 170, across all ticks. Such a short tail estimate
is sensitive to individual events.

| Series | Build | Save wall ms | Save thread CPU ms | Tick p99 ms |
| --- | --- | ---: | ---: | ---: |
| Other campaigns running | Previous | 56.22 | 42.93 | 89.87 |
| Other campaigns running | Release | 45.81 | 35.27 | 131.32 |
| After the other campaigns finished | Previous | 23.51 | 21.83 | 40.66 |
| After the other campaigns finished | Release | 20.10 | 18.86 | 28.96 |

In both series all eight traces matched. Each run produced 95 occupied
slots across four region files (458,752 bytes total). All 4,096 occupancy
checks matched per run. A stock reader accepted each NBT record, and
all 95 decompressed payloads matched the corresponding control.

During the busier series, two release JVMs spent 165 and 240 ms on
tick 128, outside the save cycle. Their tick threads used 2.1 and
1.6 ms of CPU. This does not identify the cause of the waits. Neither
a general p99 improvement nor elimination of server stalls is established.

### Regression checks

Worldline 3 revision `85e0da3` ran the paired client `basics` and server
`arrow-explosion` comparisons and two Lab rounds per side. Both receipts
verified. The adapter registered on both sides and transformed the mapped
region writer `net/minecraft/unmapped/C_89060550`. The repository check
and the chunks, terrain, visibility and saves Chambers passed.

Mango's 48 final delivery rows and first observed transfer ticks matched
over two solo and two hosted trials per arm. Silver matched two host
startups, lists, saves and stops per arm. Both packs logged the region
patch on class `qj`. The separate graphical checks matched five mixed
states and two game images per pack. The [additional StationAPI client
pair](renderer.md#stationapi-with-classic-mods) exercised the region writer
with another mod in charge of terrain. No remote player, exhaustive
mod combination or crash recovery scenario was verified.

The ignored local directory `build/saves-995af85/` contains the measured
rows, receipts and image digests. The original game, pack contents,
recordings and saves stay outside the checkout. The mod remains Java 8.
