package com.gtmfissionreactor.block;

import com.gtmfissionreactor.data.FissionFuelData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.HitResult;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * One kind of fission fuel block, with the three values the reactor settles on:
 *
 *  - max durability: how much neighbour loss the block takes before it decays (-1 = never consumed)
 *  - heat per contact face: heat one contact face gains from this block's side (K)
 *  - durability loss: damage this block applies to every touching fuel block, every cycle
 *
 * The values come from the data map entry of the fresh block (data/gtmfissionreactor/data_maps/block/fission_fuel.json).
 * A decayed stage inherits the cap and scales heat and loss by its factor; the last stage is never consumed.
 *
 * The reactor controller does all the bookkeeping; this block only stores its remaining durability
 * and hands it to the dropped item when broken.
 */
public class FissionFuelBlock extends Block implements EntityBlock {

    /** Used when the data map has no entry for the fresh block. */
    private final FissionFuelData defaults;
    /** The fresh block of the decay chain; null for the fresh block itself. */
    @Nullable
    private final Supplier<FissionFuelBlock> base;
    /** Heat and loss multiplier of this stage; 1 for the fresh block. */
    private final double factor;
    /** The next stage; null for the last one, which is never consumed. */
    private final Supplier<FissionFuelBlock> nextStage;
    /** Cancer progression per block and second, relative to a U-235 fuel block. */
    private final float carcinogen;

    /** A fresh fuel block, as carcinogenic as U-235. */
    public FissionFuelBlock(Properties properties, FissionFuelData defaults, Supplier<FissionFuelBlock> nextStage) {
        this(properties, defaults, null, 1, nextStage, 1.0F);
    }

    /** A fresh fuel block whose cancer progression is {@code carcinogen} times that of U-235. */
    public FissionFuelBlock(Properties properties, FissionFuelData defaults, Supplier<FissionFuelBlock> nextStage,
                            float carcinogen) {
        this(properties, defaults, null, 1, nextStage, carcinogen);
    }

    /** A decayed stage of {@code base}: cap inherited, heat and loss times {@code factor}. */
    public FissionFuelBlock(Properties properties, Supplier<FissionFuelBlock> base, double factor,
                            Supplier<FissionFuelBlock> nextStage) {
        this(properties, base.get().defaults, base, factor, nextStage, base.get().carcinogen);
    }

    private FissionFuelBlock(Properties properties, FissionFuelData defaults, @Nullable Supplier<FissionFuelBlock> base,
                             double factor, Supplier<FissionFuelBlock> nextStage, float carcinogen) {
        super(properties);
        this.defaults = defaults;
        this.base = base;
        this.factor = factor;
        this.nextStage = nextStage;
        this.carcinogen = carcinogen;
    }

    /** The data values of this block's stage. */
    public FissionFuelData values() {
        FissionFuelData fresh = base == null
                ? FissionFuelData.of(this).orElse(defaults)
                : FissionFuelData.of(base.get()).orElse(defaults);
        return base == null ? fresh : fresh.scaled(factor);
    }

    /** -1 = never consumed (fully decayed). */
    public int maxDurability() {
        return nextStage == null ? -1 : values().maxDurability();
    }

    public double heatPerFace() {
        return values().heatPerFace();
    }

    public double durabilityLoss() {
        return values().durabilityLoss();
    }

    /** The block this one turns into when its durability reaches 0, or null if it is never consumed. */
    @Nullable
    public FissionFuelBlock nextStage() {
        return nextStage == null ? null : nextStage.get();
    }

    /** True for the last stage of a decay chain: never consumed, and what the fuel exchanger takes out. */
    public boolean isFullyDecayed() {
        return base != null && nextStage == null;
    }

    /** True for the neutronium absorber: a fuel-tagged block that adds heat limit instead of heat. */
    public boolean isAbsorber() {
        return false;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FissionFuelBlockEntity(FissionFuelBlockEntity.type(), pos, state);
    }

    // ---------- Durability -> item (vanilla copies the item's data back into the block entity on placing) ----------

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        ItemStack stack = new ItemStack(this);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof FissionFuelBlockEntity cell) {
            cell.saveToItem(stack, builder.getLevel().registryAccess());
        }
        return List.of(stack);
    }

    /** Creative pick-block keeps the durability too. */
    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        ItemStack stack = new ItemStack(this);
        if (level.getBlockEntity(pos) instanceof FissionFuelBlockEntity cell) {
            cell.saveToItem(stack, level.registryAccess());
        }
        return stack;
    }

    // ---------- Tooltip ----------

    /** Durability cap, durability, heat bonus and neighbour loss of a fuel block item. */
    public List<Component> tooltip(ItemStack stack) {
        FissionFuelData values = values();
        int cap = maxDurability();
        double durability = FissionFuelBlockEntity.durabilityOf(stack, this);
        List<Component> lines = new ArrayList<>(5);
        lines.add(Component.translatable("gtmfissionreactor.tooltip.fuel.max_durability", String.valueOf(cap)));
        if (cap < 0) {
            // A fully decayed block shows the cap -1 and no current durability: it is never consumed.
            lines.add(Component.translatable("gtmfissionreactor.tooltip.fuel.never_consumed"));
        } else {
            lines.add(Component.translatable("gtmfissionreactor.tooltip.fuel.durability",
                    format(Math.max(0, durability)), cap));
        }
        lines.add(Component.translatable("gtmfissionreactor.tooltip.fuel.heat", format(values.heatPerFace())));
        lines.add(Component.translatable("gtmfissionreactor.tooltip.fuel.loss", format(values.durabilityLoss())));
        // The GT hazard line (cancer, and the trigger with shift held), like on GT's uranium items.
        com.gregtechceu.gtceu.utils.GTUtil.appendHazardTooltips(com.gtmfissionreactor.registration.ReactorRegistration.U233_MATERIAL, lines);
        return lines;
    }

    /** Fuel blocks cause cancer when carried (see GtmFissionReactorMod.onPlayerTick); not the absorber. */
    public boolean isCarcinogenic() {
        return true;
    }

    /** Cancer progression per block and second, relative to a U-235 fuel block. */
    public float carcinogenStrength() {
        return carcinogen;
    }

    /** A fuel number with at most 2 decimals: 1000, 950, 0.95. */
    public static String format(double value) {
        double rounded = Math.rint(value * 100) / 100;
        if (rounded == Math.rint(rounded)) return String.format(Locale.ROOT, "%.0f", rounded);
        return String.format(Locale.ROOT, "%.2f", rounded).replaceAll("0+$", "");
    }
}
