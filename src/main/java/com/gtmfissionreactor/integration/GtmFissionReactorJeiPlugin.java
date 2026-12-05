package com.gtmfissionreactor.integration;

import com.gtmfissionreactor.registration.ReactorRegistration;
import com.gregtechceu.gtceu.integration.recipeviewer.jei.recipe.GTRecipeJEICategory;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.recipe.RecipeType;

import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.NotNull;

/**
 * The fission reactor as the catalyst of the coolant category in JEI.
 *
 * The controller lists only the dummy recipe type (a second one makes Jade show a machine mode line), so
 * GT's own catalyst registration skips it; this plugin adds it by hand.
 */
@JeiPlugin
public class GtmFissionReactorJeiPlugin implements IModPlugin {

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("gtmfissionreactor", "jei_plugin");
    }

    @Override
    public void registerRecipeCatalysts(@NotNull IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(ReactorRegistration.REACTOR_CONTROLLER.asStack(),
                GTRecipeJEICategory.machineType(ReactorRegistration.COOLANT_RECIPES.get().getCategory()));
    }
}
