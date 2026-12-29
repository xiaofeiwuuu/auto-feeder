package com.xiaofeiwu.autofeeder;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * What the line does to an animal, step by step. With the Butchercraft mod installed the steps are its own: what a
 * carcass on one of its meat hooks goes through by hand (bleed, skin, saw, gut, cut), read from its recipes, each with
 * the tool it needs and the loot table it gives. The line is that work done by machines. Butchercraft has no API for
 * this, so its recipe objects are read by reflection; if that ever fails the line falls back to the plain way below.
 * <p>
 * Without Butchercraft, or for an animal it has no carcass for, a carcass is cut up in one step by any blade and gives
 * what the animal drops, twice over.
 */
public final class Butchering {

    private static final ResourceLocation HOOK_RECIPES = new ResourceLocation("butchercraft", "meat_hook");
    /** What Butchercraft does on its butcher block: the small animals (chicken, rabbit) are cut up there, not on a hook. */
    private static final ResourceLocation BLOCK_RECIPES = new ResourceLocation("butchercraft", "butcher_block");

    /** One station's worth of work on a carcass. {@code model}: what the carcass looks like before this step. */
    public record Step(Ingredient tool, boolean wearsTool, ResourceLocation loot, @Nullable ResourceLocation model) {
    }

    private static final Map<RecipeManager, Map<Item, List<Step>>> PLANS = new WeakHashMap<>();
    private static boolean complained;

    private Butchering() {
    }

    /** The steps for this carcass item, in order; empty when there are none (no Butchercraft, or not a carcass). */
    public static List<Step> steps(Level level, ItemStack carcass) {
        if (carcass.isEmpty()) {
            return List.of();
        }
        return PLANS.computeIfAbsent(level.getRecipeManager(), m -> new HashMap<>()).computeIfAbsent(carcass.getItem(), item -> read(level, carcass));
    }

    private static final Map<RecipeManager, Map<Item, List<Step>>> ON_BLOCK = new WeakHashMap<>();

    /** What Butchercraft's butcher block does to this thing, step by step; empty when it does nothing to it. */
    public static List<Step> onBlock(Level level, ItemStack thing) {
        if (thing.isEmpty()) {
            return List.of();
        }
        return ON_BLOCK.computeIfAbsent(level.getRecipeManager(), m -> new HashMap<>()).computeIfAbsent(thing.getItem(), item -> read(level, thing, BLOCK_RECIPES));
    }

    /** One thing Butchercraft's grinder does: so many of an ingredient, with a head fitted, cranked so many times. */
    public record Grind(Ingredient ingredient, int count, Ingredient head, ItemStack result, int grinds) {
    }

    private static final ResourceLocation GRINDER_RECIPES = new ResourceLocation("butchercraft", "grinder");
    private static final Map<RecipeManager, List<Grind>> GRINDS = new WeakHashMap<>();

    public static List<Grind> grinds(Level level) {
        return GRINDS.computeIfAbsent(level.getRecipeManager(), manager -> {
            List<Grind> all = new ArrayList<>();
            for (Recipe<?> recipe : manager.getRecipes()) {
                if (!GRINDER_RECIPES.equals(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()))) {
                    continue;
                }
                try {
                    all.add(new Grind((Ingredient) field(recipe, "ingredient"), Math.max(1, (int) field(recipe, "count")), (Ingredient) field(recipe, "attachment"),
                            ((ItemStack) field(recipe, "result")).copy(), (int) field(recipe, "grinds")));
                } catch (ReflectiveOperationException | RuntimeException e) {
                    if (!complained) {
                        complained = true;
                        org.slf4j.LoggerFactory.getLogger("autofeeder").warn("Cannot read Butchercraft's grinder recipes; the automatic grinder will do nothing", e);
                    }
                }
            }
            return List.copyOf(all);
        });
    }

    private static List<Step> read(Level level, ItemStack carcass) {
        List<Step> steps = read(level, carcass, HOOK_RECIPES);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(carcass.getItem());
        // Only a carcass: the block also cuts meat smaller and smaller, which nobody asked the line to do.
        if (steps.isEmpty() && id != null && id.getPath().endsWith("_carcass")) {
            List<Step> onBlock = new ArrayList<>();
            for (Step step : read(level, carcass, BLOCK_RECIPES)) {
                onBlock.add(new Step(step.tool(), step.wearsTool(), step.loot(), null)); // its models lie on a table: the item is drawn instead
            }
            steps = List.copyOf(onBlock);
        }
        return steps;
    }

    private static List<Step> read(Level level, ItemStack carcass, ResourceLocation kind) {
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes()) {
            if (!kind.equals(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()))) {
                continue;
            }
            try {
                Ingredient wanted = (Ingredient) recipe.getClass().getMethod("getCarcassIn").invoke(recipe);
                if (!wanted.test(carcass)) {
                    continue;
                }
                List<Step> steps = new ArrayList<>();
                for (Object use : (List<?>) recipe.getClass().getMethod("getRecipeToolsIn").invoke(recipe)) {
                    ResourceLocation model = null;
                    for (Object shown : (List<?>) field(use, "model")) {
                        if ((boolean) field(shown, "isBlock")) {
                            model = (ResourceLocation) field(shown, "rc");
                            break;
                        }
                    }
                    steps.add(new Step((Ingredient) field(use, "tool"), (boolean) field(use, "damageTool"), (ResourceLocation) field(use, "lootTable"), model));
                }
                return List.copyOf(steps);
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (!complained) {
                    complained = true;
                    org.slf4j.LoggerFactory.getLogger("autofeeder").warn("Cannot read Butchercraft's hook recipes; the line will cut carcasses up in one step", e);
                }
                return List.of();
            }
        }
        return List.of();
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        return of.getClass().getField(name).get(of);
    }

    /** The carcass item Butchercraft gives for this animal when it is killed with a butcher knife; empty when it has none. */
    private static final String[] RABBITS = {"brown", "white", "black", "splotched", "gold", "salt"};

    public static ItemStack carcassOf(ServerLevel level, EntityType<?> type, @Nullable CompoundTag saved) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        if (id == null) {
            return ItemStack.EMPTY;
        }
        String name = id.getPath();
        if (type == EntityType.RABBIT) { // one table for each coat
            int coat = saved == null ? 0 : saved.getInt("RabbitType");
            name = "rabbit_" + RABBITS[coat >= 0 && coat < RABBITS.length ? coat : 0];
        }
        LootTable table = level.getServer().getLootData().getLootTable(new ResourceLocation("butchercraft", "butcher_knife/" + name));
        if (table == LootTable.EMPTY) {
            return ItemStack.EMPTY;
        }
        for (ItemStack stack : table.getRandomItems(new LootParams.Builder(level).create(LootContextParamSets.EMPTY))) {
            if (!steps(level, stack).isEmpty()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public static List<ItemStack> roll(ServerLevel level, ResourceLocation lootTable) {
        return level.getServer().getLootData().getLootTable(lootTable).getRandomItems(new LootParams.Builder(level).create(LootContextParamSets.EMPTY));
    }

    /** Any blade cuts up a carcass that has no steps of its own. */
    public static boolean isBlade(ItemStack tool) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(tool.getItem());
        return tool.getItem() instanceof SwordItem || tool.getItem() instanceof AxeItem || id != null && (id.getPath().contains("knife") || id.getPath().contains("cleaver"));
    }

    /** What the animal saved in {@code saved} drops when a player kills it, rolled twice: the line wastes nothing. */
    public static List<ItemStack> plainDrops(ServerLevel level, CompoundTag saved, Vec3 at) {
        List<ItemStack> out = new ArrayList<>();
        Entity entity = EntityType.loadEntityRecursive(saved.copy(), level, e -> e);
        if (!(entity instanceof LivingEntity animal)) {
            return out;
        }
        animal.setPos(at);
        FakePlayer hand = FakePlayerFactory.getMinecraft(level);
        DamageSource source = level.damageSources().playerAttack(hand);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, animal)
                .withParameter(LootContextParams.ORIGIN, at)
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, hand)
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, hand)
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, hand)
                .create(LootContextParamSets.ENTITY);
        LootTable table = level.getServer().getLootData().getLootTable(animal.getLootTable());
        for (int i = 0; i < 2; i++) {
            out.addAll(table.getRandomItems(params));
        }
        animal.discard();
        return out;
    }

    public static Optional<EntityType<?>> typeOf(CompoundTag saved) {
        return EntityType.by(saved);
    }
}
