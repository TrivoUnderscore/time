package net.trivo.time.side;

import java.time.Duration;

public class TimeUtils {
    public static String formatSeconds(long totalSeconds) {
        Duration duration = Duration.ofSeconds(totalSeconds);

        long hours = duration.toHours();
        long minutes = duration.toMinutesPart();
        long seconds = duration.toSecondsPart();

        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }
}
