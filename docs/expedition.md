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

The script builds Classic and launches eight fresh dedicated server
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
