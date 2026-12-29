# Session reads during incremental saves

The [single-sector reader](sectors.md) left two multi-second pauses
inside repeated session checks. A 24-record save in the Windows client
performed 49 checks. The first check belongs to the outer save and the
other 48 run inside the chunk provider. This page records the first
implementation and its measurements. See [the follow-up](tail.md) for
the current scope across both phases.

## Contract

The game chooses when to check ownership, reads the current long,
compares the token and raises its own exceptions. The storage patch
changes only the input stream at the recognized `session.lock` read.
Storage initialization loads the helper before the first save. The
matched provider brackets its save method with a normal and exceptional
exit. On an incremental save one thread can reuse a file handle for at
most 48 provider checks. A matching silent incremental world save can
also include the one check preceding the batch. There is no saved token, ownership approval or worker
queue. Full saves, other threads and nested calls use ordinary opens.

The Windows x64 helper opens the file for reading with read, write and
delete sharing. It checks the current path against the open handle's
volume serial number, 128-bit file ID and change time. Each fast check
queries the path, reads all eight bytes at offset zero and queries the
path again. A failed query, unsupported file, different identity,
changed metadata or short read ends reuse for the batch. That call
goes through the ordinary Java stream as well. In-place changes can
be observed by the read even when the file ID has not changed.

The native path requires the Windows file information API, a supported
local disk, a regular eight-byte file and the expected game methods.
It rejects remote devices, reparse points on the file and long paths.
Windows systems without the import, other operating systems, an active
Java security manager or failure to load the DLL leave Java in charge.
The 3 KiB DLL is built from `src/windows/session.c` and bundled with
each edition. Boron checks its build digest before loading it from
`USER_HOME/.cache/boron/<digest>.dll`. No network request, installation
step, user option or change to operating system settings is required.

The reader never takes an exclusive lock. A program that requires all
readers to close can still encounter a sharing conflict while a batch
is active. These checks cannot make the later world write atomic with
the ownership check or guarantee recovery from power loss. This is not
a new world locking protocol.

## Verification

Look for `BORON_SESSION` on the storage class, `BORON_SESSION_BATCH` on
the provider and finally `BORON_SESSION_READ win64` on an actual native
read. The last marker prints once per loaded helper. It does not count
how often the game used the fallback.

- `./boron check` tests scope exit, full saves, early returns, exceptions,
  nesting, a competing thread, the 48-read limit and truncation.
- `./boron chamber saves` applies the storage patch to the original
  client and server and runs the same ownership checks on stock and
  transformed classes. Replacement preserves the size and timestamp.
  The test keeps a detached channel open to show why just reusing its
  bytes would be wrong. The suite also covers in-place edits, missing
  files, all short lengths and restoration.
- Windows JDK 21 exercised the native branch with JNI checking and
  full bytecode verification. A separate run with an unusable private
  extraction directory exercised the Java fallback. In a two-process
  test against each edition, a second JVM replaced, edited or deleted a
  disposable lock while the first held its handle. The next check saw
  the new value or the missing file. After each batch a fresh channel
  denying shared reads opened successfully.
- Worldline's `client basics` and `server arrow-explosion` matched the
  original with both installation markers twice per candidate. The
  mapped storage was `C_68019318` and the providers were `C_85221634`
  and `C_27018031`. Five Linux boots compared Classic, its local overlay,
  StationAPI and their controls. The original reader found identical
  occupied coordinates per family across 961 overworld and 621 Nether
  records, plus 625 in StationAPI's extra dimension. These Linux runs
  exercise the Java fallback.
- Three additional Windows Java 8 server boots used the original JAR,
  the Classic startup agent and the local server overlay. Both Boron
  hosts logged actual native reads. After normal ticks, player listing,
  save and stop, the original reader reopened all 961 overworld and
  621 Nether records in the same coordinates on all three hosts.
- The Windows `Desktop.java --local` suite matched 24 views, 11 movement
  checkpoints, three field views and five frozen field comparisons.
  The ModLoader and Forge fixtures retained their expected images and
  light transitions. Each frozen conversion matched 784 decoded records.
  Custom providers in these fixtures do not establish native acceleration.
- A Windows fixture with an incorrect cached image at the expected
  digest path stayed on Java and left the file untouched.

## File experiment

On Windows x64 with JDK 21, from the Boron checkout, supply an existing
private directory. Repeat for each edition. The test creates its own
temporary lock and fails if any expected native read is missing.

    java -cp build/dist/boron-stationapi.jar src/playtest/performance/SessionLab.java PRIVATE_DIRECTORY

Each batch measures one outer check and 48 provider checks. All
arms read the token 49 times and compare against a changing owner.
The current driver rotates three arms. Eight warmups precede 101 measured batches per
arm. Each `BATCH` row reports sample, arm (0 for stock, 1 for the
provider alone, 2 for the combined scope),
elapsed nanoseconds, thread CPU nanoseconds when available and native
read count. CPU timers are coarse on this host. Times below are in
milliseconds per batch. This historical table used only arms 0 and 1.

| JAR | Stock median | Boron median | Stock p99 | Boron p99 | Native reads |
| --- | ---: | ---: | ---: | ---: | ---: |
| StationAPI | 37.51 | 2.02 | 163.35 | 71.68 | 4,848 |
| Classic | 23.22 | 1.79 | 306.41 | 53.51 | 4,848 |
| Lazuria | 17.39 | 1.64 | 212.76 | 9.72 | 4,848 |

The same helper ran at different times under varying host load.
Compare the two arms within each row. These figures do not rank loaders.

For Java 8 compile the driver with JDK 21 and `--release 8`, then use
Java 8 with the classes directory and product JAR on the class path.
Three more Windows runs per JAR (303 batches per arm) used Temurin
8u514 without JNI diagnostics. Classic's median fell from 3.84 to
1.82 ms and p99 from 20.41 to 19.98 ms. Lazuria's median fell from
4.28 to 1.90 ms while p99 rose from 29.17 to 32.59 ms. A faster
median does not establish a uniform improvement in tail latency.
All three tests per edition saw all 4,848 expected native reads each.
The installed Classic client overlay and local server JAR also passed
the file test on Java 8. The two-process check, exception tests and
readback used only disposable paths.

The initial Java 8 diagnostic runs with `-Xcheck:jni` used 101 batches
per arm. The reported medians were 4.44 and 1.98 ms on Classic and
4.43 and 2.04 ms on Lazuria. The p99 results were 16.00 and 19.95 ms
on Classic and 12.06 and 9.07 ms on Lazuria. The JVM emitted warnings
during its own initialization. The stock and transformed storage
tests still rejected every invalid owner.

## Windows game route

Eight JDK 21 launches used StationAPI 2.0.0-alpha.6.5, Aero, an RTX
4060 at 960 × 540 and separate copies of the same converted save.
The ABBA BAAB order compared the previous single-sector build A with
the new build B. The StationAPI JAR SHA-256 values were

- A `788355e2968a4d737686dca2413edfebfa1ae1f956c8e8fae17642f52ae0913a`
- B `b3826550dde21a0b36d67064cf67f561f8a143ad3d902a38192f048759233ece`

Each launch completed three laps of 180 warmup and 960 subsequent
movements. All 13 probe points were present. Each launch recorded
687 ownership checks, 336 region writes and zero generated or populated
chunks. Each measured lap had four saves of 24 records and 49 checks.
The table uses all 48 scheduled saves per arm after warmup. Intervals
overlap. Movement includes simulation and excludes drawing.

| Milliseconds | A median | B median | A p95 | B p95 | A max | B max |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Session checks | 51.83 | 4.14 | 809.74 | 37.49 | 1,184.20 | 78.37 |
| Autosave | 80.55 | 24.98 | 888.73 | 86.69 | 1,274.82 | 128.79 |
| Movement with autosave | 90.46 | 33.94 | 933.48 | 98.46 | 1,284.83 | 136.85 |

Movements above 100 ms fell from 23 to two. Those above 250 ms fell
from eleven to zero. Median simulation thread CPU time on the measured
movements was 31.25 ms on both builds. Elapsed time includes waits for
scheduling and file I/O. The host was shared with other tests. These
samples do not bound future pauses or establish a frame rate increase.
Both builds still performed one independent check on initial entry.

All eight world copies retained the same occupied coordinates. Across
5,424 records the original inflater and Boron agreed on the decoded
bytes of each individual file. Independently running games can produce
different saved data. The check does not require byte-identical worlds.

## Mod packs

The Worldline MangoPack control and Boron arms both passed with stable
registries. All 48 delivery rows at 240 ticks and first observed
transfer ticks matched in two solo and two hosted pairs. Both sides
used Serial GC and `-XX:TieredStopAtLevel=1`. Two SilverPack host
pairs matched startup, player listing, saving and shutdown. All four
fresh worlds reported zero conservation violations. Total item counts
varied even between control worlds. No remote guest was connected.

The six Boron pack processes installed the storage hook on `fm`.
None installed a batch on the custom provider. These tests cover
compatibility on the ordinary Java path. The Windows native game
measurements above apply to the recognized provider only.

Local evidence is in `build/lock-study-2812/`. Game files and probes
remain outside the checkout.
