# Two sources of stalls in Beta 1.7.3

For the resulting implementation, paired runs and limits see
[synchronous saves and new worlds](saves.md).

Measured 2026-12-27. Keep the current renderer. Investigate periodic
saves on both sides and first visits to terrain on the side running the
world. In a remote game the host owns the world. Neither experiment
establishes the cause of a particular player's stutter, mouse jump or
visual flicker.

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
