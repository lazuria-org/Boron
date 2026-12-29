# One session handle across an incremental save

Measured on December 28, 2026. This extends the [provider batch](ownership.md).
The aim is to remove a second file open while keeping all 49 live checks.
There is no frame deadline guarantee.

## Two original spikes

In the earlier StationAPI route, two of 48 scheduled autosave movements
exceeded 100 ms. The scene log has the frame, GC and allocation counters.
The nested method timers have the simulation, save and storage intervals.
Match them by launch, lap and frame. Do not add nested times.

| Launch, lap, frame | Frame ms | Movement ms | Save ms | Session ms | Region writer ms | GC count |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 5B, 2, 120 | 148.23 | 136.85 | 128.79 | 78.37 | 0.82 | 0 |
| 8B, 1, 60 | 111.31 | 103.73 | 94.72 | 39.32 | 1.21 | 0 |

Each saved 24 chunks with 49 checks and no inbound chunk reads. After
subtracting the checks, the save still took 50.41 and 55.41 ms.
The original trace does not separate individual opens. It cannot
identify the driver, the device or the precise system call that stalled.
Three distinct counts matter here. The previous build had two slow
movements, three slow frames with autosave and six slow frames overall
in 11,520 measured frames. All three counts use a strict 100 ms threshold.

Follow-up probes separated the first check, first provider check, rest of
batch, metadata, compression and region calls. In one instrumented run,
a 103.02 ms movement had only 15.89 ms of checks. A 10.52 ms young GC
overlapped that save. Concurrent host load varies between launches.
A separate 401-sample file experiment gave p99 of 14.26 ms for a single
Java open, read and close versus 15.58 ms using a fresh native handle.
Changing the function used for an isolated open was not a reliable fix.

## Scope and lifetime

The storage constructor prepares the existing compression spare, the
calling thread's write buffer and, where available, both native entry
points. This moves work to storage initialization. The spare stays
bounded to one idle buffer. No world file is opened by preparation.

The world hook checks the method signature, both save messages and
the final provider invocation. It declines ambiguous shapes or existing
exception handlers. Only an incremental save with no progress callback
and the expected concrete provider can start the combined scope. The
first read consumes its permission. Only the same provider instance on
the same thread at the next depth can take the remaining 48 reads.
Other callers use ordinary opens. Standalone provider batches retain
their original 48-read limit. The provider and world both have cleanup
on early return and exceptions.

Each successful read still checks file identity on both sides of a
fresh eight-byte read. The game compares the result. A change or read
failure disables reuse and retries through the game reader. There is
no cached owner, asynchronous publication, delayed tick or altered
save frequency. The shared handle can stay open during level metadata
output as well as chunk output. Programs requiring exclusive access
may have to wait for that interval to end.

`BORON_SESSION_WORLD` means the outer method matched. It does not
establish that every provider matched or that the DLL was loaded.
The client mappings are `fd` and `ok`, the server mappings are `dj`
and `he`. StationAPI uses `class_18` with `class_326`. The dedicated
StationAPI provider `class_79` retains the provider-only path.
Classic with ModLoader skips the world and storage hooks.

## Windows file test

Run the [three-arm SessionLab](ownership.md#file-experiment). The table
compares the provider-only and combined paths within each run, in ms.
Each JAR had 101 measured batches per arm after eight warmups.
Native read counts were 0, 4,848 and 4,949 for stock, provider and
combined respectively.

| JDK and JAR | Provider median | Combined median | Provider p99 | Combined p99 |
| --- | ---: | ---: | ---: | ---: |
| 21 StationAPI | 1.33 | 1.11 | 5.22 | 2.65 |
| 21 Classic | 1.26 | 1.03 | 4.89 | 2.79 |
| 21 Lazuria | 1.37 | 1.10 | 4.38 | 4.70 |
| 8 Classic | 0.95 | 0.91 | 4.55 | 5.51 |
| 8 Lazuria | 0.99 | 0.95 | 3.82 | 5.24 |

Java 8 used JNI diagnostics. The medians improved. The p99 results
are mixed and include regressions. These are file tests, not server
tick or rendering benchmarks.

## Windows game route

A is the previous StationAPI JAR. B is the combined scope and preparation.
Both run with StationAPI 2.0.0-alpha.6.5, Aero, JDK 21, Serial GC, three
active JVM processors and a 960 × 540 window on the same RTX 4060.
Each process gets its own copy of an already converted test world.
One launch has three laps, each with 180 warmup and 960 measured
movements. The timed set is all four scheduled saves per measured lap,
including the first one. No chunks were generated or populated.

- A `b3826550dde21a0b36d67064cf67f561f8a143ad3d902a38192f048759233ece`
- B `16d5ecae4cd4313c002eb677035e08c28a0f4b2b05a4b8e19029b19c19e69c39`

The first series ran ABBA BAAB with the same timers as the original
study. Each arm includes 48 autosaves and 11,520 frames. Percentiles
use nearest rank. Frame includes drawing. Movement excludes it.

| Milliseconds | A median | B median | A p95 | B p95 | A max | B max |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Ownership | 2.55 | 2.12 | 17.69 | 5.55 | 31.49 | 12.08 |
| Save | 23.16 | 20.96 | 60.33 | 58.31 | 75.08 | 76.40 |
| Movement with save | 32.57 | 29.75 | 77.59 | 74.71 | 89.74 | 89.48 |
| Frame with save | 40.40 | 37.32 | 88.98 | 82.44 | 98.22 | 104.94 |

Neither arm had a movement above 100 ms. B had two complete frames
above 100 ms, A had none. B's first was 104.94 ms at lap 1 frame 60
of launch 3 with 5.55 ms of session checks and 9 ms of GC. Its second
was 100.68 ms at lap 1 frame 780 of launch 5 with 4.97 ms of checks
and no GC. The latter included 12.07 ms in the region writer. Even
removing the checks entirely would leave little frame budget. A faster
session path does not establish the elimination of all visible pauses.

The reverse series ran BAAB ABBA. It used additional timers, so its
comparison is separate. Each of 48 scheduled saves per arm logged
49 checks, 24 region writes and 24 closes. The native reader served
exactly 48 checks per A save and 49 per B save. The second ownership
check fell from 0.470 to 0.054 ms at the median and 3.96 to 0.11 ms
at p95. File identity validation still ran twice per native read.

| Milliseconds | A median | B median | A p95 | B p95 | A max | B max |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Ownership | 2.81 | 2.06 | 9.04 | 4.30 | 19.64 | 6.53 |
| Save | 22.35 | 22.67 | 56.93 | 48.54 | 70.54 | 51.91 |
| Movement with save | 33.58 | 30.03 | 70.26 | 60.55 | 81.47 | 76.16 |
| Frame with save | 41.15 | 37.05 | 77.72 | 68.51 | 87.01 | 81.70 |

In this reverse series no autosave frame exceeded 100 ms. Three other
frames in A exceeded the threshold, including a 1,276 ms frame. Those
three had no observed save, ownership check, region access, generation
or GC. Movement thread CPU time was at most 15.63 ms. The timer cannot
distinguish waiting for a thread, a driver or another resource. Do not
credit the new save path for their absence in B.

Across the two series, the combined descriptive p95 for checks was
13.21 to 5.24 ms. For all 96 frames with autosave per arm the median
was 40.81 to 37.28 ms and p95 was 83.52 to 81.70 ms. The number above
100 ms went from zero to two. The old pair of slow movements did not
recur even in the control. The evidence supports reducing check time.
It does not establish an upper bound or a lower rate of rare stalls.

The other major costs include StationAPI palette compaction, serialization
and zlib compression. A separate flight recording had only 40 execution
or native samples in autosave, too few to estimate their exact fractions.
The reverse-series B median for closing all 24 sector streams was 8.14 ms,
including their region writes. The provider spent a median 9.35 ms
outside session checks and stream closes. This includes mod work,
scheduling and any JVM pauses. A synthetic run of 192 mixed 4-bit sections
spent a median 1.40 ms in StationAPI compaction after warmup. These
observations do not justify changing mod palettes or skipping callbacks.

## Extended file replay

Three additional runs per edition and JVM rotated the order, without
JNI diagnostics. Each row pools 303 observations per arm. Median and
nearest-rank p99 are in ms. Both Java 8 p99 reversals relative to the
shorter runs show why one noisy maximum should not set a release budget.

| JDK and JAR | Provider median | Combined median | Provider p99 | Combined p99 |
| --- | ---: | ---: | ---: | ---: |
| 21 StationAPI | 1.42 | 1.15 | 7.24 | 5.98 |
| 21 Classic | 1.40 | 1.17 | 5.71 | 5.63 |
| 21 Lazuria | 1.48 | 1.17 | 9.45 | 6.30 |
| 8 Classic | 1.04 | 0.95 | 8.04 | 6.31 |
| 8 Lazuria | 1.02 | 1.06 | 9.31 | 8.59 |

## Compatibility checks

- Session scope tests exercise normal and exceptional exits, a changed
  provider, nesting, wrong shapes, progress callbacks, full saves,
  truncation and same-size, same-timestamp replacement between phases.
  They ran on Windows Java 8 and 21 and on the Java fallback. A second
  JVM also replaced, edited or removed the lock between phases on each
  edition. The next read observed the change. After each release, a
  fresh exclusive reader succeeded.
- The original region format and Boron decoded the same payload for
  each of 10,848 records in the 16 route copies. Within each series
  all occupied coordinates matched. Separate game runs can produce
  different worlds.
- Worldline client basics and server arrow-explosion matched the
  original. Both candidate repeats on each side logged the world hook
  on `C_64041439`, storage on `C_68019318`, and the provider hook on
  `C_85221634` for the client or `C_27018031` for the server.
- Five Linux server boots reopened all 961 overworld and 614 Nether
  chunks per host, plus 625 in the additional StationAPI dimension.
  The three Windows Java 8 boots used the original server, Classic
  agent and private overlay. All three reopened 961 overworld and
  621 Nether records at the same coordinates. Both Windows candidates
  reported native reads. These are separate fixtures.

- The Windows desktop suite matched 24 views and 11 movement checkpoints,
  three cross-client field views and five frozen comparisons per client.
  ModLoader and Forge image and light checks passed. Each frozen
  conversion matched 784 decoded payloads.
- MangoPack matched all 48 delivery rows at 240 ticks in both campaigns.
  In the first, without Boron the downward chest transfer was first
  observed at ticks 176 and 177 on the two hosts. Boron observed 176 in
  both runs. The original control was unstable and the campaign remained
  unresolved. A fresh complete run without reduced scheduling priority
  passed with stable registries, identical deliveries and matching first
  observations. Both used Serial GC and tier 1 compilation.
- The first SilverPack control timed out during world preparation. With
  Serial GC and tier 1 compilation the second Boron host reached ready
  but timed out before shutdown. A fresh four-host replay with those
  JVM settings and the same input hashes passed with a private 900 s
  watchdog instead of 360 s. The repository timeout remains unchanged.
  Startup, listing, save and stop observations matched. All four fresh
  worlds reported zero conservation violations. Item totals varied.
  Neither pack installed the bounded provider hook. Their runs test
  compatibility and do not measure accelerated session reads. No remote
  guest was connected.

Local timings and verification logs are under `build/tail-2812/`.
The game, pack fixtures, probes and test worlds stay outside the checkout.
