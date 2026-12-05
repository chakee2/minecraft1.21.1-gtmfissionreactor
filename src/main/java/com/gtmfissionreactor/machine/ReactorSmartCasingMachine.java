package com.gtmfissionreactor.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;

import net.minecraft.core.Direction;

/**
 * The reactor's smart casing.
 * Registered as a multiblock part without any hatch ability, so the controller marks it as
 * formed and it is drawn with the reactor casing texture once the structure is complete.
 *
 * It is also the reactor's redstone output: when the controller's heat is over the redstone
 * threshold set in the controller GUI, every formed smart casing emits a strength 15 signal.
 */
public class ReactorSmartCasingMachine extends MultiblockPartMachine {

    public ReactorSmartCasingMachine(BlockEntityCreationInfo info) {
        super(info);
        // Redstone wire only re-reads its power source when a neighbour changes, so the casing pokes its
        // neighbours once a second: the signal follows the controller's heat without a missed update.
        subscribeServerTick(() -> {
            var level = getLevel();
            if (level == null || level.isClientSide || getOffsetTimer() % 20 != 0) return;
            if (!getControllers().isEmpty()) {
                refreshNeighbours();
            }
        });
    }

    @Override
    public int getOutputSignal(Direction side) {
        return reactorSignal();
    }

    @Override
    public int getOutputDirectSignal(Direction side) {
        return reactorSignal();
    }

    @Override
    public boolean canConnectRedstone(Direction side) {
        return true;
    }

    /**
     * Makes the six neighbours of the casing re-read the signal. Vanilla's updateNeighbourForOutputSignal is
     * not enough here: it only runs a real neighbour update through a solid block, so redstone wire lying
     * directly on the casing would keep its old power.
     */
    public void refreshNeighbours() {
        var level = getLevel();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(getBlockPos(), getBlockState().getBlock());
        }
    }

    private int reactorSignal() {
        if (getLevel() == null || getLevel().isClientSide) return 0;
        for (var controller : getControllers()) {
            if (controller instanceof FissionReactorMachine reactor) return reactor.redstoneSignal();
        }
        return 0;
    }
}
