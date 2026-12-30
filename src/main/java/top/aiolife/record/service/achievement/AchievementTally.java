package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** 一次回算内使用。各节点独立保留历史最大进度和最早可证实的达成日。 */
public final class AchievementTally {
    private final Map<String, AchievementProgress> progress = new HashMap<>();

    /** 允许乱序、同日多次观测。day 为空表示只知道数量，不推断达成日期。 */
    public void observe(LocalDate day, int value, String... codes) {
        for (String code : codes) {
            AchievementProgress previous = progress.get(code);
            LocalDate first = previous == null ? null : previous.reachedOn();
            if (day != null
                    && (first == null || day.isBefore(first))
                    && value >= AchievementCatalog.get(code).target()) {
                first = day;
            }
            if (previous == null || value > previous.current() || !Objects.equals(first, previous.reachedOn())) {
                int maximum = previous == null ? value : Math.max(previous.current(), value);
                progress.put(code, new AchievementProgress(maximum, first));
            }
        }
    }

    /** 每个有效日期算一次事件，保留同日重复。无日期记录需由调用方另行观测总数。 */
    public void cumulative(Collection<LocalDate> dates, String... codes) {
        var ordered = dates.stream().filter(Objects::nonNull).sorted().toList();
        for (String code : codes) {
            int target = AchievementCatalog.get(code).target();
            observe(ordered.size() >= target ? ordered.get(target - 1) : null, ordered.size(), code);
        }
    }

    /** 按自然日去重，计算历史最长连续天数，断档时仍保留此前的成绩。 */
    public void streak(Collection<LocalDate> days, String... codes) {
        observe(null, 0, codes);
        LocalDate previous = null;
        int length = 0;
        for (LocalDate day :
                days.stream().filter(Objects::nonNull).distinct().sorted().toList()) {
            length = previous != null && day.equals(previous.plusDays(1)) ? length + 1 : 1;
            observe(day, length, codes);
            previous = day;
        }
    }

    public Map<String, AchievementProgress> result() {
        return Map.copyOf(progress);
    }
}
