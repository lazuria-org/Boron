# Boron

Boron is a Java 8 optimization mod for the original Beta 1.7.3 client and
dedicated server on LazuriaLoader. Put one copy of `build/boron.jar` in
the installation's mods directory. It has no settings screen, native binary
or dependency on Aero. The game still owns world state and rendering.

- A provider's private HashMap stays authoritative. A bounded index caches
  non-null hits by integer key on the owning thread. A mutable view or an
  unrecognized bulk change retires the cache permanently for that provider.
- A known client clipping predicate uses a support vertex for each plane.
  It retains the original strict boundary and uses the original coordinate
  precision. The transform checks the method shape and its field accesses.
- On a client with only LazuriaLoader and Boron, the stock section builder
  can skip a known cube surrounded on all six sides by opaque neighbors.
  Only the builder's initial lookup changes. The original renderer still
  reads the full world for lighting and for every adjacent block.
- Changes require the reviewed game version and matching runtime shapes.
  Other providers and renderers keep their own behavior. A pack can leave
  all three paths inactive. Check the log before crediting Boron with a gain.

See [terrain measurements and the separate GPU experiment](docs/terrain.md),
[evidence and limits](docs/evidence.md) and
[performance research](docs/research.md).

## Build

Use Bash on Linux or WSL with JDK 21 in JAVA_HOME. Run setup once against
a built LazuriaLoader checkout. Setup copies build inputs to a new private
BORON_DEPS directory and refuses to replace an installation. Choose a fresh
path to change the loader. No dependency is downloaded during a build.

    export BORON_DEPS="$HOME/.local/share/lazuria/boron-173"
    ./boron setup /absolute/path/to/built-loader
    ./boron build
    ./boron test

The private directory contains lazuria-loader-b1.7.3-client-0.1.0.jar,
lazuria-loader-b1.7.3-server-0.1.0.jar, asm-9.10.1.jar,
asm-tree-9.10.1.jar, hazards.tsv and SHA256SUMS. Only Boron's classes and
metadata enter the product.

## Verify

Install Worldline 3's native SDK with experiment and experiment.sh, its
private offline runtime and the Playtest runner. Set WORLDLINE to the
Worldline 3 checkout for live paired tests. GAME_JDK selects a Java 8
installation. Both the visibility and terrain oracles use a private
original client JAR.
Reports, raw rows and activation records stay under build.

    ./boron check
    ./boron playtest
    ./boron chamber chunks
    WL_REFERENCE_JAR=/private/client.jar ./boron chamber visibility
    WL_REFERENCE_JAR=/private/client.jar ./boron chamber terrain
    ./boron bench chunks
    ./boron bench linear
    WL_REFERENCE_JAR=/private/client.jar ./boron bench visibility
    WL_PROFILER=/private/meter.so ./boron profile chunks
    ./boron compare client basics
    ./boron compare server arrow-explosion
    ./boron lab client basics 2
    ./boron lab server arrow-explosion 2

Compare runs the original game against the loader with Boron. Lab isolates
the mod by running the loader in both arms. The log line BORON_READY
confirms registration. BORON_CHUNKS, BORON_VISIBILITY and BORON_TERRAIN
identify applied transformations in the game log. The terrain Chamber
also exercises the adapter offline. Only a graphical client can measure
section rebuilds and completed frames.

## Mod packs

Use the prepared pack inputs listed in Worldline's Mango guide. Set
LAZURIA to a stable built loader tree, MANGO_LIBS to its launcher library
cache, and MANGO_GAME to a prepared Volume 3 .minecraft directory.
SILVER_GAME points at the reviewed mixed installation with the 1.2.5
BuildCraft selection. SILVER_CLIENT points to the original 1.2.5 client JAR.
Never check in pack contents or launch against a player's world.

    ./boron mango
    ./boron silver

Both tests copy only fresh launch inputs to temporary directories. The
Mango driver needs the named game and mappings produced by the loader build.
It compares a control and a candidate with two solo and two hosted runs each.
The Silver host checks the specific ModLoader provider, the loaded mod list
and the list/save/stop lifecycle in ABBA order. These jobs use the loopback
ports 28973 and 28974 and must run once per pack at a time.
