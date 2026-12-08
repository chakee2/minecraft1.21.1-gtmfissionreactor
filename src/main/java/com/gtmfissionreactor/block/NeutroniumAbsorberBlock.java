package com.gtmfissionreactor.block;

import com.gtmfissionreactor.data.FissionFuelData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.List;

/**
 * The neutronium absorber: a block with the fuel tag that makes the reactor safer instead of hotter.
 *
 * Its values are hard-coded (no data map entry): it adds 4.5 K per contact face, is never consumed, and
 * wears every touching fuel block by 1 per cycle like a fresh U-235 block does. Each of its faces that
 * touches a fuel block raises the reactor's heat limit by 2.5% of the coil temperature (the controller
 * counts them when the structure forms, see FissionReactorMachine.formStructure).
 */
public class NeutroniumAbsorberBlock extends FissionFuelBlock {

    /** Heat limit bonus per face touching a fuel block, as a fraction of the coil temperature. */
    public static final double BONUS_PER_FACE = 0.025;

    /** 4.5 heat per face, never consumed (cap -1), 1 loss to the neighbours. */
    private static final FissionFuelData VALUES = new FissionFuelData(-1, 4.5, 1);

    public NeutroniumAbsorberBlock(BlockBehaviour.Properties properties) {
        super(properties, VALUES, null);
    }

    @Override
    public boolean isAbsorber() {
        return true;
    }

    @Override
    public boolean isCarcinogenic() {
        return false;
    }

    @Override
    public List<Component> tooltip(ItemStack stack) {
        return List.of(
                Component.translatable("gtmfissionreactor.tooltip.absorber.bonus", FissionFuelBlock.format(BONUS_PER_FACE * 100)),
                Component.translatable("gtmfissionreactor.tooltip.fuel.never_consumed"),
                Component.translatable("gtmfissionreactor.tooltip.fuel.heat", format(heatPerFace())),
                Component.translatable("gtmfissionreactor.tooltip.fuel.loss", format(durabilityLoss())));
    }
}
