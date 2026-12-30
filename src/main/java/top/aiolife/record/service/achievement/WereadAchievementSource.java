package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import top.aiolife.record.service.IWereadService;

/** 仅使用微信读书累计口径。总计按年分桶，无法定位首次达标日。 */
@Component
@RequiredArgsConstructor
public class WereadAchievementSource implements ExternalAchievementSource {
    private final IWereadService weread;

    @Override
    public String platform() {
        return "weread";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        JsonNode overall = weread.statsForUser(userId, "overall", 0L);
        if (overall == null) {
            return Map.of();
        }
        var tally = new AchievementTally();
        // 门槛是整小时；向下取整到分钟，避免 3599 秒提前达标。
        var seconds = overall.path("totalReadTime");
        if (seconds.isIntegralNumber() && seconds.canConvertToLong() && seconds.longValue() >= 0) {
            tally.observe(null, Math.toIntExact(seconds.longValue() / 60), "105", "106", "107", "108", "109", "110");
        }
        var days = overall.path("readDays");
        if (days.isIntegralNumber() && days.canConvertToInt() && days.intValue() >= 0) {
            tally.observe(null, days.intValue(), "117", "118", "119", "120", "121", "122");
        }
        try {
            Integer count = weread.highlightCountForUser(userId);
            if (count != null) {
                tally.observe(null, count, "111", "112", "113", "114", "115", "116");
            }
        } catch (IllegalStateException error) {
            // 独立分页接口失败不影响已确认的时长、天数，划线保持原进度。
            if (Thread.currentThread().isInterrupted() || tally.result().isEmpty()) {
                throw error;
            }
        }
        if (tally.result().isEmpty()) {
            throw new IllegalStateException("微信读书暂无可核验的统计数据");
        }
        return tally.result();
    }
}
