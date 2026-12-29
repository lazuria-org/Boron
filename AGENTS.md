# Working on Boron

Keep repository artifacts in English. Keep the shared Beta 1.7.3 kernels
on Java 8. Use the Lazuria SPI and its ASM dependency in src/lazuria,
the startup agent with private ASM in src/classic and Babric Mixins in
src/stationapi. StationAPI owns terrain submission on that path.
Run ./boron verify-dist and the applicable independent boots for packaging
changes. See docs/distributions.md for the fixtures.
Keep the original JAR, saves, packs and decompiled code outside the repository.
No runtime dependency on Aero or on verification tools.

Require a measured benefit and original behavior in the reviewed scenarios.
Record both the adapter and actual transformed classes. Treat a missing
witness or unstable reference as unresolved. A foreign provider stays with
its mod. Do not change the renderer, host tick order, network protocol or
world generation behind a user toggle. Keep rejected experiments out of
src/main. Never make an experimental implementation the default by omission.

Use ./boron check, the affected Chamber and Lab workloads, and paired client
and server controls. Recheck both packs for changes to provider or loader
integration. Compare controls and candidates with the same private inputs
outside players' installations. Publish the scope and remaining limits with
the results. Record contract changes separately from product changes.

Keep guides under `docs/` in the same commit as the behavior they describe.
Review each public page before setting `publish: true` in its front matter.
LazuriaDocs collects pinned commits. Never edit generated site pages by hand.
Builds and offline tests must work without a documentation checkout.
Update [the user guide](docs/overview.md) when commands or scope change.
