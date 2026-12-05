package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 澪式自定义合成配方定义：同时支持原版材质键（{@code minecraft:diamond}）与澪式自定义物品键（{@code arcanetech:mana_crystal}）。
 */
public record MioRecipeDefinition(
    MioKey id,
    RecipeType type,
    MioKey resultItem,
    int resultAmount,
    List<String> shape,
    Map<Character, MioKey> shapedIngredients,
    List<MioKey> shapelessIngredients,
    float experience,
    int cookingTimeTicks
) {
    public enum RecipeType {
        SHAPED,
        SHAPELESS,
        SMELTING,
        BLASTING,
        SMITHING
    }

    public MioRecipeDefinition {
        Objects.requireNonNull(id, "recipe id cannot be null");
        Objects.requireNonNull(type, "recipe type cannot be null");
        Objects.requireNonNull(resultItem, "resultItem cannot be null");
        if (resultAmount < 1) throw new IllegalArgumentException("resultAmount must be >= 1");
        shape = shape == null ? List.of() : List.copyOf(shape);
        shapedIngredients = shapedIngredients == null ? Map.of() : Map.copyOf(shapedIngredients);
        shapelessIngredients = shapelessIngredients == null ? List.of() : List.copyOf(shapelessIngredients);
    }

    public static MioRecipeDefinition shaped(
        final MioKey id,
        final MioKey resultItem,
        final int resultAmount,
        final List<String> shape,
        final Map<Character, MioKey> ingredients
    ) {
        return new MioRecipeDefinition(id, RecipeType.SHAPED, resultItem, resultAmount, shape, ingredients, List.of(), 0f, 0);
    }

    public static MioRecipeDefinition shapeless(
        final MioKey id,
        final MioKey resultItem,
        final int resultAmount,
        final List<MioKey> ingredients
    ) {
        return new MioRecipeDefinition(id, RecipeType.SHAPELESS, resultItem, resultAmount, List.of(), Map.of(), ingredients, 0f, 0);
    }

    public static MioRecipeDefinition smelting(
        final MioKey id,
        final MioKey input,
        final MioKey resultItem,
        final float experience,
        final int cookingTimeTicks
    ) {
        return new MioRecipeDefinition(id, RecipeType.SMELTING, resultItem, 1, List.of(), Map.of(), List.of(input), experience, cookingTimeTicks);
    }
}
