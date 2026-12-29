# Buried terrain on Beta 1.7.3

Historical baseline. See [the current renderer](renderer.md) for the integrated client.

Local client investigation, 2026-12-27. The rebuild and movement control is the
[previous Boron](frame-and-tail.md) at 0826e8e. Both arms run on the same
loader within each experiment. The mod still uses the original renderer,
display lists, thread and section update policy.

| Artifact | SHA-256 |
| --- | --- |
| Previous Boron | `0ac37fa58d8e3a68fdbe04f5d30961456e0a34176dd6d2bb796f2f321acd3409` |
| Boron with terrain | `d89b4f3073fd339b7dc4aaffbf345fd9692ddbeba9d2932952c72c612d9268da` |
| Graphical and pack loader | `02106020b4133506b06de8afe5a719435dd6745d68f60e99fa4f44212a3f9d07` |

## What changes

The section builder asks for the ID of each block it might draw. Only
this selection can return air for a buried cube. Lighting, neighbors and
gameplay still read the real block. Eligible centers are stone, dirt,
cobblestone, sand, gravel, gold ore, iron ore, coal ore, lapis ore and
sandstone. All six neighbors must belong to that list or be grass or
bedrock. Heights 0 and 127 keep the original path.

The adapter requires the two expected host archives and a reviewed method
fingerprint in the official or intermediary namespace. Any additional
archive disables this transform. Only a game log with `BORON_TERRAIN`
witnesses activation in that run. The other optimizations decide separately.

## What caught mistakes

- `./boron chamber terrain` asks the private original client for face
  visibility. Each seed exercises 128 groups of 8,192 neighborhoods in two
  JVMs. Seeds 173 and 777777 each produced 128 stable groups, zero differences
  and 128 detections of a deliberately sealed face. The test also checks
  the center light read when a cube is skipped. A retained cube uses the
  game renderer. The Chamber does not simulate that renderer.
- The adapter test exercises the original class file, a method with an
  extra instruction, repeat application and missing or extra archives.
  The original version 49 class exposed an incompatibility with newer
  stack map frames. The patch now omits those frames on older class files.
- A fully solid section exposed a second mistake. Skipping the light
  query preserved the vertices but changed the sky light flag in 10 of
  12 rebuilds. The selected implementation reads brightness at the
  center before skipping the cube. A Playtest case requires that read.
- Grouping detailed clouds into two batches instead of 72 lowered full
  frame draw-array submissions from 99 to 29. Median throughput fell in
  both orders. The cloud change was discarded.

## Desktop controls

Windows, Ryzen 7 7700, RTX 4060, driver 610.88, Temurin 21.0.13, LWJGL 2.
Use a fresh copy of seed 777777 at (0.5, 92.62, 0.5), pitch 20°, stock Far,
fancy graphics and smooth lighting on, Advanced OpenGL and VSync off.
The hidden 1920 × 1080 canvas finishes each timed render with `glFinish`.
Ticks are paused after setup. Other processes shared the machine. These
measurements exclude presentation and do not establish displayed FPS,
mobile performance, a mod pack speedup or a comparison against Halite.

### Rebuilding during a camera turn

Two resident clients alternate in ABBA BAAB order for zero and four
rebuilds per frame and BAAB ABBA for one. Swap A and B in a second
campaign. Each client warms for 540 renders and another 128 before
each 500-frame turn. Before each timed render, dirty and rebuild the
specified number of sections in ID order with stride 397 modulo 5,408.
This controlled load bypasses the normal scheduling decision.

| Rebuilds per frame | Median FPS, previous → new | Median turn p99, ms | Mean rebuild cost per frame, ms |
| ---: | ---: | ---: | ---: |
| 0 | 162.5 → 171.1 | 15.06 → 15.79 | — |
| 1 | 205.0 → 228.1 | 9.85 → 9.25 | 0.77 → 0.50 |
| 4 | 125.4 → 154.5 | 15.06 → 12.77 | 2.99 → 1.90 |

Each cell compares eight turns per side within one workload. At four
rebuilds, median FPS went from 126.1 to 152.6 in one campaign and 124.5
to 155.2 in the other. Both runs also favored the new JAR at one rebuild.
All 34 corresponding framebuffer CRCs and all sampled draw counts matched.

The zero-rebuild turns ran first under variable load. Pooling all frames
and elapsed time there reverses the result, from 174.1 to 166.8 FPS.
Treat the idle result as unresolved. Comparing the rows to each other
would mix different background load and warmup conditions.

### Rebuilds in isolation

Run four fresh clients, one at a time in previous / new / new / previous
order. For each one capture all 5,408 sections, warm up with one in seven,
then time eight batches of 772 or 773 sections. Rotate the start offset
modulo seven. Include dirtying and compilation. Wait for the GPU after
each batch outside the timer. These times cover 12,362 rebuilds per arm.

| Time | Previous | New | Reduction |
| --- | ---: | ---: | ---: |
| Elapsed | 10.005 s | 6.301 s | 37.0% |
| Render thread CPU | 6.563 s | 3.359 s | 48.8% |

All four captures agreed on 3,742 nonempty submissions, 10,583,064 vertices
and CRC32 1726671698 over the vertex streams, modes and counts. After the
timed batches, 144 rebuilds exercised edits at x and z of −1 and 0 and
heights 0, 64 and 127, with ambient occlusion on and off. Another 12
covered a solid section, opening and closing a cavity, glass, water and
edits just across a boundary. Layer flags, empty state, sky light, dirty
state and geometry digests matched in all 156 cases. Both framebuffer
checkpoints agreed. Checksums sample outputs and cannot prove equivalence.

### Moving the camera

In a separate pair of campaigns the game chose when to rebuild sections.
Move the camera 48 blocks along Z and back over 960 renders, at the same
height, heading and pitch, with a cosine easing curve. Keep simulation
paused. Run ABBA BAAB, swap roles and repeat. Across eight trips per arm,
the median rate rose from 188.2 to 206.1 FPS. Median trip p99 went from
15.96 to 13.53 ms. The aggregate rates were 154.1 and 165.4 FPS. The
second campaign alone was close at 162.0 and 162.6 aggregate FPS.

The game rebuilt 802 sections on each first trip and 799 on each repeat.
Outside the timing window, drain the remaining work and compare the final
view. Each pair agreed on rebuild counts, pending iterations, final image
and draw counts. This scripted movement excludes live ticks and the cost
of draining the queue. The spread between trips warrants a quieter retest.

## Separate GPU experiment

The private Lab also replaced terrain submission with an indexed vertex
buffer on the desktop test machine. This trial compares the same new
Boron JAR in both arms. The control submits the game's display lists.
The candidate records the original vertex stream and draws it from its
own GPU buffer. It still pays for building the lists, uses the existing
visibility and ordering decisions and needs a draw for each visible
section and pass. This code is absent from the mod.

Folding the section transforms into the vertex positions changed pixels.
Keeping local coordinates and replaying the transforms fixed the larger
errors. Dividing each color channel by 255 still changed 25 of 12,441,600
pixels by one level across six RGBA frames. Multiplying by a single
precision reciprocal reproduced all six images exactly on this driver.
Checking duplicate corners and reusing them via indices retained those
six matches. The trial stored 7,282,512 vertex records in place of
10,923,768. These counts include startup submissions. They exclude the
index buffer, unused capacity and original game lists. They do not measure
total GPU memory.

Two additional campaigns ran 840 warmup frames per client and 128 untimed
frames before each 580-frame turn. Compare local space indexed draws to
the original submissions in ABBA BAAB and BAAB ABBA order. All 18
corresponding frame CRCs matched.

| Campaign | Median FPS, lists → indexed | Median turn p99, ms |
| --- | ---: | ---: |
| First | 167.9 → 175.4 | 18.53 → 17.96 |
| Reversed | 263.3 → 388.4 | 12.62 → 5.41 |

The effect varied widely with background load. Pooling the two campaigns
by total frames and elapsed time gave 191.3 and 249.0 FPS. A subsequent
replay with a standalone Java launcher matched nine more frames but the
median went from 187.3 to 180.7 FPS. Aggregate rates in that replay were
190.2 and 199.2 FPS. The speedup is unresolved. The measurements do not
establish sustained 300 FPS. The buffer only grows in this bounded trial.
Before replacing the original path, test range reuse, dirty and unloaded
sections, resource reload, transparent draw order, custom block renderers
and driver coverage. A modded scene needs its own graphical controls.
Keep the previous section visible until the replacement is complete.

## Worldline and pack scope

Worldline 3 85e0da3, Java 8 game probes and JDK 21 builds. The map tests,
seven Playtest cases and seven clipping examples passed. The visibility
and chunk Chambers passed seed 173. The client basics and server
arrow-explosion comparisons matched the original game. Client Lab ran two
rounds with the loader on both sides. The receipt verified and all eight
candidate activation records include terrain. Only the provider patch ran
on the server. These checks do not time real frames.

Both pack checks used the final JAR in fresh temporary installations.
Mango matched the control at 240 ticks on all 12 BuildCraft routes to
chests and unpowered IC2 machines in two solo and two hosted runs per
arm. Silver matched 91 mod loading messages and the host startup, list,
save and stop checkpoints twice per arm. Neither pack activated terrain.
These checks cover pack behavior with the optimization absent. There was
no graphical pack test or connected guest. The GPU experiment ran only
on the clean client.

A live launcher edit invalidated early process exits and an initial
Silver input directory lacked the required configuration. The results
above use a fresh consumer tree with the final sources, the prepared pack
inputs and successful exits. Local Worldline reports are under
`build/terrain-evidence/`. Original game inputs and the desktop Lab are
kept outside this repository.
