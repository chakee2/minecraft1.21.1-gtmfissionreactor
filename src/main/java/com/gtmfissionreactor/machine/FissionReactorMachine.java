package com.gtmfissionreactor.machine;

import com.gtmfissionreactor.GtmFissionReactorMod;
import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.block.FissionFuelBlockEntity;
import com.gtmfissionreactor.block.NeutroniumAbsorberBlock;
import com.gtmfissionreactor.config.ReactorConfig;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.block.ICoilType;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.mui.MachineUIPanelBuilder;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.multiblock.error.CoilMatchingError;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.gui.GTRecipeViewerWidget;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.block.CoilBlock;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.mui.GTMultiblockTextUtil;
import com.gregtechceu.gtceu.common.mui.GTMuiWidgets;
import com.gtmfissionreactor.registration.ReactorRegistration;
import com.gregtechceu.gtceu.utils.GTUtil;

import brachy.modularui.api.drawable.Text;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.factory.PosGuiData;
import brachy.modularui.screen.UISettings;
import brachy.modularui.value.sync.BooleanSyncValue;
import brachy.modularui.value.sync.IntSyncValue;
import brachy.modularui.value.sync.LongSyncValue;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;
import brachy.modularui.widgets.TextWidget;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The fission reactor controller. All reactor logic is hosted here; the fuel blocks only store
 * their own remaining durability.
 *
 * While the structure is formed and work is enabled (no recipe needed), power is emitted every tick:
 * heat^2 * the heat the fuel blocks add per cycle * power_factor, at most what the output energy hatch
 * can pass. Advanced fuel has a larger heat per face, so it produces noticeably more power at the same
 * temperature than low-grade fuel.
 *
 * Every cycle (configurable, 100 ticks by default):
 *
 *  - every contact face between two fuel blocks adds heat from both of its sides (36 faces, counted
 *      from each side = 72 additions) and each side wears the touching block down by its own loss;
 *  - a block whose durability reaches 0 turns into the next decayed stage with the inherited cap;
 *  - the heat drops by the lower of heat_decay_ratio and heat_decay_flat;
 *  - when the heat is over the coil limit, the centre block may explode (see settleCycle), unless
 *    explosions are disabled in the config, in which case heat is capped at the coil limit.
 *
 * Reactor numbers come from config/gtmfissionreactor-common.toml; fuel numbers come from the
 * fission_fuel data map. The heat is only kept in the placed controller, a broken controller loses it.
 */
public class FissionReactorMachine extends WorkableElectricMultiblockMachine {

    /** Heat the fuel blocks added in the last cycle; the "calorific value" of the power formula. */
    private long fuelHeatGain;

    /** Total heat of the reactor. Not written to the item, so a broken controller loses its heat. */
    @SaveField(nbtKey = "Heat")
    @SyncToClient
    private long heat;
    /** Highest heat the coils can take (the coil's temperature); above it the reactor overheats. */
    @SyncToClient
    private int maxHeat;
    /** Heat change of the last cycle, in K per second; only for the UI. */
    @SyncToClient
    private long heatRate;
    /** Cooling of the last cycle's coolant, in K per second; only for the UI. */
    @SyncToClient
    private long coolingRate;
    /** Heat the fuel blocks added in the last cycle, in K per second; only for the UI. */
    @SyncToClient
    private long gainRate;
    /** Heat the natural decay took off in the last cycle, in K per second; only for the UI. */
    @SyncToClient
    private long decayRate;
    /** Power emitted in the last tick; only for the UI. */
    private long outputEuT;
    /** Voltage of the output energy hatch, 0 without one; only for the UI. */
    private long outputVoltage;
    /**
     * Redstone threshold in K from the GUI. When it is not 0 and the heat is over it, the smart casings
     * emit a redstone signal.
     */
    @SaveField(nbtKey = "RedstoneThreshold")
    @SyncToClient
    private int redstoneThreshold;
    /** The positions of the smart casings of the formed structure. */
    private List<BlockPos> smartCasings = List.of();

    public FissionReactorMachine(BlockEntityCreationInfo info) {
        super(info);
        subscribeServerTick(this::reactorTick);
    }

    public int getRedstoneThreshold() {
        return redstoneThreshold;
    }

    /** Clamped to 0..Integer.MAX_VALUE, negative values (typed in from the client) are treated as 0. */
    public void setRedstoneThreshold(int value) {
        if (value == redstoneThreshold) return;
        redstoneThreshold = Math.max(0, value);
        getSyncDataHolder().markClientSyncFieldDirty("redstoneThreshold");
        updateRedstoneOutput();
    }

    /** True when the smart casings emit a redstone signal: a threshold is set and the heat is over it. */
    public boolean emitsRedstone() {
        return isFormed() && redstoneThreshold != 0 && heat > redstoneThreshold;
    }

    /** The signal a smart casing of this reactor gives: 15 while the reactor emits, else 0. */
    public int redstoneSignal() {
        return emitsRedstone() ? 15 : 0;
    }

    /** The line "max recipe tier" shows the controller's tier (IV), not the ULV of its unused recipe logic. */
    @Override
    public int getTier() {
        return getDefinition().getTier();
    }

    public long getHeat() {
        return heat;
    }

    /** Highest heat the coils can take; the reactor is overheated above it. */
    public int getMaxHeat() {
        return maxHeat;
    }

    public boolean isOverheated() {
        return heat > maxHeat;
    }

    public long getOutputEuT() {
        return outputEuT;
    }

    /** The reactor runs as soon as it is formed and work is enabled: no recipe, no maintenance check. */
    public boolean isRunning() {
        return isFormed() && isWorkingEnabled();
    }

    /** GT shows "producing" lines only for active machines; a running reactor is active. */
    @Override
    public boolean isActive() {
        return isRunning();
    }

    /** Feeds GT's own "producing x A @ tier" line with the reactor's output. */
    @Override
    public long getRecipeEUt() {
        return outputEuT;
    }

    /** Voltage of the output energy hatch of the last tick (the Jade "producing" line is rated by it). */
    public long getOutputVoltage() {
        return outputVoltage;
    }

    /**
     * An overheated reactor cannot be switched off: not with the GUI button, not with the soft hammer.
     * The stored switch is left alone, so the reactor pauses by itself once it is back under the limit
     * and the switch was set to off in the meantime.
     */
    @Override
    public boolean isWorkingEnabled() {
        return isOverheated() || super.isWorkingEnabled();
    }

    @Override
    public void setWorkingEnabled(boolean allowed) {
        super.setWorkingEnabled(isOverheated() || allowed);
    }

    /** Removing the controller of an overheated reactor runs the explosion roll once, like a cycle would. */
    @Override
    public void onMachineDestroyed() {
        if (!isRemote() && isFormed()) {
            checkOverheat();
        }
        super.onMachineDestroyed();
    }

    /** Heat change of the last cycle, in K per second. */
    public long getHeatRate() {
        return heatRate;
    }

    /** Cooling of the last cycle's coolant, in K per second. */
    public long getCoolingRate() {
        return coolingRate;
    }

    /** Heat the fuel blocks added in the last cycle, in K per second (always 0 or more). */
    public long getGainRate() {
        return gainRate;
    }

    /** Heat the natural decay took off in the last cycle, in K per second (always 0 or more). */
    public long getDecayRate() {
        return decayRate;
    }

    /**
     * The built-in recipe logic only ever searches the dummy type. The coolant type is listed on the
     * controller for JEI (category + catalyst) but its recipes are consumed by the reactor cycle itself.
     */
    @Override
    public GTRecipeType getRecipeType() {
        return GTRecipeTypes.DUMMY_RECIPES.get();
    }

    // ---------- Panel ----------

    /** The machine panel with GT's defaults, minus the recipe type switcher (there is nothing to switch). */
    @Override
    public MachineUIPanelBuilder getPanelBuilder(PosGuiData data, PanelSyncManager syncManager, UISettings settings) {
        return MachineUIPanelBuilder.panelBuilder(this)
                .addDefaultConfigurators(false)
                .rightConfigurators(flow -> {
                    flow.child(GTMuiWidgets.createPowerButton((IRecipeLogicMachine) this))
                            .child(GTMuiWidgets.createVoidingButton(this));
                    // The redstone threshold input sits beside the display, not inside it. The column is
                    // only as wide as its buttons, so the input gets a box of its own.
                    ParentWidget box = new ParentWidget();
                    box.width(84).coverChildrenHeight();
                    box.child(GTMuiWidgets.createIntInputWithButtons(
                            redstoneThresholdValue(syncManager), () -> 0, () -> Integer.MAX_VALUE));
                    flow.child(box);
                });
    }

    private IntSyncValue redstoneThresholdValue(PanelSyncManager syncManager) {
        return syncManager.getOrCreateSyncHandler("gtmfissionreactor_redstone_threshold", IntSyncValue.class,
                () -> new IntSyncValue(this::getRedstoneThreshold, this::setRedstoneThreshold).allowC2S());
    }

    /** The power at the coil limit with the fuel's current heat output: the most this reactor may produce. */
    public long getMaxOutputEuT() {
        return powerForHeat(maxHeat, fuelHeatGain, ReactorConfig.powerFactor());
    }

    /** Power at a given heat: heat^2 * heat added by the fuel blocks per cycle * power_factor. */
    public static long powerForHeat(long heat, long fuelHeatGain, double powerFactor) {
        return heat <= 0 || fuelHeatGain <= 0 ? 0
                : (long) (Math.pow(heat, 2) * fuelHeatGain * powerFactor);
    }

    /** Heat left after one cycle's cooling: the lower of ratio * heat and the flat value is taken off. */
    public static long decayHeat(long heat) {
        return Math.max(0, heat - Math.min(Math.round(heat * ReactorConfig.heatDecayRatio()),
                ReactorConfig.heatDecayFlat()));
    }

    // ---------- Structure ----------

    /** The coil limit is the temperature of the reactor's coils, read when the structure forms. */
    @Override
    public void formStructure(String substructureName) {
        super.formStructure(substructureName);
        if (!DEFAULT_STRUCTURE.equals(substructureName)) return;
        // Coils are plain blocks, not multiblock parts: look them up in the checked structure.
        // All of them must be the same coil, or the structure is not formed (like GT's own coil machines).
        ICoilType[] coilType = { null };
        forEachFormed(substructureName, (info, pos) -> {
            if (!(info.getBlockState().getBlock() instanceof CoilBlock coil)) return;
            if (coilType[0] == null) {
                coilType[0] = coil.coilType;
            } else if (coilType[0] != coil.coilType) {
                getPatternState(substructureName).setError(
                        new CoilMatchingError(pos.immutable(), coilType[0], coil.coilType));
                invalidateStructure(substructureName);
            }
        });
        maxHeat = coilType[0] == null ? 0 : coilType[0].getCoilTemperature();
        if (!isFormed()) return;

        // Every face of a neutronium absorber that touches a fuel block (not another absorber) raises the
        // limit by 2.5% of the coil temperature.
        Level level = getLevel();
        int[] faces = { 0 };
        forEachFormed(substructureName, (info, pos) -> {
            if (!(info.getBlockState().getBlock() instanceof FissionFuelBlock block) || !block.isAbsorber()) return;
            for (Direction direction : Direction.values()) {
                if (level.getBlockState(pos.relative(direction)).getBlock() instanceof FissionFuelBlock neighbour
                        && !neighbour.isAbsorber()) {
                    faces[0]++;
                }
            }
        });
        maxHeat += Math.round(maxHeat * faces[0] * NeutroniumAbsorberBlock.BONUS_PER_FACE);
        getSyncDataHolder().markClientSyncFieldDirty("maxHeat");

        // The smart casings are the centres of the other five faces of the cube; the controller sits on the
        // sixth. They are the redstone output. The centre of the cube is 3 blocks behind the controller.
        BlockPos centre = getBlockPos().relative(
                RelativeDirection.BACK.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped()), 3);
        List<BlockPos> casings = new ArrayList<>();
        for (RelativeDirection side : new RelativeDirection[] { RelativeDirection.BACK, RelativeDirection.UP,
                RelativeDirection.DOWN, RelativeDirection.LEFT, RelativeDirection.RIGHT }) {
            BlockPos pos = centre.relative(side.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped()), 3);
            if (getLevel().getBlockEntity(pos) instanceof ReactorSmartCasingMachine) {
                casings.add(pos.immutable());
            }
        }
        smartCasings = casings;
    }

    @Override
    public void invalidateStructure(String name) {
        super.invalidateStructure(name);
        updateRedstoneOutput();
        smartCasings = List.of();
    }

    /** Tells the blocks next to the smart casings to re-read their signal (done every cycle). */
    private void updateRedstoneOutput() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        // Always refreshed: a missed neighbour update would leave the wire latched.
        for (BlockPos pos : smartCasings) {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ReactorSmartCasingMachine casing) {
                casing.refreshNeighbours();
            }
        }
    }

    // ---------- Ticking ----------

    private void reactorTick() {
        updateScreenStatus();
        outputEuT = 0;
        outputVoltage = 0;
        if (!isRunning()) return;

        outputEuT = emitEnergy();
        if (getOffsetTimer() % ReactorConfig.cycleTicks() == 0) {
            settleCycle();
            updateRedstoneOutput();
        }
    }

    /**
     * The controller screen shows the recipe logic status like every GT machine: WORKING lights it up.
     * The reactor has no recipe, so the status follows "running" here, except that overheating uses
     * SUSPEND to switch the front screen to its warning animation.
     */
    private void updateScreenStatus() {
        RecipeLogic.Status current = getRenderState().getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS);
        // SUSPEND drives the warning overlay on the front screen while overheated.
        RecipeLogic.Status wanted = isFormed() && isOverheated() ? RecipeLogic.Status.SUSPEND
                : isRunning() ? RecipeLogic.Status.WORKING
                : current == RecipeLogic.Status.WORKING ? RecipeLogic.Status.IDLE : current;
        if (wanted != current) {
            setRenderState(getRenderState().setValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS, wanted));
        }
    }

    /** Feeds the output energy hatch with this tick's power, capped at what the hatch can pass. */
    private long emitEnergy() {
        long euT = powerForHeat(heat, fuelHeatGain, ReactorConfig.powerFactor());
        long emitted = 0;
        for (MultiblockPartMachine part : getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch && hatch.energyContainer.getHandlerIO() == IO.OUT) {
                IEnergyContainer container = hatch.energyContainer;
                long limit = container.getOutputVoltage() * container.getOutputAmperage();
            outputVoltage = Math.max(outputVoltage, container.getOutputVoltage());
                emitted += container.addEnergy(Math.min(euT, limit));
            }
        }
        return Math.min(emitted, euT);
    }

    // ---------- Settlement ----------

    private void settleCycle() {
        Level level = getLevel();
        List<FissionFuelBlockEntity> cells = new ArrayList<>();
        List<Double> losses = new ArrayList<>();
        double[] heatGain = {0};

        // Every fuel block, seen from its own side: it takes heat and wear from each touching fuel block.
        forEachFormed(DEFAULT_STRUCTURE, (info, pos) -> {
            BlockPos at = pos.immutable();
            if (!level.isLoaded(at)) return;
            if (!(level.getBlockEntity(at) instanceof FissionFuelBlockEntity cell)) return;
            double loss = 0;
            for (Direction direction : Direction.values()) {
                BlockState neighbourState = level.getBlockState(at.relative(direction));
                if (neighbourState.getBlock() instanceof FissionFuelBlock neighbour) {
                    heatGain[0] += neighbour.heatPerFace();
                    loss += neighbour.durabilityLoss();
                }
            }
            cells.add(cell);
            losses.add(loss);
        });

        // Coolant first, then the natural cooling of the cycle.
        long gain = Math.round(heatGain[0]);
        fuelHeatGain = gain;
        long cooling = applyCoolant(heat + gain);
        long afterCooling = heat + gain - cooling;
        long settled = decayHeat(afterCooling);
        // Without explosions the coil limit is a hard cap on the temperature.
        if (!ReactorConfig.canExplode() && maxHeat > 0) {
            settled = Math.min(settled, maxHeat);
        }
        int cycleTicks = ReactorConfig.cycleTicks();
        // Rates are shown per second, whatever the cycle length is.
        long perSecond = 20;
        gainRate = gain * perSecond / cycleTicks;
        coolingRate = cooling * perSecond / cycleTicks;
        decayRate = (afterCooling - settled) * perSecond / cycleTicks;
        heatRate = (settled - heat) * perSecond / cycleTicks;
        for (String field : List.of("gainRate", "coolingRate", "decayRate", "heatRate")) {
            getSyncDataHolder().markClientSyncFieldDirty(field);
        }
        setHeat(settled);

        // Only consumable blocks wear down; a fully decayed block never has its durability settled.
        // Unbreaking N divides the wear by N + 1, so the block lasts (N + 1) times as long.
        for (int i = 0; i < cells.size(); i++) {
            FissionFuelBlockEntity cell = cells.get(i);
            if (cell.fuelBlock().maxDurability() < 0) continue;
            double left = cell.getDurability() - losses.get(i) / (cell.unbreakingLevel() + 1);
            if (left > 0) {
                cell.setDurability(left);
            } else {
                decay(cell);
            }
        }

        checkOverheat();
    }

    /**
     * Overheating: every Kelvin over the coil limit adds (1 / limit * overheat_chance_factor) to the chance
     * (per cycle) that the centre block explodes, so "1% over = 1% chance" with the factor 1. The strength is
     * one unit per overheat_kelvin_per_power Kelvin over the limit, at least 1 and at most max_explosion_power.
     * A unit is the vanilla explosion power (roughly the blast radius in blocks: TNT is 4). Whether the
     * blast breaks blocks follows GT's doesExplosionDamagesTerrain option; reactor_can_explode controls
     * whether this explosion happens at all.
     */
    private void checkOverheat() {
        if (!ReactorConfig.canExplode()) return;
        long over = heat - maxHeat;
        if (over <= 0 || maxHeat <= 0) return;
        Level level = getLevel();
        float chance = (float) over / maxHeat * (float) ReactorConfig.overheatChanceFactor();
        if (level.getRandom().nextFloat() >= chance) return;
        float power = (float) Math.min(ReactorConfig.maxExplosionPower(),
                Math.max(1, over / Math.max(1, ReactorConfig.overheatKelvinPerPower())));
        BlockPos centre = getBlockPos().relative(
                RelativeDirection.BACK.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped()), 3);
        GTUtil.doExplosion(level, centre, power);
        GtmFissionReactorMod.LOGGER.info("Reactor at {} overheated: heat {}, coil limit {}, explosion power {}",
                getBlockPos(), heat, maxHeat, power);
        setHeat(0);
    }

    /** A spent fuel block turns into the next decayed stage, which starts with its full (inherited) cap. */
    private void decay(FissionFuelBlockEntity cell) {
        FissionFuelBlock next = cell.fuelBlock().nextStage();
        if (next == null) {
            cell.setDurability(0);
            return;
        }
        BlockPos pos = cell.getBlockPos();
        getLevel().setBlock(pos, next.defaultBlockState(), Block.UPDATE_ALL);
        if (getLevel().getBlockEntity(pos) instanceof FissionFuelBlockEntity fresh) {
            fresh.setDurability(next.maxDurability());
            // The enchantment stays with the block through every stage.
            fresh.setUnbreakingLevel(cell.unbreakingLevel());
        }
    }

    // ---------- Coolant ----------

    /**
     * Consumes one coolant recipe per cycle from the fluid input hatch: the strongest coolant that the
     * hatch can supply is taken. Returns the cooling in K, never more than the heat it is applied to
     * (nothing is consumed while the reactor has no heat).
     */
    private long applyCoolant(long hot) {
        if (hot <= 0) return 0;
        GTRecipeType type = ReactorRegistration.COOLANT_RECIPES.get();
        List<GTRecipe> coolants = new ArrayList<>(type.getRecipesInCategory(
                ReactorRegistration.COOLANT_RECIPES.getCategory()));
        coolants.sort(Comparator.comparingInt(recipe -> -coolingOf(recipe)));
        for (GTRecipe recipe : coolants) {
            int cooling = coolingOf(recipe);
            if (cooling <= 0) continue;
            if (!RecipeHelper.matchRecipe(this, recipe).isSuccess()) continue;
            if (!RecipeHelper.handleRecipeIO(this, recipe, IO.IN, null).isSuccess()) continue;
            return Math.min(cooling, hot);
        }
        return 0;
    }

    private static int coolingOf(GTRecipe recipe) {
        return recipe.data.getInt("cooling");
    }

    /** JEI line under the coolant recipe: the cooling is not a recipe output, so it is written as text. */
    public static void addCoolingLabel(GTRecipe recipe, GTRecipeViewerWidget widget) {
        widget.textComponents.child(new TextWidget(Text.lang("gtmfissionreactor.jei.cooling",
                ReactorConfig.cycleSeconds(), coolingOf(recipe))));
    }

    // ---------- Rate line (GUI and Jade) ----------

    /**
     * The line "heat change: total / self-heating / natural decay / coolant cooling", without the unit. Only
     * the numbers are coloured (the separators stay as they are): total orange, red over the coil limit,
     * yellow when negative; purple, pink and light blue for the three parts.
     */
    public static Component heatChange(long total, long gain, long decay, long cooling, boolean overheated) {
        ChatFormatting totalColor = total < 0 ? ChatFormatting.YELLOW
                : overheated ? ChatFormatting.RED : ChatFormatting.GOLD;
        return Component.translatable("gtmfissionreactor.multiblock.heat_change",
                Component.literal((total >= 0 ? "+" : "") + format(total)).withStyle(totalColor),
                Component.literal("+" + format(gain)).withStyle(ChatFormatting.DARK_PURPLE),
                Component.literal("-" + format(decay)).withStyle(ChatFormatting.LIGHT_PURPLE),
                Component.literal("-" + format(cooling)).withStyle(ChatFormatting.AQUA));
    }

    /** Like the turbine's "speed: current / max" lines: heat against the coil limit, red when over it. */
    public static Component heatLine(long heat, long maxHeat) {
        return Component.translatable("gtmfissionreactor.multiblock.heat",
                Component.literal(format(heat)).withStyle(heat > maxHeat ? ChatFormatting.RED : ChatFormatting.WHITE),
                format(maxHeat));
    }

    public static String format(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private void setHeat(long value) {
        this.heat = value;
        getSyncDataHolder().markClientSyncFieldDirty("heat");
    }

    // ---------- Overheat smoke (client) ----------

    /** Black smoke rising from the top block of the small crosses on the four side faces. */
    @Override
    public void animateTick(RandomSource random) {
        if (!isOverheated() || !isFormed()) return;
        Level level = getLevel();
        if (level == null || !level.isClientSide) return;
        for (RelativeDirection side : new RelativeDirection[] { RelativeDirection.FRONT, RelativeDirection.BACK,
                RelativeDirection.LEFT, RelativeDirection.RIGHT }) {
            if (random.nextFloat() >= 0.3F) continue;
            BlockPos top = getBlockPos()
                    .relative(side.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped()), 3)
                    .above();
            level.addParticle(ParticleTypes.LARGE_SMOKE,
                    top.getX() + 0.5, top.getY() + 0.9, top.getZ() + 0.5,
                    0, 0.3F + 0.1F * random.nextFloat(), 0);
        }
    }

    // ---------- UI ----------

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        List<IWidget> widgets = new ArrayList<>();
        widgets.add(GTMultiblockTextUtil.addEnergyTierLine(this, syncManager));
        widgets.add(GTMultiblockTextUtil.addEnergyUsageLine(this, syncManager));

        BooleanSyncValue formed = syncManager.getOrCreateSyncHandler("isFormed", BooleanSyncValue.class,
                () -> new BooleanSyncValue(this::isFormed));
        BooleanSyncValue running = syncManager.getOrCreateSyncHandler("gtmfissionreactor_running", BooleanSyncValue.class,
                () -> new BooleanSyncValue(this::isRunning));
        LongSyncValue heat = syncManager.getOrCreateSyncHandler("gtmfissionreactor_heat", LongSyncValue.class,
                () -> new LongSyncValue(this::getHeat));
        LongSyncValue maxHeat = syncManager.getOrCreateSyncHandler("gtmfissionreactor_max_heat", LongSyncValue.class,
                () -> new LongSyncValue(this::getMaxHeat));
        LongSyncValue power = syncManager.getOrCreateSyncHandler("gtmfissionreactor_power", LongSyncValue.class,
                () -> new LongSyncValue(this::getOutputEuT));
        LongSyncValue maxPower = syncManager.getOrCreateSyncHandler("gtmfissionreactor_max_power", LongSyncValue.class,
                () -> new LongSyncValue(this::getMaxOutputEuT));
        LongSyncValue heatRate = syncManager.getOrCreateSyncHandler("gtmfissionreactor_heat_rate", LongSyncValue.class,
                () -> new LongSyncValue(this::getHeatRate));
        LongSyncValue gainRate = syncManager.getOrCreateSyncHandler("gtmfissionreactor_gain_rate", LongSyncValue.class,
                () -> new LongSyncValue(this::getGainRate));
        LongSyncValue decayRate = syncManager.getOrCreateSyncHandler("gtmfissionreactor_decay_rate", LongSyncValue.class,
                () -> new LongSyncValue(this::getDecayRate));
        LongSyncValue coolingRate = syncManager.getOrCreateSyncHandler("gtmfissionreactor_cooling_rate", LongSyncValue.class,
                () -> new LongSyncValue(this::getCoolingRate));
        // Created here as well so the input's sync handler exists before the side panel is built.
        redstoneThresholdValue(syncManager);

        widgets.add(GTMultiblockTextUtil.addEnergyUsageExactLine(this, syncManager));
        widgets.add(Text.dynamic(() -> Component.translatable(
                        running.getBoolValue() ? "gtmfissionreactor.multiblock.running" : "gtmfissionreactor.multiblock.paused")
                        .withStyle(running.getBoolValue() ? ChatFormatting.GREEN : ChatFormatting.GOLD))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue()));
        // Like the turbine's "speed: current / max" lines: heat against the coil limit, red when over it.
        widgets.add(Text.dynamic(() -> heatLine(heat.getLongValue(), maxHeat.getLongValue()))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue()));
        // One line: total / self-heating / natural decay / coolant cooling, in K per second (see heatChange).
        widgets.add(Text.dynamic(() -> heatChange(heatRate.getLongValue(), gainRate.getLongValue(),
                decayRate.getLongValue(), coolingRate.getLongValue(),
                heat.getLongValue() > maxHeat.getLongValue()))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue()));
        widgets.add(Text.dynamic(() -> Component.translatable("gtmfissionreactor.multiblock.power",
                        format(power.getLongValue()), format(maxPower.getLongValue())))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue()));
        widgets.add(Text.dynamic(() -> Component.translatable("gtmfissionreactor.multiblock.overheat_warning")
                        .withStyle(ChatFormatting.RED))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue() && heat.getLongValue() > maxHeat.getLongValue()));
        widgets.add(Text.dynamic(() -> Component.translatable("gtmfissionreactor.multiblock.redstone_active")
                        .withStyle(ChatFormatting.RED))
                .asWidget().setEnabledIf(widget -> formed.getBoolValue() && heat.getLongValue() > 0
                        && redstoneThresholdValue(syncManager).getIntValue() != 0
                        && heat.getLongValue() > redstoneThresholdValue(syncManager).getIntValue()));
        return widgets;
    }
}
