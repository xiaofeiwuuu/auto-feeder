package com.xiaofeiwu.autofeeder;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code /autofeeder config}: reads and changes the mod's settings from inside the game, for operators. It is the
 * same file as {@code serverconfig/autofeeder-server.toml}, so somebody who runs a world without access to its
 * files (a friend's server, a hosted one) can still tune it. Changes apply at once and are saved.
 */
@Mod.EventBusSubscriber(modid = AutoFeederMod.MODID)
public final class FeederCommand {

    private static final int OPERATOR = 2;
    private static final String RESET = "reset";

    private FeederCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("autofeeder")
                .requires(source -> source.hasPermission(OPERATOR))
                .then(Commands.literal("config")
                        .executes(FeederCommand::listAll)
                        .then(Commands.argument("key", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(settings().keySet(), builder))
                                .executes(FeederCommand::show)
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                suggestionsFor(StringArgumentType.getString(ctx, "key")), builder))
                                        .executes(FeederCommand::change)))));
    }

    /** Every setting by its name in the file, in the order of the file. */
    static Map<String, ForgeConfigSpec.ConfigValue<?>> settings() {
        Map<String, ForgeConfigSpec.ConfigValue<?>> out = new LinkedHashMap<>();
        FeederConfig.SPEC.getValues().valueMap().forEach((name, value) -> {
            if (value instanceof ForgeConfigSpec.ConfigValue<?> setting) {
                out.put(name, setting);
            }
        });
        return out;
    }

    @Nullable
    private static ForgeConfigSpec.ValueSpec specOf(String key) {
        return FeederConfig.SPEC.getSpec().get(key) instanceof ForgeConfigSpec.ValueSpec spec ? spec : null;
    }

    private static List<String> suggestionsFor(String key) {
        ForgeConfigSpec.ConfigValue<?> setting = settings().get(key);
        List<String> out = new ArrayList<>();
        if (setting instanceof ForgeConfigSpec.BooleanValue) {
            out.add("true");
            out.add("false");
        } else if (setting != null) {
            out.add(String.valueOf(setting.get()));
        }
        out.add(RESET);
        return out;
    }

    private static MutableComponent line(String key, ForgeConfigSpec.ConfigValue<?> setting) {
        return Component.literal(key).withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(" = ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(String.valueOf(setting.get())).withStyle(ChatFormatting.WHITE));
    }

    private static int listAll(CommandContext<CommandSourceStack> ctx) {
        MutableComponent out = Component.translatable("command.autofeeder.header");
        settings().forEach((key, setting) -> out.append("\n").append(line(key, setting)));
        ctx.getSource().sendSuccess(() -> out, false);
        return settings().size();
    }

    private static int show(CommandContext<CommandSourceStack> ctx) {
        String key = StringArgumentType.getString(ctx, "key");
        ForgeConfigSpec.ConfigValue<?> setting = settings().get(key);
        ForgeConfigSpec.ValueSpec spec = specOf(key);
        if (setting == null || spec == null) {
            ctx.getSource().sendFailure(Component.translatable("command.autofeeder.unknown", key));
            return 0;
        }
        MutableComponent out = line(key, setting);
        if (spec.getRange() != null) {
            out.append(Component.translatable("command.autofeeder.range", spec.getRange().toString()).withStyle(ChatFormatting.GRAY));
        }
        out.append(Component.translatable("command.autofeeder.default", String.valueOf(spec.getDefault())).withStyle(ChatFormatting.GRAY));
        if (spec.getComment() != null) {
            // The file's own explanation; the range lines Forge appends to it are shown above already.
            String comment = spec.getComment().lines().filter(l -> !l.startsWith("Range:")).findFirst().orElse("");
            out.append("\n").append(Component.literal(comment).withStyle(ChatFormatting.DARK_GRAY));
        }
        ctx.getSource().sendSuccess(() -> out, false);
        return 1;
    }

    private static int change(CommandContext<CommandSourceStack> ctx) {
        String key = StringArgumentType.getString(ctx, "key");
        String text = StringArgumentType.getString(ctx, "value").trim();
        ForgeConfigSpec.ConfigValue<?> setting = settings().get(key);
        ForgeConfigSpec.ValueSpec spec = specOf(key);
        if (setting == null || spec == null) {
            ctx.getSource().sendFailure(Component.translatable("command.autofeeder.unknown", key));
            return 0;
        }
        Object old = setting.get();
        Object value = text.equalsIgnoreCase(RESET) ? spec.getDefault() : parse(old, text);
        if (value == null || !spec.test(value)) {
            MutableComponent why = Component.translatable("command.autofeeder.invalid", text, key);
            if (spec.getRange() != null) {
                why.append(Component.translatable("command.autofeeder.range", spec.getRange().toString()));
            }
            ctx.getSource().sendFailure(why);
            return 0;
        }
        store(setting, value);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.autofeeder.changed", key, String.valueOf(old), String.valueOf(value)), true);
        return 1;
    }

    /** Reads the text as the kind of value the setting holds now; null when it is not one. */
    @Nullable
    static Object parse(Object current, String text) {
        try {
            if (current instanceof Boolean) {
                return text.equalsIgnoreCase("true") ? Boolean.TRUE : text.equalsIgnoreCase("false") ? Boolean.FALSE : null;
            }
            if (current instanceof Integer) {
                return Integer.parseInt(text);
            }
            if (current instanceof Double) {
                double d = Double.parseDouble(text);
                return Double.isFinite(d) ? d : null;
            }
            if (current instanceof List<?>) {
                // A list is written with commas; "[]" or "none" empties it.
                List<String> out = new ArrayList<>();
                String inner = text.replace("[", "").replace("]", "").replace("\"", "");
                if (!inner.isBlank() && !inner.equalsIgnoreCase("none")) {
                    for (String part : inner.split(",")) {
                        if (!part.isBlank()) {
                            out.add(part.trim());
                        }
                    }
                }
                return out;
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> void store(ForgeConfigSpec.ConfigValue<T> setting, Object value) {
        setting.set((T) value);
        setting.save();
    }
}
