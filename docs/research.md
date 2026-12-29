# Performance techniques for Beta 1.7.3

Reviewed on 2026-12-27. Links are design references. No renderer, patch set,
library, game code or asset from these projects ships in Boron. The loader
supplies its SPI and ASM. The unit of acceptance is a behavior-preserving change
on an observed path, measured including its overhead.

The [stall investigation](stalls.md) separates first visits to terrain
from recurring saves using delayed movement and stationary controls.

## Adopted in this workspace

| Reference | Idea and boundary | Check |
| --- | --- | --- |
| [Lithium](https://github.com/CaffeineMC/lithium/blob/develop/lithium-fabric-mixin-config.md), [fastutil](https://github.com/vigna/fastutil), [Agrona](https://github.com/aeron-io/agrona) | Avoid repeated object lookups. Use bounded primitive keys in front of one provider's authoritative private map. Preserve its view, mutation and iteration semantics. | Random collisions, replacements, removals, views, flat and spatial layouts. Record the actual transformed classes for each side. |
| [Sodium](https://github.com/CaffeineMC/sodium), [MoreCulling](https://github.com/FxMorin/MoreCulling), [JOML](https://github.com/JOML-CI/JOML) | Reject an axis-aligned box using a support point per plane. Preserve the strict boundary, doubles and reversed endpoints. Only the known predicate can be replaced. | Call the original client directly in a separate test JVM. Include tilted planes, very small distances and non-finite coordinates. |
| [ImmediatelyFast](https://github.com/RaphiMC/ImmediatelyFast), [Halite](https://www.curseforge.com/minecraft/mc-mods/halite) | Reduce submissions and reuse prepared geometry while respecting custom renderers. Aero batches its own triangles in caller order. Boron keeps the game's submission order and third-party draws. | Tower and sparse scene checks, buffer boundaries, position, UV, normal and submission order. |
| [FerriteCore](https://github.com/malte0811/FerriteCore/blob/main/summary.md), [ModernFix](https://github.com/embeddedt/ModernFix) | Share immutable data. Aero keeps one mesh and clip set, with reusable poses for equal animation phases. | Interleaved phase clocks, per-frame reset, cold and reused state. No mutable global asset registry. |

[Boron terrain](terrain.md) filters a small set of buried cubes during
section builds. The [renderer](renderer.md) can batch the resulting faces
on supported clients. See the [current measurements](optimization.md) for
scratch reuse, active travel and the remaining main-thread work. A trial
that combined cloud submissions reduced draw calls and lost throughput.
The product keeps the original cloud path.

## Rendering limits

| Research | Decision for this build |
| --- | --- |
| [Distant Horizons](https://modrinth.com/mod/distanthorizons/), [FarPlaneTwo](https://github.com/PorkStudios/FarPlaneTwo), [Meridian](https://www.curseforge.com/minecraft/mc-mods/meridian-lod) | Distant geometry changes the view and needs a source of distant data. No additional chunk requests, generated terrain, LOD cache or altered horizon. A valid comparison would require saved, visited terrain and matching silhouettes, fog, seams and rebuild latency. |
| [Voxy](https://modrinth.com/project/voxy), [Nvidium](https://github.com/MCRcortex/nvidium), [Nvidium-VK](https://www.curseforge.com/minecraft/mc-mods/nvidium-vk) | A modern GPU path needs specific driver capabilities and ownership of terrain buffers. It cannot assume a mod's OpenGL calls draw into its target. No second rendering backend. |
| [VulkanMod compatibility](https://modrinth.com/mod/vulkanmod), [VulkanMod source](https://github.com/xCollateral/VulkanMod) | Direct OpenGL calls by other mods are a documented compatibility risk. Lazuli's design for a standalone renderer does not provide interoperability for them. The local WSL Vulkan device was CPU llvmpipe. No hardware Vulkan speed claim. |
| [meshoptimizer](https://github.com/zeux/meshoptimizer), [EntityCulling](https://github.com/tr7zw/EntityCulling), [masked occlusion culling](https://github.com/GameTechDev/MaskedOcclusionCulling) | Reordering transparent surfaces or skipping callbacks can be observable. Keep draw order. A camera teleport, open door or modded bounding volume must never hide visible content. |

## Other systems

- [C2ME](https://github.com/RelativityMC/C2ME-fabric), [Moonrise](https://github.com/Tuinity/Moonrise)
  and [JCTools](https://github.com/JCTools/JCTools) inform how to bound queues
  and separate immutable worker inputs. Legacy callbacks have no blanket
  thread-safety contract. Keep world mutation on the owning thread.
- [ScalableLux](https://github.com/RelativityMC/ScalableLux) motivates checking
  redundant light propagation. There is no reviewed optimization here for
  neighbor order, chunk reloads and modded light sources.
- [Krypton](https://github.com/astei/krypton) targets a different networking
  stack. No protocol or packet batching change passed a Beta comparison.
- [Highway](https://github.com/google/highway) illustrates portable SIMD.
  A native implementation needs a substantial measured gain including JNI,
  copying and synchronization, on the supported machines. The
  [Windows session reader](ownership.md) is the first shipped case.

## Server experiments

For a future distance test, record the fraction of the requested view
available during flight, the time to first coverage and peak memory.
[Calcite](https://github.com/ellipog/calcite) reports these for a modern
server at distance 32. Its [pregeneration guide](https://github.com/ellipog/calcite/blob/main/docs/pregen.md)
also measures the impact of background work on a joining player.
Keep simulation distance, full-detail distance and the distant visual
radius separate in any Beta comparison. A view of previously visited
terrain at reduced detail would require its own client renderer and
cache invalidation tests. The section writer adds neither.

See the [frame and tick investigation](frame-and-tail.md) for data.

- [Paper's explosion setting](https://docs.papermc.io/paper/reference/world-configuration/)
  reuses entity lookups. The Beta probe found two density calls in the first
  explosion. A separate opportunity is to avoid repeated reads of the
  same voxel. A hit would require stable state and no observable callback
  between reads. Changing the order of ray steps, random draws or block
  notifications could change the result.
- [libdeflate](https://github.com/ebiggers/libdeflate) can compress a
  complete serialized chunk in one call. Keep the zlib stream and the
  game's region writer. The trial measures buffer copies and JNI. A
  production design would also need bounded scratch memory, error handling
  before replacing any chunk, native targets and pack coverage. Neither
  candidate is part of the mod.
