package com.gtmfissionreactor.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

import java.util.Objects;
import java.util.Optional;

/**
 * The reactor-wide numbers, read from the data map "gtmfissionreactor:fission_reactor" attached to the controller
 * block (data/gtmfissionreactor/data_maps/block/fission_reactor.json inside the mod jar; a pack overrides it).
 *
 *  - cycle_ticks: length of one cycle in ticks (20 ticks = 1 s). Heating, durability loss, coolant and
 *    natural cooling are all settled once per cycle.
 *  - power_factor: output EU/t = heat^3 * power_factor (0.0000002: 5000 K -> 25k EU/t)
 *  - heat_decay_ratio / heat_decay_flat: heat lost per cycle = the lower of ratio * heat and the flat value
 *  - overheat_kelvin_per_power: Kelvin over the coil limit that add one unit of explosion strength
 *  - max_explosion_power: ceiling for the explosion strength (a vanilla explosion's cost grows with the
 *    cube of its power, so an unbounded one freezes the server)
 *  - overheat_chance_factor: explosion chance per cycle = Kelvin over the limit / coil limit * factor
 *    (1.0 = "1% over = 1% chance")
 */
public record FissionReactorData(double powerFactor, double heatDecayRatio, long heatDecayFlat,
                                 double overheatKelvinPerPower, double maxExplosionPower,
                                 int cycleTicks, double overheatChanceFactor) {

    /** The built-in values, used when the controller block has no data map entry. */
    public static final FissionReactorData DEFAULT =
            new FissionReactorData(0.0000002, 0.03, 200_000, 100, 64, 100, 1.0);

    public static final Codec<FissionReactorData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("power_factor", DEFAULT.powerFactor).forGetter(FissionReactorData::powerFactor),
            Codec.DOUBLE.optionalFieldOf("heat_decay_ratio", DEFAULT.heatDecayRatio).forGetter(FissionReactorData::heatDecayRatio),
            Codec.LONG.optionalFieldOf("heat_decay_flat", DEFAULT.heatDecayFlat).forGetter(FissionReactorData::heatDecayFlat),
            Codec.DOUBLE.optionalFieldOf("overheat_kelvin_per_power", DEFAULT.overheatKelvinPerPower)
                    .forGetter(FissionReactorData::overheatKelvinPerPower),
            Codec.DOUBLE.optionalFieldOf("max_explosion_power", DEFAULT.maxExplosionPower)
                    .forGetter(FissionReactorData::maxExplosionPower),
            Codec.intRange(1, 72000).optionalFieldOf("cycle_ticks", DEFAULT.cycleTicks).forGetter(FissionReactorData::cycleTicks),
            Codec.DOUBLE.optionalFieldOf("overheat_chance_factor", DEFAULT.overheatChanceFactor)
                    .forGetter(FissionReactorData::overheatChanceFactor)
    ).apply(instance, FissionReactorData::new));

    public static final DataMapType<Block, FissionReactorData> TYPE = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(DataMaps.MOD_ID, "fission_reactor"), Registries.BLOCK, CODEC)
            .synced(CODEC, true)
            .build();

    /** The data map entry of the controller block, or the built-in values. */
    public static FissionReactorData of(Block controllerBlock) {
        Optional<ResourceKey<Block>> key = BuiltInRegistries.BLOCK.getResourceKey(controllerBlock);
        return key.isPresent() ? Objects.requireNonNullElse(BuiltInRegistries.BLOCK.getData(TYPE, key.get()), DEFAULT)
                : DEFAULT;
    }

    /** Length of one cycle in whole seconds (20 ticks), for texts like the JEI coolant line. */
    public int cycleSeconds() {
        return Math.max(1, cycleTicks / 20);
    }

    static void register(RegisterDataMapTypesEvent event) {
        event.register(TYPE);
    }
}
