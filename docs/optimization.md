# Renderer allocation and optimization trials

For the current implementation and verification commands, see
[ordered terrain batches and long frames](render-tail.md). The measurements
below predate the frame pool reset correction in the test driver. Compare
timings only within the same experiment.

Local measurements on 2026-12-27. Keep game archives, worlds, packs,
observations and images in private work directories. The Boron JAR from product commit `06c6aef`
has SHA-256 `23c56cf390d242529c58ece0e0b8c7b5e47aaf4d948248d07be27552dd68ac3d`.
The [previous release candidate](renderer.md) supplies the isolated
comparison. The desktop loader and world fixture are the same as in
that report.

## Change in the mod

The render thread borrows an integer array at capture. A worker owns
that detached stream during mesh construction. The render thread can
return it after upload. A second release sees a null reference. The
array length represents capacity. The vertex count determines which
words a worker can read and the existing queue limit charges capacity.

A scene can retain up to 8 MiB of spare array payload, with 16 slots per
power of two. Streams over 1 MiB get exact arrays and bypass retention.
The existing job and in-flight byte limits still apply. The counters
track logical bytes copied (streamRaw), new array capacity (streamNew)
and reused capacity (streamReuse). The last two include rounding.
Scene changes discard the pool. The stock desktop checks require actual
savings, credible capacity totals and empty queues on reset. They reject
a zeroed reuse counter. The two pack fixtures allow other providers to
handle submission. There is no configuration switch.

## Desktop measurements

GeForce RTX 4060, Windows, driver 610.88. These tests use the same
pregenerated world with different clocks and controls.

| Scenario | Control | Boron | Scope |
| --- | ---: | ---: | --- |
| 960 × 540, stationary | 247.4 FPS | 393.7 FPS | Original lists and optimized submission in the same client |
| 1080p, paused trip, abbabaab | 202.2 FPS | 306.0 FPS | Loader and loader with Boron |
| 1080p, paused trip, baababba | 214.8 FPS | 320.6 FPS | Two fresh processes, reversed order |
| 1080p, ticking, abbabaab | 16.822 s | 14.593 s | Total for four trips with drain |
| 1080p, ticking, baababba | 17.256 s | 14.330 s | Total for four trips with drain |
| Previous Boron to new, ticking, first pair | 14.541 s | 13.691 s | Isolated stream change |
| Previous Boron to new, ticking, second pair | 13.534 s | 13.088 s | Isolated stream change, reversed order |

The stationary comparison won 1,494 of 1,600 frame pairs. The observed
p99 fell from 11.11 to 8.01 ms. The 24 views, 11 stops and 1,200-pose
sweep matched. Paused travel matched all 14 frames and eight rebuild
counts per arm in each order. The two controls also matched each other.

In the separate previous-to-new comparison, the two final counter readings
sum to 1,959,536,064 bytes of input. Exact-sized copies would allocate
that many payload bytes. New arrays accounted for 1,130,320,832 bytes,
42.3% less on those captures. This does not measure process memory,
array headers, GPU memory or disk traffic. The total time fell from
28.075 to 26.779 seconds (4.6%). Seven of eight paired trip p99 values
improved. One increased by 0.18 ms. Two pairs give limited evidence
about tail latency.

Against the loader alone, the whole mod used 15.1% less time across
the ticking runs. The p99 got worse on some trips, including 21.73 to
34.97 ms in one pair. The clock advances one tick every six frames.
Each 160-block round trip includes 360 frames, 60 ticks, the remaining
section rebuilds, 32 settling frames and GPU completion. Independent
clients can diverge in actor population after ticking. These times
describe this workload. They cannot establish an FPS floor, network
latency, a modpack speedup or a comparison with another renderer.

## Decisions from the ten investigations

1. **Moving work off the render thread.** Across 95 private chunks,
   all four mask implementations agreed on 1,116,596 interior buried
   cells. In one series, scalar, bit rows, four workers with scalar
   snapshots and four workers with bit rows took 17.57, 10.00, 14.12
   and 8.91 ms respectively. These are medians for the full input.
   Snapshots include a copy. The mask excludes the outer cells, lighting
   and mod callbacks. An integrated row prepass changed two trips from
   15.83 to 16.21 s and 13.87 to 12.56 s. Keep detached mesh workers.
   Fully asynchronous game callbacks and lighting remain unverified.
2. **Dropping original lists.** Suppressing list geometry cut one
   series from 13.94 to 12.07 s and broke all four image comparisons.
   A separate index reuse experiment took 31.07 s versus 30.51 s.
   Original lists still cover pending jobs and incompatible sections.
3. **Upload pacing.** A 256 KiB collection budget with a 16 KiB minimum
   charge increased both totals (14.24 to 14.88 s and 13.18 to 13.36 s).
   A smaller two-entry pool also lost. Only bounded stream reuse above
   met the acceptance conditions.
4. **Pack rendering.** A shortcut for empty Boron submissions alongside
   the InfSprites proxy took 687 ms versus 542 ms for 360 frames in one
   MangoPack trial. The provider keeps its own submission. A registered
   hook alone gives no evidence of acceleration.
5. **Entity visibility.** In a fixed scene a 19 by 19 stone wall
   separates the eye from 64 actors. A check of the whole wall plus group
   omission took 123 ms versus 191 ms for 128 closed-wall frames.
   With a one-block-wide opening it took 216 ms versus 174 ms. Omitting
   the group visibly fails through that opening. This certificate only
   applies to these fixed bounds. Moving cameras, shadows, names and mod
   renderers need their own coverage.
6. **Hidden animation.** Advancing 64 texture ticks behind the wall left
   the current image unchanged. Opening the wall exposed a different
   animation phase. A close and reopen without those ticks was stable.
   Pausing simulation would lose that phase. A deferred texture upload
   would need to preserve the state and the first visible frame.
7. **Light notifications.** The field test alternates a lamp at X=15
   and X=16, both at Z=15. Each client checks 9,280 intensity values
   across 320 transitions. A single extra request and 32 identical
   requests between edits gave the same samples with little timing
   separation. The game retains its own incremental light queue.
8. **Region compression.** See the CPU and space trade-off below.
9. **Explosion reads.** The shadow observer counted 20,391 reads in
   each of two server runs. 12,480 repeated the preceding world and
   coordinates. All repeated values agreed. The observer still invoked
   the real getter every time. A cache could suppress side effects or
   return stale blocks after edits. No change to the server getter.
10. **Packet output.** All 8,192 generated block updates round-tripped
    and produced the same 98,304 bytes in memory and over loopback.
    The game's own connection sent 1,024 of them in three socket writes
    in the observed runs. A raw unbuffered stream exaggerated the benefit
    of more buffering. The protocol and flush schedule stay unchanged.

## Region experiment

Java 8, Linux x86-64, four disposable region copies containing 95 chunks.
Sixteen timed trials per mode followed eight warm-ups, rotating mode
order. Median thread CPU is normalized to 24 chunks. Costs include NBT
serialization, compression, copies, JNI where relevant and writes via the
original region API. Reopening, validation and file setup are outside the
timer. CPU time does not include time blocked for storage.

| Mode | CPU ms per 24 chunks | Total final KiB |
| --- | ---: | ---: |
| Game writer | 25.73 | 448 |
| Java level 1 | 10.01 | 728 |
| Java level 2 | 11.06 | 696 |
| Java level 3 | 12.37 | 624 |
| Java level 4 | 18.79 | 608 |
| Java level 5 | 17.98 | 552 |
| libdeflate level 6 | 12.69 | 456 |
| libdeflate level 7 | 18.62 | 448 |

The reader checked slot occupancy, each serialized payload, NBT decoding
and trailing bytes after every write series. The oversized-stream test
also verified unchanged region bytes after rejection before I/O. Tests
use temporary storage. The table shows one series before the interruption
test was added. Another run with that check gave 25.36 ms for the original
writer and 15.90 ms for level 7. Level 7 matched the region byte total
and reduced writer CPU in all four local overwrite series.

RecoveryLab chooses the first region with at least two occupied slots.
Three disposable JVMs write tagged copies. An abrupt exit after one
in-place update left one new and 35 old payloads. Writing a separate
file and halting immediately before or after atomic replacement left
zero or 36 updated payloads respectively. On reopen the original game
reader verified all expected bytes and empty slots. This tests a process
exit at three specific boundaries on a Linux temporary filesystem.
It cannot establish durability after a power loss, an interrupted sector
write, atomicity across files or safe replacement of a region held open
by a game. The test does not include a production journal or file lock.
The compressor remains Java. The bundled [Windows session reader](ownership.md)
handles a different part of the save.

## Live server save check

A separate private experiment on WSL used the original game's server,
the same loader and Boron JAR in both arms, and eight fresh Java 8 JVMs
in BAAB then ABBA order. Each ran the same 170-tick script. A kept the
original writer. Only B used a test adapter with the bounded compressor
at level 7. The offline saves command below does not install this adapter.
The earlier [level 6 trial](frame-and-tail.md) used a different build
and buffer policy. Its numbers cannot be pooled with these.

Take the median of ticks 40, 80, 120 and 160 within each JVM, then the
median of four JVMs per arm. Each native run observed 96 writes. The
trace bytes matched the independent game reference in every run. The
original region reader compared 4,096 slots, 95 occupied payloads and
95 full NBT decodes per run.

| Measure | Original writer | Bounded level 7 |
| --- | ---: | ---: |
| Save tick elapsed | 70.70 ms | 75.51 ms |
| Save tick thread CPU | 48.93 ms | 45.38 ms |
| Per-process p99 across all ticks | 118.30 ms | 160.44 ms |
| Region bytes after a fresh run | 458,752 | 446,464 |

Fresh region allocation and overwriting an existing region produce
different sector histories. The size here covers a freshly created world.

The p99 of 170 ticks is the second slowest tick. This machine was busy.
In one native run tick 109 took 190.33 ms elapsed and only 2.92 ms of
thread CPU. In another, a save at tick 40 took 372.47 ms elapsed and
287.86 ms CPU. Both scheduled work and pauses need consideration.
The sample fails to demonstrate a repeatable end-to-end win. Keep
the original writer. This run does not establish that the codec caused
the tail change or that it is safe on other platforms.

## Compatibility evidence

The map and renderer unit checks, seven Playtest cases and three
Chambers passed. Each Chamber saw 128 stable cases, zero differences
and 128 detections of the planted change. The client basics and server
arrow-explosion traces matched the private original. The Lab receipts
verified with two rounds on each side and all eight paired verdicts
passing. CPU pressure was high during concurrent headless work. Use
these checks for behavior.

MangoPack matched 12 routes in each of eight 240-tick runs, including
the first observed arrival tick. Each arm ran two solo and two hosted
sessions. SilverPack matched two host runs per arm for startup, listing,
saving and shutdown. Both packs matched the loader control on five
mixed-section states and two game frames each. Mango used Windows and
the RTX 4060. Silver used Xvfb, xrandr and Mesa llvmpipe on Linux.
The Silver software renderer supplies compatibility evidence only.
No test here covers every mod combination or a remote multiplayer session.

## Reproduction

Use the [private driver setup](renderer.md#replay). Run from the Boron
checkout with JDK 21. The desktop driver targets Java 8 bytecode. The
pack clients here used Java 8. Keep all private inputs outside the
checkout. Prepare fresh marked disposable copies for every run.

* For advancing travel replace `-Dscene.travel=true` with
  `-Dscene.live=true` in both processes. Keep view 0, the two process
  roles and a fresh shared synchronization directory for each order.
  Use abbabaab first, then baababba. The verifier checks the first five
  poses across clients and three full images of the same frozen world
  at the end of each trip. It also checks clocks and drained jobs. A
  positive time delta means a slowdown. Timing is reported separately.
* For the wall and light scene use `-Dscene.field=true -Dscene.view=2`
  and the same stock fixture as travel, with a fresh copy per client.
  Require clean exits. The test intentionally edits these copies. Two
  stock runs disagreed after animated texture updates. Compare closed,
  slit and open views before the updates across clients. In all five
  states, compare original lists, the selected path and original lists
  again, with no intervening tick. All comparisons use exact RGBA bytes.
  A changed channel and a missing light series both failed calibration.

```sh
java src/playtest/graphics/Frames.java --live build/boron.jar \
  "$CONTROL1" "$CANDIDATE1" "$CONTROL2" "$CANDIDATE2"
java src/playtest/graphics/Frames.java --field build/boron.jar \
  "$FIELD_CONTROL" "$FIELD_CANDIDATE"
```

The other exercises use Linux with JDK 21 for compilation, GAME_JDK
pointing to JDK 8, and temporary space on /dev/shm. Supply at least one region
with two occupied slots for the interruption test. For native testing
the filesystem must allow loading a shared library. The save experiment
uses Clang, system libdeflate.so.0 and matching headers (DEFLATE_INCLUDE
can name their directory). SERVER_JAR selects the private original
Beta server. Set LAZURIA to the built loader checkout and CLIENT_LIBS
to the directory containing the launcher's library JARs. The explosion
observer uses the same setup as `./boron compare server arrow-explosion`
and requires a new output path outside this repository.

```sh
./boron check
./boron chamber chunks
./boron chamber visibility
./boron chamber terrain
./boron compare client basics
./boron compare server arrow-explosion
./boron lab client basics 2
./boron lab server arrow-explosion 2
./boron mango
./boron silver
p=src/playtest/performance/run.sh
bash "$p" masks "$REGIONS"/*.mcr
bash "$p" saves "$REGIONS"/*.mcr
bash "$p" wire
bash "$p" blast "$FRESH_OUTPUT"
```

Masks output pass, mode, posting time and total ns. Modes 0 through 3
correspond to scalar, rows, parallel scalar and parallel rows. The save
columns are pass, mode, chunk count, normalized CPU ms and region bytes.
Mode 0 uses the original writer. Ignore negative warm-up passes. Wire
reports sink bytes, writes and CPU ns, then separate loopback durations.
The connection line describes the game's own output buffering. The
explosion command requires both the Worldline verdict and the observer
lines. It builds a separate instrumented JAR in its private directory.
None of these drivers or tools are bundled in the mod.
