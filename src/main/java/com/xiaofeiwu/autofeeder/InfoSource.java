package com.xiaofeiwu.autofeeder;

import net.minecraft.network.chat.Component;

import java.util.List;

/** A block entity that can say what is going on inside it, for the panel shown while a player looks at the block. */
public interface InfoSource {

    /** The lines to show. Runs on the client, so it may only read what the block entity syncs. */
    List<Component> describe();
}
