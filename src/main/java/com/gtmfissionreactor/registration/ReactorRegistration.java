package com.gtmfissionreactor.registration;

import com.gtmfissionreactor.GtmFissionReactorMod;
import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.block.NeutroniumAbsorberBlock;
import java.util.ArrayList;
import com.gtmfissionreactor.block.FissionFuelBlockEntity;
import com.gtmfissionreactor.block.FissionFuelBlockItem;
import com.gtmfissionreactor.data.FissionFuelData;
import com.gtmfissionreactor.machine.FissionReactorMachine;
import com.gtmfissionreactor.machine.ReactorMachine;
import com.gtmfissionreactor.machine.ReactorSmartCasingMachine;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.pattern.IBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.pattern.MultiblockPatternBuilder;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.api.registry.registrate.entry.MachineEntry;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import com.tterrag.registrate.util.entry.BlockEntry;

import java.util.List;
import java.util.function.Supplier;

/**
 * Registration for the fission reactor.
 *
 *  - reactor controller (multiblock, one 7x7x7 structure, controller on a side face center)
 *  - reactor casing (outer shell)
 *  - reactor casing smart casing (the 5 non-controller face centers of the 7x7 cross)
 *  - U-235 fuel block and its 4 decayed stages (tag c:fission_fuel_blocks)
 */
public final class ReactorRegistration {

    public static MachineEntry<MultiblockMachineDefinition> REACTOR_CONTROLLER;
    public static MachineEntry<com.gregtechceu.gtceu.api.machine.MachineDefinition> REACTOR_CASING;
    public static MachineEntry<com.gregtechceu.gtceu.api.machine.MachineDefinition> REACTOR_SMART_CASING;

    /** The hand-held tool that swaps fully decayed fuel blocks without taking the reactor apart. */
    public static com.tterrag.registrate.util.entry.ItemEntry<com.gregtechceu.gtceu.api.item.ComponentItem> FUEL_EXCHANGER;

    /** Coolant recipes: one coolant fluid in, the cooling in K per 5 s cycle in the recipe's data tag. */
    public static com.gregtechceu.gtceu.api.registry.registrate.entry.GTRecipeTypeEntry COOLANT_RECIPES;

    /** Uranium 233 as a GT metal (ingot, dust, block, liquid, plates). */
    public static Material U233_MATERIAL;
    /** The two fission fragment dusts of fully decayed fuel (heavy: iodine etc., light: ruthenium etc.). */
    public static Material HEAVY_FRAGMENT_MATERIAL;
    public static Material LIGHT_FRAGMENT_MATERIAL;

    private static Material fragmentDust(String id, String name, int color) {
        Material material = new com.gregtechceu.gtceu.api.data.chemical.material.MaterialBuilder(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GtmFissionReactorMod.MOD_ID, id))
                .lang(name)
                .color(color)
                .iconSet(com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet.DULL)
                .dust()
                .createMaterial();
        com.gregtechceu.gtceu.api.registry.GTRegistries.MATERIALS.register(material);
        return material;
    }

    /**
     * The fuel kinds. Each has a single and a triple chain of five blocks (fresh + 4 decayed stages).
     * The values are only the fallback: the live ones are in the data map
     * data/gtmfissionreactor/data_maps/block/fission_fuel.json (inside the jar, override it with a pack).
     */
    public record FuelKind(String id, FissionFuelData single, FissionFuelData triple, float carcinogen) {}

    public static final FuelKind[] FUEL_KINDS = {
            new FuelKind("u235_fuel_block", new FissionFuelData(5_000, 2, 1), new FissionFuelData(15_000, 4, 1), 1),
            new FuelKind("u238_fuel_block", new FissionFuelData(3_000, 0.2, 0.1), new FissionFuelData(9_000, 0.4, 0.1), 1),
            new FuelKind("pu239_fuel_block", new FissionFuelData(4_000, 2.5, 1.5), new FissionFuelData(12_000, 5.0, 1.5), 1),
            new FuelKind("pu241_fuel_block", new FissionFuelData(8_000, 3, 1), new FissionFuelData(24_000, 6, 1), 1),
            // Thorium is only weakly radioactive: a quarter of the cancer progression.
            new FuelKind("th232_fuel_block", new FissionFuelData(2_000, 0.1, 0), new FissionFuelData(6_000, 0.2, 0), 0.25F),
            new FuelKind("u233_fuel_block", new FissionFuelData(10_000, 4, 1), new FissionFuelData(30_000, 8, 1), 1),
    };
    /** Name suffixes of the decay stages; stage 0 is the fresh block. */
    private static final String[] STAGES =
            { "", "_slightly_decayed", "_moderately_decayed", "_deeply_decayed", "_fully_decayed" };
    /** Heat and loss factor of each stage; the last stage is never consumed. */
    private static final double[] STAGE_FACTORS = { 1, 0.95, 0.90, 0.85, 0.80 };

    /** [kind][0 = single, 1 = triple][stage 0..4]. Filled by init(). */
    public static BlockEntry<FissionFuelBlock>[][][] FUELS = new BlockEntry[FUEL_KINDS.length][2][];

    /** The neutronium absorber: fuel tag, no heat, raises the heat limit (see NeutroniumAbsorberBlock). */
    public static BlockEntry<FissionFuelBlock> NEUTRONIUM_ABSORBER;

    private ReactorRegistration() {}

    public static void init() {
        // --- 1. Uranium 233, a normal GT metal like GT's own uranium 235: ingot, dusts, block, liquid, plates and
        // the usual recipes between them. GT makes the items, the block and the recipes by itself.
        // Its hazard (carcinogen) is also what the fuel block tooltips show.
        U233_MATERIAL = new com.gregtechceu.gtceu.api.data.chemical.material.MaterialBuilder(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GtmFissionReactorMod.MOD_ID, "uranium_233"))
                .lang("Uranium 233")
                .ingot(3)
                .liquid(new com.gregtechceu.gtceu.api.fluids.FluidBuilder().temperature(1405))
                .color(0x2ED0A8)
                .secondaryColor(0x333336)
                .iconSet(com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet.RADIOACTIVE)
                .appendFlags(com.gregtechceu.gtceu.common.data.GTMaterials.STD_METAL)
                .radioactiveHazard(1.0f)
                .createMaterial();
        com.gregtechceu.gtceu.api.registry.GTRegistries.MATERIALS.register(U233_MATERIAL);

        // --- 2. Fission fragments: dusts left by macerating fully decayed fuel blocks (recipes in
        // data/gtmfissionreactor/recipe). Plain GT dusts, just dark.
        HEAVY_FRAGMENT_MATERIAL = fragmentDust("heavy_core_fragment", "Heavy Core Fragment", 0x2F3440);
        LIGHT_FRAGMENT_MATERIAL = fragmentDust("light_core_fragment", "Light Core Fragment", 0x3E3630);

        // --- 3. Fission fuel blocks ---
        // Registered by hand, not as a material block: a fuel block needs its own block class to keep the
        // remaining durability (block entity) and to drop an item that carries it.
        // The c:fission_fuel_blocks tag (blocks and items) lives in data/c/tags/.
        for (int kind = 0; kind < FUEL_KINDS.length; kind++) {
            for (int triple = 0; triple < 2; triple++) {
                String base = (triple == 1 ? "triple_" : "") + FUEL_KINDS[kind].id;
                FissionFuelData data = triple == 0 ? FUEL_KINDS[kind].single() : FUEL_KINDS[kind].triple();
                FUELS[kind][triple] = new BlockEntry[STAGES.length];
                for (int stage = 0; stage < STAGES.length; stage++) {
                    final int k = kind, t = triple, s = stage;
                    Supplier<FissionFuelBlock> next = s < STAGES.length - 1 ? () -> FUELS[k][t][s + 1].get() : null;
                    com.tterrag.registrate.builders.BlockBuilder<FissionFuelBlock, ?> builder =
                            GtmFissionReactorMod.REGISTRATE.block(
                            base + STAGES[s],
                            properties -> s == 0
                                    ? new FissionFuelBlock(fuelProperties(properties), data, next, FUEL_KINDS[k].carcinogen())
                                    : new FissionFuelBlock(fuelProperties(properties), () -> FUELS[k][t][0].get(),
                                            STAGE_FACTORS[s], next));
                    if (k == 0 && t == 0 && s == 0) {
                        // One block entity type for every fuel block, registered under the fresh U-235 block's name.
                        builder = builder.blockEntity(FissionFuelBlockEntity::new).validBlocks(otherFuelBlocks()).build();
                    }
                    FUELS[k][t][s] = builder.item(FissionFuelBlockItem::new).build().register();
                }
            }
        }

        // --- 2b. Neutronium absorber ---
        NEUTRONIUM_ABSORBER = GtmFissionReactorMod.REGISTRATE
                .block("neutronium_absorber", properties -> (FissionFuelBlock) new NeutroniumAbsorberBlock(fuelProperties(properties)))
                .item().build()
                .register();


        // --- 4. Coolant recipes ---
        // One fluid in, nothing out; the cooling in K per cycle is the recipe's "data.cooling".
        // The recipes live in data/gtmfissionreactor/recipe/coolant/ (inside the jar, override with a pack).
        COOLANT_RECIPES = GtmFissionReactorMod.REGISTRATE
                .recipeType("coolant", "multiblock")
                .lang("Fission Reactor Coolant")
                // The JEI tab shows the controller (without this it is the "missing icon" sign).
                .setIconSupplier(() -> REACTOR_CONTROLLER.asStack())
                .setMaxIOSize(0, 0, 1, 0)
                .UI(builder -> builder
                        .setFluidSlotOverlay(com.gregtechceu.gtceu.api.capability.recipe.IO.IN, 0,
                                com.gregtechceu.gtceu.common.mui.GTGuiTextures.DARK_CANISTER_OVERLAY)
                        .setProgressBar(com.gregtechceu.gtceu.common.mui.GTGuiTextures.PROGRESS_GAS_COLLECTOR)
                        .addRecipeUIModifier(FissionReactorMachine::addCoolingLabel))
                .register();

        // --- 5. Machines ---
        REACTOR_CASING = GtmFissionReactorMod.REGISTRATE
                .machine("reactor_casing", ReactorMachine::new)
                .langValue("Fission Reactor Casing")
                .tier(4) // IV
                .defaultModel()
                .register();

        // A multiblock part: its model picks up the controller's casing texture once formed.
        REACTOR_SMART_CASING = GtmFissionReactorMod.REGISTRATE
                .machine("reactor_smart_casing", ReactorSmartCasingMachine::new)
                .langValue("Fission Reactor Smart Casing")
                .tier(4) // IV
                .modelProperty(GTMachineModelProperties.IS_FORMED, false)
                .defaultModel()
                .register();

        REACTOR_CONTROLLER = GtmFissionReactorMod.REGISTRATE
                .multiblock("fission_reactor", FissionReactorMachine::new)
                .langValue("Fission Reactor Controller")
                .tier(4) // IV
                // Controller sits on a side face center and faces outward. The structure is symmetric,
                // so the four horizontal facings are all covered by rotation; no separate patterns needed.
                .rotationState(com.gregtechceu.gtceu.api.data.RotationState.NON_Y_AXIS)
                // The recipe logic writes its status (e.g. when a soft hammer toggles work) into this
                // model property; without it the soft hammer throws on the controller.
                .modelProperty(GTMachineModelProperties.RECIPE_LOGIC_STATUS,
                        com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic.Status.IDLE)
                .pattern(ReactorRegistration::createPattern)
                // Only the dummy type: the built-in recipe logic never runs a recipe itself, and a second type
                // would make Jade show a machine mode line. The coolant category is JEI-only (GtmFissionReactorJeiPlugin).
                .recipeType(GTRecipeTypes.DUMMY_RECIPES)
                // The controller model (models/block/fission_reactor.json) is the GT casing+overlay style:
                // its texture_overrides are what formed hatches and the smart casing are drawn with.
                .appearanceBlock(REACTOR_CASING::getBlock)
                .defaultModel()
                .register();

        // --- 6. Fuel block exchanger ---
        // A GT component item: the electric part (1 billion EU, LuV, charged in a charger) is GT's own
        // ElectricStats, the swapping is FuelExchangerBehavior. The model is hand-written
        // (models/item/fuel_block_exchanger.json), so no model call here.
        FUEL_EXCHANGER = GtmFissionReactorMod.REGISTRATE
                .item("fuel_block_exchanger", com.gregtechceu.gtceu.api.item.ComponentItem::new)
                .lang("Fuel Block Exchanger")
                .properties(properties -> properties.stacksTo(1))
                .onRegister(com.gregtechceu.gtceu.common.data.GTItems.attach(
                        new com.gtmfissionreactor.item.FuelExchangerBehavior(),
                        com.gregtechceu.gtceu.api.item.component.ElectricStats.createElectricItem(1_000_000_000L, 6 /* LuV */)))
                .register();
    }

    // ---------- Fuel blocks ----------

    private static BlockBehaviour.Properties fuelProperties(BlockBehaviour.Properties properties) {
        // Like deepslate: 3.0 hardness, mined with a stone pickaxe or better (data/minecraft/tags/block/).
        return properties.mapColor(MapColor.COLOR_LIGHT_GREEN).strength(3.0F).sound(SoundType.METAL);
    }

    /**
    /**
     * Every fuel block except the fresh U-235 one (which owns the block entity type): the suppliers are
     * read when the type is registered, after init() has filled FUELS.
     */
    @SuppressWarnings("unchecked")
    private static com.tterrag.registrate.util.nullness.NonNullSupplier<? extends net.minecraft.world.level.block.Block>[] otherFuelBlocks() {
        List<com.tterrag.registrate.util.nullness.NonNullSupplier<? extends net.minecraft.world.level.block.Block>> blocks = new ArrayList<>();
        for (int k = 0; k < FUEL_KINDS.length; k++) {
            for (int t = 0; t < 2; t++) {
                for (int s = 0; s < STAGES.length; s++) {
                    if (k == 0 && t == 0 && s == 0) continue;
                    final int kk = k, tt = t, ss = s;
                    blocks.add(() -> FUELS[kk][tt][ss].get());
                }
            }
        }
        blocks.add(() -> NEUTRONIUM_ABSORBER.get());
        return blocks.toArray(com.tterrag.registrate.util.nullness.NonNullSupplier[]::new);
    }

    /** The fuel block items: each kind's chain, the triple chain after the single one; the absorber last. */
    public static List<ItemLike> fuelBlockItems() {
        List<ItemLike> items = new ArrayList<>();
        for (BlockEntry<FissionFuelBlock>[][] kind : FUELS) {
            for (BlockEntry<FissionFuelBlock>[] chain : kind) {
                for (BlockEntry<FissionFuelBlock> stage : chain) {
                    items.add(stage.asItem());
                }
            }
        }
        items.add(NEUTRONIUM_ABSORBER.asItem());
        return items;
    }

    // ---------- Predicates ----------

    private static MultiPredicate smartCasing() {
        return Predicates.blocks(REACTOR_SMART_CASING::getBlock);
    }

    /** Fuel is recognized by tag (c:fission_fuel_blocks), so other fuels need no pattern change. */
    private static MultiPredicate fuel() {
        return Predicates.blockTag(com.gregtechceu.gtceu.utils.TagUtil.createBlockTag("fission_fuel_blocks"));
    }

    /**
     * The outer shell positions: casing, or one of the three allowed hatches.
     * Exactly 1 energy output hatch, at most 1 fluid input hatch, exactly 1 maintenance hatch
     * (when maintenance is enabled in the GT config). Nothing else fits here.
     */
    private static MultiPredicate shell() {
        // 92 shell positions, at most 3 of them taken by hatches.
        MultiPredicate shell = Predicates.blocks(REACTOR_CASING::getBlock).setMinGlobalLimited(89)
                .and(Predicates.abilities(PartAbility.OUTPUT_ENERGY).setExactLimit(1))
                .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(1));
        if (com.gregtechceu.gtceu.config.ConfigHolder.INSTANCE.machines.enableMaintenance) {
            shell = shell.and(Predicates.abilities(PartAbility.MAINTENANCE).setExactLimit(1));
        }
        return shell;
    }

    // ---------- Structure ----------

    /**
     * 7x7x7 structure. Coordinates are -3..3 on each axis:
     *  w = left/right, h = up/down, d = front/back of the controller.
     *
     *  Layer 4 (|coord| = 3): only the 5-block cross on each face. Its center is the
     *      controller (front face) or a smart casing; the 4 arms are shell.
     *      The rest of this layer is unchecked: any block (or none) may stand there.
     *  Layer 3 (|coord| = 2): the 5x5x5 shell, except the 5-block cross on each face, which is fuel.
     *  Layer 2 (|coord| = 1): the 3x3x3 shell; its 6 face centers are fuel, the other 20 are coils.
     *  Layer 1 (center): one fuel block.
     */
    private static IBlockPattern createPattern(MultiblockMachineDefinition def) {
        MultiblockPatternBuilder builder = MultiblockPatternBuilder.start(
                RelativeDirection.FRONT, RelativeDirection.UP, RelativeDirection.RIGHT);

        // Slices run back to front; the controller's slice is the last one. Rows run top to bottom.
        for (int d = -3; d <= 3; d++) {
            String[] slice = new String[7];
            for (int h = 3; h >= -3; h--) {
                StringBuilder row = new StringBuilder(7);
                for (int w = -3; w <= 3; w++) {
                    row.append(symbol(w, h, d));
                }
                slice[3 - h] = row.toString();
            }
            builder.slice(slice);
        }

        return builder
                // ' ' = the unchecked region of the outer layer: any block, or air.
                .where(' ', Predicates.any())
                .where('M', Predicates.controller(def))
                .where('S', smartCasing())
                .where('C', shell())
                .where('K', Predicates.heatingCoils())
                .where('F', fuel())
                .build();
    }

    private static char symbol(int w, int h, int d) {
        int aw = Math.abs(w), ah = Math.abs(h), ad = Math.abs(d);
        int outer = Math.max(aw, Math.max(ah, ad));

        if (outer == 3) {
            // Only the protruding 5-block crosses are checked on this layer; the rest is unchecked (' ').
            boolean frontBack = ad == 3 && aw + ah <= 1;
            boolean leftRight = aw == 3 && ad + ah <= 1;
            boolean topBottom = ah == 3 && aw + ad <= 1;
            if (!frontBack && !leftRight && !topBottom) return ' ';

            // The center of each cross: the front one is the controller, the rest are smart casing.
            if (ad == 3 && aw == 0 && ah == 0) return d > 0 ? 'M' : 'S';
            if (aw == 3 && ad == 0 && ah == 0) return 'S';
            if (ah == 3 && aw == 0 && ad == 0) return 'S';
            return 'C';
        }
        if (outer == 2) {
            // 5x5x5 shell, with a fuel cross on each face.
            boolean frontBack = ad == 2 && aw + ah <= 1;
            boolean leftRight = aw == 2 && ad + ah <= 1;
            boolean topBottom = ah == 2 && aw + ad <= 1;
            return (frontBack || leftRight || topBottom) ? 'F' : 'C';
        }
        if (outer == 1) {
            // 3x3x3 shell: 6 face centers are fuel, the other 20 are coils.
            return (aw + ah + ad == 1) ? 'F' : 'K';
        }
        return 'F';
    }
}
