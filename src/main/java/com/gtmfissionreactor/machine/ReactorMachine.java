package com.gtmfissionreactor.machine;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

/**
 * Plain machine used for the reactor's structural casing block (the smart casing is a
 * multiblock part of its own, see ReactorSmartCasingMachine).
 * Extends MetaMachine directly - no recipe logic, purely a structure block.
 */
public class ReactorMachine extends MetaMachine {
    public ReactorMachine(BlockEntityCreationInfo info) {
        super(info);
    }
}
