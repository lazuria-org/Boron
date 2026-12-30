# Simultaneous exploration and routed inventories

These experiments answer different questions. The first measures stock
Beta 1.7.3 dedicated server ticks during fast travel. The second checks
item delivery through a modded Silver host with a connected guest. Boron's
stock height predictor stays inactive in Silver.

## Dedicated travel

Use Linux or WSL, JDK 21 for the harness, Java 8 in `GAME_JDK`, an
original dedicated JAR in `SERVER_JAR`, the reviewed dependencies from
`./boron setup` and a `WORLDLINE` checkout with the expedition judge.
Keep loopback port 29821 available. From the Boron checkout run

    ./boron expedition

The command prints a private report directory. Run the following from
the Worldline checkout to compare saved observations again.

    ./wl expedition /private/expedition --out /private/report.json

The default profile builds Classic and launches eight fresh dedicated server
JVMs. Each seed gets an original and a Classic run for two and four
guests. The order reverses for the second seed. Each original server
reads its own disposable home and binds only to loopback. Both arms
use Java 8, six visible processors, Serial GC, 1 GiB initial heap,
2,300 MiB maximum heap, view distance six, no animals, no monsters and
no Nether. Six visible processors affect JVM sizing. The operating
system schedules all threads.

The harness drives the original server tick method. Scripted clients
run in separate threads in that JVM. They log in over local TCP, send
position updates and read the game's actual packets. Players start
640 blocks from the origin on opposite axes. An early calibration
that moved four players to their starts together overflowed the
original lighting queue. The measured runs position players one at a
time and drain startup lighting before simultaneous movement. The
judge refuses logs containing the overflow.

Each client flies 320 blocks in 320 ticks at Y 119. The driver requests
one block per tick, targets a 50 ms period, allows up to three ticks
of catch-up and leaves at least 5 ms for the socket reader after
sending positions. It checks every guest's position after every tick.
This is a fast exploration workload. The driver provides pacing so
these results do not describe ordinary walking, the unmodified outer
server loop, WAN latency or client FPS.

The observer counts new overworld chunks in both arms and ready
forecast samples in the candidate. It buffers counts and coordinates
in memory and prints the trace after movement. Each pair must agree
on every newly generated coordinate. The judge checks tick sequence,
login and packet evidence, position corrections, server shutdown and
the original and candidate witnesses. It recomputes the percentiles
from the individual ticks. A matching coordinate list says nothing
about block equality. The separate [sample audit](frontier.md) checks
the numerical work.

## Travel measurements

Measured December 29, 2026 on WSL x86-64, Java 8u514. Each row below
shows original / Boron. Elapsed TPS includes pacing. Percentiles and
maxima measure the server tick method in milliseconds. The final column
counts server ticks lasting at least 50 ms out of 320. Each arm generated
520 new chunks with two players and 1,040 with four. All guests received
chunk packets without a position correction during the measurement.

### Dedicated run

The two packs and other test runs had finished before this run began.

| Guests | Seed | TPS | p95 | p99 | Maximum | Ticks ≥ 50 ms |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 2 | 173 | 19.92 / 19.94 | 63.8 / 42.3 | 140.9 / 86.1 | 194.6 / 211.5 | 31 / 11 |
| 4 | 173 | 16.86 / 19.72 | 160.3 / 82.6 | 211.2 / 111.1 | 275.1 / 260.4 | 81 / 69 |
| 2 | -173 | 19.95 / 19.88 | 59.9 / 32.3 | 94.2 / 44.0 | 145.8 / 74.7 | 24 / 2 |
| 4 | -173 | 17.34 / 19.69 | 136.7 / 67.0 | 214.8 / 115.5 | 294.7 / 318.6 | 79 / 59 |

With four guests, p99 decreased by 47.4% and 46.2%. The candidate
consumed 2,629 and 2,637 completed forecasts respectively. Two guests
held close to the pacing limit on both arms. Across both two-guest
routes, ticks at or above 50 ms fell from 55 to 13. With four guests
the count fell from 160 to 128. Individual maxima still grew on two
of the four routes.

### Shared machine

During this earlier run the Silver integration trial used the same
machine for part of the measurement. This is a separate observation
under varying load. The coordinates matched those in the dedicated
run. Each table has four fresh pairs, with 3,120 newly generated chunks
per arm. The results include 6,240 generation requests per arm in total
over repeated coordinates.

| Guests | Seed | TPS | p95 | p99 | Maximum | Ticks ≥ 50 ms |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 2 | 173 | 19.86 / 19.84 | 70.6 / 47.3 | 165.1 / 82.4 | 203.3 / 281.7 | 42 / 14 |
| 4 | 173 | 15.30 / 19.28 | 188.7 / 90.7 | 248.9 / 129.9 | 329.1 / 375.7 | 82 / 74 |
| 2 | -173 | 19.88 / 19.85 | 57.8 / 43.3 | 94.3 / 53.8 | 131.4 / 78.9 | 31 / 5 |
| 4 | -173 | 17.32 / 19.47 | 138.9 / 71.8 | 193.1 / 118.9 | 240.5 / 322.3 | 79 / 64 |

In both runs all four p99 values decreased. Neither run establishes
a reliable improvement in the maximum. With four guests the worst
candidate tick on the shared machine was 375.7 ms. The traces record
elapsed server work and generation activity. They do not identify a
specific cause for every pause.

The same Classic distribution was used in all candidate launches.
Its SHA-256 was `e9a6febad5eb20cac1b9e0c6ae49cf55f736b29168ab5dcde68125463b64e420`.
The judge rejected altered logs with one omitted tick, a changed chunk
coordinate, a position correction or a discarded lighting queue.

## Eight and fifty simultaneous clients

Run one profile at a time. Both use the same Java 8 server, six visible
processors, a 2 GiB initial heap and a 6 GiB maximum heap. G1 uses a
40 ms pause target in both arms. This target is a request to the JVM.
The server settings and pacing are the same as above. The larger
heap and different collector make comparisons with the default
two and four guest results sensitive to more than player count.

    ./boron expedition 8
    ./boron expedition 50

The eight guests use four cardinal directions and four offset routes.
Each pair travels over 2,080 fresh chunks. The fifty guest run keeps
seed 173 and changes the distribution. The first pair puts guests in
a ten by five formation in the air, one shared strip of 260 fresh
chunks. The second puts each guest on a separate route. The extra
42 routes start 320 blocks apart, with different distances from the
next chunk boundary. They generate 13,000 chunks in total, including
the eight cardinal routes. Each player moves one block per tick and
sends positions over a separate TCP connection.

During calibration a waiting connection expired while the server
prepared the separate starting views. All fifty clients now send
keepalives while staging. Timing begins after the last view settles.
The paired report uses only the final run of all four arms.

| Guests | Seed | New chunks | TPS | p95 | p99 | Maximum | Ticks ≥ 50 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 8 lanes | 173 | 2,080 | 11.49 / 16.30 | 286.1 / 151.2 | 365.4 / 181.0 | 424.1 / 290.7 | 79 / 79 |
| 8 lanes | -173 | 2,080 | 11.97 / 16.88 | 260.0 / 135.1 | 332.5 / 173.2 | 480.3 / 207.5 | 79 / 79 |
| 50 together | 173 | 260 | 19.84 / 19.97 | 45.5 / 27.9 | 139.4 / 64.7 | 205.3 / 75.2 | 13 / 7 |
| 50 separate | 173 | 13,000 | 2.14 / 3.30 | 784.2 / 465.0 | 1,529.0 / 749.9 | 3,903.3 / 3,802.0 | 320 / 316 |

The formation has ten horizontal positions and five heights from 112
to 122. The eight original routes stay at Y 119. The other 42 fly at
Y 130 after the server rejected a move at Y 119 on tick 222 in a
discarded calibration. Both arms use the final route definition.
The shared pair runs the original first. The dispersed pair reverses
the order. Timing in the table shows original / Boron, with one run
per arm, the same fresh coordinates in each pair and no corrections.

The shared route needed generation in 20 ticks. During those ticks
the server averaged 47.5 / 26.7 ms. With separate routes the candidate
generated new terrain in 313 ticks. Even in the 238 windows without
a recorded collection, 234 ticks took at least 50 ms. Its slowest
tick took 3.80 s, with 3.49 s of CPU on the server tick thread and no
reported collection. This workload represents unusually fast travel
through entirely new terrain. It gives no player capacity for an
existing world, a modpack, normal survival activity or a public server.

The C judge checks a per-tick CPU sample, JVM heap use and collector
time alongside each timing. The clients share the server JVM. Heap
samples cover both, and the collection window includes the short
wait before entering the server tick. Both peak heap and collection
time are diagnostic measurements. They do not isolate server-only
memory or establish the cause of a pause.

### Locating the long pause with fifty routes

Both servers reached their maximum tick time at index 240. The
original used 3.56 seconds of CPU on the tick thread. A separate
Classic run with Flight Recorder used the same compiled meter, JARs
and 13,000 fresh coordinates. The maximum again occurred at index
240, taking 4.17 seconds. This diagnostic run is excluded from the
timing comparison.

The timed thread was growing the hash table for scheduled block
updates. The sampled path included `BlockSand`, the server's
`World.scheduleUpdateTick` method, `HashSet.add` and `HashMap.resize`.
The mapping for the World method uses the five-integer descriptor.
Several block types can share the same implementation.

To account for WSL clock adjustments, match the sequence of collector
pause durations around ticks 237, 240, 243, 247 and 251 with the JFR
pause events. Exclude 150 ms from each end of the target interval.
At a local offset of 9,270 ms, 110 of 117 tick-thread samples in
that window included the resize path. Repeating the alignment at
9,214 and 9,338 ms gave 109 of 119 and 110 of 113. Sample counts only estimate time shares. This identifies a source of the peak.
Long ticks also occur on hundreds of other steps. Changing scheduled
updates would require separate checks for timing, ordering and
duplicate suppression.

### Collector follow-up

    ./boron expedition gc

The four-player route on seed -173 had a 318.6 ms peak at tick 239
in the dedicated run. That trace lacks collector data. To isolate
the collector, the follow-up uses Classic on both sides with the
same 1 GiB to 2,300 MiB heap, six visible processors and Flight
Recorder enabled. The comparison changes Serial GC to G1 with a
40 ms target. It does not change the JVM settings of any installation.

| Collector | p99 in ms | Maximum in ms | Tick index at peak | GC in that window | Ticks ≥ 50 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Serial | 92.0 | 335.8 | 191 | 271 ms | 55 |
| G1 | 120.7 | 130.1 | 8 | 0 ms | 56 |

Serial GC reported 271 ms of collection in the entire timed trip,
all in the window around tick 191. That tick used 58.5 ms of CPU
on the main thread. Tick 239 took 47.7 / 53.7 ms on the repeat.
The original 318.6 ms observation remains unattributed. The lower
maximum with G1 came with a higher p99. These are individual runs.

Some WSL wall clock readings moved backwards. All elapsed and tick
measurements use monotonic time. For trace analysis check collector
events against the sample sequence before using UTC timestamps.

Worldline also rejected altered copies with a missing guest, an
incorrect lane or collector, missing or invalid diagnostics, a
changed coordinate, a discarded lighting queue, a missing save or
a mismatched profile digest. Replaying both earlier default runs
produced byte-identical reports.

## Scheduled updates under load

The stock server keeps pending block updates in a membership set and
a separate ordered queue. Many distinct coordinates had the same hash.
A table expansion on the server thread could then spend seconds
redistributing crowded buckets. Classic now mixes all four identity
fields using 32-bit arithmetic. The deadline and insertion sequence
remain outside that hash. Membership checks use 1,024 independent
tables with linear probing. Each table grows on its own, with
staggered thresholds between 50% and 75% occupancy. On removal, the
set reinserts the remainder of the collision cluster. Equality still
comes from the game. The game's original ordered queue alone
determines the deadline and order of execution.

The membership iterator takes a snapshot of the references when
the server changes the world time. This costs temporary memory
proportional to the number of pending entries. Its traversal order
can differ from the old set. A timer change is part of the paired
check below. No iteration of that set determines which tick runs
next.

The adapter checks the exact bytes of the original dedicated server
entry and world classes before replacing their respective methods
or constructor calls. The patch skips the client and recognized
modded hosts. Run `./boron frontier` with the
usual private server inputs. The fixture checks 66,048 updates in
the actual world collections, attempts duplicate insertions with
different deadlines, changes the world time, drains the ordered queue
and removes each entry using another object with the same key.
The agent and the installer overlay must reproduce the original byte
stream of coordinates, IDs and deadlines. The fixture checks hash
distribution separately. It saw 4,096 distinct hashes on the original
and 66,048 on Classic. Other coordinate sets can still collide.

### December 30 hash-only measurement

The previous tables describe the December 29 build. First we changed
only the entry hash, keeping the game's own membership set. For this run,
`./boron expedition 50` used the same seed, Java 8u514, heap, six
visible processors, view distance, pacing and routes. The Classic
artifact had SHA-256
`dfc7986fe77d8d782fd49ddecffd53cb513b96e3c650cef1399758bd6538a9b1`.
The timing comparison below uses the standard meter
without Flight Recorder. Each pair shows original / updated Classic.

| Route | New chunks | TPS | p95 in ms | p99 in ms | Worst in ms | Ticks ≥ 50 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Together | 260 | 19.85 / 19.97 | 44.1 / 33.9 | 138.7 / 68.2 | 193.6 / 129.8 | 13 / 9 |
| Separate | 13,000 | 2.05 / 3.72 | 799.8 / 421.4 | 1,754.2 / 672.2 | 4,333.5 / 987.8 | 319 / 314 |

Worldline accepted both pairs. All fifty clients received terrain
packets, completed each position update without a correction and
visited the same fresh chunk coordinates within each pair. The
dispersed routes took 156.46 / 86.07 seconds. The slowest tick was
still at index 240. The candidate spent 815 ms of main thread CPU
in that tick. The associated measurement window included 104 ms of
collection time.

To isolate the change, a third run used the previous Classic artifact
(`e9a6febad5eb20cac1b9e0c6ae49cf55f736b29168ab5dcde68125463b64e420`)
with the identical meter JAR, original server and JVM settings. This
was a separate replay of the dispersed route after the pair. All
fifty guests finished without corrections. Its 13,000 fresh chunk
coordinates matched those of the candidate. It took 97.21 seconds
at 3.29 TPS. The p99 was 777.7 ms and the maximum was 2,470.7 ms at
tick 240. Compared with that run, the updated Classic achieved 12.9%
higher TPS and a 60.0% lower maximum. The earlier 3.80 s observation
illustrates the variability of peaks across runs.

The 20 TPS target allows 16 seconds for the full 320 ticks. The
hash-only build would need a further 5.38 times the measured rate.
This result covers one run per arm on a local JVM, with the same
limitations as the December 29 tests.

### December 30 independent table measurements

The final build also partitions the membership set. Its Classic
SHA-256 is `8401d33e44926a796bacc8e3c6ca1c4e39ac069a9269b519aa31e36e2f57abc2`.
The Java 8 server, seed, number of players, view distance and
movement rate stayed fixed. The comparison used the standard
meter with no flight recording. The original server and Classic
each ran in a fresh world, with the same newly generated positions
in each pair.

| Build on separate routes | TPS | Elapsed | p99 | Tick 240 | Maximum | Ticks ≥ 50 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Original | 2.05 | 155.86 s | 1,643.4 ms | 4,032.5 ms | 4,032.5 ms | 319 |
| Previous Classic | 3.29 | 97.21 s | 777.7 ms | 2,470.7 ms | 2,470.7 ms | 318 |
| Entry hash only | 3.72 | 86.07 s | 672.2 ms | 987.8 ms | 987.8 ms | 314 |
| Entry hash and independent tables | 3.91 | 81.87 s | 532.3 ms | 487.8 ms | 706.5 ms | 314 |

The 50-player script now checks both server transformations in the
candidate trace. A replay of the four logs passed these checks.
Deleting either witness from the dispersed trace caused rejection.

The final pair and the earlier Classic replays each covered 13,000
new chunks. The previous and hash-only rows above reuse the earlier
measurements, once per build. The rebuilt meter JAR had new archive
timestamps. Every class and the manifest matched the earlier meter
byte for byte. On the other route the group generated
260 chunks together at 19.92 / 19.97 TPS on the original / final
Classic pair. All guests finished without position corrections.

The final trip's slowest tick shifted to index 7, when 364 fresh
chunks were generated. An earlier trial with this build also peaked
at index 7, taking 734.0 ms. On the final trip the 120 ticks that
generated 26 chunks apiece still averaged 201.8 ms. Main thread CPU
time alone reached 70.64 seconds, over four times the complete wall
time budget. The trip would have to run 5.12 times as fast to meet
20 TPS. No world work was skipped or moved beyond the timed route.

The test checks one million seeded membership operations against
a standard Java set. It also exercises deletion from a 512-key
collision cluster, iterator removal, clearing and reuse. The queue
test compares every drained entry byte for byte, separately from
these generic set checks.

### Where the time went

With the final Classic archive, 313 of 320 measured ticks generated
terrain. Every one took at least 50 ms. Their combined duration was
79.22 seconds. The other seven ticks took a combined 0.33 seconds.
Removing the single longest pause would leave the throughput problem
largely unchanged.

A separate replay timed method calls on the server thread and
recorded a Java Flight Recorder profile. All fifty guests finished
and the 13,000 generated coordinates matched. The 320 tick calls
took 91.87 seconds with this instrumentation. The categories below
include their callees. In particular, handling a player's movement
can trigger synchronous generation.

| Timed phase | Calls | Seconds | Included in |
| --- | ---: | ---: | --- |
| Handling network events | 320 | 44.62 | Server ticks |
| Generating base terrain | 13,000 | 11.72 | Handling network events |
| Populating terrain | 12,000 | 17.18 | Handling network events |
| World ticks | 320 | 23.85 | Server ticks |
| Random block updates | 320 | 14.12 | World ticks |
| Processing scheduled updates | 320 | 0.49 | World ticks |
| Lighting | 36,352 | 18.94 | Server ticks |

The scheduled update timer covers processing the queue. Adding
entries also takes time during population. The paired TPS table
uses the regular observer without these timers.

A separate diagnostic held all fifty guests at the prepared starts
while continuing to send positions. It produced zero new chunks,
took 16.47 seconds and used 11.10 seconds in the random block update
phase alone. This control is excluded from the travel comparison.

Three experimental provider indexes were discarded. Neither a larger
direct cache, a primitive table with collision probing nor a smaller
neighbourhood cache established a travel improvement. With diagnostic
timers and Flight Recorder, the last two spent 23.7 to 24.4 seconds in
world ticks and 19.4 to 21.7 seconds in lighting across the trip.
Terrain generation and population added roughly 28 seconds within the
network processing phase. Do not add those times a second time to
network processing. These runs help locate work and have different
instrumentation from the published timing pair.

A fourth trial cached the answers to chunk presence checks, including
misses, in a separate table. It passed a comparison with the original
map. On the same 50 routes the regular observer measured 89.05 seconds,
a p99 of 539.7 ms and a maximum of 718.0 ms. The existing build had
already completed in 81.87 and 83.17 seconds. This extra table did
not earn a place in the distribution.

### Compressing outgoing terrain

In another diagnostic replay we timed the call to the Java compressor
inside the stock map chunk packet. All 40,078 calls during travel ran
on the main thread. They consumed 13.27 seconds. This time overlaps
the phases above. Full chunks accounted for 15,730 calls and 10.69
seconds. The observer counted the compressed payload before framing.
It did not measure the bandwidth of the entire connection.

We tried replacing only compression of 81,920-byte inputs. The Java
trials reused a compressor per thread. The native trial used the
existing save lab's JNI bridge to libdeflate on Linux. For each
codec, 1,024 generated full-size payloads decoded byte for byte
through Java 8. Those checks are separate from the 50-player
travel runs. The travel observer checks positions, corrections and
terrain delivery without comparing every received block.

| Trial | Full packets | Mean compressed bytes per full packet | Full packet compression | Trip |
| --- | ---: | ---: | ---: | ---: |
| Original codec | 15,730 | 2,856 | 10.69 s | 86.10 s |
| Java level 1 | 15,642 | 4,353 | 2.95 s | 72.76 s |
| Java level 4 | 15,636 | 3,655 | 6.42 s | 90.85 s |
| Native level 6 | 15,792 | 2,898 | 4.59 s | 86.37 s |

Each trial used the scheduled update changes, Java 8, the 50
separate routes and the same 13,000 fresh coordinates. Packet counts
and time in other phases varied. These single runs with extra timers
cannot isolate an end-to-end speedup. The fastest Java setting cost
52% more bytes per full packet. Level 4 still cost 28% more.

A separate 96-tick check used two guests. For all 427 observed
outgoing terrain packets, the main thread read the payload or its
length first. The median delay after packet construction was 2.58
microseconds and p95 was 13.74 microseconds. Moving compression to
another thread at that point would leave little time before the
first consumer needs the result.

Native level 6 reduced full packet compression time by 57% in
this comparison and added 1.5% to the mean size. It showed no
improvement over the original codec on total elapsed time.
Classic retains the original packet compressor. None of the
three trials added a runtime dependency to the distribution.

### What the current build still needs

Fifty separate routes at the requested pace require an average
of 812.5 fresh chunks per second. Classic sustained 158.8 in the
regular paired run. Generating and populating terrain, processing
lighting and ticking the world each need attention. The game shares
mutable state across these phases. Any parallel work has to show
that the resulting blocks, lighting, pending updates and execution
order still match. A match on coordinates alone cannot establish
that. No experiment here changes the host tick order or the distance
travelled by each guest.

## Routed inventories

Set up the Silver pack inputs listed in the README. Use a built
LazuriaLoader checkout and a Worldline checkout with the logistics
judge. Run one pack at a time on the local machine.

    ./boron remote logistics

From Worldline, run `./wl peer /private/remote-run` to rejudge the two
host logs, the two guest logs and the input manifest. The control has
the same pack, probe and Aero test consumer as the Boron arm. Use
private copies of the game and pack. The generated host properties
apply only to the disposable copies.

The experiment ran with LazuriaLoader `f4df56f1`, Silver's BuildCraft
3.1.5, Logistics Pipes 0.2.5B and IC2. The guest and host use separate
JVMs and a real local connection. The driver places the actual pipes
and puts three iron ores in a source chest. The only other chest
starts empty. One request pipe feeds the chest. The other sits above
an unpowered macerator.

    Source -- Provider -- Basic -- Basic -- Request -- Guest chest
                            |
                          Basic
                            |
                         Request
                            |
                      Machine input

The host issues requests through Logistics Pipes' order API after the
guest joins. The driver observes the inventory and the item count in
each pipe on every tick. It never writes the two destination slots.
The host checks for a stable delivery for 40 ticks before continuing.

| Observation | Original pack | With Boron |
| --- | --- | --- |
| Gold order with no gold in stock | Rejected | Rejected |
| After 40 ticks | 3 in store, 0 delivered | 3 in store, 0 delivered |
| Iron order to the top of the macerator | 2 in store, 1 in slot zero | 2 in store, 1 in slot zero |
| Iron order to the chest | 1 in store, 1 in each destination | 1 in store, 1 in each destination |
| Guest takes ore and returns it | 4 moves, 0 violations | 4 moves, 0 violations |

Both branches showed traffic in precisely the four expected pipes.
The other machine slots and all pipes were empty after delivery.
The guest waited for host acknowledgements and ended with an empty
cursor. The observer reported 32 Aero poses and five CPU draw batches
on each side. The candidate SHA-256 was
`1491fc9a3a18f53c16dbc87e68662abb7e79b9d2b3ed2094b5bfee5559241817`.

Worldline rejected altered copies with the wrong branch, missing ore,
a duplicate in the guest inventory or missing evidence of the refused
order. The test covers delivery and synchronized chest use. It leaves
GUI ordering, crafting, powered processing, competing writers and
persistence across a restart untested.
