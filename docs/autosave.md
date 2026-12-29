# Autosave compression

These numbers isolate the compression change. See [session checks and disk
writes](session.md) for the subsequent region writer change and timings.

The client and server still serialize and publish each slot synchronously.
A compressed record must finish in at most 4,090 bytes to replace the
stock stream. The five-byte header and Beta's sector accounting leave one
byte unused. If a trial fills the buffer without finishing, none of it
goes to the sink. The original compressor receives the entire input.
Session checks, event order, save frequency, compression format and the
original region writer all stay in place.

## Choosing the trial

The previous estimator rejected all 96 records from four successive
StationAPI saves in the desktop fixture. Packed sections can have many
byte transitions while still being short and compressible. Count changes
between adjacent bytes at positions 1, 6, 11 and so on. These thresholds
only bound speculative work.

| Raw size | Sampled changes | Trial |
| --- | --- | --- |
| Through 64 KiB | 0–1,152 | zlib level 1 |
| Through 64 KiB | 1,153–1,363 | zlib level 4 |
| Over 64 through 128 KiB | 0–900 | zlib level 3 |
| Other | Any | Stock |

Each checked-out buffer owns one deflater. After a level switch zlib may
use its first call to change parameters. A second call can use any room
left in that same buffer. The writer only publishes a finished member.
There is still one shared spare and no asynchronous queue. Outliers can
pay for an unsuccessful attempt before using the stock stream.

## Verification

- `./boron test` exercises threshold transitions on a reused compressor,
  incompressible and misleading estimates, flush, failures, nested output
  and concurrent callers.
- `./boron chamber saves` rewrites disposable regions on the two original
  Beta JARs. It compares the on-disk image before close, reopens the result
  with the original reader and checks the payload, slot map and file size.
  It also runs offline preparation and the Worldline compression Chamber.
- The Worldline driver exercises 128 cohorts of 14 sizes. It decodes each
  stream and checks that a valid member with a trailing byte is rejected.
  `./boron verify-dist` exercises this Chamber and Lab against each edition.
- `./boron bench saves` compares 24 synthetic payloads per sample with
  Java's stock deflater. Each sample must inflate to the expected bytes.
  Decoding and comparisons are outside timing. This excludes disk access,
  serialization and session ownership checks.

## Worldline on December 28, 2026

The installed Worldline 3 SDK ran the compression workload in 12 fresh
JVMs per edition, alternating reference and candidate in ABBA order.
Each arm includes 606 measured batches after warmup. Times are per
24-record batch in milliseconds. The reference uses the stock Java zlib
stream, not the previous Boron release.

| Distribution | Stock median | Boron median | Stock p99 | Boron p99 |
| --- | ---: | ---: | ---: | ---: |
| Lazuria | 13.53 | 6.63 | 18.77 | 9.50 |
| Classic | 13.20 | 7.13 | 18.40 | 11.37 |
| StationAPI | 12.00 | 6.40 | 18.20 | 9.30 |

All editions passed the 128-cohort Chamber twice with zero differences
and 128 cohorts detecting the trailing-byte mutation. The Lazuria
client `basics` and server `arrow-explosion` comparisons matched the
original game. Worldline 3 `85e0da3` then ran two Lab rounds per side.
All four comparison verdicts per side passed, both receipts verified and
the activation logs identified `net/minecraft/unmapped/C_89060550` as
the transformed region writer. All three production JARs differ from
the previous ones only in the contents of `dev/boron/SectorStream.class`.

MangoPack Volume 3 matched all 48 delivery rows and first transfer
ticks across two solo and two hosted runs per arm at 240 world ticks.
SilverPack matched host startup, list, save and stop twice per arm.
Both packs logged `BORON_READY client` and `BORON_REGION qj` in each
candidate run. These were headless checks without a remote guest.

The standalone server fixture read the original region files after
save and stop. It matched the occupied coordinates of 961 overworld and
617 Nether chunks per host for Classic (agent and local) and StationAPI,
plus 625 DIM1 chunks for StationAPI. The independent server fixture
checks readable compounds and occupied slots. The byte comparisons use
the separate region tests.

In a separate dedicated-server replay, four fresh Java 8 JVMs per version
ran 170 ticks of `arrow-explosion` on CPUs 0 through 3. We took the
median of ticks 40, 80, 120 and 160 per JVM, then the median across the
four JVMs. Save wall time was 18.06 ms on the previous Boron and 17.96 ms
on this build. Tick-thread CPU time was 17.48 and 17.45 ms. Treat this
as a tie. The eight traces matched. Each run matched all 4,096 slot
occupancy checks across four regions, all 95 NBT records and all 95
decompressed payloads. The files occupied 458,752 bytes per run.

## Desktop observations on December 28, 2026

The private fixture used the previous StationAPI distribution from Boron
6aaeb1e and the replacement stream on the same runtime. Windows, RTX 4060,
960 × 540, JDK 21, Serial GC, three active processors, StationAPI
2.0.0-alpha.6.5 and Aero a7a5027. A fresh copy of the prepared seed 777777
world was used for each launch. One dispatch callback draws 72 animated
model placements, without machine simulation. Each lap takes 960 frames
to go 80 blocks out and back. It advances one tick every six frames.
Each of three laps starts with a separate 180-frame moving warmup. Laps
start at world times 32, 222 and 412. The clock determines the four
save frames per lap. Timing includes all 24 scheduled saves per arm,
including first saves and GC. The two controls bracket two candidates.

| Median duration or count | Previous | Adaptive |
| --- | ---: | ---: |
| Simulation on save frames | 29.91 ms | 23.47 ms |
| Full save frame | 34.30 ms | 27.64 ms |
| Save frames over 33.33 ms | 14 of 24 | 5 of 24 |
| Full save frame on laps 2 and 3 | 32.77 ms | 26.17 ms |
| Over 33.33 ms on laps 2 and 3 | 7 of 16 | 0 of 16 |
| Worst save frame | 54.49 ms | 47.19 ms |

This first route measured the compact policy before raising the long-record
cutoff from 818 to 900. All 96 separately captured save payloads fit the
short class. This run used a private replacement of the stream classes.

The repeat used a complete Windows build of StationAPI Boron in the
reverse order, with candidates first and last. Its classes matched the
final Linux build byte for byte. Only the JDK manifest differed. Disk
maintenance overlapped these measurements. The previous build had an
outlier of 125.88 ms. Do not infer a general worst-case bound.

| Packaged repeat | Previous | Adaptive |
| --- | ---: | ---: |
| Median simulation on save frames | 28.49 ms | 26.17 ms |
| Median full save frame | 33.75 ms | 31.60 ms |
| Save frames over 33.33 ms | 12 of 24 | 8 of 24 |
| Median full save frame on laps 2 and 3 | 31.66 ms | 27.43 ms |
| Over 33.33 ms on laps 2 and 3 | 5 of 16 | 3 of 16 |
| Worst save frame | 125.88 ms | 58.95 ms |

A second packaged series used the final distribution with controls
first and last after disk maintenance. Worldline jobs were running in
WSL. Both arms were slower and the JVM medians varied widely. The
median save frame fell from 50.86 to 40.82 ms in this series. Frames
over 33.33 ms went from 24 to 16 out of 24.

Pooling both packaged series gives four launches per version. The first
prototype trial above is excluded. Each launch contributes 12 save frames
from the same world, so the frames are correlated. These are observations
on a shared machine. The improvement in each series is more informative
than an exact percentage or a maximum across launches.

| Both packaged series | Previous | Adaptive |
| --- | ---: | ---: |
| Median simulation on save frames | 33.50 ms | 27.75 ms |
| Median full save frame | 41.50 ms | 33.05 ms |
| Save frames over 33.33 ms | 36 of 48 | 24 of 48 |
| Save frames over 50 ms | 17 of 48 | 11 of 48 |
| Median full save frame on laps 2 and 3 | 37.30 ms | 30.52 ms |
| Over 33.33 ms on laps 2 and 3 | 21 of 32 | 11 of 32 |
| Worst save frame | 125.88 ms | 75.92 ms |

The slowest new frame had 69.55 ms of simulation and 0.94 ms of Aero
callback time. The GC counter reported zero milliseconds on 21 of the
24 remaining save frames over 33.33 ms. Frame timings cannot separate
file opens, serialization, compression, writes and scheduling delays.

The previous implementation used the standard stream on all 96 captured
records. The new policy used a one-sector alternative on 87. Both original
readers recovered all four batches, with identical offsets and file sizes.
Compressed bytes can differ. In a separate 784-chunk vanilla replay the
new long-record policy changed 546 streams compared with the stock files
instead of 411 and preserved every payload and sector count. Median
compression cost normalized to 24 chunks fell from 9.62 to 8.43 ms across
two processes per arm with four timed passes each.

The first save can still interrupt rendering. The tests do not establish
a 16.67 ms frame budget, identical performance across packs or recovery
from power loss in the middle of an original region write.

The local measurements, Worldline receipts and pack comparisons are in
`build/autosave-2812/`. The original game, private world fixtures and
captured chunk payloads stay outside the checkout.
