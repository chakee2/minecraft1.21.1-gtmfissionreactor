package com.gtmfissionreactor.item;

import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.block.FissionFuelBlockEntity;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.IElectricItem;
import com.gregtechceu.gtceu.api.item.component.IAddInformation;
import com.gregtechceu.gtceu.api.item.component.IInteractionItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The fuel block exchanger: with it in the main hand and a fuel block in the off hand, right clicking a
 * fully decayed fuel block (seen through the reactor casing, see the client renderer) swaps the two.
 * The old block lands in the inventory with its data, the new one takes its place without the
 * multiblock ever noticing more than a fuel block turning into another fuel block.
 *
 * The energy is a normal GT electric item (charged in a charger like the prospector); one swap costs
 * {@link #COST} EU.
 */
public class FuelExchangerBehavior implements IInteractionItem, IAddInformation {

    /** EU taken for one successful swap. */
    public static final long COST = 100_000;
    /** How far away fully decayed blocks are overlaid, aimed at and swapped. */
    public static final double RANGE = 32;

    /**
     * The fully decayed fuel block the player is looking at, or null. The reactor casing hides the fuel,
     * so the vanilla pick would always stop on the casing: this ray ignores everything else.
     */
    public static BlockPos findTarget(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 step = player.getViewVector(1.0F).scale(0.1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos last = null;
        for (int i = 0; i <= (int) (RANGE / 0.1); i++) {
            Vec3 point = eye.add(step.scale(i));
            pos.set(point.x, point.y, point.z);
            if (pos.equals(last)) continue;
            last = pos.immutable();
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return null;
            if (level.getBlockState(pos).getBlock() instanceof FissionFuelBlock fuel && fuel.isFullyDecayed()) {
                return last;
            }
        }
        return null;
    }

    /** The fuel block held in the off hand, or null when it is not a block that may go into a reactor. */
    public static FissionFuelBlock heldFuel(Player player) {
        if (player.getOffhandItem().getItem() instanceof BlockItem item && item.getBlock() instanceof FissionFuelBlock fuel
                && !fuel.isFullyDecayed()) {
            return fuel;
        }
        return null;
    }

    private static boolean hasEnergy(ItemStack stack, Player player) {
        if (player.isCreative()) return true;
        IElectricItem electric = GTCapabilityHelper.getElectricItem(stack);
        return electric != null && electric.discharge(COST, Integer.MAX_VALUE, true, false, true) >= COST;
    }

    /**
     * Runs before the block's own use, so a controller or hatch behind the crosshair does not open its GUI
     * instead of the swap.
     */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (findTarget(context.getLevel(), context.getPlayer()) == null) return InteractionResult.PASS;
        return context.getLevel().isClientSide ? InteractionResult.SUCCESS : swap(context.getLevel(), context.getPlayer());
    }

    /** For a crosshair on a block that has no use of its own. */
    @Override
    public InteractionResultHolder<ItemStack> use(ItemStack item, Level level, Player player, InteractionHand usedHand) {
        if (usedHand != InteractionHand.MAIN_HAND || findTarget(level, player) == null) {
            return InteractionResultHolder.pass(item);
        }
        if (level.isClientSide) return InteractionResultHolder.success(item);
        return switch (swap(level, player)) {
            case SUCCESS, CONSUME -> InteractionResultHolder.consume(item);
            case FAIL -> InteractionResultHolder.fail(item);
            default -> InteractionResultHolder.pass(item);
        };
    }

    /** Server side: checks everything, then trades the block at the crosshair for the off hand's block. */
    private static InteractionResult swap(Level level, Player player) {
        BlockPos pos = findTarget(level, player);
        if (pos == null) return InteractionResult.PASS;
        ItemStack stack = player.getMainHandItem();
        FissionFuelBlock fuel = heldFuel(player);
        if (fuel == null) {
            player.sendSystemMessage(Component.translatable("gtmfissionreactor.exchanger.no_fuel").withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (!level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!hasEnergy(stack, player)) {
            player.sendSystemMessage(Component.translatable("gtmfissionreactor.exchanger.not_enough_energy")
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // The old block leaves its data on the drop, like it would when mined.
        BlockState oldState = level.getBlockState(pos);
        int oldUnbreaking = level.getBlockEntity(pos) instanceof FissionFuelBlockEntity oldCell
                ? oldCell.unbreakingLevel() : 0;
        List<ItemStack> drops = Block.getDrops(oldState, (ServerLevel) level, pos, level.getBlockEntity(pos));
        level.removeBlock(pos, false);

        // The new block goes in through the off hand item's own use, so a used block item brings
        // its remaining durability and Unbreaking along, and nothing is used up in creative.
        ItemStack offhand = player.getOffhandItem();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        InteractionResult placed = offhand.useOn(
                new UseOnContext(level, player, InteractionHand.OFF_HAND, offhand, hit));
        if (!placed.consumesAction()) {
            // Put the old block back; its only data is the Unbreaking level.
            level.setBlock(pos, oldState, Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof FissionFuelBlockEntity restored) {
                restored.setUnbreakingLevel(oldUnbreaking);
            }
            return InteractionResult.PASS;
        }
        for (ItemStack drop : drops) {
            player.getInventory().placeItemBackInInventory(drop, false);
        }
        if (!player.isCreative()) {
            IElectricItem electric = GTCapabilityHelper.getElectricItem(stack);
            if (electric != null) electric.discharge(COST, Integer.MAX_VALUE, true, false, false);
        }
        level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.6F, 1.4F);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("gtmfissionreactor.tooltip.exchanger.usage").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("gtmfissionreactor.tooltip.exchanger.cost", COST).withStyle(ChatFormatting.GRAY));
    }
}
