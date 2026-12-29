# Session checks and synchronous region writes

This page records the original cost study. The subsequent
[Windows session reader](ownership.md) adds path identity checks to
each read during a recognized incremental save. The old retained-channel
experiment below lacks those checks and remains rejected.

Measured on December 28, 2026. The baseline already includes the
[adaptive compressor](autosave.md). Both builds use the game's save
interval and the original session validation at every call. Nothing is
queued for publication on a future tick.

## Where the time went

A private Windows probe timed a StationAPI client using Aero on the same
seed, scene and three-lap route as the compression study. Each lap has
four measured autosaves. We discarded only the separately identified
warmup, using the lap boundaries even when the first save was slow. The
probe brackets the original save and its callees. The figures are nested
and must not be added.

The two baseline diagnostic launches had median save durations of 40.70
and 35.02 ms. The session check ran **49 times per 24 records**. Median
aggregate time in those checks was 18.11 and 17.64 ms. Opening the lock
accounted for 16.19 and 15.03 ms. The second probe excluded instrumenting
the per-byte open-state assertion. In that run, the aggregate median for
the NBT output routine was 0.80 ms, the compressor close path excluding
region writes took 7.06 ms and the entire region writer took 0.82 ms.
NBT construction in the mod and the actual NBT output are separate work.

In an isolated Windows JDK 21 experiment, 49 ordinary open/read/close
cycles took a median 9.16 ms. Holding another read channel through the
batch took 9.52 ms. A fresh NIO stream on every check took 9.39 ms.
Changing temporary directories or using a shorter path did not remove
this cost. The measurements do not identify a particular driver or
physical storage device as the cause.

A saved timestamp and file length cannot establish that the player
still owns the world. The original client and server both rejected a
different owner after a same-length replacement with the original
timestamp. Reusing a handle would also allow reading a detached file
after a rename. The product does neither. It does not change OS settings,
reserve the file against other programs or cache an approval.

An additional Windows JDK 21 trial compared three approaches in rotating
order over 64 batches after eight warmups. The median for 49 checks was
9.064 ms for fresh streams and 0.185 ms for a retained channel. Looking
up the path's file key before and after every retained read took 2.613 ms.
Both lookups returned a null key on this filesystem. On replacement, a
fresh open observed the new value and the channel still returned all
eight bytes of the old value. The name, size and timestamp were unchanged.
The faster results are rejected experiments. The Chamber now keeps a
channel open across replacement and checks the stale read alongside
the original client's and server's rejection of the changed owner.

The separate [route investigation](saves.md#route-coverage) recorded
the warmup too. The terrain spike occurred without any session checks.

## Reproducing a slow session check

Run `bash src/playtest/performance/run.sh reads "$PRIVATE_DIRECTORY"`
with an existing private directory on the filesystem to test. The offline
driver creates a temporary subdirectory and checks all four fresh read
methods against replacements, short files and a missing path. It then
times the ordinary stream separately with eight warmups and 101 recorded
batches of 49 checks each. It writes the next owner outside each timer.
On Windows, run `java -Djava.io.tmpdir=PRIVATE_DIRECTORY src/playtest/performance/ReadLab.java`
with JDK 21, replacing the directory with an existing private path.

Each `SESSION` row gives the batch index, opening time, reading time,
closing time and longest individual check in nanoseconds. Sum the three
phases for the batch. The longest check is already included.
`SESSION_NS` reports the median, nearest-rank p99 and maximum of these
batch sums. The previous `READ` and `TOTAL` measurements use separate
unprobed batches. See [the converted world](sectors.md#remaining-autosave-stalls)
for what the file experiment can and cannot explain about a game tick.

## What changed

A separate match in `RegionPatch` recognizes the two private index writers
and the private compressed-record writer. It requires straight-line
instructions, the same private file field, exact integer and tag constants
and the expected lengths and offsets. An unknown sequence keeps the
previous writes, independently of the stream constructor patch. Look for
`BORON_REGION_IO` alongside `BORON_REGION` in the activation record.

For an ordinary random-access file, `RegionWrites` encodes a four-byte
big-endian integer in one write. For a payload up to 4,090 bytes, it
combines the length, zlib tag and payload in a single write. It reuses
one 4 KiB scratch buffer per writing thread. Larger payloads retain the
original sequence. A subclass of the file type keeps its own methods.
The original writer still owns all seeks, allocation, ordering, region
updates and error handling. No forced flush was added. A single write
does not guarantee an atomic update or power-loss recovery.

## Verification

- `./boron check` tests the bytes before and after the record, the file
  position, the 4,090-byte boundary, large payloads, reuse and write errors.
- `./boron chamber saves` requires the three call sites in each original
  writer, rejects a changed format tag and reads back both layouts with
  stock readers. It also exercises each original ownership check with
  replacement, in-place change, all short lengths from zero to seven,
  deletion and restoration in temporary worlds.
- `./boron bench writes` measures overwriting 24 synthetic slots in a
  preallocated temporary file through the OS cache. The original order
  and seeks are included. The Lab checks the complete image after each
  batch. Compression, file creation, durability barriers, lock checks and
  rendering are outside the timer. `./boron verify-dist` repeats this
  experiment with the packaged adapters.

## Timer calibration

On JDK 8 the initial Lab run showed an unusual delay in batch 22 of
all six candidate JVMs in each edition using that JDK. It persisted on
a memory filesystem. A diagnostic driver with an argument for extra
clock reads reproduced the delay in batch 21. Two extra reads moved it
to batch 20, sixteen moved it to 13 and thirty-two moved it to 5.
Each timed sample calls the clock twice. The final driver warms the
clock with 4,096 reads in both arms before the usual 24 warmup batches.
All 101 measured batches per JVM still count. This calibration affects
only the measurement tool.

The final distribution check measured the following times in WSL, in
milliseconds per 24-slot batch. Each column represents 606 batches.
All complete file images matched. The higher StationAPI p99 is retained
here. It precludes claiming that the slowest writes improved everywhere.

| Edition | Reference median | Grouped median | Reference p99 | Grouped p99 |
| --- | ---: | ---: | ---: | ---: |
| Lazuria, JDK 8 | 0.345 | 0.105 | 0.572 | 0.310 |
| Classic, JDK 8 | 0.339 | 0.103 | 0.438 | 0.187 |
| StationAPI, JDK 21 | 0.174 | 0.111 | 0.499 | 0.599 |

## In-game scope

The diagnostic series used two launches per arm in control, candidate,
candidate, control order. Aggregate region writer time per save fell
from a median 0.783 to 0.682 ms. All 48 measured saves still performed
49 session checks and 24 writes each. Median time inside save moved
from 35.82 to 33.61 ms. Full frame time moved from 52.02 to 55.52 ms.
The largest candidate frame lasted 356.60 ms with 25.77 ms inside save.
The rest of that delay cannot be attributed to the region writer.
The launcher was sharing the machine with other workloads.

An independent flight recording found a 277 ms warmup tick outside
autosave, with about 266 ms of thread CPU and samples in StationAPI
chunk and palette code. A first-lap tick of 86 ms included about 60 ms
of save time, 22 ms of session checks and a 10 ms GC pause. CPU time
on this Windows JVM is quantized to 15.625 ms. Gaps between elapsed time
and CPU time can include scheduling and blocking. These examples do not
explain every spike on the route.

## Desktop runs without probes

The previous build and the new build each ran in four fresh JVMs with
the same private Windows route, StationAPI, Aero and the adaptive
compressor. In the first group the candidate ran first and last. The
second group reversed the order. Each launch contributes twelve save
frames. These launches overlapped other work on the machine.

| Observation | Previous | Grouped writes |
| --- | ---: | ---: |
| First group median frame | 50.41 ms | 44.02 ms |
| Second group median frame | 46.42 ms | 42.81 ms |
| Pooled median frame | 47.23 ms | 43.08 ms |
| Pooled median tick | 40.74 ms | 37.04 ms |
| Frames above 33.33 ms | 48 of 48 | 45 of 48 |
| Frames above 50 ms | 18 of 48 | 15 of 48 |
| Maximum frame | 152.39 ms | 1,308.03 ms |

The largest candidate frame occurred at tick 160 of lap 1 in the
second group. The tick took 1,300.87 ms. The Aero callback took 0.91 ms
and the GC counter did not advance. No System log event was found in
the interval with a five-second margin on either side. This does not
rule out file or scheduling delays. The uninstrumented route cannot
attribute the time within the tick. The outlier remains unexplained
and is included above. The measured writer saving is far smaller than
the change in median frame time. These runs establish neither a general
frame-time gain nor a bound on stalls.

Two additional flight recordings, one per version, failed to reproduce
the 1,308 ms delay in 24 scheduled saves. The slowest save ticks were
87.51 ms on the previous build and 53.60 ms with grouped writes.
Both recorded a separate warmup tick of more than 200 ms outside save.
Keep those recordings separate from the uninstrumented comparison.

## Compatibility

The Worldline client `basics` and server `arrow-explosion` comparisons
matched. Each Lab receipt verified with four passing pair records and
eight activations of the mapped writer `net/minecraft/unmapped/C_89060550`.
The five independent control and candidate hosts included Classic as
an agent and a local installation and StationAPI. A stock reader found
the same 961 overworld and 614 Nether coordinates in each group, plus
625 DIM1 coordinates on StationAPI. The active server targets were
`jx` and `net/minecraft/class_353`. On Windows the candidate also
passed four rewrites of the 96 previously captured records through both
stock readers with matching contents, offsets and file lengths.

MangoPack matched all 48 delivery rows and first-transfer ticks in
two solo and two hosted runs per arm. SilverPack matched two host
startups, player listings, saves and stops per arm. Every candidate
logged the grouped writer on `qj`. No remote guest was involved.

The local evidence is under `build/autosave-2812/session/`. Private
recordings, world copies and pack contents stay outside the repository.
