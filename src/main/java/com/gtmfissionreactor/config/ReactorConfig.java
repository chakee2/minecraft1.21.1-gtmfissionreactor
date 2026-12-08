package com.gtmfissionreactor.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Reactor-wide numbers, in config/gtmfissionreactor-common.toml.
 *
 * These used to live in the fission_reactor data map; a config file is easier to edit than a data pack
 * and is synced to clients by NeoForge (COMMON type). Fuel block values stay in the fission_fuel data map.
 */
public final class ReactorConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.ConfigValue<Double> POWER_FACTOR = BUILDER
            .comment("EU/t = heat^2 * heat added by fuel blocks per cycle * power_factor")
            .defineInRange("power_factor", 0.00001, 0.0, Double.MAX_VALUE, Double.class);

    public static final ModConfigSpec.ConfigValue<Double> HEAT_DECAY_RATIO = BUILDER
            .comment("Heat lost per cycle = the lower of heat_decay_ratio * heat and heat_decay_flat (K)")
            .defineInRange("heat_decay_ratio", 0.03, 0.0, 1.0, Double.class);

    public static final ModConfigSpec.ConfigValue<Integer> HEAT_DECAY_FLAT = BUILDER
            .comment("Flat heat loss per cycle in Kelvin (a cap on the ratio-based loss)")
            .defineInRange("heat_decay_flat", 200, 0, Integer.MAX_VALUE, Integer.class);

    public static final ModConfigSpec.ConfigValue<Integer> CYCLE_TICKS = BUILDER
            .comment("Ticks per settlement cycle (20 ticks = 1 second); heating, wear, coolant and cooling")
            .defineInRange("cycle_ticks", 100, 1, 72000, Integer.class);

    public static final ModConfigSpec.ConfigValue<Double> MAX_EXPLOSION_POWER = BUILDER
            .comment("Ceiling for the explosion strength (a vanilla TNT explosion has power 4)")
            .defineInRange("max_explosion_power", 64.0, 1.0, Double.MAX_VALUE, Double.class);

    public static final ModConfigSpec.ConfigValue<Double> OVERHEAT_KELVIN_PER_POWER = BUILDER
            .comment("Kelvin over the coil limit that add one unit of explosion strength")
            .defineInRange("overheat_kelvin_per_power", 100.0, 1.0, Double.MAX_VALUE, Double.class);

    public static final ModConfigSpec.ConfigValue<Double> OVERHEAT_CHANCE_FACTOR = BUILDER
            .comment("Explosion chance per cycle = Kelvin over the limit / coil limit * factor")
            .defineInRange("overheat_chance_factor", 1.0, 0.0, Double.MAX_VALUE, Double.class);

    public static final ModConfigSpec.ConfigValue<Boolean> REACTOR_CAN_EXPLODE = BUILDER
            .comment("When false, overheating never triggers an explosion and heat is capped at the coil limit")
            .define("reactor_can_explode", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ReactorConfig() {}

    public static double powerFactor() {
        return POWER_FACTOR.get();
    }

    public static double heatDecayRatio() {
        return HEAT_DECAY_RATIO.get();
    }

    public static long heatDecayFlat() {
        return HEAT_DECAY_FLAT.get();
    }

    public static int cycleTicks() {
        return CYCLE_TICKS.get();
    }

    /** Whole seconds per cycle, for texts such as the JEI coolant line. */
    public static int cycleSeconds() {
        return Math.max(1, cycleTicks() / 20);
    }

    public static double maxExplosionPower() {
        return MAX_EXPLOSION_POWER.get();
    }

    public static double overheatKelvinPerPower() {
        return OVERHEAT_KELVIN_PER_POWER.get();
    }

    public static double overheatChanceFactor() {
        return OVERHEAT_CHANCE_FACTOR.get();
    }

    public static boolean canExplode() {
        return REACTOR_CAN_EXPLODE.get();
    }
}
