# Two sources of stalls in Beta 1.7.3

For the resulting implementation, paired runs and limits see
[synchronous saves and new worlds](saves.md).

Measured 2026-12-27. Keep the current renderer. Investigate periodic
saves on both sides and first visits to terrain on the side running the
world. In a remote game the host owns the world. Neither experiment
establishes the cause of a particular player's stutter, mouse jump or
visual flicker.

## StationAPI travel with Aero, December 29

Three disposable Windows runs used a GeForce RTX 4060 at 960 by 540,
Java 21, StationAPI 2.0.0-alpha.6.5, the Aero core and LWJGL jars
from `4e70fa7` and the Boron StationAPI distribution from `f8f5007`.
Each lap contains 960 measured frames and 160 ticks. Initial startup,
warmup and queue drains between laps are outside the table.

| Run | Frames | Median ms | p99 ms | Worst ms | Frames at least 100 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| A | 11,520 | 5.80 | 19.01 | 277.12 | 1 |
| B | 11,520 | 4.67 | 17.23 | 78.01 | 0 |
| C | 21,120 | 4.11 | 14.48 | 69.89 | 0 |

In run A, lap 12 frame 162 spent 273.64 ms inside simulation. It
recorded 0.99 ms in the render callback, 0.91 ms in the update and no
GC. The chunk counters did not identify an expensive generation call.
The same lap in B peaked at 24.25 ms. Run C captured 132 seconds of
JFR data but did not reproduce the outlier. That recording cannot
establish what happened in A. The runs exercised the same code under
varying load. They do not establish a speedup or a bound.

Run Worldline against the same lap in fresh sessions. Keep the raw
TSV files, pass markers, JFR and input manifests private.

    ./wl stalls A/scene12.tsv --repeat B/scene12.tsv --limit-ms 100

### Follow-up and automatic capture

A further 112 laps on the same route on December 29 used the StationAPI
distribution with SHA-256 `3dfdf0bda787745a17a9a5de635270a24d790284e27de317d85f9c0fd8c9b9da`.
Worldline read all 112 individual trace files. The 107,520 frames had no
repeat at or above 100 ms. Lap 12 of F peaked at 28.68 ms. The original
277.12 ms event remains unexplained. A zero increase on the original
movement thread CPU counter is inconclusive at its sampling resolution.

| Run | Frames | Median ms | p99 ms | Worst ms |
| --- | ---: | ---: | ---: | ---: |
| D | 42,240 | 3.69 | 13.00 | 52.42 |
| E | 38,400 | 4.49 | 14.41 | 66.15 |
| F | 26,880 | 3.92 | 13.68 | 77.18 |

Run F also loaded `src/playtest/performance/FrameFlight.java` in the private
Java 21 Playtest process. Compile it with ASM 9.10.1 on the class path,
package the resulting classes with `Premain-Class: FrameFlight`, pass the
agent with `-javaagent:` and expose its JAR to the same loader as
`AeroClient`. Require both `PLAYTEST_STALL watching movement` and
`PLAYTEST_STALL recording movement` before accepting the run.

The agent watches the private driver's movement call. A movement taking
at least 100 ms in a 960-frame lap triggers a JFR snapshot and a table
of frame numbers, UTC end times, elapsed times and thread CPU times at
the end of that lap, before the fixture halts the JVM. The recording
retains up to 60 seconds and 64 MiB. Long render-only frames still need
the ordinary frame trace. Run `bash src/playtest/performance/frame-flight.sh` on Linux or WSL
with JDK 21 and the distribution dependencies. This calibrates the agent
on a disposable driver that sleeps 140 ms at movement 162 and halts
after one lap. The capture
retained the sleep event and measured 140.52 ms. The agent ships in
none of the distributions.

## Client experiment

Eight fresh Windows JVMs ran the original client with LazuriaLoader.
Four also loaded Boron. None loaded Aero. The driver used disposable
worlds outside any player installation. Each process recorded 120
ticks and 720 frames. The table gives **tick duration in milliseconds**
from Java Flight Recorder. Each cell is one observation.

| Run | Loader at 36 | Boron at 36 | Loader at 44 | Boron at 44 |
| --- | ---: | ---: | ---: | ---: |
| Regular route | 236.90 | 207.01 | 9.60 | 5.52 |
| Start moving eight ticks later | 5.90 | 4.05 | 157.55 | 153.93 |
| Remain stationary | 6.06 | 4.69 | 6.45 | 6.07 |
| Regular route with previously saved regions | 7.12 | 6.16 | 3.84 | 7.54 |

**The first large spike followed position.** The player first reached
Z = 80.35 on tick 36 or 44 depending on the start. In all four cold
observations, 25 to 29 simulation-thread samples included the overworld
generator. Stacks included chunk loading, terrain population, height maps
and ore placement. No region write or session-file read appeared in those
ticks. A 14.59 ms GC pause overlapped the 236.90 ms tick. The other
three had no recorded GC pause of at least 1 ms.

On a second lap in the same process the corresponding ticks took
3.52 to 6.53 ms. A separate loader-only run traversed the route and
requested a full game save. For the last row two fresh JVMs used
disposable copies of the starting fixture with only those region files
substituted before startup. This preserved the initial clock. It changed
the region contents, including possible simulation changes. It is a
diagnostic comparison using throwaway data only.
With Boron, the whole frame at tick 36 went from 212.14 to 12.69 ms.
The cost of preparing the terrain is outside that interval.

**The other spike followed the clock.** The 24 ticks at times 40, 80
and 120 each recorded 49 reads of session.lock and writes to region
files on the tick thread. The other 936 ticks recorded neither. Median
tick duration was 54.86 ms during saves and 5.09 ms otherwise. Seventeen
of the 24 save ticks took at least 50 ms. A stationary player still saw
save ticks of 46.03 to 57.74 ms. Recorded read durations do not include
the entire cost of opening, validating and closing the file. The
[earlier nested probe](render-tail.md#session-ownership-checks) timed
that larger operation. Do not sum nested costs.

The same timing pattern appears in the previous travel logs without
Flight Recorder. All 12 frames aligned with the expected save cycle in the
two Boron processes exceeded 50 ms. Those runs were under variable
load. The new recordings add direct evidence of file operations.

## Dedicated server

A fresh analysis of the [earlier 600-tick replay](frame-and-tail.md#the-longer-replay)
used four profiled JVMs per arm, 4,800 ticks in total. In each arm,
20 of the 28 slowest ticks (seven per JVM) were on the save cycle.
The server with Boron had a median of 28.26 ms on save ticks and
0.92 ms on other ticks. The loader had 27.59 and 1.18 ms respectively.
The p99 comparison remains inconclusive. The first explosion is also
expensive. No new server build, remote guest or network was tested here.

## Decisions

1. **Prioritise the save path.** Measure serialization, compression,
   file opens and region writes separately on a real pack and a quiet
   host. Preserve session checks, callback order, error reporting,
   interruption recovery and the amount of state at risk. [OptiFine](https://optifine.net/home)
   exposes the save interval. [Paper](https://docs.papermc.io/paper/reference/world-configuration/)
   limits chunks saved per tick. These are useful comparisons but
   deferring a write can change the state recovered after a crash.
   The [native compressor trial](optimization.md#live-server-save-check)
   did not give a repeatable end-to-end improvement.
2. **Test offline preparation on new worlds.** Use the original generator
   with the actual mod set and a declared area. [Chunky](https://github.com/pop4959/Chunky/wiki/Pregeneration)
   illustrates area selection. [Calcite](https://github.com/ellipog/calcite/blob/main/docs/pregen.md)
   documents why generation order matters. Before any default change,
   compare terrain, ores, structures, lighting, entities and persisted
   data after reopening. This belongs in a separate world preparation
   workflow unless exact behaviour can be demonstrated.
3. **Close the renderer round.** [Halite](https://github.com/VinTeRuS/halite)
   and [SmoothBeta](https://modrinth.com/project/smoothbeta) address terrain
   work. These traces put the long intervals inside simulation. Moving
   more rendering work to background threads would not remove those
   intervals. [C2ME](https://github.com/RelativityMC/C2ME-fabric) is a
   useful reference for parallel generation and I/O. The current Beta
   mod callbacks lack a general thread-safety guarantee. No scheduling
   change or new runtime dependency follows from these trials.

## Measurement details

- Boron product commit `8464242`, SHA-256
  `b20e67fe632c5cc299b18b1b432a775b1a92263018b84612d27b9d091614401f`.
  The loader hash starts with `02106020b413`. Windows, RTX 4060,
  driver 610.88, Temurin 21, four JVM processors, Serial GC, 1920 by
  1080. JDK 21 instrumentation lived in a private copy of the test driver.
  The released mod still targets Java 8.
- Use the [desktop fixture](renderer.md#replay), seed 777777, X = 0.5,
  Y = 91. Start at world time 6 after setup. Repeat the active 360-frame
  path twice per process with one tick every six frames. For zero-based
  frame i use Z = 0.5 + 40 × (1 − cos(2π × max(0, i + 1 − delay) / 360)).
  The delays are 0, 48 or 360 frames. Record a custom event around the
  original client tick. Sample execution and native stacks every 2 ms,
  record file reads and writes with zero threshold and GC pauses of at least
  1 ms. Costs include profiling and host scheduling. This is an accelerated
  simulation clock. Live gameplay has a different pace.
- The verifier checked the installed archives, 960 tick events, 5,760
  frame rows and two frozen image triplets in each process. The images
  agree with bracketing original draws in the same world. This cannot
  rule out a transient visual issue between captures.
- The private machine's ignored `build/stalls-b20e67f/` holds event
  summaries, hashes and reduced frame data. The recordings and worlds
  stay outside the repository.
