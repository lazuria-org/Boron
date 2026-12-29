package dev.boron.mixin;

import org.spongepowered.asm.mixin.Mixin;

// Empty mixins schedule the shape-checked edits in Station.postApply.
@Mixin(targets="net.minecraft.class_353", remap=false)
abstract class Region {}

@Mixin(targets="net.minecraft.class_81", remap=false)
abstract class Storage {}

@Mixin(targets="net.minecraft.class_18", remap=false)
abstract class SaveWorld {}

@Mixin(targets="net.modificationstation.stationapi.api.util.collection.PackedIntegerArray", remap=false)
abstract class PackedSection {}

@Mixin(targets="net.modificationstation.stationapi.impl.world.FlattenedWorldManager", remap=false)
abstract class SavedSection {}

@Mixin(targets="net.minecraft.class_326", remap=false)
abstract class Cache {}

@Mixin(targets="net.minecraft.class_79", remap=false)
abstract class ServerCache {}

@Mixin(targets="net.minecraft.class_84", remap=false)
abstract class Frustum {}
