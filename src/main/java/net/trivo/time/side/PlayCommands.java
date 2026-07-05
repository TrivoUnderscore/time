package net.trivo.time.side;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.trivo.time.main.TimeSavedData;

import java.time.Instant;
import java.util.Objects;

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
                                .executes(context -> viewPlaytime(context.getSource()))));
    }

    private static int viewPlaytime(CommandSourceStack source) {
        TimeSavedData data = TimeSavedData.get(source.getServer());
        ServerPlayer player = source.getPlayer();
        assert player != null;
        long ticksLeft = data.getLiveTicks(player.getUUID());
        long secondsLeft = ticksLeft > 0 ? (ticksLeft / 20) : 0;
        long secondsUntilNext = Math.max(0, data.getExpectedNextInterval() - Instant.now().getEpochSecond());

        source.sendSuccess(() -> Component.literal("You have ")
                .append(Component.literal(TimeUtils.formatSeconds(secondsLeft)).withStyle(ChatFormatting.GREEN))
                .append(" remaining. Next reward of ")
                .append(Component.literal(String.valueOf(player.level().getServer().getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get()))).withStyle(ChatFormatting.GREEN))
                .append("h in: ")
                .append(Component.literal(TimeUtils.formatSeconds(secondsUntilNext)).withStyle(ChatFormatting.GREEN)), false);

        return 1;
    }
}