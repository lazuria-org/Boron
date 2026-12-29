# What ran above 300 frames per second?

Local diagnostics, 2026-12-27. The same [Boron build](evidence.md) ran on
both sides of the game. All A/B comparisons use the same LazuriaLoader
within a campaign. Unless specified, A has no mod and B adds Boron.
Other builds and tests shared this Ryzen 7 7700. These measurements leave
the FPS benefit and the server tail verdict unresolved.

The private measurement bundle is under `build/frame-tail-20261227/`
on the test machine. It includes reports, observer sources and checksums.
No game files are required to read this record.

## A fixed view on desktop OpenGL

| Method | Loader alone | With Boron | Blocks above 300, A / B |
| --- | ---: | ---: | ---: |
| Four fresh clients per arm | 315.4 frames/s | 281.3 frames/s | 3 of 4 / 1 of 4 |
| Two resident clients, 12 blocks per arm | 362.4 frames/s | 356.6 frames/s | 10 of 12 / 10 of 12 |

Each number is the median of the per-block rates. The rates are completed
renders divided by wall time. The fastest stationary Boron block reached
431 frames/s.
Across the alternating run, pooling all frames and elapsed time instead
gives 330.9 and 342.8 frames/s. Even the direction changes with the
summary statistic. The median per-block p99 frame time was 5.17 and
5.47 ms in the alternating run.

- Windows, Temurin 21.0.13, LWJGL 2, NVIDIA GeForce RTX 4060, driver
  610.88, OpenGL 4.6. Hidden 1920 × 1080 canvas. VSync off, fancy
  graphics and ambient occlusion on, Advanced OpenGL off, stock Far.
- Every client used a copy of the same local Beta 1.7.3 save, seed 777777.
  Camera at (0.5, 92.62, 0.5), yaw 0°, pitch 20°. Finish chunk builds
  before timing. Render at partial tick 0.5 with simulation paused.
  Each measured frame ends with [glFinish](https://docs.gl/gl2/glFinish).
  This excludes display presentation, travel, live ticks and chunk rebuilds.
- Fresh order ABBA BAAB, 960 warmup and 2,400 measured frames per client.
  Resident order ABBA BAAB ABBA BAAB ABBA BAAB. Warm each client for
  720 frames, then draw 128 untimed and 900 timed frames per turn. Only
  one client draws at a time. Repeated blocks share one JVM per arm.
- All measured blocks reported 1,155 drawn sections out of 5,408.
  Framebuffer CRC32 was 679748094 at every measured boundary. Loaded
  entities varied slightly, with zero drawn. Both Boron transforms ran
  on B only. These checks cover a single fixed view.
- The [Halite report](https://www.curseforge.com/minecraft/mc-mods/halite)
  uses an Adreno 735 phone at 32 chunks. Its terrain batching, background
  builds and occlusion change rendering work. Boron still uses stock
  terrain submission. No Halite run was made here.

## Turning the camera

In a separate pair of resident clients, turn through 360° in 900 frames
at fixed pitch after the same warmup. Each arm took eight turns, in
ABBA BAAB ABBA BAAB order. The camera stays in place and game time
does not advance. Check the four cardinal views before the timed turns.

| Renderer | Median frames/s | Range | Median block p99 | Turns above 300 |
| --- | ---: | ---: | ---: | ---: |
| Loader alone | 369.3 | 172–418 | 5.45 ms | 6 / 8 |
| With Boron | 398.5 | 191–541 | 5.46 ms | 6 / 8 |

The corresponding frame checksums and draw counts agreed at the four
cardinal views and at the end of all eight turns. Across the 7,200
frames per side the aggregate rates were 305.3 and 338.4 frames/s.
This is a promising result in one view. The wide spread, one JVM per arm
and similar tail times argue for a quieter retest before claiming a gain.
No FPS was measured in a pack or on a phone.

## Why the short server p99 moved

Worldline used OpenJDK 8u514, Serial GC, one active JVM processor, two
compiler threads, WSL CPUs 4–7 and 196 chunk preloads. A temporary observer
recorded simulation thread CPU time, JVM class loads, collections and
compilation time around the usual tick spans. Measurement overhead and
other runnable processes affect the result. The 90-tick replay matched
the pinned arrow-explosion trace.

With only 90 ticks, nearest-rank p99 selects rank 90. The previous
54.23 → 68.86 ms compared the medians of four maxima per arm. Repeating
with the observer gave **31.70 → 36.24 ms**. Every A maximum occurred on
tick 40, every B maximum on tick 3. Worldline left both p99 and p50
unresolved at a 10% margin. Allocation still passed.

The first explosion took 25.95 → 36.24 ms wall and 25.22 → 29.81 ms of
thread CPU in that repeat. Both sides loaded 34 classes on tick 3 and
reported no collection during that tick. An extra paired probe delayed
the first arrow and TNT spawns to ticks 101 and 102. With Boron, tick 3
then took 6.62 ms and tick 103 took 36.74 ms. The loader control also
moved its spike. The event is expensive on first use. This does not
attribute the entire original difference to the cache, GC or the JIT.

Separate phase counters confirmed saves at ticks 40, 80, 120 and 160 in
a 170-tick run. Each saved 24 chunks. The two exploratory phase probes
completed both arms with matching trace bytes. Their wrapper then looked
for a standard report they did not produce. These are diagnostics only.

## The longer replay

A first attempt at 600 ticks was rejected. One method table accounted
for 5,487 of 5,488 reported samples. A forced shutdown during method
lookup reproduced the inconsistency. Worldline revision `85e0da3`
publishes a count together with its outcome under the same lock.
The reader still rejects partial tables. Discard the rejected campaign.

The replacement keeps the seeds and preloads, spawns 12 arrow/TNT
pairs 50 ticks apart at separate positions and records the periodic
digest every 600 ticks instead of every 50. This is a separate live
comparison. The original pinned 90-tick check remains independent.
Two rounds per arm include four instrumented and four clean starts.
Only the instrumented starts supply per-tick numbers.

| Metric | Loader alone | With Boron |
| --- | ---: | ---: |
| Median JVM p50 | 1.255 ms | 0.985 ms |
| Median JVM p99, nearest rank 594 | 31.23 ms | 31.96 ms |
| First explosion, median of 4 | 59.00 ms | 67.75 ms |
| Later explosions, median of 44 | 3.39 ms | 2.65 ms |
| Saves, median of 60 | 27.59 ms | 28.26 ms |
| Ticks ≥ 50 ms out of 2,400 | 8 | 10 |

All traces agreed for the new workload. At the 10% margin, Worldline
accepted tick p50 and both allocation comparisons. The p99 verdict
remained unresolved. The eight profiles accounted for 40,784 runnable
samples, including one explicitly recorded loss.

Twenty of the 28 slowest ticks on each side were saves, counting the
seven highest ranks in each JVM. First-use costs remain visible with
Boron. The 2.3% difference in the long-run p99 is not a bound on
regression. The machine was busy, the workload changed, and the
observed ranges overlap.

## What to optimize next

### Explosion reads

The first explosion's entity-damage phase called the block reader
20,391 times for 741 distinct coordinates. Of those calls 12,480 immediately
repeated the previous coordinate. The loader-only run had the same counts.
Just two calls queried density. [Paper's approach](https://docs.papermc.io/paper/reference/world-configuration/)
to entity lookups and the Beta block reads are different opportunities.
The counts bound possible reuse. They do not establish that a modded
read has no side effects, that the value stays constant or that a cache
would speed up the tick. No change to explosions was accepted.

### Saving regions

The larger opportunity in the long tail is the repeated save. A private
WSL x86-64 experiment used [libdeflate 1.19](https://github.com/ebiggers/libdeflate)
with one zlib stream per chunk, on the existing world thread. The local
server JAR supplied its region and NBT readers and writers. No world
logic, saves, native binaries or test hook are in the release.

**Isolated writes.** Parse 95 saved chunks from four regions, then serialize
the same tags through the stock writer or a whole-chunk buffer followed
by JNI and the game's region writer. Write to copies in RAM. Reopen,
compare every uncompressed byte, parse NBT and check empty slots outside
the measured interval. Rotate the variants for three warmups and 12
measured passes each. CPU is the median thread cost normalized to the
24 chunks observed per save.

| Path | Compression including copies | Serialization and region write | Total region bytes after overwrite |
| --- | ---: | ---: | ---: |
| Java 8 default | 17.00 ms | 18.60 ms | 458,752 |
| JNI level 6 | 7.20 ms | 8.09 ms | 466,944 |
| JNI level 7 | 10.41 ms | 11.55 ms | 458,752 |

The compression-only trial used the original serialized payloads and
four warmups. Reusing Java's Deflater gave 17.52 ms. The compressed bytes
differ with libdeflate. Both levels decoded to the original payloads.

**Live server.** Keep Boron enabled on both sides. Run the 170-tick
four-explosion workload in eight fresh JVMs, BAAB then ABBA. A uses
stock compression. B uses the isolated level 6 hook. Each JVM wrote
96 chunks across four saves. Timing covers the entire tick including
game work. Below are medians over four JVMs per arm. For save ticks
take the median of the four ticks within each JVM first.

| Metric | Stock | JNI level 6 |
| --- | ---: | ---: |
| Save tick, elapsed | 37.58 ms | 22.11 ms |
| Save tick, simulation thread CPU | 28.36 ms | 14.87 ms |
| p99 over all 170 ticks | 75.73 ms | 44.24 ms |
| Region bytes after the run | 458,752 | 462,848 |

All eight traces matched the independent paired run. The original server
reader found the same occupied slots in every save, with 95 of 95 payloads
identical to the control after decoding and valid NBT. The fresh-world
and overwrite tests have different sector allocation histories.

This is a small diagnostic sample on a busy machine. The p99 of 170
ticks is the second largest tick. These numbers do not qualify a release.
The single-thread test buffer has a fixed capacity. A real adapter would
need bounded handling for oversized chunks and I/O failures, interrupted
save/reload tests, native builds on the supported systems, and fresh
Mango and Silver checks before shipping.
