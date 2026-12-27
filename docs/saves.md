# Synchronous saves and new worlds

Boron revision `301aa87`, SHA-256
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

The center defaults to the spawn chunk. The tool visits X then Z in
ascending order, including one extra ring for population. The radius
limit of 14 keeps the window within the original chunk cache. It drains
light updates without ticking the world and requires completed population
inside the requested area. It asks the game to serialize each chunk into
NBT and records a digest before saving. After closing region files it
checks the saved seed, spawn and zero clock, loads each slot directly
from storage without generation, and compares the reserialized NBT. The
ring is checked too. The game may also load chunks while selecting spawn.
Only the square and ring have this per-slot readback guarantee.

Output is staged in a fresh sibling directory. The final move never
requests replacement. On failure the printed staging directory can
remain for inspection. The tool cannot prepare existing saves, modded
world generation or the Nether. Generation order can affect features.
Even spawn differed between starts with the same seed in this trial.
A readback pass establishes preservation of what the generator produced
on that run. It does not establish identical results for another order
of exploration.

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

Worldline 3 revision `d3815d2` ran the paired client `basics` and server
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
