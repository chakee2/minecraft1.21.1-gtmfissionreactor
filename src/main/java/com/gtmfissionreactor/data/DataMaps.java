package com.gtmfissionreactor.data;

import com.gregtechceu.gtceu.GTCEu;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/** Registration of GtmFissionReactor's data maps (mod event bus). */
public final class DataMaps {

    public static final String MOD_ID = "gtmfissionreactor";

    private DataMaps() {}

    public static void register(RegisterDataMapTypesEvent event) {
        FissionFuelData.register(event);
        FissionReactorData.register(event);
        GTCEu.LOGGER.info("GtmFissionReactor: registered data maps fission_fuel and fission_reactor");
    }
}
