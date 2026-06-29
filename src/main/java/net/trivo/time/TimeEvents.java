package net.trivo.time;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.time.Instant;
import java.util.UUID;

@EventBusSubscriber(modid = "time")
public class TimeEvents {

    @SubscribeEvent
    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        MinecraftServer server = player.level().getServer();
        TimeSavedData data = TimeSavedData.get(server);
        UUID uuid = player.getUUID();

        long now = Instant.now().getEpochSecond();
        long hoursToGive = server.getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get());
        long currentInterval = TimeSavedData.getLastGlobalIntervalTime(server, now);

        if (!data.hasPlayerRecord(uuid)) {
            long startingSeconds = hoursToGive * 3600L;
            data.setPlaytime(uuid, startingSeconds);
            data.setLastSeen(uuid, currentInterval);

            data.setLiveTicks(uuid, startingSeconds * 20L);
        } else {
            long savedSeconds = data.getPlaytime(uuid);
            long totalTicks = savedSeconds * 20L;

            int missedIntervals = data.calculateMissedIntervals(uuid, server, currentInterval);
            totalTicks += (missedIntervals * hoursToGive * 3600L * 20L);

            data.setLastSeen(uuid, currentInterval);
            data.setLiveTicks(uuid, totalTicks);
        }
    }

    @SubscribeEvent
    public static void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        UUID uuid = player.getUUID();
        MinecraftServer server = player.level().getServer();
        TimeSavedData data = TimeSavedData.get(server);

        long remainingTicks = data.getLiveTicks(uuid);
        data.setPlaytime(uuid, remainingTicks / 20);

        long now = Instant.now().getEpochSecond();
        data.setLastSeen(uuid, TimeSavedData.getLastGlobalIntervalTime(server, now));
        data.removeLivePlayer(uuid);
    }

    @SubscribeEvent
    public static void onPlayerHurt(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            TickEvents.Vec3Data damagedPos = new TickEvents.Vec3Data(
                    player.getX(), player.getY(), player.getZ(),
                    player.getYRot(), player.getXRot()
            );
            TickEvents.LAST_POSITIONS.put(uuid, damagedPos);
            TickEvents.INACTIVITY_TICKS.put(uuid, 0);
        }
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer victim && event.getSource().getEntity() instanceof ServerPlayer killer) {
            MinecraftServer server = victim.level().getServer();

            if (server.getGameRules().get(TimeGameRules.TIME_STEAL.get())) {
                TimeSavedData data = TimeSavedData.get(server);

                long victimTicks = data.getLiveTicks(victim.getUUID());
                long killerTicks = data.getLiveTicks(killer.getUUID());

                if (victimTicks > 0) {
                    data.setLiveTicks(killer.getUUID(), killerTicks + victimTicks);
                    data.setLiveTicks(victim.getUUID(), 0L);

                    killer.sendSystemMessage(Component.literal("⚔ Harvested player balance! Added " + (victimTicks / 72000) + "h to your balance.").withStyle(ChatFormatting.DARK_GREEN));
                    victim.sendSystemMessage(Component.literal("⚔ Your balance was harvested entirely by your killer!").withStyle(ChatFormatting.DARK_RED));
                }
            }
        }
    }
}