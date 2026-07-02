package net.trivo.time.main;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.trivo.time.side.TimeGameRules;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class TimeSavedData extends SavedData {

    private long expectedNextInterval = -1;
    private long lastGlobalIntervalAwarded = -1;
    private final Map<UUID, Long> lastSeenTime = new HashMap<>();
    private final Map<UUID, Long> playtimeBalance = new HashMap<>();
    private final Map<UUID, Long> livePlaytimeTicks = new HashMap<>();

    private static final Codec<TimeSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.optionalFieldOf("expected_next_interval", -1L).forGetter(data -> data.expectedNextInterval),
            Codec.LONG.optionalFieldOf("last_global_interval_awarded", -1L).forGetter(data -> data.lastGlobalIntervalAwarded),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("players").forGetter(data -> {
                Map<String, Long> map = new HashMap<>();
                data.lastSeenTime.forEach((uuid, epoch) -> map.put(uuid.toString(), epoch));
                return map;
            }),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("playtime").forGetter(data -> {
                Map<String, Long> map = new HashMap<>();
                data.playtimeBalance.forEach((uuid, secs) -> map.put(uuid.toString(), secs));
                return map;
            })
    ).apply(instance, (nextInterval, lastAwarded, playerMap, playtimeMap) -> {
        TimeSavedData data = new TimeSavedData();
        data.expectedNextInterval = nextInterval;
        data.lastGlobalIntervalAwarded = lastAwarded;
        playerMap.forEach((uuid, epoch) -> data.lastSeenTime.put(UUID.fromString(uuid), epoch));
        playtimeMap.forEach((uuid, secs) -> data.playtimeBalance.put(UUID.fromString(uuid), secs));
        return data;
    }));

    public static final SavedDataType<TimeSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("time", "time_tally"),
            TimeSavedData::new,
            CODEC
    );

    public static TimeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean hasPlayerRecord(UUID uuid) { return this.playtimeBalance.containsKey(uuid); }

    public long getExpectedNextInterval() { return expectedNextInterval; }
    public void setExpectedNextInterval(long time) { this.expectedNextInterval = time; setDirty(); }

    public long getLastGlobalIntervalAwarded() { return lastGlobalIntervalAwarded; }
    public void setLastGlobalIntervalAwarded(long time) { this.lastGlobalIntervalAwarded = time; setDirty(); }

    public long getLiveTicks(UUID uuid) { return livePlaytimeTicks.getOrDefault(uuid, 0L); }
    public void setLiveTicks(UUID uuid, long ticks) { livePlaytimeTicks.put(uuid, ticks); }
    public void removeLivePlayer(UUID uuid) { livePlaytimeTicks.remove(uuid); }

    public void setLastSeen(UUID uuid, long epochSeconds) { lastSeenTime.put(uuid, epochSeconds); setDirty(); }
    public long getLastSeen(UUID uuid) { return lastSeenTime.getOrDefault(uuid, 0L); }

    public long getPlaytime(UUID uuid) { return playtimeBalance.getOrDefault(uuid, 0L); }
    public void setPlaytime(UUID uuid, long seconds) { playtimeBalance.put(uuid, Math.max(0, seconds)); setDirty(); }

    public static long getCurrentIntervalStart(MinecraftServer server, long timeEpoch) {
        long intervalHours = Math.max(1, server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get()));
        long offsetHours = server.getGameRules().get(TimeGameRules.UTC_BASE_HOUR.get());

        long intervalSecs = intervalHours * 3600L;
        long offsetSecs = offsetHours * 3600L;

        long adjustedTime = timeEpoch - offsetSecs;
        long intervalsPassed = adjustedTime / intervalSecs;

        return (intervalsPassed * intervalSecs) - offsetSecs;
    }
}