# Ordered terrain batches and long frames

Measured on 2026-12-27. The [previous Boron](optimization.md) has SHA-256
`23c56cf390d242529c58ece0e0b8c7b5e47aaf4d948248d07be27552dd68ac3d`.
The six-buffer build has SHA-256
`b20e67fe632c5cc299b18b1b432a775b1a92263018b84612d27b9d091614401f`.
Both used the same desktop loader
`02106020b4133506b06de8afe5a719435dd6745d68f60e99fa4f44212a3f9d07`
and the current test driver. Game inputs, logs and images stay private.

## What changed

The compact renderer used to finish a multi-draw each time the next
layer lived in a different buffer. The new path keeps the same draw
order, including translucent layers. It binds each distinct buffer
once per run. Six units cover the existing limit of 192 pages organised
in groups of 32. No larger allocation or extra vertex field is needed.

The spare component of each translation selects the buffer. The shader
uses the same selection for both a vertex and its optional full-precision
position. [Khronos specifies the draw index as dynamically uniform](https://registry.khronos.org/OpenGL/extensions/ARB/ARB_shader_draw_parameters.txt).
A run ends at the existing boundaries for original lists and custom
rendering. Boron restores the previous texture buffer bindings and
the active atlas unit. The indexed path keeps its own buffer changes.
The renderer still needs the [reviewed driver capabilities](renderer.md#driver-and-mod-boundaries).

The mixed counter counts runs that used at least two buffers. A run can
issue several multi-draws at the 256-layer limit. The stationary test
drew 4,358,951 layers in 29,341 calls and observed 14,670 mixed runs.
The test set six distinct binding markers before a frame and verified
all six afterwards. Removing that observation or zeroing mixed in a
copy of the log made the verifier fail.

## Frame measurements

Windows, GeForce RTX 4060, driver 610.88. The desktop driver now resets
the game's temporary box and vector pools at frame boundaries. Calling
the renderer directly bypassed that part of the game loop. Allocation
samples showed retained temporary geometry in the old test. Earlier
reports remain historical. Compare both arms using the same driver.

| Fixture | Reference | Six-buffer build |
| --- | ---: | ---: |
| 960 by 540, stationary | 250.8 FPS | 395.0 FPS |
| Stationary p99 | 9.91 ms | 6.61 ms |
| 1080p, paused travel, abbabaab | 212.1 FPS | 307.5 FPS |
| 1080p, paused travel, baababba | 207.7 FPS | 309.6 FPS |
| 1080p, ticking, abbabaab | 49.129 s | 15.571 s |
| 1080p, ticking, baababba | 18.666 s | 14.143 s |

The stationary control uses original lists in the same client. Boron
won 1,519 of 1,600 frame pairs. Both bracketing images matched at 24
views and 11 stops. The 1,200-pose sweep matched. Paused travel uses
a loader-only control. Both orders matched all 14 images and eight
rebuild counts per arm. The two controls also agreed. These rates
describe the whole mod on one pregenerated route.

## Isolating the submission change

The only change between installed builds here is product commit
`8464242`. With the corrected driver, the first two comparisons disagreed.
We kept both and added six fresh pairs. The following order is chronological.

| Pair | Schedule | Previous FPS | New FPS | Previous multi-draws | New multi-draws |
| ---: | --- | ---: | ---: | ---: | ---: |
| 1 | abbabaab | 331.8 | 311.7 | 1,188,533 | 79,328 |
| 2 | baababba | 319.0 | 325.3 | 1,189,050 | 79,573 |
| 3 | baababba | 290.0 | 292.2 | 1,193,102 | 79,845 |
| 4 | abbabaab | 329.2 | 330.0 | 1,188,544 | 78,067 |
| 5 | abbabaab | 304.0 | 310.3 | 1,188,646 | 78,085 |
| 6 | baababba | 311.3 | 340.3 | 1,219,948 | 78,953 |
| 7 | baababba | 317.6 | 319.9 | 1,220,552 | 78,050 |
| 8 | abbabaab | 310.5 | 319.5 | 1,188,795 | 79,366 |

Across 23,040 timed frames per build the pooled rate went from 313.66
to 318.04 FPS (+1.40%). Seven pairs improved. The median paired change
was +1.35%. The medians of 32 individual trip p99 values were 9.60 ms
and 9.12 ms. All 14 snapshots and eight rebuild counts per arm matched
in every pair. Counter totals include setup and warmup. Multi-draws fell
from 9,577,170 to 631,267 (93.4%). This saving applies to compact terrain
submission only. Frame rate also depends on work elsewhere in the frame.
The 6.1% loss in the first pair is a reason to keep the timing caveat.

To measure the path directly, two additional builds wrapped the call
to Scene.draw in a nanosecond timer. The cumulative intervals include
warmup, buffer collection, GL driver waits and any preemption within
that call. Over two fresh pairs the total went from 20.71 to 17.65 s
(12.35 to 11.16 s and 8.36 to 6.49 s). Across the measured travel slots
the instrumented builds went from 349.9 to 304.6 FPS and from 315.0
to 317.6 FPS. Both pairs matched all images and rebuild counts. Timing
the submission call cannot predict whole-frame throughput. The timers
are absent from both production builds.

A separate prototype reserved 128 pages per buffer up front. On one
trip comparison it reduced 1,188,014 calls to 78,698 but frame rate
fell from 327.9 to 318.0 FPS. Larger allocations stayed out.

## Why the longest frames still matter

Each ticking arm includes four trips. Each trip advances 60 ticks
in 360 frames, finishes outstanding rebuilds, draws 32 settling frames
and waits for completion. The five startup images matched across
processes. Once ticks start, independent clients can have different
animal populations. The driver freezes the world after each trip and
checks the image against original submission before and after. Every
completed pair matched in the same world.

The uninterrupted frame trace separates setup including world ticks,
drawing and waiting for GL completion. The last interval includes driver
and scheduling costs. The program prints the trace after the measured
work. The verifier recomputes motion duration, rebuilds, maximum and
nearest-rank p99 for every trip. It rejected a missing row, a repeated
index and a changed duration in separate copies of the evidence.

| Order | Reference p99 | Boron p99 | Scope |
| --- | ---: | ---: | --- |
| abbabaab | 110.3 ms | 39.8 ms | 1,440 motion frames per process |
| baababba | 24.1 ms | 25.0 ms | 1,440 motion frames per process |

These are pooled frame percentiles within each arm. The first reference
spent 30.0 seconds drawing, compared with 7.9 seconds for the second.
The host was under substantial concurrent load. Do not turn the first
delta into a performance estimate. In the second order Boron spent
1,992 of the slowest 15 frames' 2,118 ms in setup and ticks. Frame
latency remains variable. There is no p99 or minimum FPS guarantee.

### Session ownership checks

An earlier diagnostic trace attributed 1,263 of the slowest 15 frames'
1,380 ms to setup and ticks. Six peaks repeated every 40 ticks.
A separate instrumented run observed 49 session checks per 24-chunk save.
One 270.7 ms save spent 241.8 ms rechecking ownership and 1.57 ms writing
chunk data. These intervals are nested. That trace predates the driver
correction and motivates a file experiment only.

Run `bash src/playtest/performance/run.sh reads "$PRIVATE_DIRECTORY"`
from the checkout with an existing private directory on the target
filesystem. The workload opens an eight-byte temporary file afresh,
changes its generation between rounds and rejects missing files and
every short length from zero to seven. Three warmups precede 12 rounds
of 49 reads per method. Values are total milliseconds for 588 reads.

| Environment | FileInputStream | Files.newInputStream | RandomAccessFile | FileChannel |
| --- | ---: | ---: | ---: | ---: |
| Windows, JDK 21 | 685.4 | 711.9 | 906.5 | 1,498.8 |
| WSL, ext4, JDK 8 | 11.22 | 15.97 | 10.60 | 69.75 |

VMs, storage and background load differed. No replacement won consistently.
Caching a successful check or keeping a handle open could miss a replaced
file. Boron leaves the ownership checks, save order and files alone.

## Other experiments

- **Worker upload preparation.** A prototype moved the copy into direct
  buffers off the render thread, using twelve 256 KiB slots. The render
  thread retained all GL calls. The first reference had 25 outstanding
  jobs after the 32 settling frames. That failed run contributed no timing.
  On a fresh pair the time rose from 13.491 to 14.460 seconds. In reverse
  order it fell from 15.541 to 15.134 seconds. Only 5,147 of 19,245 uploads
  used staged buffers. The result did not justify another 3 MiB per scene.
  Game access, face emission and mod callbacks remain on the client thread.
- **Partial hiding.** A temporary wall snapshot covers 64 stationary
  pigs, five wall states and six camera positions. It is invalidated
  before every wall change and rebuilt after the scene settles. A padded
  box projected onto the known plane allows an omission only when every
  covered cell is solid. Sixteen of 30 views allowed partial suppression.
  Removing the whole group changed 14 views. Selective omission preserved
  every reference image while skipping 1,168 of 1,920 actor decisions.
  Over 960 frames the Boron fixture took 1,729 ms normally and 1,314 ms
  with the test filter. The loader fixture took 5,548 and 5,119 ms.
  Arbitrary renderers, shadows, camera offsets and stale world meshes
  have no such guarantee. The mod does not skip actors.
- **Lookup memoisation.** A diagnostic cache hit 388,780,690 times in
  495,802,405 reads. Aggregate drawing time rose from 6,116.8 to
  6,505.2 ms in that earlier experiment. It stayed out.

## Reproduction

Follow [desktop setup](renderer.md#replay) and the
[active and field fixtures](optimization.md). The regular checks keep
the loader-only control. To isolate two builds, replace the first arm's
installed Boron JAR with the previous build and leave the rest identical.
Collect fresh directories with the same driver for both arms and orders.

```sh
java src/playtest/graphics/Frames.java --against "$PREVIOUS_JAR" \
  --travel build/boron.jar "$A1" "$B1" "$A2" "$B2"
java src/playtest/graphics/Frames.java --against "$REFERENCE_JAR" \
  --live "$PROTOTYPE_JAR" "$LIVE_A1" "$LIVE_B1" "$LIVE_A2" "$LIVE_B2"
```

Use abbabaab first and baababba second. Both builds need matching hooks
and actual stream reuse. The two installed builds must differ and match
their supplied archives. A wrong reference archive failed verification.
These diagnostic commands report timing separately from fidelity.
The normal paused travel check still requires a gain in both orders.

## Checks on the six-buffer build

- A clean archive built the same JAR. `./boron check` passed. Both sets of
  Java 8 drivers and the JDK 21 offline verifier compiled.
- Terrain, visibility and chunks each matched 128 Chamber cases at seed
  173 and detected 128 planted differences.
- The basics client and arrow-explosion server comparisons matched the
  original game. Two Lab rounds on each side gave eight passing paired
  verdicts. Both receipt manifests verified. CPU pressure was high. The
  headless runs used a local pressure threshold of 85 and provide
  behavioural evidence only.
- MangoPack on Windows with the RTX 4060 and SilverPack on Linux with
  Xvfb and Mesa llvmpipe matched five mixed IC2 and BuildCraft section
  states and two game frames each. The stock shader stayed out. The
  software renderer is a compatibility check only.
- SilverPack completed two loader and two Boron host runs with matching
  startup, player listing, saving and shutdown. Two earlier attempts with
  C1 and serial GC timed out in the first loader control. The completed
  series used the default Java 8 compiler and collector settings. A
  temporary copy of the script allowed 900 seconds per launch instead of
  360. All four completed in under 360 seconds. The repository script
  and the required observations stayed unchanged.
- The first MangoPack attempt missed the exact observation tick in
  a loader control. The next full series matched all 48 paired delivery
  rows at tick 240 (12 routes per session, two solo and two hosted sessions
  on each side). The loader controls first observed four horizontal chest
  transfers at ticks 151 and 152. Both Boron hosts recorded 151. The
  Boron arm passed, but Worldline marked the loader arm unresolved. Host
  callbacks can skip a world tick. These observations alone cannot tell
  whether a callback or a transfer was late. No timing tolerance was used.
- A fresh MangoPack series repeated the entire control and candidate
  arms with the same C1 and serial GC settings. Worldline marked both
  stable and passing. All 48 delivery rows and first observed ticks
  matched. This repeat does not cancel the earlier unstable result.
  The host fixtures run without a connected guest. Remote multiplayer
  and other pack configurations need separate evidence.
