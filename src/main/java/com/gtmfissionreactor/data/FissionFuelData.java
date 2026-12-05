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

import java.util.Optional;

/**
 * The values of one fuel block kind, read from the data map "gtmfissionreactor:fission_fuel" attached to the
 * fresh fuel block. The mod ships data/gtmfissionreactor/data_maps/block/fission_fuel.json inside its jar;
 * a pack with the same path replaces the values. The values are synced to clients for the tooltips.
 */
public record FissionFuelData(int maxDurability, double heatPerFace, double durabilityLoss) {

    public static final Codec<FissionFuelData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("max_durability").forGetter(FissionFuelData::maxDurability),
            Codec.DOUBLE.fieldOf("heat_per_face").forGetter(FissionFuelData::heatPerFace),
            Codec.DOUBLE.fieldOf("durability_loss").forGetter(FissionFuelData::durabilityLoss)
    ).apply(instance, FissionFuelData::new));

    public static final DataMapType<Block, FissionFuelData> TYPE = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(DataMaps.MOD_ID, "fission_fuel"), Registries.BLOCK, CODEC)
            .synced(CODEC, true)
            .build();

    /** The data map entry of a fresh fuel block, or empty when there is none. */
    public static Optional<FissionFuelData> of(Block freshBlock) {
        Optional<ResourceKey<Block>> key = BuiltInRegistries.BLOCK.getResourceKey(freshBlock);
        return key.isPresent() ? Optional.ofNullable(BuiltInRegistries.BLOCK.getData(TYPE, key.get()))
                : Optional.empty();
    }

    /** A decayed stage: the cap is inherited, heat and loss shrink by the factor. */
    public FissionFuelData scaled(double factor) {
        return new FissionFuelData(maxDurability, heatPerFace * factor, durabilityLoss * factor);
    }

    static void register(RegisterDataMapTypesEvent event) {
        event.register(TYPE);
    }
}
