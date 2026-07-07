package net.trivo.time.side;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.trivo.time.main.TimeSavedData;

@EventBusSubscriber(modid = "time")
public class PlayCommands {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        dispatcher(event.getDispatcher());
    }

    private static void dispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("playtime")
                        .then(Commands.literal("view")
                                .executes(context -> viewPlaytime(context.getSource(), context.getSource().getPlayer()))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .requires(source -> source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS)))
                                        .executes(context -> viewPlaytime(context.getSource(), EntityArgument.getPlayer(context, "target")))))
                        .then(Commands.literal("add")
                                .requires(source -> source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS)))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1))
                                                .executes(context -> modifyPlaytime(
                                                        context.getSource(),
                                                        EntityArgument.getPlayer(context, "target"),
                                                        IntegerArgumentType.getInteger(context, "minutes"),
                                                        true
                                                )))))
                        .then(Commands.literal("remove")
                                .requires(source -> source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS)))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1))
                                                .executes(context -> modifyPlaytime(
                                                        context.getSource(),
                                                        EntityArgument.getPlayer(context, "target"),
                                                        IntegerArgumentType.getInteger(context, "minutes"),
                                                        false
                                                )))))
        );
    }

    private static int viewPlaytime(CommandSourceStack source, ServerPlayer target) {
        TimeSavedData data = TimeSavedData.get(source.getServer());
        if (target == null) return 0;

        long ticksLeft = data.getLiveTicks(target.getUUID());
        long secondsLeft = ticksLeft > 0 ? (ticksLeft / 20) : 0;
        long secondsUntilNext = Math.max(0, data.getExpectedNextInterval() - java.time.Instant.now().getEpochSecond());

        String hoursToGive = String.valueOf(target.level().getServer().getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get()));
        String formattedLeft = TimeUtils.formatSeconds(secondsLeft);
        String formattedNext = TimeUtils.formatSeconds(secondsUntilNext);

        if (source.getPlayer() == target) {
            source.sendSuccess(() -> Component.literal("You have ")
                            .append(Component.literal(formattedLeft).withStyle(ChatFormatting.GREEN))
                            .append(" remaining, next reward of ")
                            .append(Component.literal(hoursToGive + "h").withStyle(ChatFormatting.GREEN))
                            .append(" in: ")
                            .append(Component.literal(formattedNext).withStyle(ChatFormatting.GREEN))
                            .append("."),
                    false
            );
        } else {
            source.sendSuccess(() -> Component.literal("")
                            .append(Component.literal(target.getScoreboardName()).withStyle(ChatFormatting.GREEN))
                            .append(" has ")
                            .append(Component.literal(formattedLeft).withStyle(ChatFormatting.GREEN))
                            .append(" remaining, next reward of ")
                            .append(Component.literal(hoursToGive + "h").withStyle(ChatFormatting.GREEN))
                            .append(" in: ")
                            .append(Component.literal(formattedNext).withStyle(ChatFormatting.GREEN))
                            .append("."),
                    false
            );
        }
        return 1;
    }

    private static int modifyPlaytime(CommandSourceStack source, ServerPlayer target, int minutes, boolean isAdding) {
        TimeSavedData data = TimeSavedData.get(source.getServer());
        long currentTicks = data.getLiveTicks(target.getUUID());
        long tickChange = (long) minutes * 60L * 20L;
        long newTicks;

        if (isAdding) {
            newTicks = currentTicks + tickChange;
            source.sendSuccess(() -> Component.literal("Added ")
                    .append(Component.literal(minutes + " minutes").withStyle(ChatFormatting.GREEN))
                    .append(" to " + target.getGameProfile().name() + "'s playtime."), true);

            target.sendSystemMessage(Component.literal("An operator added ")
                    .append(Component.literal(minutes + " minutes").withStyle(ChatFormatting.GREEN))
                    .append(" to your playtime."));
        } else {
            newTicks = Math.max(0, currentTicks - tickChange);
            source.sendSuccess(() -> Component.literal("Removed ")
                    .append(Component.literal(minutes + " minutes").withStyle(ChatFormatting.RED))
                    .append(" from " + target.getGameProfile().name() + "'s playtime."), true);

            target.sendSystemMessage(Component.literal("An operator removed ")
                    .append(Component.literal(minutes + " minutes").withStyle(ChatFormatting.RED))
                    .append(" from your playtime."));
        }

        data.setLiveTicks(target.getUUID(), newTicks);
        return 1;
    }
}