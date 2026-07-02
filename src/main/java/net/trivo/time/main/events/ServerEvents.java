    package net.trivo.time.main.events;

    import net.minecraft.network.chat.Component;
    import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
    import net.minecraft.server.MinecraftServer;
    import net.minecraft.server.level.ServerPlayer;
    import net.minecraft.world.phys.Vec3;
    import net.neoforged.bus.api.SubscribeEvent;
    import net.neoforged.fml.common.EventBusSubscriber;
    import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
    import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
    import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
    import net.neoforged.neoforge.event.entity.player.PlayerEvent;
    import net.neoforged.neoforge.event.tick.ServerTickEvent;
    import net.neoforged.neoforge.network.PacketDistributor;
    import net.trivo.time.main.TimeSavedData;
    import net.trivo.time.main.TimeSyncPayload;
    import net.trivo.time.side.TimeGameRules;

    import java.time.Instant;
    import java.util.ArrayList;
    import java.util.HashMap;
    import java.util.List;
    import java.util.Map;
    import java.util.UUID;

    @EventBusSubscriber(modid = "time")
    public class ServerEvents {

        public static final Map<UUID, Vec3> LAST_POSITIONS = new HashMap<>();
        public static final Map<UUID, Integer> INACTIVITY_TICKS = new HashMap<>();
        private static final Map<UUID, Integer> XP_DISPLAY_COOLDOWN = new HashMap<>();

        private static int lastCachedInterval = -1;
        private static int lastCachedOffset = -1;

        @SubscribeEvent
        public static void onXpChange(PlayerXpEvent.XpChange event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                XP_DISPLAY_COOLDOWN.put(player.getUUID(), 100);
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

            if (lastCachedInterval != intervalHours || lastCachedOffset != offsetHours) {
                lastCachedInterval = intervalHours;
                lastCachedOffset = offsetHours;

                data.setLastGlobalIntervalAwarded(currentIntervalStart);
                long targetNext = currentIntervalStart + intervalSecs;
                while (targetNext <= now) {
                    targetNext += intervalSecs;
                }
                data.setExpectedNextInterval(targetNext);
            }

            if (data.getExpectedNextInterval() == -1 || data.getLastGlobalIntervalAwarded() == -1) {
                data.setLastGlobalIntervalAwarded(currentIntervalStart);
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

                if (cooldown > 0) {
                    XP_DISPLAY_COOLDOWN.put(uuid, cooldown - 1);
                    if (cooldown % 20 == 0 || cooldown == 99) {
                        player.connection.send(new ClientboundSetExperiencePacket(
                                player.experienceProgress,
                                player.totalExperience,
                                player.experienceLevel
                        ));
                    }
                } else {
                    long hours = secondsLeft / 3600;
                    long minutes = (secondsLeft % 3600) / 60;
                    long seconds = secondsLeft % 60;

                    player.experienceLevel = (int) ((hours * 60) + minutes);
                    player.experienceProgress = (float) seconds / 60.0F;

                    player.connection.send(new ClientboundSetExperiencePacket(
                            player.experienceProgress,
                            player.totalExperience,
                            player.experienceLevel
                    ));
                }

                Vec3 currentPos = player.position();
                Vec3 lastPos = LAST_POSITIONS.put(uuid, currentPos);
                boolean isAfk = false;

                if (lastPos != null && lastPos.distanceToSqr(currentPos) < 0.01) {
                    int stagnant = INACTIVITY_TICKS.getOrDefault(uuid, 0) + 1;
                    INACTIVITY_TICKS.put(uuid, stagnant);
                    isAfk = stagnant >= 400;
                } else {
                    INACTIVITY_TICKS.put(uuid, 0);
                }

                // Server broadcasts the raw data cleanly to the tracked player maps
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new TimeSyncPayload(uuid, secondsLeft, isAfk));

                if (ticks <= 0) toKick.add(player);
            }

            for (ServerPlayer player : toKick) {
                UUID uuid = player.getUUID();
                LAST_POSITIONS.remove(uuid);
                INACTIVITY_TICKS.remove(uuid);
                XP_DISPLAY_COOLDOWN.remove(uuid);

                data.removeLivePlayer(uuid);
                player.connection.disconnect(Component.literal("Out of playtime. You earn " + hoursToGive + " hours every " + (intervalSecs / 3600) + " hours."));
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
                long startingSeconds = hoursToGive * 3600L;
                data.setPlaytime(uuid, startingSeconds);
                data.setLastSeen(uuid, currentInterval);
                data.setLiveTicks(uuid, startingSeconds * 20L);
            } else {
                long savedTicks = data.getPlaytime(uuid) * 20L;
                long lastSeenInterval = TimeSavedData.getCurrentIntervalStart(server, data.getLastSeen(uuid));

                if (currentInterval > lastSeenInterval) {
                    long missedPeriods = (currentInterval - lastSeenInterval) / intervalSecs;
                    savedTicks += (missedPeriods * hoursToGive * 3600L * 20L);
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
            data.setLastSeen(uuid, Instant.now().getEpochSecond());
            data.removeLivePlayer(uuid);
            XP_DISPLAY_COOLDOWN.remove(uuid);
        }

        @SubscribeEvent
        public static void onPlayerHurt(LivingIncomingDamageEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                LAST_POSITIONS.put(player.getUUID(), player.position());
                INACTIVITY_TICKS.put(player.getUUID(), 0);
            }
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
                        killer.sendSystemMessage(Component.literal("Harvested player! Added " + (victimTicks / 72000) + "h to your balance."));
                        victim.sendSystemMessage(Component.literal("Your balance was harvested by your killer."));

                        net.minecraft.server.level.ServerLevel serverLevel = victim.level();

                        net.minecraft.world.entity.LightningBolt lightning = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(
                                serverLevel,
                                net.minecraft.world.entity.EntitySpawnReason.TRIGGERED
                        );

                        if (lightning != null) {
                            // Direct coordinate mapping avoids the missing Vec3 method signature mismatch
                            lightning.setPos(victim.getX(), victim.getY(), victim.getZ());
                            lightning.setVisualOnly(true); // Flag to disable raw fires, blocks breakage, or damage ticks
                            serverLevel.addFreshEntity(lightning);
                        }
                    }
                }
            }
        }
    }