package net.trivo.time.side;

import com.mojang.brigadier.CommandDispatcher;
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
import net.trivo.time.main.TimeSavedData;

import java.time.Instant;

@EventBusSubscriber(modid = "time")
public class PlayCommands {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        dispatcher(event.getDispatcher());
    }

    private static void dispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("playtime")
                        .requires(source -> source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS)))
                        .then(Commands.literal("view")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> viewPlaytime(context.getSource(), EntityArgument.getPlayer(context, "player")))))
        );
    }

    private static int viewPlaytime(CommandSourceStack source, ServerPlayer player) {
        TimeSavedData data = TimeSavedData.get(source.getServer());
        long ticksLeft = data.getLiveTicks(player.getUUID());
        long secondsLeft = ticksLeft > 0 ? (ticksLeft / 20) : 0;
        long secondsUntilNext = Math.max(0, data.getExpectedNextInterval() - Instant.now().getEpochSecond());

        source.sendSuccess(() -> Component.literal(player.getScoreboardName() + " has ")
                .append(TimeUtils.formatSeconds(secondsLeft) + " remaining. Next reward in: " + TimeUtils.formatSeconds(secondsUntilNext)), false);

        return 1;
    }
}