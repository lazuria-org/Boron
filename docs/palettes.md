# StationAPI section serialization

This change applies only to the Babric distribution on StationAPI
2.0.0-alpha.6.5. It operates during an ordinary synchronous save.
The region format, lock checks, save frequency, terrain renderer and
network protocol stay with their existing owners.

## What changed

- The packed-array loop can advance over full words in a 4,096-entry,
  four-bit section. It uses the palette's live remapping table and fills
  runs of repeated indices. The first word and words with an unknown
  index go through StationAPI's own loop. It still owns validation,
  lookup, insertion, the order of callbacks and their exceptions.
- The private section codec uses a shorter path for the canonical
  default state of an intermediary game block with no properties, an
  empty NBT prefix and a live registry name in the Minecraft namespace.
  The live block codec supplies the name every time. The writer builds
  a fresh compound and preserves the stable lifecycle. No palette, tag,
  ID or chunk is cached across calls.
- The original state codec decodes all states. It also encodes custom
  block classes, other namespaces, states with properties and other
  operations. The global BlockState codec is untouched. The two edits
  require matching method fingerprints. A foreign edit to either
  target leaves that method unchanged. An unrelated mod altering the
  semantics of a game block or its codec still needs an integration test.

Use [the distribution checks](distributions.md#dedicated-servers) with
the actual StationAPI and Babric libraries. The compile-only dependency
is the pinned DataFixerUpper inside the StationAPI archive. Keep any
local capture outside the repository.

## Windows route

A is the [previous session build](tail.md). B adds both changes.
The Classic and Lazuria JARs matched their preceding SHA-256 digests.

- A `16d5ecae4cd4313c002eb677035e08c28a0f4b2b05a4b8e19029b19c19e69c39`
- B `1ccd3375562e0613a075ad1a81f9b4e75baa28111cf3e1e6ea6cd21523890148`

The converted fixture, Aero, Windows JDK 21 with Serial GC and three
active processors, 960 × 540 on the RTX 4060 and three laps of 180 warmup
plus 960 measured frames follow the previous route. Each process starts
with a separate copy. Every timed autosave includes 24 chunk writes and
49 ownership checks. No generation or population occurred on the route.
The machine also ran other workloads. These are local observations.
A difference in elapsed time for the whole frame includes work outside
the serializer.

### Timed stages

The instrumented ABBA BAAB series includes 48 measured saves and 11,520
frames per build. The runs serialized 6,142 and 6,157 sections respectively.
Each row includes work in its children. Percentiles use nearest rank.

| Milliseconds per scheduled batch | A median | B median | A p95 | B p95 | A max | B max |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Palette compaction | 0.97 | 0.56 | 4.97 | 4.37 | 6.60 | 5.10 |
| Section codec | 4.27 | 3.86 | 22.44 | 23.10 | 29.85 | 31.22 |
| Chunk serialization | 5.21 | 4.94 | 24.44 | 24.98 | 31.24 | 33.19 |
| Full autosave | 22.91 | 20.02 | 50.89 | 56.76 | 78.61 | 62.60 |
| Frame with save | 42.76 | 37.51 | 72.79 | 83.89 | 99.67 | 95.10 |

Median thread allocations during chunk serialization fell from 1,969,952
to 1,583,632 bytes. The full save went from 3,791,672 to 3,412,780 bytes.
Both first-save warmup and individual scheduling delays matter. The
instrumented save p95 increased. A lower median does not bound rare stalls.

Two B frames exceeded 100 ms, both in launch eight, outside save frames.
Lap one frame 876 took 103.06 ms with 97.72 ms of movement and 15.63 ms
of measured movement thread CPU. Lap three frame 252 took 118.13 ms
with 43.78 ms of movement and 30.30 ms of display update. Neither logged
GC, chunk generation, population, a region read or a write. The thread
timer is coarse. It does not identify the source of a wait.

### Reverse run

In the BAAB ABBA series without the detailed serialization probes,
the two builds each ran another 48 timed saves in 11,520 measured frames.

| Milliseconds | A median | B median | A p95 | B p95 | A max | B max |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Full autosave | 19.91 | 20.20 | 65.04 | 52.34 | 155.55 | 72.90 |
| Frame with save | 36.46 | 33.82 | 91.18 | 73.61 | 204.15 | 96.66 |

One B frame took 114.38 ms at lap one frame 870 in the first launch.
It included 105.68 ms of movement with no recorded thread CPU increment,
GC or region traffic. The capture shows no section serialization in
any of these three frames. There were six A frames above
100 ms. Two included a save. The final A launch also logged 14,967
input polling warnings. Three successive frames outside saves in that
launch took over 100 ms. The table retains that run.

A replay of the final pair had no input warnings. Substituting both
replayed runs into the series gives median full saves of 21.03 vs
21.90 ms and median save frames of 38.65 vs 38.97 ms. The save-frame
p95 was 84.07 vs 84.99 ms. This does not establish a general improvement
in frame time. It also produced a B frame of 101.02 ms during ordinary
movement at lap three frame 888.

Across the 18 distinct launches including that repeat, 108 measured
saves per build occurred in 25,920 frames per build. A had two save
frames above 100 ms and B had zero. B's largest save frame was 96.66 ms.
Four other B frames exceeded 100 ms. Three were at frames 870, 876 or
888 in different laps. No save, region traffic or GC was recorded in
any of the four. The cause of the waits remains uncertain. These
results support keeping the smaller allocation footprint and faster
palette step. They do not demonstrate a stall-free client.

## Equivalence and isolated cost

The array fixture compares StationAPI's original class with a transformed
copy under an isolated loader. Its 370 generated cases exercise bit
widths, odd sizes, validation errors, preassigned indices, repeated words
and failures in both callbacks. Tests compare callback sequences and
partially written outputs. An inserted instruction must stop each patch.
The private replay adds 514 sections and their recorded output, covering
2,105,344 indices. All matched. To repeat the extra replay set
`BORON_PALETTE_CAPTURE` to the private binary. Each record contains
big-endian int values 4, 256 and 4096, then 256 packed longs and 4096
expected shorts.

- One Linux CPU replay of the captured sections with tracing palettes
  favored B in 36 of 40 paired iterations. This isolates compaction and
  includes callback bookkeeping.
- A private dual-encoder run compared the bytes and lifecycle of over
  4,000 actual state encodings. Of the first 4,000, 3,607 took the
  shorter path. There were no differences.
- The dedicated fixture tests tags against the live registry and original
  decoder. A separate paired microbenchmark over six passes through the
  97 states measured 503,040 vs 300,288 allocated bytes after warmup.
  Median CPU time for this isolated reflective loop was 0.474 vs 0.481 ms.
  The observed benefit for that writer is lower allocation. The earlier
  shorter warmup also favored A for isolated CPU time.
- All 18 Windows saves had 678 occupied slots with matching
  coordinates. All 12,204 reads matched the JDK inflater on their own
  payload. Live worlds can differ in entity data and section counts.
  The original StationAPI client also reopened a copy of B's last save
  without Boron and completed another lap.

## Following the two stalls outside saves

The two older 103.06 and 118.13 ms frames have no recording from the
time of the event. Their counters exclude the observed save path. They
cannot distinguish a driver stall from a scheduling delay.

On 2026-12-29 we repeated the same Windows StationAPI fixture at
960 by 540 with Aero, Java 21.0.13, three active processors, Serial GC,
180 warmup frames and 960 recorded frames per lap. The rebuilt StationAPI
artifact matched the prior one byte for byte. The first two processes
ran seven and ten laps. Their worst frames took 72.94 and 76.83 ms.
Both occurred at frame 60 of the first lap. Their main movement phases
took 67.47 and 71.59 ms, with at least 9.18 and 8.75 ms overlapping
GC pauses respectively.

A third process ran six laps under concurrent system load. Across all
23 laps, 22,080 measured frames had a median of 6.02 ms and p99 of
23.19 ms. Only lap one, frame 70 of the third run exceeded 100 ms.
The slow frame took 159.91 ms. Its movement phase took 0.023 ms,
the Aero callback 61.68 ms and display update 47.61 ms. The chunk
probe reported no work and the GC count was zero. JFR sampled the main
thread in an Aero buffer upload around 14 ms into the frame, the test
driver's glFinish at 76 ms and a buffer swap at 138 ms. These instants
are consistent with waiting on graphics. They cannot assign the entire
interval to one API or establish a fault in Aero. The test inserts
glFinish and therefore does not measure normal presentation unchanged.
No serializer change follows from this sample.

To repeat, start a profile recording in the desktop JVM, then use
`jcmd PID JFR.dump filename=/private/run.jfr` while it is still alive.
The test driver can halt before an exit dump completes. With JDK 21 run

    java src/playtest/performance/FrameWaits.java /private/trial/.minecraft 6 /private/run.jfr

Use the lap count for the same process. The report checks every row and
counts frames across all laps. It reports samples and guaranteed overlap
only within the recording window, allowing for the UTC clock's millisecond
resolution. The three windows contained 2,736, 4,845 and 5,405 complete
frames. An unattributed interval means no covered wait event was identified.
An unrecorded interval cannot rule out a wait.

## Regression checks

`./boron check`, `./boron chamber saves` and `./boron verify-dist`
passed with the local Worldline kit. The save Chamber reported 128
stable cases, zero differences and 128 detected mutations. The shared
workloads do not exercise StationAPI's codec. That requires the Babric
processes above and the independent host fixture.

The first validation attempt lacked the state audit witness. The
audit needed Babric's context loader during JVM shutdown. The corrected
test resolves the encoder and decoder through their own interfaces
and checks the live registry before reporting success. All five fresh
hosts then passed. The original region reader reopened the same slot sets
for both StationAPI variants across the overworld (961), Nether (616)
and additional dimension (625). All 97 registered states matched in bytes,
lifecycle and reference decode identity.

A second build using the DFU embedded in the StationAPI input matched
all three JARs byte for byte. The audit, captures and game libraries
stay outside the artifacts. The tests cover this version and these
registries. They cannot certify arbitrary mod stacks or guarantee a
frame-time ceiling. Local logs are under `build/palette-2812/`.
