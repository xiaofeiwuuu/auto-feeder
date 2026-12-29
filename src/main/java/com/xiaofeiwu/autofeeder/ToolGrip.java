package com.xiaofeiwu.autofeeder;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Where a machine takes hold of a tool, in the picture of the item as it is drawn FIXED (mirrored: half a block each
 * way from the middle, x to the left of the texture, y up): the middle of the handle, and the direction from there
 * to the blade in degrees. Most tools are drawn from a handle in the lower left corner to a tip in the upper right;
 * the ones that are not are listed.
 */
public record ToolGrip(float x, float y, float angle) {

    private static final ToolGrip CORNER = new ToolGrip(0.34F, -0.34F, 135);

    public static ToolGrip of(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return switch (id == null ? "" : id.getPath()) {
            case "butcher_knife" -> new ToolGrip(0.33F, -0.30F, 130);
            case "gut_knife" -> new ToolGrip(0.33F, -0.31F, 135);
            case "skinning_knife" -> new ToolGrip(-0.094F, -0.094F, 45);   // a T handle under the middle of a broad blade
            case "bone_saw" -> new ToolGrip(-0.28F, -0.17F, 38);           // a D handle at the lower right, the frame up to the left
            default -> CORNER;
        };
    }
}
