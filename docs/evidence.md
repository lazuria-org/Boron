# Verification record, 2026-12-27

Boron JAR SHA-256
`0ac37fa58d8e3a68fdbe04f5d30961456e0a34176dd6d2bb796f2f321acd3409`.
Worldline 3 revision 850507f. WSL x86-64, Ryzen 7 7700, JDK 21 build,
Java 8 kernel tests. The paired game harness pins the JVM per side.
Other development tasks were running. Treat timings as diagnostics.
All binaries and raw results remain local.

For the later client JAR see [buried terrain](terrain.md), including the
pack exclusion and the light sampling regression.

The [frame and tick investigation](frame-and-tail.md) covers the follow-up
on desktop OpenGL, the 90-tick tail, longer replays and a private save trial.

## Correctness

- The map API tests, three Playtest specs and seven independently reviewed
  clipping examples passed. Two fresh Chamber JVMs per case agreed for seed
  173. Each compared 128 cohorts of 8,192 operations against the original
  client's clipping predicate or an ordinary HashMap. Neither case differed.
  Each exposed its planted defect in all 128 cohorts. This is finite evidence.
- A paired vanilla comparison passed on client basics and server
  arrow-explosion. The loader with Boron reached both transforms in the
  client and one provider in the server. These two scenarios do not extend
  the standalone loader's coverage to all Boron behavior.
- The Mango control and candidate each passed 12 routes, repeated in solo
  and host mode. One item was offered through each face into a chest or an
  unpowered macerator. The final inventories, in-transit and dropped counts
  agreed at 240 actual world ticks. The top of the macerator accepted input.
  Other faces do not have identical semantics. The client clipping patch
  ran in solo. No stock provider patch ran in this pack.
- The Silver host loaded the same 91 mod messages and reached the list,
  save and stop checkpoints twice per arm. No conservation violations were
  recorded. The level's item totals varied even between controls. The test
  does not assert equality of world state. The pack's ModLoader provider
  replaced the stock class and Boron left it alone. Registration was
  observed, with no stock provider acceleration claimed.

Mango uses BuildCraft 2.1.1 and IC2 v1.00. Silver selected BuildCraft 3.1.5
through the 1.2.5 bridge with LogisticsPipes installed. These runs do not
test Silver pipe transfers, a connected guest, all mod combinations or a
real display. The pack loader build starts with 02106020b413. The paired
unmodded client and server loader hashes start with 19639fa8c24b and
530fe9a8fcae. Never pool measurements between those installations.

## Performance

The 64-slot prototype regressed on a linear key stream and was discarded.
The retained 1,024-slot array uses the packed coordinate bits. On the
flat stream its median fell in every campaign. The spatial microbenchmark
ranged from a small improvement to a large one depending on JVM warmup.
The clipping predicate took 375–390 microseconds per 16,384 boxes against
437–447 for the original in three local ABBA campaigns.

A separate JNI cost trial used finite sorted boxes and one direct plane
buffer per batch. With a call per box, the C implementation took 825–826
microseconds per 16,384 boxes against 316–330 for direct Java. Outputs
matched. This trial tested a narrower domain and a different calling
convention from the game-oracle benchmark. The visibility test remains
Java. The [Windows session reader](ownership.md) uses JNI for file I/O.

Worldline Lab used two rounds per campaign, four clean and four instrumented
launches per arm. Tick allocation is the cumulative number of bytes allocated
on the measured simulation thread during the named spans. It is not live
heap size. The control is the same loader without Boron.

| Case and phase | Control, median bytes | Boron, median bytes | Change |
| --- | ---: | ---: | ---: |
| Client basics, tick | 82,438,400 | 62,738,668 | −23.9% |
| Client basics, headless frame | 15,284,432 | 13,521,944 | −11.5% |
| Server arrow-explosion, tick | 46,902,588 | 24,932,360 | −46.8% |
| Server arrow-explosion, chunk preparation | 3,306,533,348 | 161,369,216 | −95.1% |

The server executed about 11% fewer instructions in the first campaign.
Each run contains only 90 server ticks. Nearest-rank p99 therefore picks
the slowest single tick. In the first campaign its median went from 43.2
to 96.9 ms. The largest individual outlier was tick 3 at 388 ms. Both
controls and candidates varied considerably across forks. Worldline left
the tail verdict unresolved. No claim of FPS, TPS or spike elimination
follows from lower allocation.

## Server repeat on a fixed CPU set

Repeating both ABBA rounds with affinity 4–7 yielded the following.
Both campaigns used the same mod and loader bytes and 196 chunk preloads.

| Metric | Loader alone | With Boron | Change |
| --- | ---: | ---: | ---: |
| Chunk allocation | 3,306,154,576 B | 158,402,824 B | −95.2% |
| Tick allocation | 46,768,844 B | 24,946,704 B | −46.7% |
| Instructions per run | 215.07 billion | 185.54 billion | −13.7% |
| Chunk p99 | 83.76 ms | 40.88 ms | −51.2% |
| Tick p50 | 2.09 ms | 1.90 ms | −9.2% |
| Tick p99 | 54.23 ms | 68.86 ms | +27.0% |

Worldline accepted the allocation, instruction and chunk p99 comparisons
with a 10% margin. Both tick timing checks remained unresolved. In seven of
the eight instrumented JVMs the slowest tick was tick 3. This is the
scenario's arrow and explosion interaction. Each side recorded five ticks
of at least 50 ms over 360 captured ticks in this repeat. The association
is descriptive. It does not identify the cause or clear a possible tail
regression. A release decision about stutter requires longer quiet runs.

The first client campaign wrote its receipt before a concurrent change to
the development shell launcher made the outer command exit with an error.
The client numbers above use a fresh, successful campaign on CPUs 2–5.
The two server campaigns and the client repeat all passed receipt checks.
