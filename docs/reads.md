# Loading existing chunks

Measured on December 28, 2026. This is a runtime change. It works on
stored chunks and does not require [offline preparation](saves.md).
It does not change the generator, render distance, save schedule or
[session checks](session.md).

These measurements isolate the inflater. The later [single-sector
reader](sectors.md) also changes how the game obtains the compressed
bytes. Its comparison starts from build B below.

## Reader boundary

The original reader selects the file, validates the slot, reads its
compressed bytes and chooses the codec. After the existing region
match, Boron looks for exactly one synchronized reader with the reviewed
zlib stream construction over a byte array. Only that constructor
changes. A successful match logs `BORON_REGION_READ` and the class
name. An unexpected construction leaves that reader in place even
when the separate writer matches. Gzip uses its original path.

`SectorInput` uses the JDK inflater and reads ahead up to 2 KiB of
uncompressed data on a small read. StationAPI reads packed arrays
through repeated eight-byte reads. One full buffer can supply 256
such values. Large reads on an empty buffer go straight to the JDK
reader. Every open owns its buffer. There is no shared cache, worker
thread or speculative disk access. As with any buffered input stream,
callers can see different short read boundaries and a damaged stream
can report an error earlier. Consumers needing an exact byte count
must use a complete read.

## Windows client

Four launches per arm, in ABBA BAAB order, used separate copies of the
same disposable 644-slot vanilla world and fixed player metadata.
StationAPI converted each copy before the movement timer started.
Both arms used Aero, StationAPI 2.0.0-alpha.6.5, JDK 21, Serial GC,
three active processors and an RTX 4060 at 960 × 540. The initial pair
used to check instrumentation is excluded. The StationAPI JAR hashes
for the two Boron builds were

- A, previous build, `88b492864937235d7c5b732d3ae26fc235814eab311ea2adc6a63464e41df50f`
- B, buffered reader, `054077417d95458af70ee23a8d36002c3fad4dc009ecb7ee0a8f713885c5e769`

A private timing agent bracketed the slot reader, NBT parser, chunk
load and movement. All 13 instrumentation points were present. The
Boron reader activation on `net/minecraft/class_353` was required in
B and absent in A. The [route](saves.md#route-coverage) includes all
180 warmup movements and 960 subsequent movements per launch. Counts
varied slightly with the game. No launch generated or decorated a
chunk. Every launch made 96 writes and 196 ownership checks across
four saves.

Medians are over launches. For per-chunk rows, divide times by the
corresponding read counts within each launch before taking the median.
The timings are nested. Do not add them.

| Measurement | A | B |
| --- | ---: | ---: |
| Slot reads on first movement | 166–168 | 166–167 |
| Region file reader on first movement | 4.73 ms | 4.26 ms |
| NBT parsing including inflation on first movement | 65.08 ms | 28.05 ms |
| Chunk loading on first movement | 125.38 ms | 83.17 ms |
| First movement including tick, excluding draw | 200.37 ms | 161.86 ms |
| NBT per chunk over the full route | 377 µs | 167 µs |
| NBT per chunk after the first movement | 372 µs | 169 µs |

The ranges in the first row are counts. The slowest movement in B
lasted 271.00 ms. It had no region reads or NBT parsing. Of the
258.88 ms inside autosave, 215.80 ms were in 49 session checks.
The slowest movement in A lasted 251.05 ms. Other work shared the PC.
These measurements do not establish better worst-case frame times,
startup time, FPS or a guarantee for every mod.

### Returning to a converted save

Another four launches in BAAB order opened copies of the same StationAPI
world saved in the second run. The first movement coincided with a
save. Each launch made five save calls and 197 checks.

| Order | Region reader ms | NBT ms | First movement ms |
| --- | ---: | ---: | ---: |
| B | 4,453.54 | 31.29 | 4,867.95 |
| A | 2,671.97 | 78.78 | 3,083.01 |
| A | 7.10 | 58.88 | 243.83 |
| B | 5.04 | 23.79 | 192.14 |

The region reader returns a stream before NBT parsing begins. Two
launches spent seconds in that method, one per build. The issue did
not recur in two more B launches that timed file seeks, length reads,
tag reads and payload reads separately. For their first 167 and 170
slots, respectively, no individual operation reached 1 ms. The earlier
delays remain unexplained. Wall time includes waiting to run and
cannot identify a physical disk stall by itself.

With lower overall CPU pressure, the same save was opened four more
times in ABBA order with these operation timers. First movement
medians went from 208.43 to 189.17 ms and NBT on that movement from
56.64 to 26.10 ms. Total region reader time was between 5.47 and
6.40 ms in all four. The largest individual file operation during
the first movement was 0.24 ms. This series does not replace the
two slow opens above.

## Correctness and reproduction

- `./boron check` tests mixed byte, bulk and skip operations, interleaved
  opens, close, invalid offsets, short streams and checksum failures.
- `./boron chamber saves` exercises both private original JARs. It also
  changes the reader shape to check refusal and verifies the original
  gzip branch. On each side 32 slots are rewritten three times. Both
  readers check the output of both writers.
- `./boron bench reads` uses eight synthetic slots per batch, each with
  2,048 packed longs and a 32 KiB byte array. The driver verifies every
  word and byte after timing. The Lab excludes file access, object
  construction for the game and world updates. `./boron verify-dist`
  repeats the Lab on each packaged edition.

### Isolated decoding

Milliseconds per batch, 606 batches per arm. The packaged WSL run used
JDK 8 for Classic and Lazuria and JDK 21 for StationAPI. The Windows
repeat used the same driver and StationAPI JAR on JDK 21 with six
fresh JVMs per arm. Each JVM ran 24 warmups and 101 timed batches.

| Edition | Original median | Buffered median | Original p99 | Buffered p99 |
| --- | ---: | ---: | ---: | ---: |
| Lazuria, WSL | 3.477 | 0.889 | 26.599 | 10.357 |
| Classic, WSL | 3.304 | 0.869 | 32.386 | 15.196 |
| StationAPI, WSL | 2.723 | 1.033 | 20.153 | 29.212 |
| StationAPI, WSL repeat | 2.353 | 0.988 | 6.478 | 3.720 |
| StationAPI, Windows | 2.339 | 0.924 | 7.830 | 6.307 |

The StationAPI p99 increased in the first WSL series and decreased
on Windows. Repeating the WSL Lab with the same JAR, driver and seed
under lighter CPU load also gave a lower p99. Other jobs shared the
machine. Retain all three results. The tail depends on the run.

### Integration checks

Worldline matched client `basics` and server `arrow-explosion` against
the original JARs. Both candidate launches on each side logged the
mapped reader `net/minecraft/unmapped/C_89060550`. These functional
comparisons used one job at low priority with a process-local CPU
pressure threshold of 75 percent after a default run queued for several
minutes. They supply no performance numbers.

The Classic agent and Classic local installation logged the reader on
`jx`. StationAPI logged it on `net/minecraft/class_353`. The original
reader opened matching sets of 961 overworld and 619 Nether slots in
all five server runs and 625 DIM1 slots on both StationAPI hosts. The
Classic installer included the reader in all three private fixtures
for the original client, ModLoader and Forge.

MangoPack recorded `BORON_REGION_READ qj` in each candidate run.
Two solo and two hosted comparisons matched all 48 delivery rows
at 240 ticks and the first observed transfer ticks.
SilverPack logged the same reader on both Boron hosts. Startup, player
listing, saving and shutdown matched both controls. Each host generated
a fresh world. Total item counts differed even between controls. All
four conservation logs reported zero violations. No guest connected.

A separate local replay compared every decompressed byte of 644
original slots (53,046,810 bytes) and 678 StationAPI slots (28,663,669
bytes) on JDK 8 and JDK 21. Both matched. On the original client NBT
parser with the 644 compressed slots in memory, JDK 21 Windows medians
for three paired runs were 100.36, 98.04 and 106.76 ms on A and 96.26,
104.66 and 105.91 ms on B. This workload showed no consistent speedup.

Local summaries are under `build/reads-2812/`. Private game data,
independent world copies and the diagnostic agent stay outside Git.
