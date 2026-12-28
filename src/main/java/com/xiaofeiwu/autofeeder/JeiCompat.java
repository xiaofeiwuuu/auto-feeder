package com.xiaofeiwu.autofeeder;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * With JEI installed, every thing of the mod has a "how to use" page (JEI's information tab, reached like a recipe).
 * JEI finds this class by its annotation; without JEI nothing ever loads it. The text is in the language files:
 * jei.autofeeder.&lt;item&gt;.1, .2, ... one paragraph each, as many as there are.
 */
@JeiPlugin
public class JeiCompat implements IModPlugin {

    private static final ResourceLocation ID = new ResourceLocation(AutoFeederMod.MODID, "how_to_use");

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (Item item : ForgeRegistries.ITEMS) {
            ResourceLocation name = ForgeRegistries.ITEMS.getKey(item);
            if (name == null || !name.getNamespace().equals(AutoFeederMod.MODID)) {
                continue;
            }
            List<Component> paragraphs = new ArrayList<>();
            for (int i = 1; I18n.exists(key(name, i)); i++) {
                paragraphs.add(Component.translatable(key(name, i)));
            }
            if (!paragraphs.isEmpty()) {
                registration.addIngredientInfo(new ItemStack(item), VanillaTypes.ITEM_STACK, paragraphs.toArray(Component[]::new));
            }
        }
    }

    private static String key(ResourceLocation item, int paragraph) {
        return "jei." + AutoFeederMod.MODID + "." + item.getPath() + "." + paragraph;
    }
}
