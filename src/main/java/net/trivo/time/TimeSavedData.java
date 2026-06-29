package net.trivo.time;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class TimeSavedData extends SavedData {

    private long serverStartTime = -1;
    private long lastGlobalIntervalAwarded = -1;
    private final Map<UUID, Long> lastSeenTime = new HashMap<>();
    private final Map<UUID, Long> playtimeBalance = new HashMap<>();
    private final Map<UUID, Long> livePlaytimeTicks = new HashMap<>();

    private static final Codec<TimeSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("server_start_time").forGetter(data -> data.serverStartTime),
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
    ).apply(instance, (startTime, lastAwarded, playerMap, playtimeMap) -> {
        TimeSavedData data = new TimeSavedData();
        data.serverStartTime = startTime;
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

    public TimeSavedData() {
        if (this.serverStartTime == -1) {
            this.serverStartTime = Instant.now().getEpochSecond();
        }
    }

    public static TimeSavedData get(MinecraftServer server) {
        TimeSavedData data = server.overworld().getDataStorage().computeIfAbsent(TYPE);
        if (data.serverStartTime == -1) {
            data.serverStartTime = Instant.now().getEpochSecond();
            data.setDirty();
        }
        return data;
    }

    public boolean hasPlayerRecord(UUID uuid) {
        return this.playtimeBalance.containsKey(uuid);
    }

    public long getLastGlobalIntervalAwarded() { return this.lastGlobalIntervalAwarded; }
    public void setLastGlobalIntervalAwarded(long epochSeconds) { this.lastGlobalIntervalAwarded = epochSeconds; setDirty(); }

    public long getLiveTicks(UUID uuid) { return this.livePlaytimeTicks.getOrDefault(uuid, 0L); }
    public void setLiveTicks(UUID uuid, long ticks) { this.livePlaytimeTicks.put(uuid, ticks); }
    public void removeLivePlayer(UUID uuid) { this.livePlaytimeTicks.remove(uuid); }

    public void setLastSeen(UUID uuid, long epochSeconds) { lastSeenTime.put(uuid, epochSeconds); setDirty(); }
    public long getLastSeen(UUID uuid) { return lastSeenTime.getOrDefault(uuid, serverStartTime); }

    public long getPlaytime(UUID uuid) { return playtimeBalance.getOrDefault(uuid, 0L); }
    public void setPlaytime(UUID uuid, long seconds) { playtimeBalance.put(uuid, Math.max(0, seconds)); setDirty(); }

    public static long getLastGlobalIntervalTime(MinecraftServer server, long nowEpochSeconds) {
        int baseHour = server.getGameRules().get(TimeGameRules.UTC_BASE_HOUR.get());
        int intervalHours = server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get());

        ZonedDateTime nowUtc = Instant.ofEpochSecond(nowEpochSeconds).atZone(ZoneOffset.UTC);

        ZonedDateTime anchor = nowUtc.withHour(0).withMinute(0).withSecond(0).withNano(0)
                .minusHours(baseHour);

        if (anchor.isAfter(nowUtc)) {
            anchor = anchor.minusDays(1);
        }

        long intervalSeconds = intervalHours * 3600L;
        long passedIntervals = (nowEpochSeconds - anchor.toEpochSecond()) / intervalSeconds;

        return anchor.toEpochSecond() + (passedIntervals * intervalSeconds);
    }

    public int calculateMissedIntervals(UUID uuid, MinecraftServer server, long currentInterval) {
        long lastSeen = getLastSeen(uuid);
        if (currentInterval <= lastSeen) return 0;

        int intervalHours = server.getGameRules().get(TimeGameRules.RENEW_INTERVAL.get());
        return (int) ((currentInterval - lastSeen) / (intervalHours * 3600L));
    }
}