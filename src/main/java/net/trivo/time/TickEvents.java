package net.trivo.time;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "time")
public class TickEvents {

    private static final int WARNING_SECONDS = 10;

    public static final Map<UUID, Vec3Data> LAST_POSITIONS = new HashMap<>();
    public static final Map<UUID, Integer> INACTIVITY_TICKS = new HashMap<>();

    // Client-side cache maps
    public static final Map<UUID, Long> CLIENT_SECONDS = new HashMap<>();
    public static final Map<UUID, Boolean> CLIENT_AFK = new HashMap<>();

    public record Vec3Data(double x, double y, double z, float yRot, float xRot) {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        TimeSavedData data = TimeSavedData.get(server);

        long now = Instant.now().getEpochSecond();
        int intervalHours = server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get());
        long intervalSeconds = intervalHours * 3600L;
        long hoursToGive = server.getGameRules().get(TimeGameRules.HOURS_TO_GIVE.get());

        long currentInterval = TimeSavedData.getLastGlobalIntervalTime(server, now);
        long secondsUntilNextReward = (currentInterval + intervalSeconds) - now;

        if (data.getLastGlobalIntervalAwarded() == -1) {
            data.setLastGlobalIntervalAwarded(currentInterval);
        }

        if (currentInterval > data.getLastGlobalIntervalAwarded()) {
            data.setLastGlobalIntervalAwarded(currentInterval);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID uuid = player.getUUID();
                long newTicks = data.getLiveTicks(uuid) + (hoursToGive * 3600L * 20L);

                data.setLiveTicks(uuid, newTicks);
                data.setLastSeen(uuid, currentInterval);

                player.sendSystemMessage(
                        Component.literal("✨ +" + hoursToGive + "h playtime! Remaining: " + TimeUtils.formatSeconds(newTicks / 20))
                                .withStyle(ChatFormatting.GREEN),
                        false
                );
            }
        }

        List<ServerPlayer> toKick = new ArrayList<>();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID uuid = player.getUUID();

            long ticks = Math.max(0, data.getLiveTicks(uuid) - 1);
            data.setLiveTicks(uuid, ticks);

            long secondsLeft = ticks / 20;

            // Display normal minutes/progress values visually on HUD
            player.experienceLevel = (int) (secondsLeft / 60);
            player.experienceProgress = (float) (secondsLeft % 60) / 60.0F;

            // AFK calculation
            Vec3Data currentPos = new Vec3Data(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            Vec3Data lastPos = LAST_POSITIONS.put(uuid, currentPos);

            boolean isAfk = false;
            if (lastPos != null && lastPos.equals(currentPos)) {
                int stagnantTicks = INACTIVITY_TICKS.getOrDefault(uuid, 0) + 1;
                INACTIVITY_TICKS.put(uuid, stagnantTicks);
                if (stagnantTicks >= 400) {
                    isAfk = true;
                }
            } else {
                INACTIVITY_TICKS.put(uuid, 0);
            }

            // Sync using packets to everyone tracking this player
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new TimeSyncPayload(uuid, secondsLeft, isAfk));

            if (secondsLeft <= WARNING_SECONDS && ticks > 0) {
                player.sendSystemMessage(
                        Component.literal("⚠ Playtime: " + TimeUtils.formatSeconds(secondsLeft) + " remaining!")
                                .withStyle(secondsLeft <= 3 ? ChatFormatting.RED : ChatFormatting.YELLOW),
                        true
                );
            } else if (secondsUntilNextReward <= WARNING_SECONDS) {
                player.sendSystemMessage(
                        Component.literal("✨ Next +" + hoursToGive + "h in " + secondsUntilNextReward + "s | Remaining: " + TimeUtils.formatSeconds(secondsLeft))
                                .withStyle(ChatFormatting.GOLD),
                        true
                );
            }

            if (ticks <= 0) {
                toKick.add(player);
            }
        }

        for (ServerPlayer player : toKick) {
            UUID uuid = player.getUUID();
            LAST_POSITIONS.remove(uuid);
            INACTIVITY_TICKS.remove(uuid);
            data.removeLivePlayer(uuid);
            player.connection.disconnect(
                    Component.literal("⏱ Out of playtime! You earn " + hoursToGive + " hours every " + intervalHours + " hours.")
                            .withStyle(ChatFormatting.RED)
            );
        }
    }
}