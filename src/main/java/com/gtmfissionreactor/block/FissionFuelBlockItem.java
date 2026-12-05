package com.gtmfissionreactor.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.Nullable;

/**
 * The item of a fission fuel block. It can be enchanted (Unbreaking only, see the
 * minecraft:enchantable/durability tag); the level is copied into the placed block's block entity
 * and comes back with the dropped item.
 */
public class FissionFuelBlockItem extends BlockItem {

    public FissionFuelBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Vanilla wants a stack size of 1 and a damage bar; a fuel block has neither, but may be enchanted. */
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player, ItemStack stack,
                                                 BlockState state) {
        boolean changed = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
        if (level.getBlockEntity(pos) instanceof FissionFuelBlockEntity cell) {
            cell.setUnbreakingLevel(EnchantmentHelper.getItemEnchantmentLevel(
                    level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING),
                    stack));
        }
        return changed;
    }
}
