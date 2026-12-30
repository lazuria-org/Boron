# Predicting server height samples

## Who owns the world

The dedicated game thread still asks for every chunk, generates its blocks,
populates it, schedules lighting, saves it and publishes it to players.
Only three calls to the original 3D noise sampler can run ahead. The
Classic adapter recognizes the original overworld by its class digest.
Lazuria also requires the stock archive set and the reviewed remapped
noise classes. StationAPI, pack hosts and replacement generators stay
on their existing paths.

Each site observes two successive positions on the requesting thread.
A one-chunk step on one axis predicts one more step in the same direction.
A job owns a scratch buffer for 5 by 17 by 5 values and calls the original
noise source. Workers never receive the world, player, provider, shared
random stream or game output array. The next call can reuse only a
completed result for the same source, coordinates, shape and scales.
It preserves the caller's buffer. When the result is missing, late or
inapplicable, the game thread calls the original immediately.

The executor has at most three lower-priority daemon threads, a queue
of three and a five-second idle timeout. It reserves two logical CPUs
when sizing the pool. At two or fewer available CPUs it submits no jobs.
No thread waits on a prediction. Misses can use extra CPU. This design
follows the priority given to requested terrain in
[Calcite's pre-generation notes](https://github.com/ellipog/calcite/blob/main/docs/pregen.md).
Boron keeps all decoration and visible world changes in game order.

## Reproduction

On Linux or WSL, set up the distribution dependencies as described in
the README. Use a JDK 21 for the build, set `GAME_JDK` to Java 8 and
`SERVER_JAR` to a private original Beta 1.7.3 dedicated server. Run

    ./boron frontier

The fixture checks the input hash and launches paired JVMs with six
visible processors, Serial GC and a 1,300 MiB maximum heap. It swaps
the order of the arms between seeds. Each arm requests 40 rows of
32 chunks and times the last 32 rows. The game serializes all 1,280
chunks in request order after the timer stops. Control and Classic have
to produce identical digests. A separate full-world trial requires the
patch and hit witnesses, recomputes each sampled field synchronously
inside the same JVM, checks every raw double and verifies output array
identity. Audit time is excluded from the paired timings.

## December 29, 2026

Times are milliseconds per row of 32 requests, shown as original / Boron.
The straight path advances along Z. The turn path alternates X direction
and changes strips, with a jump halfway through. These are generator
costs on one WSL machine under varying background load.

| Path | Seed | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: |
| Straight | 173 | 50.18 / 25.19 | 58.86 / 37.04 | 111.75 / 97.95 |
| Turns | 173 | 55.74 / 32.47 | 67.11 / 60.58 | 112.36 / 150.80 |
| Straight | -173 | 61.40 / 38.53 | 79.37 / 49.60 | 159.78 / 99.67 |
| Turns | -173 | 59.65 / 31.66 | 86.38 / 45.74 | 134.24 / 95.73 |

All four digest pairs matched across 5,120 generator requests per arm.
The two in-process audits matched all 3,264,000 values across 7,680
calls. Three initial full-world controls had different final digests
even with the original alone. The audit therefore establishes agreement
at the sampler boundary. Whole populated worlds, sustained multiplayer
TPS and a fixed upper bound on pauses remain outside this result. The
turns with seed 173 had a higher single maximum with Boron.

A second run after the pack trials exited used the same binaries and
parameters. All generator digests matched the corresponding controls
and both audits passed again. The single worst batch on turns with
seed 173 went in the other direction on the repeat. There is no
consistent worst-case improvement for that route across these runs.

| Path | Seed | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: |
| Straight | 173 | 45.60 / 22.84 | 59.63 / 45.83 | 104.16 / 82.09 |
| Turns | 173 | 58.59 / 22.96 | 82.47 / 28.82 | 155.75 / 83.98 |
| Straight | -173 | 58.01 / 27.83 | 85.80 / 43.51 | 156.61 / 98.87 |
| Turns | -173 | 50.91 / 22.69 | 67.28 / 29.81 | 108.99 / 78.75 |

A separate six-processor launch on stock LazuriaLoader `f4df56f1`
reported `BORON_FORECAST net/minecraft/unmapped/C_49004282 calls=3` and
`BORON_FORECAST_HIT net.minecraft.unmapped.C_43697299`, reached ready and
saved the world at shutdown. The Worldline server comparison used
`arrow-explosion`. The client control used `basics`. In the five
two-processor packaging boots the original readers reopened all regions,
including the Classic installer result. These boots test the fallback.

## Connected pack controls

The pack trials used the Lazuria distribution below, loader `f4df56f1`,
Java 8 and Aero's disposable CPU consumer on both peers. Each peer
reported 32 poses and five draw batches. Worldline `c066f57` accepted
both sets of logs. Each of the four host sessions had four inventory
moves with zero violations. The test requests seed 777777, but the
pack spawn positions can differ. It compares the same chest within
each session and the transaction outcomes across the two arms.

Mango's BuildCraft pipes delivered to the chest and separately into
the input of an unpowered IC2 macerator while the guest was present.
The Worldline check rejected an older chest-only capture and failed
a copy of the candidate log with the ore moved to the wrong slot.
Silver exercised a chest menu only. No test exercised Logistics Pipes
routing, competing writers, WAN latency or graphics. The dedicated
forecast is inactive in these modded hosts.

| Distribution | SHA-256 |
| --- | --- |
| Classic | `e9a6febad5eb20cac1b9e0c6ae49cf55f736b29168ab5dcde68125463b64e420` |
| Lazuria | `1491fc9a3a18f53c16dbc87e68662abb7e79b9d2b3ed2094b5bfee5559241817` |
| StationAPI | `3dfdf0bda787745a17a9a5de635270a24d790284e27de317d85f9c0fd8c9b9da` |
