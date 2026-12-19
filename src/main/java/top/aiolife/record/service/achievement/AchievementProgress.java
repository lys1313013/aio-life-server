package top.aiolife.record.service.achievement;

import java.time.LocalDate;

/** 当前数值、可证实的首次达标日、可选的历史覆盖起点。 */
public record AchievementProgress(int current, LocalDate reachedOn, LocalDate trackingSince) {
    public AchievementProgress(int current, LocalDate reachedOn) {
        this(current, reachedOn, null);
    }
}
