package com.gtmfissionreactor.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps the remaining durability and the Unbreaking level of one placed fission fuel block.
 *
 * The reactor controller does all the bookkeeping; this block entity only stores the numbers, so they
 * survive a chunk unload, an unformed structure and a broken controller. When the block is broken both
 * travel with the item (the durability as vanilla block_entity_data, Unbreaking as the item's normal
 * enchantment component) and {@link FissionFuelBlockItem} copies them into the freshly placed block.
 */
public class FissionFuelBlockEntity extends BlockEntity {

    /** NBT key of the remaining durability, inside the block entity tag and on the item. */
    public static final String DURABILITY_TAG = "durability";
    /** NBT key of the Unbreaking level, inside the block entity tag. */
    public static final String UNBREAKING_TAG = "unbreaking";
    /** No durability stored yet: the block still has its full durability. */
    public static final double FULL = Double.NaN;

    private double durability = FULL;
    private int unbreakingLevel;

    public FissionFuelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The block entity type shared by all fission fuel blocks (registered with the fresh U-235 block). */
    public static BlockEntityType<FissionFuelBlockEntity> type() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("gtmfissionreactor", "u235_fuel_block");
        @SuppressWarnings("unchecked")
        BlockEntityType<FissionFuelBlockEntity> type =
                (BlockEntityType<FissionFuelBlockEntity>) BuiltInRegistries.BLOCK_ENTITY_TYPE.get(id);
        return type;
    }

    public FissionFuelBlock fuelBlock() {
        return (FissionFuelBlock) getBlockState().getBlock();
    }

    /** Remaining durability; a freshly placed block reports its maximum. */
    public double getDurability() {
        if (Double.isNaN(durability)) durability = fuelBlock().maxDurability();
        return durability;
    }

    public void setDurability(double durability) {
        this.durability = durability;
        setChanged();
    }

    /** The block's Unbreaking level, 0 without the enchantment. */
    public int unbreakingLevel() {
        return unbreakingLevel;
    }

    public void setUnbreakingLevel(int level) {
        this.unbreakingLevel = Math.max(0, level);
        setChanged();
    }

    /** The dropped item: durability and Unbreaking. */
    @Override
    public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
        super.saveToItem(stack, registries);
        if (unbreakingLevel > 0) {
            ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            enchantments.set(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING),
                    unbreakingLevel);
            stack.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
        }
    }

    /** Remaining durability stored on a fuel block item; a pristine item reports its maximum. */
    public static double durabilityOf(ItemStack stack, FissionFuelBlock fuel) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (data != null && data.getUnsafe().contains(DURABILITY_TAG, Tag.TAG_DOUBLE)) {
            return data.getUnsafe().getDouble(DURABILITY_TAG);
        }
        return fuel.maxDurability();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        durability = tag.contains(DURABILITY_TAG, Tag.TAG_DOUBLE) ? tag.getDouble(DURABILITY_TAG) : FULL;
        unbreakingLevel = tag.contains(UNBREAKING_TAG, Tag.TAG_ANY_NUMERIC) ? Math.max(0, tag.getInt(UNBREAKING_TAG)) : 0;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // A full block writes nothing, so pristine items carry no data.
        if (!Double.isNaN(durability)) tag.putDouble(DURABILITY_TAG, durability);
        if (unbreakingLevel > 0) tag.putInt(UNBREAKING_TAG, unbreakingLevel);
    }
}
