package net.trivo.time;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Collection;
import java.util.UUID;

@EventBusSubscriber(modid = "time") // Tells NeoForge to look inside this class for events
public class PlayCommands {

    // Automatically called by NeoForge when commands are being registered
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("playtime")
                        .requires(source -> source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS)))
                        .then(Commands.literal("view")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> viewPlaytime(context.getSource(), EntityArgument.getPlayer(context, "player")))))

                        .then(Commands.literal("add")
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .then(Commands.argument("hours", IntegerArgumentType.integer(1))
                                                .executes(context -> modifyPlaytime(context.getSource(), EntityArgument.getPlayers(context, "targets"), IntegerArgumentType.getInteger(context, "hours"), true)))))

                        .then(Commands.literal("deduct")
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .then(Commands.argument("hours", IntegerArgumentType.integer(1))
                                                .executes(context -> modifyPlaytime(context.getSource(), EntityArgument.getPlayers(context, "targets"), IntegerArgumentType.getInteger(context, "hours"), false)))))
        );
    }

    private static int viewPlaytime(CommandSourceStack source, ServerPlayer player) {
        TimeSavedData data = TimeSavedData.get(source.getServer());

        long ticksLeft = data.getLiveTicks(player.getUUID());
        long secondsLeft = ticksLeft > 0 ? (ticksLeft / 20) : data.getPlaytime(player.getUUID());

        source.sendSuccess(() -> Component.literal("⏱ " + player.getScoreboardName() + "'s remaining playtime: ")
                .append(Component.literal(TimeUtils.formatSeconds(secondsLeft)).withStyle(ChatFormatting.GREEN)), false);

        return 1;
    }

    private static int modifyPlaytime(CommandSourceStack source, Collection<ServerPlayer> targets, int hours, boolean isAdding) {
        TimeSavedData data = TimeSavedData.get(source.getServer());
        long ticksChange = hours * 3600L * 20L;
        long secondsChange = hours * 3600L;

        for (ServerPlayer player : targets) {
            UUID uuid = player.getUUID();
            long currentTicks = data.getLiveTicks(uuid);

            // If the player has no active live ticks running, update their underlying saved database file directly
            if (currentTicks <= 0) {
                long currentSavedSeconds = data.getPlaytime(uuid);
                long newSeconds = isAdding ? (currentSavedSeconds + secondsChange) : Math.max(0, currentSavedSeconds - secondsChange);
                data.setPlaytime(uuid, newSeconds);
            } else {
                long newTicks = isAdding ? (currentTicks + ticksChange) : Math.max(0, currentTicks - ticksChange);
                data.setLiveTicks(uuid, newTicks);
            }

            if (isAdding) {
                player.sendSystemMessage(Component.literal("✨ Admin added " + hours + " hours to your playtime!").withStyle(ChatFormatting.GREEN));
            } else {
                player.sendSystemMessage(Component.literal("⚠ Admin deducted " + hours + " hours from your playtime.").withStyle(ChatFormatting.RED));
            }
        }

        String action = isAdding ? "Added " : "Deducted ";
        source.sendSuccess(() -> Component.literal(action + hours + " hours for " + targets.size() + " player(s).").withStyle(ChatFormatting.GRAY), true);

        return targets.size();
    }
}