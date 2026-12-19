package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.Map;

/** 按当前用户和业务日计算。缺少可靠依据时省略该项，不能以零覆盖已知结果。 */
public interface AchievementSource {
    Map<String, AchievementProgress> evaluate(long userId, LocalDate today);
}
