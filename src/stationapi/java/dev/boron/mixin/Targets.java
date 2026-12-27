package dev.boron.mixin;

import org.spongepowered.asm.mixin.Mixin;

// Empty mixins schedule the shape-checked edits in Station.postApply.
@Mixin(targets="net.minecraft.class_353", remap=false)
abstract class Region {}

@Mixin(targets="net.minecraft.class_326", remap=false)
abstract class Cache {}

@Mixin(targets="net.minecraft.class_79", remap=false)
abstract class ServerCache {}

@Mixin(targets="net.minecraft.class_84", remap=false)
abstract class Frustum {}
