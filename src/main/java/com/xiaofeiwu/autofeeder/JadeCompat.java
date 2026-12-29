package com.xiaofeiwu.autofeeder;

import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * With Jade installed, the machines' lines go into Jade's tooltip (and {@link MachineHud} stays quiet), so there is
 * one box on the screen instead of two. Jade finds this class by its annotation; without Jade nothing ever loads it.
 */
@WailaPlugin
public class JadeCompat implements IWailaPlugin {

    private static final ResourceLocation UID = new ResourceLocation(AutoFeederMod.MODID, "machine");

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Lines.INSTANCE, MachineBlock.class);
        registration.registerBlockComponent(Lines.INSTANCE, FeedTroughBlock.class);
        registration.registerBlockComponent(Lines.INSTANCE, LongFeedTroughBlock.class);
    }

    private enum Lines implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            // Not accessor.getBlockEntity(): only one cell of the machine has one, and all of them should answer.
            InfoSource source = MachineHud.sourceAt(accessor.getLevel(), accessor.getPosition());
            if (source != null) {
                boolean sneaking = accessor.getPlayer().isShiftKeyDown();
                for (net.minecraft.network.chat.Component line : source.describe()) {
                    if (sneaking || !MachineHud.isHint(line)) { // how-to-use lines only while sneaking, as in our own panel
                        tooltip.add(line);
                    }
                }
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }
    }
}
