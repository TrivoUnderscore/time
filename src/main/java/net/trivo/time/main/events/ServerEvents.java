package net.trivo.time.main.events;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.trivo.time.main.TimeSavedData;
import net.trivo.time.main.TimeSyncPayload;
import net.trivo.time.side.TimeGameRules;
import net.trivo.time.side.TimeUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "time")
public class ServerEvents {

    private static final Map<UUID, Integer> XP_DISPLAY_COOLDOWN = new HashMap<>();

    private static int lastCachedInterval = -1;
    private static int lastCachedOffset = -1;

    @SubscribeEvent
    public static void onServerStart(ServerStartingEvent event) {
        lastCachedInterval = -1;
        lastCachedOffset = -1;
    }

    @SubscribeEvent
    public static void onXpChange(PlayerXpEvent.XpChange event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            XP_DISPLAY_COOLDOWN.put(player.getUUID(), 40); // 5-second pause on XP gain
            player.connection.send(new ClientboundSetExperiencePacket(
                    player.experienceProgress,
                    player.totalExperience,
                    player.experienceLevel
            ));
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        TimeSavedData data = TimeSavedData.get(server);
        long now = Instant.now().getEpochSecond();

        int intervalHours = server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get());
        int offsetHours = server.getGameRules().get(TimeGameRules.UTC_BASE_HOUR.get());
        long intervalSecs = intervalHours * 3600L;
        long hoursToGive = server.getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get());

        long currentIntervalStart = TimeSavedData.getCurrentIntervalStart(server, now);

        if (lastCachedInterval != intervalHours || lastCachedOffset != offsetHours || data.getExpectedNextInterval() == -1) {
            lastCachedInterval = intervalHours;
            lastCachedOffset = offsetHours;
            data.setLastGlobalIntervalAwarded(currentIntervalStart);
            data.setWorldStartInterval(currentIntervalStart);
            long targetNext = currentIntervalStart + intervalSecs;
            while (targetNext <= now) {
                targetNext += intervalSecs;
            }
            data.setExpectedNextInterval(targetNext);
        }

        if (now >= data.getExpectedNextInterval()) {
            data.setLastGlobalIntervalAwarded(currentIntervalStart);
            long nextInterval = data.getExpectedNextInterval() + intervalSecs;
            while (nextInterval <= now) {
                nextInterval += intervalSecs;
            }
            data.setExpectedNextInterval(nextInterval);

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID uuid = player.getUUID();
                long newTicks = data.getLiveTicks(uuid) + (hoursToGive * 3600L * 20L);
                data.setLiveTicks(uuid, newTicks);
                data.setLastSeen(uuid, currentIntervalStart);

                player.sendSystemMessage(Component.literal("+" + hoursToGive + "h playtime added."));
            }
        }

        List<ServerPlayer> toKick = new ArrayList<>();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID uuid = player.getUUID();
            long ticks = Math.max(0, data.getLiveTicks(uuid) - 1);
            data.setLiveTicks(uuid, ticks);
            long secondsLeft = ticks / 20;

            int cooldown = XP_DISPLAY_COOLDOWN.getOrDefault(uuid, 0);
            boolean isShifting = player.isCrouching();

            if (cooldown > 0) {
                XP_DISPLAY_COOLDOWN.put(uuid, cooldown - 1);
            }

            if (isShifting || cooldown > 0) {
                player.connection.send(new ClientboundSetExperiencePacket(
                        player.experienceProgress,
                        player.totalExperience,
                        player.experienceLevel
                ));
            } else {
                long hours = secondsLeft / 3600;
                long minutes = (secondsLeft % 3600) / 60;
                long seconds = secondsLeft % 60;

                player.connection.send(new ClientboundSetExperiencePacket(
                        (float) seconds / 60.0F,
                        player.totalExperience,
                        (int) ((hours * 60) + minutes)
                ));
            }

            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new TimeSyncPayload(uuid, secondsLeft));

            if (ticks <= 0) toKick.add(player);
        }

        for (ServerPlayer player : toKick) {
            long secondsUntilNext = Math.max(0, data.getExpectedNextInterval() - Instant.now().getEpochSecond());
            UUID uuid = player.getUUID();
            XP_DISPLAY_COOLDOWN.remove(uuid);
            data.removeLivePlayer(uuid);
            player.connection.disconnect(
                    Component.literal("Out of playtime, you will get " + hoursToGive + "h in " + TimeUtils.formatSeconds(secondsUntilNext))
            );
        }
    }

    @SubscribeEvent
    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.level().getServer();
        if (server == null) return;

        TimeSavedData data = TimeSavedData.get(server);
        UUID uuid = player.getUUID();

        long now = Instant.now().getEpochSecond();
        long hoursToGive = server.getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get());
        long intervalSecs = server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get()) * 3600L;
        long currentInterval = TimeSavedData.getCurrentIntervalStart(server, now);

        if (!data.hasPlayerRecord(uuid)) {
            long baselineInterval = data.getWorldStartInterval();
            if (baselineInterval == -1) {
                baselineInterval = currentInterval;
            }

            long missedPeriods = 0;
            if (currentInterval > baselineInterval && intervalSecs > 0) {
                missedPeriods = (currentInterval - baselineInterval) / intervalSecs;
            }

            long startingSeconds = (hoursToGive * 3600L) + (missedPeriods * hoursToGive * 3600L);

            data.setPlaytime(uuid, startingSeconds);
            data.setLastSeen(uuid, currentInterval);
            data.setLiveTicks(uuid, startingSeconds * 20L);

            player.sendSystemMessage(Component.literal("Welcome! You received a baseline of ")
                    .append(Component.literal(hoursToGive + "h").withStyle(ChatFormatting.GREEN))
                    .append(" plus ")
                    .append(Component.literal(missedPeriods + " missed interval(s)").withStyle(ChatFormatting.GOLD))
                    .append(" " + (missedPeriods * hoursToGive) + "h for a total starting balance of ")
                    .append(Component.literal((startingSeconds / 3600) + "h").withStyle(ChatFormatting.AQUA))
                    .append("."));
        } else {
            long savedTicks = data.getPlaytime(uuid) * 20L;
            long lastSeenInterval = data.getLastSeen(uuid);

            if (currentInterval > lastSeenInterval) {
                // Buffer protects against precision truncation if they join exactly on the border
                long timePassed = currentInterval - lastSeenInterval;
                long missedPeriods = (timePassed + 30L) / intervalSecs;

                if (missedPeriods > 0) {
                    long timeToGive = missedPeriods * hoursToGive;
                    savedTicks += (timeToGive * 3600L * 20L);

                    // Message for returning players
                    player.sendSystemMessage(Component.literal("Welcome back! You missed ")
                            .append(Component.literal(missedPeriods + " reward interval(s)").withStyle(ChatFormatting.GOLD))
                            .append(" while offline. We have added ")
                            .append(Component.literal(timeToGive + "h").withStyle(ChatFormatting.GREEN))
                            .append(" to your playtime balance."));
                }
            }

            data.setLastSeen(uuid, currentInterval);
            data.setLiveTicks(uuid, savedTicks);
        }
    }

    @SubscribeEvent
    public static void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.level().getServer();
        if (server == null) return;

        TimeSavedData data = TimeSavedData.get(server);
        UUID uuid = player.getUUID();

        data.setPlaytime(uuid, data.getLiveTicks(uuid) / 20);

        data.removeLivePlayer(uuid);
        XP_DISPLAY_COOLDOWN.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer victim && event.getSource().getEntity() instanceof ServerPlayer killer) {
            MinecraftServer server = victim.level().getServer();
            if (server == null) return;

            if (server.getGameRules().get(TimeGameRules.TIME_STEAL.get())) {
                TimeSavedData data = TimeSavedData.get(server);
                long victimTicks = data.getLiveTicks(victim.getUUID());

                if (victimTicks > 0) {
                    data.setLiveTicks(killer.getUUID(), data.getLiveTicks(killer.getUUID()) + victimTicks);
                    data.setLiveTicks(victim.getUUID(), 0L);

                    killer.sendSystemMessage(Component.literal("Harvested target balance. Added " + (victimTicks / 72000) + "h to your timeline."));
                    victim.sendSystemMessage(Component.literal("Your timeline was harvested by your attacker."));

                    net.minecraft.server.level.ServerLevel serverLevel = victim.level();
                    net.minecraft.world.entity.LightningBolt lightning = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(serverLevel, EntitySpawnReason.TRIGGERED);

                    if (lightning != null) {
                        lightning.setPos(victim.getX(), victim.getY(), victim.getZ());
                        lightning.setVisualOnly(true);
                        serverLevel.addFreshEntity(lightning);
                    }
                }
            }
        }
    }
}