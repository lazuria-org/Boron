# Reading stored chunks one sector at a time

Measured on December 28, 2026. The baseline includes the [buffered
inflater](reads.md), the [grouped writes](session.md) and the same
save interval. The new path changes how the game obtains the compressed
bytes of a stored chunk. It has no effect on generation or ownership.

## Passing the exact compressed range to the inflater

On December 29 the single-sector path began supplying the validated
zlib member directly to the JDK inflater. The private array stays live
until the stream closes. Input ends at the recorded payload length.
The regression test truncates the member while leaving the missing
checksum byte in the sector padding. The read must fail. Run
`./boron chamber saves` to check the boundary and rewrite controls.

A Java harness decoded 653 one-sector records from the disposable
seed 777777 server route. It compared each output byte to the ordinary
JDK decoder during 12 paired warmups. The next 40 pairs alternated
order. Both arms included inflation and reads from memory. Neither
arm included disk access, game logic, the NBT parser or network work.

| JVM | Previous median | Direct median | Previous p95 | Direct p95 |
| --- | ---: | ---: | ---: | ---: |
| Java 8 | 95.89 ms | 91.30 ms | 133.17 ms | 130.01 ms |
| Java 21 | 87.04 ms | 86.18 ms | 113.41 ms | 99.48 ms |

On this busy WSL host a second JVM or a different file can produce a
different tail. These results cannot predict tick latency. In separate
boots the original game reader opened the saved regions from Classic
control, agent and local installation and both StationAPI hosts. Each
arm had 961 overworld slots and 622 Nether slots. Both StationAPI
worlds also had 625 slots in their additional dimension.

## Scope

A matching game class logs `BORON_SECTOR` alongside `BORON_REGION_READ`.
The former identifies the file patch and the latter the buffered
inflater. The adapter checks the synchronized reader, its seek, file
field, length check, codec dispatch and zlib return path before inserting
a call to `RegionReads.single`. The game selects and seeks to the slot.

For a one-sector record on a plain random-access file, the helper
reads 4 KiB once. It accepts a zlib tag and a length of 2 through
4,092 including that tag. It exposes only the payload to the inflater
and seeks to the end of the record if padding remains. Each stream owns
its bytes even if another operation rewrites that slot. This trades
reading padding and retaining a full sector per open stream for fewer
read calls. Nothing is retained between independent opens by the mod.

Other sector counts and file subclasses go straight to the existing
reader. A short read, unknown tag, gzip or invalid length rewinds the
file before returning control. This is a fallback to the previous
behavior, not a repair tool for damaged saves. The marker alone does
not say which slots used the fast path.

## Checks

- `./boron check` and `./boron chamber saves` exercise cursor positions,
  partial files, size limits, codecs, independent streams and replacement
  after opening. A changed codec comparison must disable the new path.
  The original client and server read back the region fixtures. Both
  reject an owner change even with the old file length and timestamp.
- A separate replay on Windows JDK 21 and Linux JDK 8 compared all
  decompressed bytes and file positions. Of 644 vanilla records, 588
  used the new path and 56 used the old path. Of 678 StationAPI records,
  654 used the new path and 24 used the old path. All 53,046,810 and
  28,663,669 bytes respectively matched on both JDKs.
- Five independent server boots used Classic without Boron, with the
  agent and with a local JarMod, and StationAPI without and with Boron.
  The original reader reopened the files. Occupied slots matched within
  each family across 961 overworld and 624 Nether chunks, plus 625
  in StationAPI's additional dimension. This checks layout and readability.
- The Worldline Lazuria pairs `client basics` and `server arrow-explosion`
  matched the original game. Each candidate logged `BORON_SECTOR` on
  `net/minecraft/unmapped/C_89060550` twice across the two runs.
  The initial server run ended in its first control before comparison.
  A fresh run after waiting for the shared launch queue passed. These
  functional pairs used one job and a process-local CPU pressure limit
  of 75. They are compatibility checks, not performance samples.

## Lab

`./boron bench sectors` shuffles 167 one-sector records per batch using
seed 173. The reference reads the integer length, tag and payload
separately. Both sides use the same inflater. The timer includes seeks,
file reads and opening streams. Each stream is inflated and checked to
the last byte after timing. The table shows milliseconds per batch
over 606 samples per arm. WSL results are from `./boron verify-dist`.
The Windows run used the same driver with six processes per arm.
The filesystem cache is active. These are not frame times.

| Environment | A median | B median | A p99 | B p99 |
| --- | ---: | ---: | ---: | ---: |
| Windows, StationAPI JDK 21 | 1.829 | 1.205 | 8.790 | 6.334 |
| WSL, Lazuria JDK 8 | 2.570 | 1.321 | 35.427 | 25.230 |
| WSL, Classic JDK 8 | 2.698 | 1.623 | 84.975 | 34.595 |
| WSL, StationAPI JDK 21 | 1.992 | 1.713 | 17.312 | 15.567 |

The separate development run in WSL measured 2.479 against 1.413 ms
at the median and 131.20 against 64.60 ms at p99. Parallel work on the
host makes absolute tail timings particularly variable.

## Windows movement test

The StationAPI JAR identities were

- A, buffered inflater, `054077417d95458af70ee23a8d36002c3fad4dc009ecb7ee0a8f713885c5e769`
- B, single-sector reader, `788355e2968a4d737686dca2413edfebfa1ae1f956c8e8fae17642f52ae0913a`

Each launch used a private copy of the same **already converted** save
from the [returning player test](reads.md#returning-to-a-converted-save),
Aero, StationAPI 2.0.0-alpha.6.5, Windows JDK 21, three active processors,
Serial GC and an RTX 4060 at 960 × 540. The diagnostic agent timed
the route and counted `readInt`, `readByte`, payload reads and seeks.
These are Java calls. They do not count physical device accesses.
The first movement includes simulation and excludes drawing.

The first series used ABBA BAAB order with other workloads active.
All eight runs registered the 13 timing points and the correct Boron
markers. Each had 180 warmup and 960 subsequent movements, no generation
or decoration, five save calls, 197 ownership checks and 96 writes.
The table reports medians across the four launches per build. The
per-chunk row divides the full reader time by the number of chunks
within each launch first. Timings overlap.

| Measurement | A | B |
| --- | ---: | ---: |
| First movement | 239.32 ms | 193.29 ms |
| Region reader on first movement | 16.95 ms | 10.87 ms |
| First movement file reads | 498–507 | 191–192 |
| First movement seeks | 166–169 | 322–324 |
| Reader per chunk across the entire route | 82.48 µs | 93.59 µs |
| Worst movement across all four launches | 2,262.97 ms | 1,027.92 ms |

Two B launches had unusually slow reads later in the route. The first
movement improved in the median, while the full-route per-chunk median
regressed in this sample. The multi-second reader delays from the
earlier test did not recur here. Their original cause remains unknown.

The entire ABBA BAAB test was repeated with the same probes and markers.
The reader median on the first movement fell from 7.73 to 5.76 ms.
The movement itself instead went from 205.96 to 231.82 ms. Reader
time per chunk over the route was 51.44 and 52.36 µs. The worst
movement in B lasted 992.56 ms with no chunk reads and 916.59 ms in
session checks. Both series shared the host with other workloads.

Across all 16 unthrottled launches the first movement took a median
223.28 ms on A and 206.94 ms on B. The corresponding reader times
were 9.23 and 5.77 ms. A used 4,017 reads and 1,339 seeks for 1,339
chunks. B used 1,535 reads and 2,590 seeks for 1,343 chunks. Median
reader time per chunk over a complete route was 60.03 and 52.36 µs.
The median of each launch's worst movement rose from 239.32 to
325.25 ms. The evidence supports reducing the cost of acquiring a
single-sector record. It does not establish smoother frames or faster
autosaves.

A separate BAAB run requested 5 ms of sleep before each instrumented read
on the first movement only. Actual waits varied with scheduling. Median
first movement times were 3,367.60 ms on A and 1,798.34 ms on B. This
models repeated read latency. It does not reproduce a particular disk
or establish the source of the earlier stalls.

## Remaining autosave stalls

These measurements predate the [Windows session reader](ownership.md).
That follow-up uses build B on this page as its control.

The three longest movements in the first series loaded zero chunks.
A took 2,262.97 and 1,452.35 ms, including 2,105.85 and 1,404.57 ms
in session checks. B took 1,027.92 ms, including 958.40 ms in session
checks. Each of those saves checked session ownership 49 times.

A Windows diagnostic outside the game reproduced the delay on an
eight-byte file. Across three runs of 151 batches each, medians for
49 fresh opens, reads and closes were 55.62, 51.02 and 30.79 ms.
In the worst batch, opens alone took 1,392.20 of 1,402.06 ms.
Holding an additional stream throughout the batch still produced delays
up to 998.20 ms. Two further runs of 160 batches rotated fresh file
streams, NIO streams, random-access files and file channels. No method
won consistently on both median and p99. Wall time includes scheduling.
These numbers do not identify a device or a specific background service.

At this stage Boron kept the game's fresh opens. A [retained channel can read a
previous owner's bytes](session.md) after the path has been replaced.
The offline session test now separates open, read and close times.
No diagnostic timers or fixtures ship in the mod.

## Pack checks

SilverPack completed two control and two Boron host boots. Startup,
player listing, saving and shutdown matched. Both Boron logs included
`BORON_SECTOR qj`. The four fresh worlds reported zero conservation
violations. Total item counts differed even between controls. This
checks host behavior with no connected guest.

The first MangoPack Volume 3 comparison matched 48 delivery rows
after 240 world ticks. For four horizontal chest routes the two
unmodified loader hosts first observed the transfer at ticks 157 and
151. Both Boron hosts saw it at tick 151. Worldline marked the control
unstable and the comparison unresolved. The observation tick can be
later than the event when the host advances between callbacks.
No timing tolerance was applied.

A complete repeat used Serial GC and `-XX:TieredStopAtLevel=1` for
both arms. Both controls and candidates were stable. All 48 rows and
first observed transfer ticks matched in the two solo and two hosted
pairs. All four Boron processes logged `BORON_SECTOR qj`. This does
not erase the earlier unstable control or cover remote guests.

Local measurements and run logs are under `build/sectors-2812/`.
Test worlds, diagnostic agents and private game inputs stay outside Git.
