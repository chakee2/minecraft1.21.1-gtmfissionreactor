package com.gtmfissionreactor;

import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.config.ReactorConfig;
import com.gtmfissionreactor.registration.ReactorRegistration;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.HazardProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.HazardProperty.HazardTrigger;
import com.gregtechceu.gtceu.api.data.medicalcondition.MedicalCondition;
import com.gregtechceu.gtceu.common.capability.MedicalConditionTracker;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTCreativeModeTabs;
import com.gregtechceu.gtceu.common.data.GTMedicalConditions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities.ItemHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

import java.util.ArrayList;
import java.util.List;

@Mod(GtmFissionReactorMod.MOD_ID)
public class GtmFissionReactorMod {
    public static final String MOD_ID = "gtmfissionreactor";

    public static final org.apache.logging.log4j.Logger LOGGER = org.apache.logging.log4j.LogManager.getLogger("GtmFissionReactor");

    /** Our own Registrate instance. GTCEu requires one per mod. */
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID);

    public GtmFissionReactorMod(IEventBus modEventBus) {
        // No creative tab of our own: a Registrate-created tab ended up with every item added
        // twice (once by Registrate, once by us) and opening the inventory crashed.
        REGISTRATE.registerEventListeners(modEventBus);

        // Register all machines/materials.
        ReactorRegistration.init();

        // Reactor numbers live in config/gtmfissionreactor-common.toml (synced to clients).
        ModLoadingContext.get().getActiveContainer().registerConfig(
                ModConfig.Type.COMMON, ReactorConfig.SPEC, "gtmfissionreactor-common.toml");

        // Fuel block values still live in the fission_fuel data map, so packs can change them.
        modEventBus.addListener(com.gtmfissionreactor.data.DataMaps::register);

        // Put our items into GregTech's own tabs, which JEI always indexes.
        modEventBus.addListener(GtmFissionReactorMod::buildCreativeTabContents);

        // Uranium 233 items/blocks/buckets are built by GTCEu with our Registrate, whose default tab is the
        // vanilla search tab. JEI skips that tab, so point the default at GT's material tabs first.
        modEventBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, GtmFissionReactorMod::routeDefaultCreativeTab);

        // Fuel block tooltips (durability etc.) and their hazard; game-bus events.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(GtmFissionReactorMod::onItemTooltip);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(GtmFissionReactorMod::onPlayerTick);

        // The fuel exchanger's translucent block overlay is client only.
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            com.gtmfissionreactor.client.FuelExchangerRenderer.init(modEventBus);
        }
    }

    /**
     * Fuel blocks are carcinogens like GT's uranium: carrying them progresses cancer once a second unless
     * the player wears full protection (GT's "any" hazard). GT's own check only knows its material items,
     * so this repeats it for the fuel blocks. The neutronium absorber and thorium at a quarter strength
     * excepted: thorium is only weakly radioactive.
     */
    private static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 20 != 0) return;
        if (!ConfigHolder.INSTANCE.gameplay.hazardsEnabled) return;
        IItemHandler inventory = player.getCapability(ItemHandler.ENTITY, null);
        if (inventory == null) return;
        MedicalConditionTracker tracker = GTCapabilityHelper.getMedicalConditionTracker(player);
        HazardTrigger trigger = HazardProperty.HazardTrigger.ANY;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!(stack.getItem() instanceof BlockItem blockItem)) continue;
            if (!(blockItem.getBlock() instanceof FissionFuelBlock fuel) || !fuel.isCarcinogenic()) continue;
            if (trigger.protectionType().isProtected(player)) {
                trigger.protectionType().damageEquipment(player, 1);
            } else {
                tracker.progressCondition(GTMedicalConditions.CARCINOGEN.value(),
                        stack.getCount() * fuel.carcinogenStrength());
            }
        }
    }

    /** Adds the fuel lines (durability cap, durability, heat, loss) right under the item's name. */
    private static void onItemTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof BlockItem blockItem)) return;
        if (!(blockItem.getBlock() instanceof FissionFuelBlock fuel)) return;
        // Under the name only: what vanilla put after it stays (the enchantment lines of an enchanted block).
        event.getToolTip().addAll(1, fuel.tooltip(event.getItemStack()));
    }

    private static void routeDefaultCreativeTab(net.neoforged.neoforge.registries.RegisterEvent event) {
        var key = event.getRegistryKey();
        if (key == net.minecraft.core.registries.Registries.BLOCK) {
            REGISTRATE.defaultCreativeTab(GTCreativeModeTabs.MATERIAL_BLOCK.getKey());
        } else if (key == net.minecraft.core.registries.Registries.ITEM) {
            REGISTRATE.defaultCreativeTab(GTCreativeModeTabs.MATERIAL_ITEM.getKey());
        } else if (key == net.minecraft.core.registries.Registries.FLUID) {
            REGISTRATE.defaultCreativeTab(GTCreativeModeTabs.MATERIAL_FLUID.getKey());
        }
    }

    private static void buildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        // Uranium 233 is handled by routeDefaultCreativeTab (adding it here again crashes the inventory).
        boolean machineTab = event.getTabKey().equals(GTCreativeModeTabs.MACHINE.getKey());
        boolean materialBlockTab = event.getTabKey().equals(GTCreativeModeTabs.MATERIAL_BLOCK.getKey());
        if (!machineTab && !materialBlockTab) return;

        for (ItemLike item : tabItems(machineTab)) {
            boolean alreadyPresent = event.getParentEntries().stream()
                    .anyMatch(stack -> stack.getItem() == item.asItem());
            if (!alreadyPresent) {
                // PARENT_TAB_ONLY: show on the tab's own page but NOT as a "searchable"
                // entry. The vanilla search tab aggregates searchable entries of every tab,
                // and Registrate separately adds our items to that search tab, so making
                // ours searchable makes the two collide ("already exists in the tab's list").
                event.accept(new net.minecraft.world.item.ItemStack(item.asItem()),
                        net.minecraft.world.item.CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
            }
        }
    }

    /** true = the machine blocks, false = the fuel blocks */
    private static List<ItemLike> tabItems(boolean machineTab) {
        List<ItemLike> items = new ArrayList<>();
        if (machineTab) {
            if (ReactorRegistration.REACTOR_CASING != null) items.add(ReactorRegistration.REACTOR_CASING.asItem());
            if (ReactorRegistration.REACTOR_SMART_CASING != null) items.add(ReactorRegistration.REACTOR_SMART_CASING.asItem());
            if (ReactorRegistration.REACTOR_CONTROLLER != null) items.add(ReactorRegistration.REACTOR_CONTROLLER.asItem());
            if (ReactorRegistration.FUEL_EXCHANGER != null) items.add(ReactorRegistration.FUEL_EXCHANGER.asItem());
        } else if (ReactorRegistration.FUELS != null) {
            items.addAll(ReactorRegistration.fuelBlockItems());
        }
        return items;
    }
}
