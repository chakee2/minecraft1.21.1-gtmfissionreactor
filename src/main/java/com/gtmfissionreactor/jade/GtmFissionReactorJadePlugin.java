package com.gtmfissionreactor.jade;

import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.block.FissionFuelBlockEntity;
import com.gtmfissionreactor.machine.FissionReactorMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.utils.FormattingUtil;
import com.gregtechceu.gtceu.utils.GTUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.Locale;

/**
 * Jade lines for the reactor:
 *  - controller: core heat / coil limit, and the heat change line of the controller GUI
 *  - fuel block: durability / cap, heat per contact face, durability loss per contact face
 *
 * The numbers the client cannot know (heat, durability) are sent by the server data providers below;
 * the fuel values come from the synced data map.
 */
@WailaPlugin
public class GtmFissionReactorJadePlugin implements IWailaPlugin {

    private static final ResourceLocation REACTOR_ID =
            ResourceLocation.fromNamespaceAndPath("gtmfissionreactor", "reactor");
    private static final ResourceLocation FUEL_ID =
            ResourceLocation.fromNamespaceAndPath("gtmfissionreactor", "fuel");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(new ReactorData(), BlockEntity.class);
        registration.registerBlockDataProvider(new FuelData(), FissionFuelBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(new ReactorComponent(), MetaMachineBlock.class);
        registration.registerBlockComponent(new FuelComponent(), FissionFuelBlock.class);
    }

    /** The reactor's numbers, read on the server once per request. */
    private static class ReactorData implements IServerDataProvider<BlockAccessor> {

        @Override
        public ResourceLocation getUid() {
            return REACTOR_ID;
        }

        @Override
        public void appendServerData(CompoundTag tag, BlockAccessor accessor) {
            if (!(reactor(accessor) instanceof FissionReactorMachine reactor)) return;
            tag.putBoolean("Formed", reactor.isFormed());
            tag.putLong("Heat", reactor.getHeat());
            tag.putLong("MaxHeat", reactor.getMaxHeat());
            tag.putLong("HeatRate", reactor.getHeatRate());
            tag.putLong("GainRate", reactor.getGainRate());
            tag.putLong("DecayRate", reactor.getDecayRate());
            tag.putLong("CoolingRate", reactor.getCoolingRate());
            tag.putLong("Output", reactor.getOutputEuT());
            tag.putLong("Voltage", reactor.getOutputVoltage());
        }
    }

    /**
     * GT's own "producing" line (see its RecipeLogicProvider), for a machine whose output is not a recipe:
     * "producing 2.8 A @ IV (22,937 EU/t)". Rated by the voltage it is given (the output hatch's).
     */
    private static Component producing(long euT, long voltage) {
        voltage = Math.max(1, voltage);
        int tier = GTUtil.getTierByVoltage(voltage);
        String amperage = String.format(Locale.ROOT, "%.2f", (float) euT / voltage).replaceAll("\\.?0+$", "");
        MutableComponent text = Component.translatable("gtceu.jade.amperage_use", amperage).withStyle(ChatFormatting.RED)
                .append(Component.translatable("gtceu.jade.at").withStyle(ChatFormatting.GREEN));
        text = tier < GTValues.TIER_COUNT
                ? text.append(Component.literal(GTValues.VNF[tier]).withStyle(style -> style.withColor(GTValues.VC[tier])))
                : text.append(Component.literal("MAX+"));
        text = text.append(Component.translatable("gtceu.universal.padded_parentheses",
                        Component.translatable("gtceu.recipe.eu.total", FormattingUtil.formatNumbers(euT)))
                .withStyle(ChatFormatting.WHITE));
        return Component.translatable("gtceu.top.energy_production").append(" ").append(text);
    }

    private static class ReactorComponent implements IBlockComponentProvider {

        @Override
        public ResourceLocation getUid() {
            return REACTOR_ID;
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(reactor(accessor) instanceof FissionReactorMachine)) return;
            CompoundTag tag = accessor.getServerData();
            if (!tag.getBoolean("Formed")) return;
            long heat = tag.getLong("Heat");
            long maxHeat = tag.getLong("MaxHeat");
            tooltip.add(FissionReactorMachine.heatLine(heat, maxHeat));
            tooltip.add(FissionReactorMachine.heatChange(tag.getLong("HeatRate"), tag.getLong("GainRate"),
                    tag.getLong("DecayRate"), tag.getLong("CoolingRate"), heat > maxHeat));
            long output = tag.getLong("Output");
            if (output > 0) {
                tooltip.add(producing(output, tag.getLong("Voltage")));
            }
        }
    }

    /** The fuel block's durability, read on the server once per request. */
    private static class FuelData implements IServerDataProvider<BlockAccessor> {

        @Override
        public ResourceLocation getUid() {
            return FUEL_ID;
        }

        @Override
        public void appendServerData(CompoundTag tag, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof FissionFuelBlockEntity cell) {
                tag.putDouble("Durability", cell.getDurability());
            }
        }
    }

    private static class FuelComponent implements IBlockComponentProvider {

        @Override
        public ResourceLocation getUid() {
            return FUEL_ID;
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            FissionFuelBlock fuel = (FissionFuelBlock) accessor.getBlock();
            if (fuel.isAbsorber()) {
                tooltip.add(Component.translatable("gtmfissionreactor.tooltip.absorber.bonus",
                        FissionFuelBlock.format(com.gtmfissionreactor.block.NeutroniumAbsorberBlock.BONUS_PER_FACE * 100)));
            }
            int cap = fuel.maxDurability();
            if (cap < 0) {
                tooltip.add(Component.translatable("gtmfissionreactor.tooltip.fuel.never_consumed"));
            } else {
                // Without a server answer (just looked at) the full durability is shown.
                double durability = accessor.getServerData().contains("Durability")
                        ? accessor.getServerData().getDouble("Durability") : cap;
                tooltip.add(Component.translatable("gtmfissionreactor.jade.fuel.durability",
                        FissionFuelBlock.format(Math.max(0, durability)), String.valueOf(cap)));
            }
            tooltip.add(Component.translatable("gtmfissionreactor.tooltip.fuel.heat",
                    FissionFuelBlock.format(fuel.heatPerFace())));
            tooltip.add(Component.translatable("gtmfissionreactor.tooltip.fuel.loss",
                    FissionFuelBlock.format(fuel.durabilityLoss())));
        }
    }

    /** The controller at the looked-at position, or null for any other GT machine. */
    private static MetaMachine reactor(BlockAccessor accessor) {
        return MetaMachine.getMachine(accessor.getLevel(), accessor.getPosition());
    }
}
